import Foundation
import FractonicaRecords

/// Keeps a record store on this device and one hub the same (spec 12 §12.6, 13 §13.6).
///
/// One **pass** is: ask the hub who it is, read its change feed from the stored cursor, then
/// send what waits here, files first, and read the feed once more. There is no session and
/// no state on the hub: every pass can stop anywhere and the next one goes on.
///
/// Two rules keep a hub's mishaps from losing records (spec 12 §12.6):
/// - The cursor is kept with the **epoch** the hub answered and both are handed back. A hub
///   whose store is no longer the one the cursor came from (put back from a copy) answers
///   `410`: the engine forgets the cursor, reads from 0 and sends everything it holds that
///   the hub does not.
/// - A record the hub took **keeps waiting** until the feed has told of it. One that the
///   feed, read to its end, has not told of is sent again: the hub answered for it and then
///   lost it.
///
/// `sync()` runs one pass. `start()` keeps the two the same while the app is in front: after
/// a pass it holds the change feed open, and sends a change made here a moment after it is
/// made. A hub that cannot be reached is tried again, at longer and longer intervals.
public actor SyncEngine {
    public enum State: String, Sendable {
        /// No hub, or no token for it.
        case unpaired
        /// The two agree, as far as this side knows.
        case idle
        /// A pass is running.
        case syncing
        /// The hub did not answer, or answered with a fault. It is tried again.
        case offline
        /// The hub no longer takes the token: the client was revoked there.
        case revoked
        /// Another hub answers at the address. Pair again to use it.
        case otherHub
    }

    public struct Status: Sendable, Equatable {
        public var state: State = .unpaired
        /// The hub: its id, name and address, the cursor, and when the two last agreed.
        public var link: RemoteLink?
        /// Records that wait to be sent.
        public var pending = 0
        /// Records the hub refused.
        public var parked: [ParkedRecord] = []
        /// Why the last pass did not finish, in the hub's or the system's own words.
        public var problem: String?
        /// Where the token is kept.
        public var vault: VaultPlace = .memory

        public init() {}
    }

    private let store: any RecordStore
    private let files: BlobFiles
    private let vault: any TokenVault
    private let session: URLSession
    private let now: @Sendable () -> Double
    /// How long after a change made here it is sent, so a burst of changes goes as one.
    private let pushDelay: Double

    public private(set) var status = Status()
    private var listeners: [UUID: AsyncStream<Status>.Continuation] = [:]
    private var pass: Task<Void, Never>?
    private var runner: Task<Void, Never>?
    private var waiting: Task<ChangesPage?, any Error>?
    private var nudge: Task<Void, Never>?
    private var nudged = false
    private var fetches: [String: Task<URL, any Error>] = [:]

    public init(
        store: any RecordStore, files: BlobFiles, vault: any TokenVault, session: URLSession = HubAPI.session,
        pushDelay: Double = 1, now: @escaping @Sendable () -> Double = { Date().timeIntervalSince1970 }
    ) {
        self.store = store
        self.files = files
        self.vault = vault
        self.session = session
        self.pushDelay = pushDelay
        self.now = now
        status.vault = vault.place
    }

    // MARK: Status

    /// Reads where things stand from the store, without asking the hub.
    @discardableResult
    public func load() async -> Status {
        await set(await api() == nil ? .unpaired : (status.state == .unpaired ? .idle : status.state), problem: status.problem)
        return status
    }

    /// The status now, and every status after it.
    public func statusUpdates() -> AsyncStream<Status> {
        let id = UUID()
        let (stream, continuation) = AsyncStream<Status>.makeStream(bufferingPolicy: .bufferingNewest(1))
        listeners[id] = continuation
        continuation.onTermination = { [weak self] _ in Task { await self?.forget(id) } }
        continuation.yield(status)
        return stream
    }

    private func forget(_ id: UUID) { listeners[id] = nil }

    private func set(_ state: State, problem: String? = nil) async {
        var next = Status()
        next.state = state
        next.problem = problem
        next.vault = vault.place
        next.link = try? await store.link()
        next.pending = (try? await store.pendingCount()) ?? 0
        next.parked = (try? await store.parked()) ?? []
        guard next != status else { return }
        status = next
        for listener in listeners.values { listener.yield(next) }
    }

    /// The hub's API with this app's token, when there is a hub and a token. What an app uses
    /// for the hub's other half, the fleet (``FleetLink``, ``HubAPI/enrol(_:)``).
    public func api() async -> HubAPI? {
        guard let link = try? await store.link(), let token = vault.token(for: link.hub), let address = HubAddress(link.address) else { return nil }
        return HubAPI(address: address, token: token, session: session)
    }

    // MARK: Pairing

    /// Redeems a pairing code at a hub (spec 13 §13.3) and links the store to it. `name` is
    /// what the hub will call this app; `platform` says what it runs on (`iOS 26.1`).
    @discardableResult
    public func pair(address: HubAddress, code: String, name: String, platform: String) async throws -> HubInfo {
        guard let code = PairingCode.normalized(code) else {
            throw HubError(status: 400, code: "bad_request", message: "a pairing code is 8 letters and digits")
        }
        let api = HubAPI(address: address, session: session)
        let info = try await api.info()
        guard info.api == 1 else {
            throw HubError(status: 0, code: "bad_answer", message: "the hub speaks API version \(info.api); this app speaks version 1")
        }
        let pairing = try await api.pair(code: code, name: name, platform: platform, device: vault.deviceID())
        try vault.setToken(pairing.token, for: pairing.hub.id)
        try await store.setLink(hub: pairing.hub.id, name: pairing.hub.name, address: address.description, client: pairing.client.id)
        await set(.idle)
        wake()
        return pairing.hub
    }

    /// Unpairs: this device forgets the token, and the hub is told to revoke it
    /// (`DELETE /v1/me`), so its list shows the client as revoked. The records stay, here
    /// and on the hub.
    ///
    /// Answers whether the hub knows: `true` when it revoked the client now or had already,
    /// `false` when it could not be reached. Then this device is unpaired all the same, and
    /// the hub goes on listing the client until someone revokes it there
    /// (`fr records clients`).
    @discardableResult
    public func unpair() async -> Bool {
        // The token, while it is still held: the hub is told with this copy of it.
        let api = await api()
        if let link = try? await store.link() { try? vault.setToken(nil, for: link.hub) }
        await set(.unpaired)
        wake()                                                    // the held request ends, and finds no token
        guard let api else { return false }
        do {
            try await api.revokeSelf(timeout: SyncEngine.unpairTimeout)
            return true
        } catch let error as HubError where error.isUnauthorized {
            return true                                           // revoked there before
        } catch {
            return false
        }
    }

    /// How long unpairing waits for the hub: it must not hold the person up when the hub is away.
    public static let unpairTimeout: TimeInterval = 5

    // MARK: One pass

    /// Runs one pass, after any pass that is running, and answers how things stand.
    @discardableResult
    public func sync() async -> Status {
        while let running = pass { await running.value }
        let task = Task {
            await self.onePass()
            self.pass = nil
        }
        pass = task
        await task.value
        return status
    }

    /// Lets the records the hub refused be sent again, and runs a pass.
    @discardableResult
    public func retry() async -> Status {
        try? await store.retryParked()
        return await sync()
    }

    private func onePass() async {
        guard let api = await api(), let link = try? await store.link() else { return await set(.unpaired) }
        await set(.syncing)
        do {
            let info = try await api.info()
            guard info.id == link.hub else { return await set(.otherHub) }
            try await pull(api)
            // The feed was read to its end. What an earlier pass sent and the feed still has
            // not told of is not on the hub (it answered, then lost it): send it again.
            try await store.resendUnconfirmed()
            // What is sent now comes back in the feed, and only that makes it safe.
            if try await push(api) { try await pull(api) }
            try await store.setSynced(now())
            await set(.idle)
        } catch let error as HubError where error.isUnauthorized {
            await set(.revoked, problem: error.description)
        } catch is CancellationError {
            await set(.idle)
        } catch {
            await set(.offline, problem: "\(error)")
        }
    }

    private func pull(_ api: HubAPI) async throws {
        guard let link = try await store.link() else { return }
        var cursor = link.cursor, epoch = link.epoch
        // With no epoch held (a hub that names none, as the journal hub; or a store from
        // before epochs) the first page is asked from one change before the cursor. A hub
        // whose store went back answers a cursor before ours: the feed's cursor is never
        // less than `after`, so asking from the cursor itself could not show it. This sees
        // less than an epoch does: not a store that went back and has since moved past us.
        var probing = epoch == nil && cursor > 0
        while true {
            try Task.checkCancellation()
            let page: ChangesPage
            do {
                page = try await api.changes(after: probing ? cursor - 1 : cursor, epoch: epoch)
            } catch let error as HubError where error.isGone && cursor > 0 {
                // The hub's store is not the one this cursor came from.
                try await store.restartLink()
                (cursor, epoch, probing) = (0, nil, false)
                continue
            }
            if probing, page.cursor < cursor {
                try await store.restartLink()
                (cursor, epoch, probing) = (0, nil, false)
                continue
            }
            probing = false
            try await store.merge(page.changes)
            try await store.setCursor(page.cursor, epoch: page.epoch)
            (cursor, epoch) = (page.cursor, page.epoch)
            if !page.more { return }
        }
    }

    /// Sends what waits. Answers whether anything was sent.
    private func push(_ api: HubAPI) async throws -> Bool {
        var sent = false
        while true {
            try Task.checkCancellation()
            let batch = try await store.pending(limit: 100)
            if batch.isEmpty { return sent }
            sent = true
            try await upload(batch.filter { !$0.deleted }.flatMap(\.blobs), api)
            let answers = try await api.batch(batch.map(\.record))
            let answered = Dictionary(answers.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
            for stored in batch {
                let record = stored.record, hash = record.contentHash
                guard let answer = answered[record.id] else { throw HubError.badAnswer(200, "a batch answer without \(record.id)") }
                if let error = answer.error {
                    try await refused(record, hash: hash, error, api)
                } else if let hubRecord = answer.record {
                    try await store.settle(id: record.id, sentHash: hash, hubRecord: hubRecord)
                } else {
                    throw HubError.badAnswer(answer.status, "no record for \(record.id)")
                }
            }
        }
    }

    /// What to do with a record the hub did not take (the table of the design note, D5).
    private func refused(_ record: Record, hash: String, _ error: HubError, _ api: HubAPI) async throws {
        switch error.status {
        case 409:
            // The hub holds a version that wins. It becomes ours.
            guard let current = error.current else { return try await park(record, hash, error) }
            try await store.settle(id: record.id, sentHash: hash, hubRecord: current)
        case 422 where !error.missing.isEmpty:
            // The hub lacks files of it: send them and the record once more.
            let missing = Set(error.missing)
            try await upload(record.blobs.filter { missing.contains($0.hash) }, api, check: false)
            do {
                try await store.settle(id: record.id, sentHash: hash, hubRecord: try await api.put(record))
            } catch let again as HubError where again.status == 409 {
                guard let current = again.current else { return try await park(record, hash, again) }
                try await store.settle(id: record.id, sentHash: hash, hubRecord: current)
            } catch let again as HubError where SyncEngine.isFinal(again) {
                try await park(record, hash, again)
            }
        case _ where SyncEngine.isFinal(error):
            try await park(record, hash, error)
        default:
            // 401, 429, a fault of the hub: nothing about this record. The pass ends and is run again.
            throw error
        }
    }

    /// A refusal that sending the same record again will not change.
    private static func isFinal(_ error: HubError) -> Bool {
        (400..<500).contains(error.status) && ![401, 408, 409, 429].contains(error.status)
    }

    private func park(_ record: Record, _ hash: String, _ error: HubError) async throws {
        try await store.park(id: record.id, sentHash: hash, code: error.code, message: error.message)
    }

    /// Sends the files the hub does not have, smallest first. A file that is not on this
    /// device is left: if the hub lacks it too, the hub refuses the record and says so.
    private func upload(_ blobs: [BlobRef], _ api: HubAPI, check: Bool = true) async throws {
        var seen = Set<String>()
        var wanted = blobs.filter { seen.insert($0.hash).inserted }
        if wanted.isEmpty { return }
        if check {
            var missing = Set<String>()
            for start in stride(from: 0, to: wanted.count, by: 500) {
                missing.formUnion(try await api.missingBlobs(wanted[start..<min(start + 500, wanted.count)].map(\.hash)))
            }
            wanted = wanted.filter { missing.contains($0.hash) }
        }
        for blob in wanted.sorted(by: { $0.size < $1.size }) {
            try Task.checkCancellation()
            guard let file = files.localURL(for: blob) else { continue }
            do {
                try await api.uploadBlob(hash: blob.hash, type: blob.type, file: file)
            } catch let error as HubError where SyncEngine.isFinal(error) {
                continue
            }
        }
    }

    // MARK: Staying the same

    /// Starts keeping the store and the hub the same, until ``stop()``.
    public func start() {
        guard runner == nil else { return }
        runner = Task { await self.run() }
    }

    /// Stops what ``start()`` started. A pass that is running ends where it is.
    public func stop() {
        runner?.cancel()
        runner = nil
        nudge?.cancel()
        nudge = nil
        waiting?.cancel()
    }

    private func run() async {
        let updates = await store.updates()
        let watcher = Task { for await _ in updates { await self.changedHere() } }
        defer { watcher.cancel() }
        var delay = 2.0
        while !Task.isCancelled {
            await sync()
            if Task.isCancelled { return }
            switch status.state {
            case .idle:
                delay = 2
                await listen()
            case .offline:
                await pause(delay)
                delay = min(60, delay * 2)
            case .unpaired, .revoked, .otherHub:
                await pause(86400)                                // until someone pairs
            case .syncing:
                break
            }
        }
    }

    /// Whether a record is to send now (one that was sent and waits for the feed is not).
    private func hasToSend() async -> Bool {
        !((try? await store.pending(limit: 1)) ?? []).isEmpty
    }

    /// The store changed. If something is now to send, send it in a moment.
    private func changedHere() async {
        guard nudge == nil, await hasToSend() else { return }
        let delay = pushDelay
        nudge = Task {
            try? await Task.sleep(for: .seconds(delay))
            if !Task.isCancelled { self.nudgeDue() }
        }
    }

    private func nudgeDue() {
        nudge = nil
        wake()
    }

    /// Ends whatever the loop is waiting on, so it runs a pass now.
    private func wake() {
        nudged = true
        waiting?.cancel()
    }

    /// Waits `seconds`, or less when something wakes the loop.
    private func pause(_ seconds: Double) async {
        _ = await wait { try await Task.sleep(for: .seconds(seconds)); return nil }
    }

    /// Holds the hub's change feed open and takes what it tells, until there is something to
    /// send, or the hub stops answering.
    private func listen() async {
        while !Task.isCancelled {
            guard let api = await api(), let link = try? await store.link(), !(await hasToSend()) else { return }
            let cursor = link.cursor, epoch = link.epoch
            // A refusal ends the listening and the next pass deals with it: `410` (the
            // store went back) and `401`, which a hub answers the moment it revokes us.
            guard let page = await wait({ try await api.changes(after: cursor, epoch: epoch, wait: 25) }) else { return }
            do {
                try await store.merge(page.changes)
                try await store.setCursor(page.cursor, epoch: page.epoch)
                if !page.changes.isEmpty { try await store.setSynced(now()) }
            } catch {
                return
            }
            await set(.idle)
            // Something sent that the feed still has not told of: a pass sends it again.
            if status.pending > 0 { return }
        }
    }

    /// Runs `body` so that ``wake()`` can end it. `nil` when it was woken, or failed.
    private func wait(_ body: @escaping @Sendable () async throws -> ChangesPage?) async -> ChangesPage? {
        if nudged {
            nudged = false
            return nil
        }
        let task = Task(operation: body)
        waiting = task
        let page = try? await withTaskCancellationHandler { try await task.value } onCancel: { task.cancel() }
        waiting = nil
        nudged = false
        return page
    }

    // MARK: Files

    /// The file of a record, for showing it: the whole file when it is on this device, else
    /// from the hub: with `thumbnail`, a JPEG whose long side is at most that many pixels,
    /// kept in the cache. Where the hub cannot make a thumbnail of an image, the image itself
    /// is fetched, if it is not large.
    public func file(for blob: BlobRef, thumbnail: Int? = nil) async throws -> URL {
        if let url = files.localURL(for: blob) { return url }
        if let thumbnail, let url = files.localThumbnail(hash: blob.hash, size: thumbnail) { return url }
        let key = "\(blob.hash)-\(thumbnail ?? 0)"
        if let running = fetches[key] { return try await running.value }
        guard let api = await api() else { throw HubError(status: 0, code: "unpaired", message: "the file is on the hub, and no hub is paired") }
        let files = files
        let task = Task<URL, any Error> {
            if let thumbnail {
                do {
                    return try files.keepThumbnail(try await api.downloadBlob(hash: blob.hash, thumb: thumbnail), hash: blob.hash, size: thumbnail)
                } catch let error as HubError where error.status == 404 && blob.type.hasPrefix("image/") && blob.size <= SyncEngine.largestImageInPlaceOfThumbnail {
                    // The hub cannot make thumbnails (spec 12 §12.5): show the image itself.
                }
            }
            return try files.keepFetched(try await api.downloadBlob(hash: blob.hash), hash: blob.hash, type: blob.type)
        }
        fetches[key] = task
        defer { fetches[key] = nil }
        return try await task.value
    }

    /// An image above this size is not fetched whole just to stand in for a thumbnail.
    public static let largestImageInPlaceOfThumbnail = 25 * 1024 * 1024
}
