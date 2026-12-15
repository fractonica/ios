import FractonicaKit

/// The words and numbers of the NOW screen around the instrument, read from
/// the core at one instant. Every string here is the core's text; the Earth
/// translations are made separately, from the instants kept beside them
/// (`Screens/Now/NowEarth.swift`), and only in Earth mode.
struct NowReading: Equatable, Sendable {
    /// The Pentad leads the date as a weekday leads a civil one. `nil` only
    /// outside the catalogue.
    let pentad: Pentad?
    /// `nil` outside the catalogue; then ``outOfCatalogue`` is shown instead.
    let live: Live?
    /// `OUT OF CATALOGUE · α#1 – α#18` (design/README.md ruling 7).
    let outOfCatalogue: String

    struct Live: Equatable, Sendable {
        /// The date; `date.text(.full)` is what a screen reader says.
        let date: FractonicaDate
        /// The four major periods, Alpha first.
        let majors: [Major]
        /// The minor terms of the stamp: `ε#7`, `34η`, `29ι`, `8λ`, `8ν`.
        let terms: [String]
        /// The running Helion's name (SPEC §15.7), set large at the top of
        /// NOW: `Jesse` in `34η`; in `77η`, which closes the circle of
        /// names, `YHWH` in place of the core's `Jesus` (as SEQUENCE).
        let helionName: String
        /// What the name means in Hebrew, under it: `gift`, `he who is` for
        /// `YHWH` (the shim's, until the core writes it).
        let helionMeaning: String
        /// The next thresholds of the focus and of the level under it.
        let countdowns: [Countdown]
        /// The Sun's numbers (said by the Sun's ring); `nil` in a partial
        /// sync at the catalogue's edges.
        let sun: SunFigures?
        /// The Octant's (SPEC §18), at the foot of NOW where the Sun's block
        /// was (the owner, 2026-12-15).
        let octant: OctantFigures?
        /// What comes next across the coarser levels and the Sun, soonest first.
        let upcoming: [Upcoming]
    }

    /// A major period as the date says it: `Delta Difracton`, `Node`.
    struct Major: Equatable, Sendable {
        let level: Level
        let name: String
        let quarter: Quarter
    }

    /// The next threshold of one level, with its sibling counter.
    struct Countdown: Equatable, Sendable {
        let level: Level
        let cycle: Cycle
        /// The level's two-stroke quinary glyph (48 states; the desktop
        /// draws it beside the countdown), which replaced the pair of
        /// ternary glyphs.
        let glyph: ShimCoreGaps.QuinaryGlyph
        let threshold: Threshold
        /// `6ι 16λ`.
        let span: String
    }

    struct SunFigures: Equatable, Sendable {
        let sync: Sync
        /// The Sun's two quinary glyphs (the shim's), which replaced the
        /// core's three ternary ones.
        let odometer: ShimCoreGaps.QuinaryOdometer
        /// The sync's number in digit groups: `4 820`.
        let number: String
        /// The drift against civil days in whole Flavons, cut: `−2 398λ`
        /// (the design's `−6 236λ` is in the Flavons of SPEC 2.x, rounded).
        let drift: String
        /// The span to the sync's next quarter: `2η 24ι`.
        let nextSpan: String
    }

    /// The Octant at the instant: its first four digits as one-stroke
    /// glyphs, its ordinal, the first six digits of its phase and of its
    /// slip (the core's digits and texts, cut by the shim).
    struct OctantFigures: Equatable, Sendable {
        let octant: Octant
        /// The glyphs' states, coarsest first (``ShimCoreGaps/octantGlyphs``).
        let glyphs: [ShimCoreGaps.QuinaryState]
        /// `414`.
        let ordinal: String
        /// `144 520`.
        let phase: String
        /// `142 020`.
        let slip: String

        init(_ octant: Octant) {
            self.octant = octant
            glyphs = (1 ... ShimCoreGaps.octantGlyphs).map { ShimCoreGaps.octalGlyph(octant.digit($0)) }
            ordinal = ShimCoreGaps.octantOrdinal(octant)
            phase = ShimCoreGaps.octalLeading(Int64(octant.value), digits: ShimCoreGaps.octantDigitsWritten)
            slip = ShimCoreGaps.octalLeading(octant.slip, digits: ShimCoreGaps.octantDigitsWritten)
        }
    }

    /// One row of "next thresholds".
    struct Upcoming: Equatable, Sendable {
        /// `nil` is the Sun.
        let level: Level?
        let threshold: Threshold
        let span: String
    }

    /// The numeral inside the Pentad mark (`II`), the core's numeral form.
    /// Empty for the Hypopentad, whose sign is the square alone.
    var pentadNumeral: String { pentad?.numeral ?? "" }

    // MARK: Reading

    static func read(_ clock: Catalogue, at instant: Instant, focus: Level) -> NowReading {
        let pentad = try? clock.pentad(at: instant)
        let live = try? readLive(clock, at: instant, focus: focus)
        return NowReading(pentad: pentad, live: live, outOfCatalogue: outOfCatalogueText(clock))
    }

    private static func readLive(_ clock: Catalogue, at instant: Instant, focus: Level) throws -> Live {
        let date = try clock.date(at: instant)
        let majors = try [Level.alpha, .beta, .gamma, .delta].map { level -> Major in
            let cycle = try clock.cycle(level, at: instant)
            return Major(level: level, name: cycle.name, quarter: cycle.quarter)
        }
        // The stamp is nine terms, Alpha first; the reading is the minor five.
        let terms = Array(date.terms.dropFirst(majors.count))

        // A threshold the core has no instant for (nothing comes later: the
        // catalogue's closing instant) is not listed: a label with no value
        // would announce something that does not exist.
        var countdowns: [Countdown] = []
        for level in [focus, focus.child].compactMap({ $0 }) where level.isClockLevel {
            let threshold = try clock.nextThreshold(level, after: instant)
            guard threshold.instant != nil else { continue }
            countdowns.append(Countdown(
                level: level,
                cycle: try clock.cycle(level, at: instant),
                glyph: try ShimCoreGaps.quinaryGlyph(clock, level, at: instant),
                threshold: threshold,
                span: try spanText(clock, from: instant, to: threshold.instant)
            ))
        }

        var sun: SunFigures?
        var upcoming: [Upcoming] = []
        if let sync = try? clock.sync(at: instant),
           let odometer = try? ShimCoreGaps.quinarySyncOdometer(clock, at: instant) {
            let nextSpan = try spanText(clock, from: instant, to: sync.next.instant)
            sun = SunFigures(
                sync: sync,
                odometer: odometer,
                number: Fractonica.count(signed: Int64(sync.number)),
                drift: (try? clock.span(from: sync.nominal, to: sync.start).text(in: .flavon)) ?? "",
                nextSpan: nextSpan
            )
            if sync.next.instant != nil {
                upcoming.append(Upcoming(level: nil, threshold: sync.next, span: nextSpan))
            }
        }
        // The four levels just coarser than the focus (fewer near Alpha).
        var coarser = focus.parent
        while let level = coarser, upcoming.count < 5, focus.index - level.index <= 4 {
            let threshold = try clock.nextThreshold(level, after: instant)
            coarser = level.parent
            guard threshold.instant != nil else { continue }
            upcoming.append(Upcoming(
                level: level, threshold: threshold, span: try spanText(clock, from: instant, to: threshold.instant)
            ))
        }
        upcoming.sort { ($0.threshold.instant ?? clock.last) < ($1.threshold.instant ?? clock.last) }

        return Live(
            date: date, majors: majors, terms: terms,
            helionName: ShimCoreGaps.isClosing(date.eta) ? ShimCoreGaps.closingName : date.helionName ?? "",
            helionMeaning: ShimCoreGaps.shownMeaning(date.eta) ?? "",
            countdowns: countdowns, sun: sun,
            octant: (try? clock.octant(at: instant)).map(OctantFigures.init),
            upcoming: upcoming
        )
    }

    /// The span to a boundary the core returned; empty at the catalogue's end.
    private static func spanText(_ clock: Catalogue, from instant: Instant, to boundary: Instant?) throws -> String {
        guard let boundary else { return "" }
        return try clock.span(from: instant, to: boundary).text()
    }

    private static func outOfCatalogueText(_ clock: Catalogue) -> String {
        let first = (try? Level.alpha.cycleName(index: 0, short: true)) ?? ""
        let lastIndex = clock.cycleCount(.alpha)
        let last = lastIndex > 0 ? ((try? Level.alpha.cycleName(index: lastIndex - 1, short: true)) ?? "") : ""
        return "OUT OF CATALOGUE · \(first) – \(last)"
    }
}
