import Foundation
import FractonicaKit
import FractonicaClient
import FractonicaRecords

/// What a board sent to the hub's Feed, as the timeline and an opened entry
/// show it (devices, spec 12 §12.14; the dashboard's `pages/feed/draw.tsx`:
/// keep the two alike).
///
/// The words around it (emoji, title, text) are its capture's and shown as
/// they were written. What is made here is who sent it, and what was
/// measured: worded and in units as BOARDS says the same value
/// (``InstrumentWords``, ``QuantityText``), so pure mode has no Earth unit.
struct FeedReading: Equatable, Sendable {
    /// Who sent it and what it is: `cam-esp32-2 · photo`.
    let source: String
    /// The same with the board's part: `cam-esp32-2 · cam · photo`.
    let origin: String
    /// How many pictures a timelapse is made of: `36 pictures`.
    let pictures: String?
    /// How long the taking lasted: a span, the core's words.
    let span: String?
    let measure: Measure?
    /// How loud a recording is along its way, each 0...1; empty for anything else.
    var levels: [Double] = []

    /// A value as it was, or its curve over the entry's time.
    struct Measure: Equatable, Sendable {
        /// `battery voltage`.
        let name: String
        /// The one value; for a curve, from its least to its greatest.
        let text: String?
        /// Earth mode only: the same in its own unit.
        let earth: String?
        /// A share is light on a hairline and no number.
        let share: Double?
        /// The curve's parts, each 0...1 of the way from its least to its greatest; `nil` where the board was away.
        let curve: [FeedEntry.Point?]
        /// What assistive technology says of the value.
        let spoken: String
    }

    static func read(_ entry: FeedEntry, of record: Record, clock: Catalogue, mode: DisplayMode) -> FeedReading {
        let at = RecordTime.instant(record.time)
        let type = entry.type.replacingOccurrences(of: "_", with: " ")
        var span: String?
        if let end = record.end, end > record.time {
            span = (try? clock.span(from: at, to: RecordTime.instant(end)))?.text(maxParts: 2)
        }
        return FeedReading(
            source: [entry.alias, type].compactMap { $0 }.joined(separator: " · "),
            origin: [entry.alias, entry.instance, type].compactMap { $0 }.joined(separator: " · "),
            pictures: entry.frames.map { "\(Fractonica.count(UInt64(max($0, 0)))) \($0 == 1 ? "picture" : "pictures")" },
            span: span, measure: measure(entry, clock: clock, at: at, mode: mode),
            levels: entry.medium == .audio ? entry.levels.map { Double($0) / 100 } : [])
    }

    private static func measure(_ entry: FeedEntry, clock: Catalogue, at: Instant, mode: DisplayMode) -> Measure? {
        let member = InstrumentWords.member(entry.capability ?? "", entry.member ?? "", unit: entry.unit)
        let name = entry.measures ?? (member.words.isEmpty ? entry.type : member.words)
        func write(_ number: Double) -> QuantityText {
            QuantityText.write(number * member.scale, unit: member.unit, earthUnit: member.earthUnit, clock: clock, now: at, mode: mode)
        }
        switch entry.medium {
        case .value:
            guard let value = entry.value, value.isFinite else { return nil }
            let quantity = write(value)
            return Measure(name: name, text: quantity.text, earth: quantity.earth, share: quantity.share, curve: [], spoken: quantity.spoken)
        case .curve:
            let heard = entry.points.compactMap { $0 }
            guard let least = heard.map(\.least).min(), let greatest = heard.map(\.greatest).max() else { return nil }
            let low = write(least), high = write(greatest), reach = greatest - least
            func range(_ from: String?, _ to: String?) -> String? {
                guard let from, let to else { return nil }
                return from == to ? from : "\(from) … \(to)"
            }
            // One Earth sign leads the whole of the translation.
            let earth = range(low.earth, high.earth?.replacingOccurrences(of: Ink.earth(""), with: ""))
            func place(_ value: Double) -> Double { reach > 0 ? (value - least) / reach : 0.5 }
            return Measure(
                name: name, text: range(low.text, high.text), earth: low.earth == high.earth ? low.earth : earth, share: nil,
                curve: entry.points.map { $0.map { .init(least: place($0.least), mean: place($0.mean), greatest: place($0.greatest)) } },
                spoken: low == high ? low.spoken : "from \(low.spoken) to \(high.spoken)")
        default:
            return nil
        }
    }
}

/// The words of any record the timeline shows: a journal entry's, another
/// kind of the journal's (`journal.date`, a date the person keeps), or a
/// board's.
struct EntryWords: Equatable, Sendable {
    var emoji: String?
    var title: String?
    var text = ""
    var transcript: String?
    /// What it is, where it is not simply an entry: `date`.
    var kind: String?
    var feed: FeedReading?
    /// The composer writes journal entries and nothing else.
    var isJournalEntry = false
    /// Whose it is to change: any device may delete what is the journal's;
    /// what a board sent is the hub's own (spec 12 §12.4), but for what the
    /// app itself had taken (``EntryReading/canDelete``).
    var isJournals = false

    static func read(_ entry: StoredRecord, clock: Catalogue, mode: DisplayMode) -> EntryWords {
        if let sent = FeedEntry(entry.record) {
            return EntryWords(
                emoji: sent.emoji, title: sent.title, text: sent.text, feed: FeedReading.read(sent, of: entry.record, clock: clock, mode: mode))
        }
        let written = JournalEntry(data: entry.data), isEntry = entry.kind == JournalEntry.kind
        return EntryWords(
            emoji: written.emoji, title: written.title,
            text: written.markdown.isEmpty && !isEntry ? entry.data["text"]?.string ?? entry.text ?? "" : written.markdown,
            transcript: written.transcript.flatMap { $0.isEmpty ? nil : $0 },
            kind: isEntry ? nil : entry.kind.split(separator: ".").last.map { $0.replacingOccurrences(of: "_", with: " ") },
            isJournalEntry: isEntry, isJournals: entry.kind.hasPrefix("journal."))
    }
}
