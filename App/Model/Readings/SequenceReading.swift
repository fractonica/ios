import FractonicaKit

/// What the SEQUENCE screen shows: the Helions of one Nuclide in order, each
/// with its number, its name (SPEC §15.7) and what the name means, gathered
/// in the Nuclide's ζ cycles (eleven Helions each), the last one closing the
/// circle under the name `YHWH`.
///
/// Nothing is counted here. The entries are the core's own cycles: the
/// Nuclide at the moment shown, its children (the ζ cycles) and theirs (the
/// Helions); each Helion's number, term and name are read from its date, its
/// place (`1 of 11`) from the core's place text. The circle is these entries
/// in order; the screen goes round it.
struct SequenceReading: Equatable, Sendable {
    struct Entry: Equatable, Sendable {
        /// The Helion's number in its Nuclide, as the date says it (`eta`).
        let number: Int
        /// `34η`: the stamp's term.
        let term: String
        /// `Jesse`: the core's name.
        let name: String
        /// The name the entry that closes the circle is shown by, in place
        /// of the core's (`YHWH` for `Jesus`); `nil` on every other entry.
        let closing: String?
        /// What the name shown means in Hebrew: `gift` (the shim's, until
        /// the core writes it).
        let meaning: String
        /// `1 of 11`: the Helion's place in its ζ.
        let place: String
        /// The Helion's place in its ζ, from 0, and how many the ζ has (the
        /// beads of the enlarged entry).
        let local: Int
        let siblings: Int
        /// Which ζ of the Nuclide it is in (an index into the core's list of
        /// the Nuclide's children), and that ζ's place: `4 of 7`.
        let group: Int
        let groupPlace: String
        /// When the Helion runs next: the running one now, the later names
        /// in its Nuclide, the earlier ones in the next Nuclide (Earth mode
        /// translates them; pure mode never reads them).
        let start: Instant
        let end: Instant

        /// The first entry of its ζ (the ζ's heading stands beside it).
        var opensGroup: Bool { local == 0 }
        /// The entry the circle closes on, drawn in the one red.
        var isClosing: Bool { closing != nil }
    }

    let entries: [Entry]
    /// The entry running at the moment shown; `nil` outside the catalogue.
    let running: Int?
    /// The letter of the groups: `ζ`.
    let groupLetter: String

    static let empty = SequenceReading(entries: [], running: nil, groupLetter: "")

    static func read(_ clock: Catalogue, at instant: Instant) -> SequenceReading {
        let shown = clock.clamped(instant)
        guard var nuclide = try? clock.cycle(.nuclide, at: shown) else { return .empty }
        // The last Nuclide of the catalogue is cut short at its end: list the
        // one before it, whose Helions bear the same names.
        if nuclide.isClipped, nuclide.index > 0, let whole = try? clock.cycle(.nuclide, index: nuclide.index - 1) {
            nuclide = whole
        }
        guard let groups = try? clock.children(of: nuclide) else { return .empty }
        var helions: [(helion: Cycle, zeta: Cycle, group: Int)] = []
        for (group, zeta) in groups.enumerated() {
            guard let children = try? clock.children(of: zeta) else { return .empty }
            helions += children.map { ($0, zeta, group) }
        }
        var dates: [FractonicaDate] = []
        for (helion, _, _) in helions {
            guard let date = try? clock.date(at: helion.start), date.helionName != nil else { return .empty }
            dates.append(date)
        }
        // The running Helion, by its number (in the listed Nuclide or, at
        // the catalogue's end, in the one cut short).
        let running = clock.contains(instant)
            ? (try? clock.date(at: instant)).flatMap { date in dates.firstIndex { $0.eta == date.eta } }
            : nil
        // When each name runs next: from the running Helion on, in this
        // Nuclide; the names before it, in the next one (when the catalogue
        // has it), so the times go forward round the circle.
        var times = helions.map { (start: $0.helion.start, end: $0.helion.end) }
        if let running, let next = try? clock.cycle(.nuclide, index: nuclide.index + 1),
           let nextGroups = try? clock.children(of: next) {
            let nextHelions = nextGroups.flatMap { (try? clock.children(of: $0)) ?? [] }
            for index in 0 ..< min(running, nextHelions.count) {
                times[index] = (nextHelions[index].start, nextHelions[index].end)
            }
        }
        let entries = helions.indices.map { index in
            let (helion, zeta, group) = helions[index]
            return Entry(
                number: dates[index].eta, term: dates[index].term(.helion), name: dates[index].helionName ?? "",
                // The circle closes on the last Helion, shown as YHWH (the
                // shim's, until the core writes it).
                closing: ShimCoreGaps.isClosing(dates[index].eta) ? ShimCoreGaps.closingName : nil,
                meaning: ShimCoreGaps.shownMeaning(dates[index].eta) ?? "",
                place: helion.placeText, local: helion.local, siblings: helion.siblings,
                group: group, groupPlace: zeta.placeText, start: times[index].start, end: times[index].end
            )
        }
        return SequenceReading(entries: entries, running: running, groupLetter: groups.first?.level.name ?? "")
    }

    /// The entry at a place on the circle counted without end: the circle
    /// goes on from the last entry to the first.
    func entryIndex(at place: Int) -> Int? {
        guard !entries.isEmpty else { return nil }
        let count = entries.count
        return ((place % count) + count) % count
    }
}
