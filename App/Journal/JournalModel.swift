import AVFoundation
import CoreGraphics
import Foundation
import Observation
import FractonicaClient
import FractonicaKit
import FractonicaRecords
#if os(iOS)
import UIKit
#endif
/// Which journal the app shows (`--journal`, `--journal-home`).
enum JournalSource: Equatable, Sendable {
    /// The device's own, in the app's folder or in the folder given.
    case live(home: URL?)
    /// A made-up one, kept in memory, round the moment shown.
    case demo
    /// None: an empty one, kept in memory.
    case empty

    /// Whether this process hosts unit tests (Tools/test-app.sh starts the
    /// Mac app to run them in).
    static var isTestHost: Bool { ProcessInfo.processInfo.environment["XCTestConfigurationFilePath"] != nil }

    /// A launch that pins anything shows the made-up journal unless told
    /// otherwise, and the app that hosts the unit tests shows none, so a
    /// test or a snapshot never reads or writes the person's.
    init(_ arguments: LaunchArguments, hostsTests: Bool = JournalSource.isTestHost) {
        if let home = arguments.journalHome, arguments.journal != "demo", arguments.journal != "empty" {
            self = .live(home: URL(fileURLWithPath: home, isDirectory: true))
            return
        }
        switch arguments.journal {
        case "live": self = .live(home: nil)
        case "demo": self = .demo
        case "empty": self = .empty
        default: self = arguments.pinsState ? .demo : hostsTests ? .empty : .live(home: nil)
        }
    }
}

/// A record's time is Unix seconds, the app's an ``Instant``: one into the
/// other. A change of representation, not Fractonica arithmetic.
enum RecordTime {
    static func seconds(_ instant: Instant) -> Double { Double(instant.microseconds) / 1_000_000 }
    static func instant(_ seconds: Double) -> Instant { Instant(microseconds: Int64((seconds * 1_000_000).rounded())) }
}

/// What the composer holds while an entry is written.
struct EntryDraft: Equatable, Sendable {
    /// The entry being corrected; `nil` for a new one.
    var id: String?
    var emoji = ""
    var title = ""
    var text = ""
    var blobs: [BlobRef] = []
    /// The node of a Helion the entry is written at, when an alarm led to it.
    var capture: HelionNode?
    /// The moment a new entry bears when it is not the moment it is saved
    /// at: a story's is the moment its filming began. An entry written at a
    /// node bears the node, as in the old journal.
    var time: Instant?

    /// Nothing to keep: no emoji, no title, no text and no photo.
    var isEmpty: Bool {
        blobs.isEmpty && JournalEntry(emoji: emoji, title: title, markdown: text).isEmpty
    }
}

/// What the hub's form holds while a link is made.
struct PairingDraft: Equatable, Sendable {
    var address = ""
    var code = ""
    var isBusy = false
    /// Why the last try did not work, in plain words.
    var problem: String?
}

/// The journal: the records of kind `journal.entry` in this device's store,
/// and the link that keeps the store and a hub the same (FractonicaLink).
///
/// It shows what is in the store and never waits for a hub: an entry is
/// written here first and sent when a hub can be reached. Every Fractonica
/// word on screen is made by the temporal core from an entry's time
/// (`JournalReading`); this model holds records and no reading.
@MainActor
@Observable
final class JournalModel {
    let source: JournalSource
    /// The entries that match ``search``, newest first.
    private(set) var entries: [StoredRecord] = [] {
        didSet { timeline = nil }
    }
    /// How many entries there are, whatever is searched for.
    private(set) var count = 0
    /// Words every shown entry must hold; empty shows all.
    var search = "" {
        didSet { if search != oldValue { refresh() } }
    }
    /// The link to the hub, as the engine last said it.
    private(set) var status = SyncEngine.Status()
    /// Why the store could not be opened or written, if it could not.
    private(set) var problem: String?
    /// Hubs in sight on the local network, while the hub's form looks for them.
    private(set) var nearby: [NearbyHub] = []
    var pairing = PairingDraft()

    @ObservationIgnored private let store: SQLiteRecordStore
    @ObservationIgnored let files: BlobFiles
    /// The link to the hub. The fleet goes over the same pairing (`FleetModel`).
    @ObservationIgnored let engine: SyncEngine
    @ObservationIgnored let vault: any TokenVault
    /// A hub took a pairing code. It may be the hub from before, for which
    /// nothing in ``status`` changes, with other rights.
    @ObservationIgnored var onPaired: (@MainActor () -> Void)?
    /// The folder a live journal is kept in; `nil` for one in memory.
    @ObservationIgnored let home: URL?
    @ObservationIgnored private let demoMoment: Instant
    @ObservationIgnored private var watchers: [Task<Void, Never>] = []
    @ObservationIgnored private var looking: Task<Void, Never>?
    @ObservationIgnored private var refreshes = 0
    @ObservationIgnored private var timeline: (mode: DisplayMode, zone: TimeZone, reading: JournalReading)?
    @ObservationIgnored private let images = NSCache<NSString, CGImage>()

    /// Whether this is the device's own journal (it then talks to a hub).
    var isLive: Bool {
        if case .live = source { return true }
        return false
    }

    init(source: JournalSource, now: Instant) {
        self.source = source
        demoMoment = now
        var problem: String?
        var opened: SQLiteRecordStore?
        let vault: any TokenVault
        var folder: URL?
        switch source {
        case .live(let given):
            let home = given ?? JournalModel.standardHome
            folder = home
            do {
                opened = try SQLiteRecordStore(url: home.appendingPathComponent("records.sqlite"))
            } catch {
                problem = "The journal could not be opened: \(error)"
            }
            let cache = given.map { $0.appendingPathComponent("cache") } ?? JournalModel.standardCache
            files = BlobFiles(root: home.appendingPathComponent("blobs"), cache: cache)
            // A folder of the caller's own keeps its token with it, never in the person's Keychain.
            let fallback = home.appendingPathComponent("link.json")
            vault = given == nil ? Vaults.standard(service: JournalModel.folder, fallback: fallback) : FileVault(url: fallback)
        case .demo, .empty:
            let scratch = FileManager.default.temporaryDirectory.appendingPathComponent("fractonica-journal-\(UUID().uuidString)")
            files = BlobFiles(root: scratch.appendingPathComponent("blobs"), cache: scratch.appendingPathComponent("cache"))
            vault = MemoryVault()
        }
        // A store in memory asks nothing of the system; if even that fails there is no journal to show.
        store = opened ?? (try? SQLiteRecordStore()) ?? JournalModel.noStore()
        engine = SyncEngine(store: store, files: files, vault: vault)
        self.vault = vault
        home = folder
        self.problem = problem
        status.vault = vault.place
        if source == .demo {
            // Shown at once, before the store has them: a still picture is drawn without waiting.
            entries = JournalDemo.records(around: now).map { StoredRecord($0) }.sorted { ($0.time, $0.id) > ($1.time, $1.id) }
            count = entries.count
        }
    }

    private static func noStore() -> SQLiteRecordStore {
        fatalError("SQLite could not open a store in memory")
    }

    private static var standardHome: URL {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first ?? FileManager.default.temporaryDirectory
        return base.appendingPathComponent("\(folder)/journal", isDirectory: true)
    }

    private static var standardCache: URL {
        let base = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first ?? FileManager.default.temporaryDirectory
        return base.appendingPathComponent("\(folder)/journal", isDirectory: true)
    }

    /// The app's own folder name: on a Mac these folders are shared by every app.
    private static var folder: String { Bundle.main.bundleIdentifier ?? "org.fractonica.clock" }

    // MARK: Running

    /// Starts showing the store and, for the live journal, keeping it and the
    /// hub the same. Called when the app comes to the front.
    func activate() {
        if watchers.isEmpty {
            let store = store, engine = engine, source = source, moment = demoMoment
            watchers.append(Task { [weak self] in
                if source == .demo {
                    for record in JournalDemo.records(around: moment) { _ = try? await store.write(record) }
                }
                let updates = await store.updates()
                await self?.load()
                for await _ in updates { await self?.load() }
            })
            watchers.append(Task { [weak self] in
                await engine.load()
                for await status in await engine.statusUpdates() { self?.status = status }
            })
        }
        if isLive {
            let engine = engine
            Task { await engine.start() }
        }
    }

    /// Lets the link rest while the app is not in front. A pass that is
    /// running goes on to its end.
    func rest() {
        let engine = engine
        Task { await engine.stop() }
        stopLooking()
    }

    private func refresh() {
        Task { await load() }
    }

    private func load() async {
        refreshes += 1
        let turn = refreshes
        let found = try? await store.records(RecordQuery(kind: JournalEntry.kind, search: search))
        let all = try? await store.count(RecordQuery(kind: JournalEntry.kind))
        guard turn == refreshes else { return }                  // a later search has been asked since
        if let found { entries = found }
        if let all { count = all }
    }

    /// The entry with that id, if it is among those shown.
    func entry(_ id: String?) -> StoredRecord? {
        guard let id else { return nil }
        return entries.first { $0.id == id }
    }

    /// The timeline of the entries shown. A long journal is read once for
    /// each change of it, not for every frame of a swipe over it.
    func reading(clock: Catalogue, mode: DisplayMode, zone: TimeZone) -> JournalReading {
        let entries = entries
        if let timeline, timeline.mode == mode, timeline.zone == zone { return timeline.reading }
        let reading = JournalReading.read(entries, clock: clock, mode: mode, zone: zone)
        timeline = (mode, zone, reading)
        return reading
    }

    // MARK: Writing

    /// Keeps a new entry, made at `now`, or the corrected one. An entry keeps
    /// the time it was first written at; correcting it changes its version.
    @discardableResult
    func save(_ draft: EntryDraft, at now: Instant, zone: TimeZone) async -> Bool {
        let seconds = RecordTime.seconds(now)
        let bears = (draft.capture?.instant ?? draft.time).map(RecordTime.seconds) ?? seconds
        var entry = JournalEntry(
            emoji: JournalModel.trimmed(draft.emoji), title: JournalModel.trimmed(draft.title),
            markdown: draft.text.trimmingCharacters(in: .whitespacesAndNewlines))
        do {
            if let id = draft.id, let old = try await store.record(id: id) {
                var record = old.record
                entry.transcript = JournalEntry(data: record.data).transcript
                entry.write(into: &record.data)                   // what this app does not know of stays
                record.blobs = draft.blobs
                record.updated = record.nextUpdated(at: seconds)
                _ = try await store.write(record)
            } else {
                var record = entry.record(time: bears, zone: zone.identifier, blobs: draft.blobs, now: seconds)
                if let node = draft.capture { record.data["capture"] = .object(JournalModel.capture(of: node)) }
                _ = try await store.write(record)
            }
            problem = nil
            return true
        } catch {
            problem = "The entry could not be kept: \(error)"
            return false
        }
    }

    /// What an entry's `capture` says of the node it was written at: when
    /// the node is, in Unix seconds as every record's time is, the longest
    /// period that has it, which of the two nodes it is (`start`, `node`),
    /// how rare such a node is, and how its call went. The names are the old
    /// journal's (`fractonica/clock`, hub/API.md).
    nonisolated static func capture(of node: HelionNode, _ outcome: CallOutcome? = nil) -> JSONObject {
        var members: [(String, JSONValue)] = [
            ("at", .number(RecordTime.seconds(node.instant))), ("level", .string(node.rank.rawValue)),
            ("boundary", .string(node.kind.rawValue)), ("rarity", .string(outcome == .missed ? "common" : node.rank.rarity)),
        ]
        if let outcome { members.append(("outcome", .string(outcome.rawValue))) }
        return JSONObject(members)
    }

    /// Writes the entry of a call: at its node, with its emoji and how it
    /// went for a title. A call rung to try it is no node's: its entry has
    /// no `capture`.
    func keep(_ call: CallEntry, at now: Instant, zone: TimeZone) async -> Bool {
        let entry = JournalEntry(emoji: call.emoji, title: call.outcome.title)
        var record = entry.record(
            time: RecordTime.seconds(call.node.instant), zone: zone.identifier, blobs: call.blobs, now: RecordTime.seconds(now))
        if !call.node.isTest { record.data["capture"] = .object(JournalModel.capture(of: call.node, call.outcome)) }
        do {
            _ = try await store.write(record)
            problem = nil
            return true
        } catch {
            problem = "The entry could not be kept: \(error)"
            return false
        }
    }

    /// The nodes that entries tell of, deleted ones too, from `start` on:
    /// written here, or by another device and already fetched.
    func captured(since start: Instant) async -> [Instant] {
        let records = (try? await store.records(RecordQuery(kind: JournalEntry.kind, includeDeleted: true))) ?? []
        return records.filter { $0.time >= RecordTime.seconds(start) }
            .compactMap { $0.record.data["capture"]?.object?["at"]?.number }.map(RecordTime.instant)
    }

    /// Returns when the link has nothing to fetch, or cannot, or after
    /// `seconds` at the latest.
    func settled(within seconds: Double) async {
        let end = Date.now.addingTimeInterval(seconds)
        while isLive, status.state == .syncing || (status.state == .unpaired && status.link != nil), Date.now < end {
            try? await Task.sleep(for: .milliseconds(200))
        }
    }

    /// Keeps the photos of a call, as `front` and `back`.
    func keep(_ photos: [CallPhoto]) async -> [BlobRef] {
        let files = files
        return await Task.detached(priority: .userInitiated) {
            photos.compactMap { taken in
                let photo = taken.photo
                return try? files.add(
                    photo.data, type: photo.type, role: "photo", name: taken.side == .front ? "front" : "back", width: photo.width,
                    height: photo.height)
            }
        }.value
    }

    func delete(_ id: String, at now: Instant) async {
        do {
            _ = try await store.delete(id: id, at: RecordTime.seconds(now))
        } catch {
            problem = "The entry could not be deleted: \(error)"
        }
    }

    /// Takes a picked picture into the journal's files: made smaller, its
    /// place and camera data left out (`PhotoEncoder`).
    func addPhoto(_ data: Data) async -> BlobRef? {
        let files = files
        return await Task.detached(priority: .userInitiated) { () -> BlobRef? in
            guard let photo = PhotoEncoder.encode(data) else { return nil }
            return try? files.add(photo.data, type: photo.type, role: "photo", width: photo.width, height: photo.height)
        }.value
    }

    private static func trimmed(_ text: String) -> String? {
        let text = text.trimmingCharacters(in: .whitespacesAndNewlines)
        return text.isEmpty ? nil : text
    }


    // MARK: Stories

    /// Makes a story of a movie as the camera filmed it: the band drawn on
    /// every frame, each bearing its own moment from `start` on
    /// (`StoryWriter`), kept among the journal's files with its still. The
    /// plain movie is removed whatever happens: the clean footage is not
    /// kept (the owner, 2026-12-21). A call keeps it until its entry has the
    /// story (`keepsPlain`), and then removes it itself. Where a Helion's
    /// node passes in it, the story has a sound there (`NodeChime`): the
    /// call's own `node`, or the one the core finds.
    /// - Returns: the video and its still, as an entry lists them; `nil`
    ///   when the story could not be written (``problem`` says why).
    func addStory(
        plain: URL, start: Instant, clock: Catalogue, theme: Theme, node: HelionNode? = nil, name: String? = nil, keepsPlain: Bool = false,
        progress: @escaping @Sendable (Double) -> Void = { _ in }
    ) async -> [BlobRef]? {
        defer { if !keepsPlain { try? FileManager.default.removeItem(at: plain) } }
        let files = files
        let earths = StoryOverlay.earths(clock, at: start, theme: theme)
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("story-\(UUID().uuidString).mp4")
        do {
            let story = try await StoryWriter.write(
                plain: plain, to: url, start: start, clock: clock,
                band: { reading, picture in StoryOverlay.image(reading, earths: earths, theme: theme, picture: picture) },
                chime: { length in
                    let end = StoryFrame.moment(start, after: length)
                    guard let node = node ?? NodeAlarms.passing(clock, from: start, to: end), start < node.instant, node.instant < end
                    else { return nil }
                    return (.of(node.rank), Double(node.instant.microseconds - start.microseconds) / 1_000_000)
                },
                progress: progress)
            let blobs = try await Task.detached(priority: .userInitiated) { () -> [BlobRef] in
                guard let still = PhotoEncoder.encode(story.poster) else { throw StoryWriter.Failure.cannotWrite("the still could not be made") }
                let poster = try files.add(still.data, type: still.type, role: "poster", width: still.width, height: still.height)
                let video = try files.add(
                    fileAt: story.url, type: "video/mp4", role: "video", name: name, width: story.width, height: story.height,
                    duration: story.duration, poster: poster.hash)
                return [video, poster]
            }.value
            problem = nil
            return blobs
        } catch {
            try? FileManager.default.removeItem(at: url)
            // A writing the person stopped (the camera closed) is no problem to tell of.
            if !Task.isCancelled {
                problem = "The story could not be written: \((error as? StoryWriter.Failure)?.said ?? error.localizedDescription)"
            }
            return nil
        }
    }

    /// Keeps a call's film as the camera filmed it, where no story could be
    /// made of it: what was filmed at a node is not filmed again.
    func addFilm(_ url: URL, name: String) async -> [BlobRef]? {
        let files = files
        return await Task.detached(priority: .userInitiated) { () -> [BlobRef]? in
            let film = AVURLAsset(url: url), maker = AVAssetImageGenerator(asset: film)
            maker.appliesPreferredTrackTransform = true
            guard let length = try? await film.load(.duration).seconds else { return nil }
            let still = (try? await maker.image(at: .zero).image).flatMap(PhotoEncoder.encode)
            let poster = still.flatMap { try? files.add($0.data, type: $0.type, role: "poster", width: $0.width, height: $0.height) }
            guard let video = try? files.add(
                fileAt: url, type: "video/quicktime", role: "video", name: name, width: still?.width, height: still?.height, duration: length,
                poster: poster?.hash)
            else { return nil }
            return [video] + [poster].compactMap { $0 }
        }.value
    }

    /// Drops the files of a story that was filmed and not kept: the video
    /// and its still. Only for a draft that was never saved: a file an
    /// entry names stays, whatever becomes of the entry.
    func forgetStory(in blobs: [BlobRef]) {
        let story = blobs.filter { $0.role == "video" || $0.role == "poster" }
        guard !story.isEmpty else { return }
        let files = files
        Task.detached(priority: .utility) {
            for blob in story { files.removeOwn(blob) }
        }
    }

    /// The whole file of an entry on this device, fetched from the hub when
    /// only the hub has it; `nil` when it cannot be had now.
    func file(_ blob: BlobRef) async -> URL? {
        let engine = engine
        return try? await engine.file(for: blob)
    }

    // MARK: Pictures

    /// The picture of a file, as far as it is already at hand.
    func picture(_ blob: BlobRef, large: Bool) -> CGImage? {
        images.object(forKey: "\(blob.hash)-\(large)" as NSString)
    }

    /// The picture of a file: from this device where the file is here, else
    /// from the hub (a thumbnail for a tile, the whole image when `large`).
    /// `nil` when it is not an image, or cannot be had now.
    func loadPicture(_ blob: BlobRef, large: Bool) async -> CGImage? {
        if let image = picture(blob, large: large) { return image }
        guard blob.type.hasPrefix("image/") else { return nil }
        let engine = engine
        let side = large ? 2048 : 512
        let image = await Task.detached(priority: .utility) { () -> CGImage? in
            guard let url = try? await engine.file(for: blob, thumbnail: large ? nil : 512) else { return nil }
            return PhotoEncoder.picture(at: url, longSide: side)
        }.value
        if let image { images.setObject(image, forKey: "\(blob.hash)-\(large)" as NSString) }
        return image
    }

    // MARK: The hub

    /// Fills the hub's form from a pairing link. It pairs nothing: the person
    /// sees which hub it names and presses the button themself, so a link
    /// met somewhere cannot send the journal to a hub that is not theirs.
    @discardableResult
    func take(link url: URL) -> Bool {
        guard let link = PairingLink(url: url) else { return false }
        take(scanned: link)
        return true
    }

    /// Fills the form from a link that was read (a QR code held to the
    /// camera, a link the system opened). Like every link, it pairs nothing.
    func take(scanned link: PairingLink) {
        pairing = PairingDraft(address: link.address.description, code: PairingCode.shown(link.code))
    }

    /// Fills the form from pasted text: a link, the lines `fr records pair`
    /// printed, a code, or an address.
    func take(pasted text: String) {
        let text = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if let link = PairingLink(text: text) {
            pairing = PairingDraft(address: link.address.description, code: PairingCode.shown(link.code))
        } else if let code = PairingCode.normalized(text) {
            pairing.code = PairingCode.shown(code)
            pairing.problem = nil
        } else if let address = HubAddress(text) {
            pairing.address = address.description
            pairing.problem = nil
        } else {
            pairing.problem = "That is not a pairing link, a code or an address"
        }
    }

    func pair() async {
        guard let address = HubAddress(pairing.address) else {
            pairing.problem = "That is not an address"
            return
        }
        guard let code = PairingCode.normalized(pairing.code) else {
            pairing.problem = "A code is 8 letters and digits"
            return
        }
        pairing.isBusy = true
        pairing.problem = nil
        do {
            _ = try await engine.pair(address: address, code: code, name: JournalModel.deviceName, platform: JournalModel.platform)
            pairing = PairingDraft()
            stopLooking()
            onPaired?()
        } catch let error as HubError {
            pairing.isBusy = false
            switch error.status {
            case 0: pairing.problem = "No hub answered at this address"
            case 404: pairing.problem = "The hub does not know this code: wrong, used or too old"
            default: pairing.problem = error.description
            }
        } catch {
            pairing.isBusy = false
            pairing.problem = "\(error)"
        }
    }

    func unpair() async {
        await engine.unpair()
    }

    /// Runs a pass now, and lets what the hub refused be sent again.
    func syncNow() async {
        await engine.retry()
    }

    /// Looks for hubs on the local network, for the form. The device's own
    /// journal only: a test or a demo never asks for the network.
    func lookNearby() {
        guard isLive, looking == nil else { return }
        looking = Task { [weak self] in
            for await hubs in HubBrowser().hubs() { self?.nearby = hubs }
        }
    }

    func stopLooking() {
        looking?.cancel()
        looking = nil
        nearby = []
    }

    /// Puts a hub in sight into the form.
    func choose(_ hub: NearbyHub) async {
        if let address = await HubBrowser().address(of: hub) {
            pairing.address = address.description
            pairing.problem = nil
        } else {
            pairing.problem = "That hub did not answer"
        }
    }

    /// What the hub will call this app.
    private static var deviceName: String {
        #if os(macOS)
        return Host.current().localizedName ?? "Mac"
        #else
        return UIDevice.current.name
        #endif
    }

    private static var platform: String {
        let version = ProcessInfo.processInfo.operatingSystemVersion
        #if os(macOS)
        let system = "macOS"
        #else
        let system = UIDevice.current.systemName
        #endif
        return "\(system) \(version.majorVersion).\(version.minorVersion)"
    }
}
