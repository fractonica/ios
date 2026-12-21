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
    private(set) var entries: [StoredRecord] = []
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
    @ObservationIgnored private let engine: SyncEngine
    @ObservationIgnored private let demoMoment: Instant
    @ObservationIgnored private var watchers: [Task<Void, Never>] = []
    @ObservationIgnored private var looking: Task<Void, Never>?
    @ObservationIgnored private var refreshes = 0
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
        switch source {
        case .live(let given):
            let home = given ?? JournalModel.standardHome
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

    // MARK: Writing

    /// Keeps a new entry, made at `now`, or the corrected one. An entry keeps
    /// the time it was first written at; correcting it changes its version.
    @discardableResult
    func save(_ draft: EntryDraft, at now: Instant, zone: TimeZone) async -> Bool {
        let seconds = RecordTime.seconds(now)
        let entry = JournalEntry(
            emoji: JournalModel.trimmed(draft.emoji), title: JournalModel.trimmed(draft.title),
            markdown: draft.text.trimmingCharacters(in: .whitespacesAndNewlines))
        do {
            if let id = draft.id, let old = try await store.record(id: id) {
                var record = old.record
                entry.write(into: &record.data)                   // what this app does not know of stays
                record.blobs = draft.blobs
                record.updated = record.nextUpdated(at: seconds)
                _ = try await store.write(record)
            } else {
                _ = try await store.write(entry.record(time: seconds, zone: zone.identifier, blobs: draft.blobs, now: seconds))
            }
            problem = nil
            return true
        } catch {
            problem = "The entry could not be kept: \(error)"
            return false
        }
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
        pairing = PairingDraft(address: link.address.description, code: PairingCode.shown(link.code))
        return true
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
