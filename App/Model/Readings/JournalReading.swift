import Foundation
import FractonicaKit
import FractonicaClient
import FractonicaRecords

/// The journal's timeline as it is shown: entries newest first, under the
/// Helion each was written in, with a band where the Pentad or the Nuclide
/// changes. What boards sent to the hub's Feed stands among them, at its
/// moment, so the list is the hub's own Feed.
///
/// Every Fractonica word here is the core's, made from an entry's `time`
/// (`Catalogue.date(at:)`, `Catalogue.pentad(at:)`); the hub's own reading of
/// a record (`fx`) is not used, so the journal reads the same with no hub.
/// In pure mode no Earth text is built at all.
struct JournalReading: Equatable, Sendable {
    struct Row: Equatable, Sendable, Identifiable {
        let id: String
        /// Where in its Helion it was written: `29ι 8λ`.
        let place: String
        /// Earth mode only: the minute, `12:00`.
        let earth: String?
        let words: EntryWords
        let blobs: [BlobRef]

        var emoji: String? { words.emoji }
        var title: String? { words.title }
        var text: String { words.text }
        /// Who sent it, or what it is, where it is no plain journal entry: `cam-esp32-2 · photo`, `date`.
        var source: String? { words.feed?.source ?? words.kind }
    }

    struct Section: Equatable, Sendable, Identifiable {
        /// The Helion's place in the whole catalogue, or `out` outside it.
        let id: String
        /// Shown where the Nuclide is another than the section above's: `δ#2 ε#7`.
        let nuclide: String?
        /// Shown where the Pentad is another: `Pentad II`.
        let pentad: String?
        /// `34η`.
        let helion: String
        /// `Jesse`.
        let name: String
        /// Earth mode only: the day of its newest entry, `THU 8 OCT 2026`.
        let earth: String?
        let rows: [Row]
    }

    let sections: [Section]
    var isEmpty: Bool { sections.isEmpty }

    static func read(_ entries: [StoredRecord], clock: Catalogue, mode: DisplayMode, zone: TimeZone) -> JournalReading {
        var sections: [Section] = []
        var rows: [Row] = []
        var head: (id: String, nuclide: String, pentad: String, pentadID: String, helion: String, name: String, earth: String?)?
        var above: (nuclide: String, pentadID: String)?

        func close() {
            guard let open = head, !rows.isEmpty else { return }
            sections.append(Section(
                id: open.id, nuclide: open.nuclide != above?.nuclide && !open.nuclide.isEmpty ? open.nuclide : nil,
                pentad: open.pentadID != above?.pentadID && !open.pentad.isEmpty ? open.pentad : nil,
                helion: open.helion, name: open.name, earth: open.earth, rows: rows))
            above = (open.nuclide, open.pentadID)
            rows = []
        }

        for entry in entries {
            let instant = RecordTime.instant(entry.time)
            let earth = mode == .earth
            let words = EntryWords.read(entry, clock: clock, mode: mode)
            let row: Row
            let key: String
            if let date = try? clock.date(at: instant), let helion = try? clock.cycle(.helion, at: instant) {
                key = "helion-\(helion.index)"
                if key != head?.id {
                    close()
                    let pentad = try? clock.pentad(at: instant)
                    head = (
                        key, date.text(.shortLetters, finest: .nuclide), pentad?.name ?? "", pentad.map { "\($0.sync)-\($0.index)" } ?? "",
                        date.term(.helion), date.helionName ?? "", earth ? EarthText.day(instant, zone: zone) : nil)
                }
                row = Row(
                    id: entry.id, place: "\(date.term(.preon)) \(date.term(.flavon))", earth: earth ? EarthText.minute(instant, zone: zone) : nil,
                    words: words, blobs: entry.blobs)
            } else {
                // Written at a moment the catalogue does not reach: said so, in the core's words.
                key = "out"
                if key != head?.id {
                    close()
                    head = (key, "", "", "", "", NowReading.read(clock, at: instant, focus: .helion).outOfCatalogue, earth ? EarthText.day(instant, zone: zone) : nil)
                }
                row = Row(id: entry.id, place: "", earth: earth ? EarthText.minute(instant, zone: zone) : nil, words: words, blobs: entry.blobs)
            }
            rows.append(row)
        }
        close()
        return JournalReading(sections: sections)
    }
}

/// One entry opened: the whole of it, with its moment written out.
struct EntryReading: Equatable, Sendable {
    let id: String
    /// `α#6 β#4 γ#4 δ#2 ε#7 34η 29ι 8λ`: the moment down to the Flavon.
    let stamp: String
    /// `Pentad II`.
    let pentad: String
    /// `Jesse`.
    let name: String
    /// Earth mode only: `THU 8 OCT 2026 · 12:00:00 UTC`.
    let earth: String?
    let words: EntryWords
    let blobs: [BlobRef]
    /// This app had it taken: the hub lets it delete it.
    var isOwn = false

    var emoji: String? { words.emoji }
    var title: String? { words.title }
    var text: String { words.text }
    /// What was said in the entry's voice, when a client wrote it down.
    var transcript: String? { words.transcript }
    /// Who sent it and from which part, or what it is: `cam-esp32-2 · cam · photo`, `date`.
    var source: String? { words.feed?.origin ?? words.kind }
    /// The composer writes journal entries; a board's is not a person's to correct.
    var canEdit: Bool { words.isJournalEntry }
    /// The hub refuses a device that deletes what it did not write, outside the journal.
    var canDelete: Bool { words.isJournals || isOwn }

    /// - Parameter client: this app at the hub its journal is paired with.
    static func read(_ entry: StoredRecord, client: String? = nil, clock: Catalogue, mode: DisplayMode, zone: TimeZone) -> EntryReading {
        let instant = RecordTime.instant(entry.time)
        let date = try? clock.date(at: instant)
        return EntryReading(
            id: entry.id, stamp: date?.text(.letters, finest: .flavon) ?? NowReading.read(clock, at: instant, focus: .helion).outOfCatalogue,
            pentad: (try? clock.pentad(at: instant))?.name ?? "", name: date?.helionName ?? "",
            earth: mode == .earth ? EarthText.dateLine(instant, zone: zone) : nil, words: EntryWords.read(entry, clock: clock, mode: mode),
            blobs: entry.blobs, isOwn: client != nil && entry.source == client)
    }
}

/// The HUB screen's words: the link's state, and what waits or was refused.
struct HubReading: Equatable, Sendable {
    /// `NOT PAIRED`, `IN SYNC`, `SYNCING`, `OFFLINE`, `REVOKED`, `ANOTHER HUB`.
    let state: String
    /// Whether the state is one to notice (not in sync).
    let isTrouble: Bool
    let isPaired: Bool
    /// The hub's name and address; empty when there is none.
    let name: String
    let address: String
    /// How long ago the two last agreed: a span in pure mode (`3ι 12λ`),
    /// an Earth time in Earth mode. `nil` before the first time.
    let lastSync: String?
    /// How many entries wait to be sent.
    let waiting: Int
    /// What the hub refused: the entry's words and the hub's reason.
    let refused: [Refused]
    /// What stopped the last pass, in the hub's or the system's words.
    let problem: String?
    /// Whether the token is kept in a file because this build may not use the Keychain.
    let tokenInFile: Bool

    struct Refused: Equatable, Sendable, Identifiable {
        let id: String
        let what: String
        let why: String
    }

    static func word(_ state: SyncEngine.State) -> String {
        switch state {
        case .unpaired: return "Not paired"
        case .idle: return "In sync"
        case .syncing: return "Syncing"
        case .offline: return "Offline"
        case .revoked: return "Revoked"
        case .otherHub: return "Another hub"
        }
    }

    /// - Parameter entries: the journal's entries, to say which ones the hub refused.
    static func read(
        _ status: SyncEngine.Status, entries: [StoredRecord], clock: Catalogue, now: Instant, mode: DisplayMode, zone: TimeZone
    ) -> HubReading {
        let paired = status.state != .unpaired
        var lastSync: String?
        if paired, let synced = status.link?.synced {
            let instant = RecordTime.instant(synced)
            if mode == .earth {
                lastSync = Ink.earth(EarthText.when(instant, from: now, zone: zone, seconds: false))
            } else {
                lastSync = (try? clock.span(from: min(instant, now), to: now))?.text(maxParts: 2)
            }
        }
        let refused = status.parked.map { parked -> Refused in
            let entry = entries.first { $0.id == parked.id }.map { JournalEntry(data: $0.data) }
            let words = [entry?.emoji, entry?.title ?? entry?.markdown].compactMap { $0 }.joined(separator: " ")
            return Refused(id: parked.id, what: words.isEmpty ? parked.id : String(words.prefix(60)), why: parked.message)
        }
        return HubReading(
            state: word(status.state), isTrouble: ![.idle, .syncing].contains(status.state), isPaired: paired,
            name: paired ? status.link?.name ?? "" : "", address: paired ? status.link?.address ?? "" : "", lastSync: lastSync,
            waiting: status.pending, refused: refused, problem: status.state == .offline || status.state == .revoked ? status.problem : nil,
            tokenInFile: status.vault == .file)
    }
}
