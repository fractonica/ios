import SwiftUI
import FractonicaClient
import FractonicaRecords

/// MiniJournal: the smallest app on FractonicaLink.
///
/// It keeps journal entries (text and an emoji) in a store of its own, pairs
/// with a hub by an address and a code from `fr records pair`, and keeps the
/// two the same. It knows nothing of Fractonica time: under each entry it
/// shows `fx`, the reading of the entry's time that the hub's temporal core
/// made, and until a hub has said, nothing. An app never composes a stamp.
///
/// Three things are all an app needs from the package:
///
///     let store = try SQLiteRecordStore(url: …)          // records, on this device
///     let engine = SyncEngine(store:files:vault:)        // the link to a hub
///     try await store.write(JournalEntry(…).record(…))   // write; the engine sends it
@main
struct MiniJournalApp: App {
    @State private var journal = MiniJournal()

    var body: some Scene {
        WindowGroup {
            MiniJournalView(journal: journal)
                .task { await journal.run() }
        }
    }
}

/// The store, the link, and what the view shows of them.
@MainActor
@Observable
final class MiniJournal {
    private(set) var entries: [StoredRecord] = []
    private(set) var status = SyncEngine.Status()
    private(set) var problem: String?

    private let store: SQLiteRecordStore?
    private let engine: SyncEngine?

    init() {
        // Records and files in Application Support; what was fetched from a hub in Caches.
        let files = FileManager.default
        let home = (files.urls(for: .applicationSupportDirectory, in: .userDomainMask).first ?? files.temporaryDirectory)
            .appendingPathComponent("org.fractonica.example.minijournal", isDirectory: true)
        let cache = (files.urls(for: .cachesDirectory, in: .userDomainMask).first ?? files.temporaryDirectory)
            .appendingPathComponent("org.fractonica.example.minijournal", isDirectory: true)
        do {
            let store = try SQLiteRecordStore(url: home.appendingPathComponent("records.sqlite"))
            self.store = store
            // The hub's token goes to the Keychain, or to a file only the app reads where a build may not use it.
            let vault = Vaults.standard(service: "org.fractonica.example.minijournal", fallback: home.appendingPathComponent("link.json"))
            engine = SyncEngine(store: store, files: BlobFiles(root: home.appendingPathComponent("blobs"), cache: cache), vault: vault)
        } catch {
            store = nil
            engine = nil
            problem = "The store could not be opened: \(error)"
        }
    }

    /// Shows the store, follows the link, and keeps the two in step for as long as the view lives.
    func run() async {
        guard let store, let engine else { return }
        await engine.start()
        async let linked: Void = follow(engine)
        let updates = await store.updates()
        await load()
        for await _ in updates { await load() }
        await linked
    }

    private func follow(_ engine: SyncEngine) async {
        await engine.load()
        for await status in await engine.statusUpdates() { self.status = status }
    }

    private func load() async {
        guard let store else { return }
        if let found = try? await store.records(RecordQuery(kind: JournalEntry.kind)) { entries = found }
    }

    /// Writes an entry here; the engine sends it when a hub can be reached.
    func write(emoji: String, text: String) async {
        guard let store else { return }
        let entry = JournalEntry(emoji: emoji.isEmpty ? nil : emoji, markdown: text)
        guard !entry.isEmpty else { return }
        let now = Date().timeIntervalSince1970
        do {
            _ = try await store.write(entry.record(time: now, zone: TimeZone.current.identifier, now: now))
            problem = nil
        } catch {
            problem = "\(error)"
        }
    }

    func pair(address: String, code: String) async {
        guard let engine else { return }
        guard let address = HubAddress(address), let code = PairingCode.normalized(code) else {
            problem = "An address and a code of 8 letters and digits are needed"
            return
        }
        do {
            _ = try await engine.pair(address: address, code: code, name: "MiniJournal", platform: "example")
            problem = nil
        } catch {
            problem = "\(error)"
        }
    }
}

struct MiniJournalView: View {
    let journal: MiniJournal
    @State private var emoji = ""
    @State private var text = ""
    @State private var address = ""
    @State private var code = ""

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("MiniJournal").font(.headline)
                Spacer()
                Text(state).font(.footnote).foregroundStyle(.secondary).accessibilityIdentifier("state")
            }
            if journal.status.state == .unpaired || journal.status.state == .revoked {
                HStack {
                    TextField("Hub address", text: $address).accessibilityIdentifier("address")
                    TextField("Code", text: $code).frame(maxWidth: 120).accessibilityIdentifier("code")
                    Button("Pair") { Task { await journal.pair(address: address, code: code) } }
                }
                .autocorrectionDisabled()
            }
            HStack {
                TextField("🙂", text: $emoji).frame(maxWidth: 44).accessibilityIdentifier("emoji")
                TextField("Write something", text: $text).accessibilityIdentifier("text")
                    .onSubmit(save)
                Button("Save", action: save)
            }
            if let problem = journal.problem { Text(problem).font(.footnote).foregroundStyle(.red) }
            List(journal.entries) { record in
                let entry = JournalEntry(data: record.data)
                VStack(alignment: .leading, spacing: 4) {
                    Text([entry.emoji, entry.title, entry.markdown].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " "))
                    // The hub's reading of the entry's time; nothing until a hub has said.
                    if let fx = record.fx {
                        Text([fx.stamp, fx.helion?.name, fx.pentad?.name].compactMap { $0 }.joined(separator: " · "))
                            .font(.footnote.monospaced())
                            .foregroundStyle(.secondary)
                    }
                }
            }
            .listStyle(.plain)
        }
        .textFieldStyle(.roundedBorder)
        .padding()
    }

    private var state: String {
        let status = journal.status
        let name = status.link?.name ?? ""
        switch status.state {
        case .unpaired: return "not paired"
        case .idle: return "in sync with \(name)"
        case .syncing: return "syncing"
        case .offline: return "offline, \(status.pending) waiting"
        case .revoked: return "revoked: pair again"
        case .otherHub: return "another hub answers at this address"
        }
    }

    private func save() {
        let emoji = emoji, text = text
        self.emoji = ""
        self.text = ""
        Task { await journal.write(emoji: emoji, text: text) }
    }
}
