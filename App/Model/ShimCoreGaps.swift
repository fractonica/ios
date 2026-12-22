import CoreGraphics
import Foundation
import FractonicaKit

// ============================================================================
// TEMPORARY SHIM — the ONE place where the app composes what the core does
// not yet provide (hard rule 1; AGENTS.md rule 9). Nothing of this kind is
// written anywhere else in the app: a view or a reading that needs one of
// these calls it here.
//
// The core now writes the Earth wordings, signed counts and spans, the pure
// wordings of a rung (`9 θ`, `11 in ζ`, `77 in ε`, `8 of 9`, the factor
// chain), the stamp's terms, the Pentad's numeral, the word `light`, the
// glyph of a threshold, the Sun's Helion places, the band edges, durations
// and the parsing of a typed Earth date; their shims are gone. What is left
// waits for the core function named on each:
//
// PURE-SAFE (may be called in either mode): `spanIsLegible`, `placeInBand`,
// `helionMeaning(_:)`, `isClosing(_:)`, `closingName`, `closingMeaning`,
// `shownMeaning(_:)`; the NUCLIDE figure's `anchorStop(stop:step:of:)`,
// `isClearing(step:)`, `runningBin(_:of:clearing:)`, `glyphState(phase:states:)`
// (its 13 stops, the Nuclide's place and the Delta's phase are the core's
// since SPEC 3.0.0: `nuclideStops`, `nuclideStop`, `stopPlace` and
// `plannedDeltaPhase` are gone);
// the quinary glyphs' `Quinary…` types and `quinary…` functions, among them
// the two-stroke glyph (48 states) that replaced every pair of two-stroke
// ternary glyphs (the instrument's centre, the LENS ring's centre and its
// thresholds, the desktop NOW's countdowns): `quinaryGlyph(_:_:at:strokes:)`
// (the state of a level at an instant and its next change),
// `quinaryState(at:strokes:)` (the state from a threshold on) and
// `quinarySyncOdometer(_:at:digits:)` (the Sun's two glyphs, which replaced
// its three ternary ones); the Octant on NOW (SPEC §18): `octalGlyph(_:)`,
// `octantOrdinal(_:)`, `octalLeading(_:digits:)`,
// `octantNextChange(_:at:digits:)`; a board's quantities (BOARDS):
// `span(ofMicroseconds:_:at:)` and `rate(hertz:_:at:)`.
// EARTH MODE ONLY: `timerTicks`, `oscillatorStep`, `civilHours`,
// `step(_:field:by:zone:)`, `octantSlipMicroseconds(_:)` (the Sun's drift in
// seconds, `seconds`, went with NOW's Sun block on 2026-12-15).
//
// Requested from the core (see the stage reports, core_requests):
//   a way to tell a span the core writes as a number from one it writes as
//     the bound "<0.001ν" (a status or flag from frc_format_span, or
//     int frc_span_is_legible(const frc_span_t *));
//   frc_status_t frc_band_place(uint8_t level, frc_interval_t, frc_frac_t *place);
//   what a Helion's name means in Hebrew (`Jesse` → `gift`), for 1...77
//     as frc_format_helion_name: int frc_format_helion_meaning(uint8_t number, char *, size_t);
//   the name the circle of Helion names closes on, shown in place of the
//     last (the owner's choice: NOW in 77η and SEQUENCE's 77th entry show
//     `YHWH`), and its meaning: int frc_format_helion_closing(char *, size_t) and
//     int frc_format_helion_closing_meaning(char *, size_t);
//   int frc_format_device_ticks(uint8_t level, frc_interval_t, uint64_t rate, char *, size_t);
//   int frc_format_device_step(uint8_t level, frc_interval_t, uint64_t rate, uint8_t bits, char *, size_t);
//   frc_status_t frc_civil_step(const frc_civil_t *, frc_civil_field_t field, int32_t n, frc_civil_t *out)
//     (with a zone's offset rule, or a "next whole hour" walk), for civilHours and step;
//   the NUCLIDE figure (web/lab/nuclide-phase): the anchor, the rule that
//     fills and clears, the running bin, as
//     frc_status_t frc_nuclide_figure(const frc_catalogue_t *, frc_instant_t, frc_nuclide_figure_t *out)
//     with the anchor, clearing and the running bin (the stop, step, region
//     and bin are already the core's: the local indices of the Nuclide, the
//     ζ, the Helion and the date's ι);
//   the balanced quinary glyphs (web/lab/quinary-glyphs, the owner's settled
//     defaults of 2026-12-08), as the ternary ones are written:
//     frc_status_t frc_glyph5_state(uint32_t index, uint8_t strokes, frc_glyph5_state_t *out),
//     frc_status_t frc_glyph5_state_at(frc_frac_t phase, uint8_t strokes, frc_glyph5_state_t *out) and
//     int frc_glyph5_path(int8_t value, uint8_t dotted, uint8_t strokes, frc_glyph_path_t *out);
//   the quinary glyph of a level at an instant, in place of the pair of
//     ternary glyphs (`frc_odometer_at`), for quinaryGlyph:
//     frc_status_t frc_glyph5_at(const frc_catalogue_t *, frc_time_t, uint8_t level, uint8_t strokes,
//     frc_glyph5_t *out) (state, value, dot, digits, next_change); and the state from a threshold on,
//     as frc_glyph_at_quarter, for quinaryState(at:):
//     frc_status_t frc_glyph5_at_quarter(frc_quarter_t, uint8_t strokes, frc_glyph5_state_t *out);
//   the Sun's quinary glyphs, in place of the three ternary ones
//     (`frc_sync_odometer`), for quinarySyncOdometer:
//     frc_status_t frc_sync_glyph5_odometer(const frc_catalogue_t *, frc_time_t, uint8_t strokes,
//     uint8_t digits, frc_odometer_t *out) (digits base 4M, coarsest first, next_change);
//   the Octant written as SPEC §18.2 writes it, its leading digits only, and
//     when they next change (the core has its value, its digits and
//     frc_format_octal, not these): int frc_format_octant(const frc_octant_t *,
//     uint8_t digits, int with_ordinal, char *, size_t) (`414 · 144 520`),
//     int frc_format_octant_slip(int64_t slip, uint8_t digits, char *, size_t),
//     frc_time_t frc_octant_next_change(const frc_catalogue_t *, frc_time_t, uint8_t digits);
//     an octal digit as a one-stroke glyph is frc_glyph5_state(digit, 1, ...)
//     above (SPEC §18.2: §4.1's states with M = 2);
//   the slip as a length of time (Earth mode): int64_t frc_octant_slip_us(int64_t slip);
//   a board's quantities in pure mode (the dashboard of `devices` composes the same two): a length
//     of time given in microseconds as a span at an instant, frc_status_t frc_span_of_us(const
//     frc_catalogue_t *, frc_time_t t, int64_t us, frc_span_t *out), and a frequency given in
//     hertz as cycles per Blink there, frc_status_t frc_hertz_per_blink(const frc_catalogue_t *,
//     frc_time_t t, uint64_t num, uint64_t den, uint64_t *out_num, uint64_t *out_den).
// ============================================================================

enum ShimCoreGaps {
    // MARK: Pure-safe

    /// Whether the core writes a span as a number (`0.14ν`) rather than as
    /// the bound `<0.001ν` or `0ν` (fractonica.h, `frc_format_span`: below a
    /// thousandth of a Blink). A period that would read as a bound is not
    /// said on the lens; the rung's rate says it instead.
    /// Replace with a status from `frc_format_span` (or `frc_span_is_legible`).
    static func spanIsLegible(_ span: Span) -> Bool {
        span.blinks > 0 || span.fraction.value >= 0.001
    }

    /// A length of time a board tells in milliseconds or seconds, as the
    /// span it is at `instant`: the one that ends there, or that begins there
    /// where the catalogue has only just begun. Replace with `frc_span_of_us`.
    static func span(ofMicroseconds length: Int64, _ clock: Catalogue, at instant: Instant) -> Span? {
        if let span = try? clock.span(from: instant.advanced(byMicroseconds: -length), to: instant) { return span }
        return try? clock.span(from: instant, to: instant.advanced(byMicroseconds: length))
    }

    /// A frequency a board tells in hertz, as cycles per Blink at `instant`:
    /// hertz × the Blink's length there, kept as a ratio over 10⁹ for the
    /// core to write. Never negative: the core writes magnitudes. Replace
    /// with `frc_hertz_per_blink`.
    static func rate(hertz: Double, _ clock: Catalogue, at instant: Instant) -> BlinkRate? {
        guard let interval = try? clock.interval(at: instant) else { return nil }
        let cycles = abs(hertz) * Level.blink.periodSeconds(interval)
        guard cycles.isFinite, cycles < 1e9 else { return nil }
        return BlinkRate(numerator: UInt64((cycles * 1e9).rounded()), denominator: 1_000_000_000)
    }

    /// Where a rung sits between the edges of its band, 0...1 on a
    /// logarithmic rule (the mark on the ladder's band rule). Unitless, so it
    /// may be drawn in pure mode; a position on a drawing, never a text. The
    /// edges are the core's (`frc_band_edges`), the frequency too; only the
    /// logarithm is taken here. Replace with `frc_band_place`.
    static func placeInBand(_ level: Level, interval: SarosInterval) -> Double? {
        guard let edges = level.band(interval).edges else { return nil }
        let floor = edges.low.value, ceiling = edges.high.value
        let frequency = level.frequencyHertz(interval)
        guard floor > 0, ceiling > floor, frequency > 0 else { return nil }
        return min(max(log(frequency / floor) / log(ceiling / floor), 0), 1)
    }

    /// What the name of Helion `number` (1...77, SPEC §15.7) means in
    /// Hebrew: `gift` for Jesse (34). The usual glosses of the names of
    /// Luke 3.23–38 (most are Greek forms of Hebrew names; a few, such as
    /// Admin, Arphaxad, Menna, Melea, Maath, Esli, are of uncertain origin
    /// and carry the traditional gloss). `nil` outside 1...77, as
    /// `Fractonica.helionName`. Replace with `frc_format_helion_meaning`.
    static func helionMeaning(_ number: Int) -> String? {
        guard (1 ... helionMeanings.count).contains(number) else { return nil }
        return helionMeanings[number - 1]
    }

    /// The meanings, in the order of the core's names (Adam … Jesus).
    static let helionMeanings = [
        "man, of the ground", "appointed", "mortal man", "possession", "praise of God", // Adam … Mahalaleel
        "descent", "dedicated", "man of the spear", "powerful", "rest", // Jared … Noah
        "name, renown", "healer", "possession", "sprout", "from beyond", // Shem … Eber
        "division", "friend", "branch", "breathing hard", "wanderer", // Peleg … Terah
        "father of many", "he laughs", "he holds the heel", "praise", "breach", // Abraham … Perez
        "enclosed", "exalted", "red", "my kinsman is noble", "enchanter", // Hezron … Nahshon
        "garment", "in him is strength", "servant", "gift", "beloved", // Sala … David
        "he gave", "gift of YHWH", "numbered", "fullness", "God raises up", // Nathan … Eliakim
        "YHWH is gracious", "he will add", "praise", "he has heard", "joined", // Jonam … Levi I
        "gift", "YHWH is exalted", "my God is help", "YHWH is salvation", "watchful", // Matthat I … Er
        "God of measure", "diviner", "my witness", "my king", "my lamp", // Elmadam … Neri
        "I asked of God", "seed of Babylon", "head, prince", "YHWH has been gracious", "praised", // Shealtiel … Joda
        "he will add", "heard", "gift of YHWH", "small", "brightness", // Josech … Naggai
        "reserved by YHWH", "comfort", "carried", "gift of YHWH", "he will add", // Esli … Joseph II
        "he answers", "my king", "joined", "gift", "ascent", // Jannai … Heli
        "he will add", "YHWH saves", // Joseph III, Jesus
    ]

    /// Whether Helion `number` is the last of the core's names (77, Jesus),
    /// the one that closes the circle of names and is shown as
    /// `closingName`: on NOW in its Helion and as SEQUENCE's last entry.
    static func isClosing(_ number: Int) -> Bool {
        Fractonica.helionName(number) != nil && Fractonica.helionName(number + 1) == nil
    }

    /// The name the circle of the Helions' names closes on, shown in place
    /// of the last name (Jesus): the owner's choice, the Name itself, in
    /// capitals. SPEC §15.7 names 77 Helions and no core function writes
    /// this. Replace with the core's text.
    static let closingName = "YHWH"
    /// What the closing name means: `he who is` (from the verb "to be").
    static let closingMeaning = "he who is"

    /// What the name Helion `number` is shown by means: `gift` for Jesse,
    /// `he who is` for the closing `YHWH`; `nil` outside 1...77.
    static func shownMeaning(_ number: Int) -> String? {
        isClosing(number) ? closingMeaning : helionMeaning(number)
    }

    // MARK: Pure-safe: the NUCLIDE figure
    //
    // The stops round the flower are the core's: the Nuclides of a Delta
    // (`nuclide.siblings`, 13 since SPEC 3.0.0), the running one at
    // `nuclide.local`, its place `nuclide.placeText`, the Delta's own phase.
    // What follows is the figure's rule, which the core does not have.

    /// The stop the fan is drawn from: the Nuclide's own stop, moved two
    /// stops on at each ζ of the Nuclide (`step` from 0), round the `stops`
    /// of the flower (the core's `nuclide.siblings`, 13). Two is prime to
    /// 13, so the seven steps visit seven different stops.
    /// Replace with `frc_nuclide_figure`.
    static func anchorStop(stop: Int, step: Int, of stops: Int) -> Int {
        guard stops > 0 else { return 0 }
        let stride = 2
        return ((stop + stride * step) % stops + stops) % stops
    }

    /// Whether the figure is being cleared at ζ `step` (from 0): every
    /// Nuclide begins empty and fills first, so the first, third, fifth and
    /// seventh ζ fill and the others clear (the lab's rule `restart`).
    /// Replace with `frc_nuclide_figure`.
    static func isClearing(step: Int) -> Bool {
        step % 2 == 1
    }

    /// The bin of the running region that is changing, from 0: filling
    /// takes a region's bins from the anchor outward (`bin` itself),
    /// clearing takes them from the far end back. The bins before it are
    /// lit either way. Replace with `frc_nuclide_figure`.
    static func runningBin(_ bin: Int, of bins: Int, clearing: Bool) -> Int {
        clearing ? bins - 1 - bin : bin
    }

    /// The state of a glyph of `states` states that shows `phase` (0..<1):
    /// the phase cut into equal states. Replace with `frc_glyph5_state_at`.
    static func glyphState(phase: Double, states: Int) -> Int {
        min(states - 1, max(0, Int((phase * Double(states)).rounded(.down))))
    }

    // MARK: Pure-safe: the balanced quinary glyphs

    /// One state of a balanced quinary glyph (web/lab/quinary-glyphs): a
    /// glyph of `strokes` strokes counts a cycle of 4M states, M = (5^s − 1)/2
    /// (8, 48, 248): up from 0 to M, down to −M, up to 0 again. The value
    /// is drawn, the falling half carries the dot.
    struct QuinaryState: Equatable, Sendable {
        let index: Int
        let value: Int
        /// +1 rising, −1 falling, 0 at either turn.
        let derivative: Int
        let dotted: Bool
    }

    /// M, the largest value of `strokes` strokes: 2, 12 or 62.
    static func quinaryExtreme(strokes: Int) -> Int {
        var power = 1
        for _ in 0 ..< strokes { power *= 5 }
        return (power - 1) / 2
    }

    /// The states in one cycle of `strokes` strokes: 4M.
    static func quinaryStateCount(strokes: Int) -> Int {
        4 * quinaryExtreme(strokes: strokes)
    }

    /// State `index` of the cycle (taken round it).
    static func quinaryState(index: Int, strokes: Int) -> QuinaryState {
        let m = quinaryExtreme(strokes: strokes)
        let i = ((index % (4 * m)) + 4 * m) % (4 * m)
        if i < m { return QuinaryState(index: i, value: i, derivative: 1, dotted: false) }
        if i == m { return QuinaryState(index: i, value: m, derivative: 0, dotted: false) }
        if i < 3 * m { return QuinaryState(index: i, value: 2 * m - i, derivative: -1, dotted: true) }
        if i == 3 * m { return QuinaryState(index: i, value: -m, derivative: 0, dotted: false) }
        return QuinaryState(index: i, value: i - 4 * m, derivative: 1, dotted: false)
    }

    /// The balanced quinary digits (−2...2) of `value`, least significant first.
    static func quinaryDigits(_ value: Int, strokes: Int) -> [Int] {
        var digits: [Int] = []
        var rest = value
        for _ in 0 ..< strokes {
            let digit = ((rest + 2) % 5 + 5) % 5 - 2
            digits.append(digit)
            rest = (rest - digit) / 5
        }
        return digits
    }

    /// The glyph's measures, in its own units (the owner's settled
    /// defaults, 2026-12-08): the stem runs down from y 0 to `stem`, an arc
    /// reaches `reach` from it, the zero bar is `bar` each side of it and
    /// crosses it `cross` in from the end, the line is `ink` wide, the dot
    /// of the falling half is at (0, `dotY`).
    enum QuinaryMeasure {
        static let stem: CGFloat = 5
        static let reach: CGFloat = 2
        static let bar: CGFloat = 1
        static let cross: CGFloat = 0.75
        static let ink: CGFloat = 0.3
        static let dotY: CGFloat = -1.75
        static let dotRadius: CGFloat = 0.3
        /// The box every state of a two-stroke glyph fits, ink and dot included.
        static let bounds2 = CGRect(x: -reach - ink / 2, y: dotY - dotRadius,
                                    width: 2 * reach + ink, height: stem + ink / 2 - (dotY - dotRadius))
    }

    /// The quinary glyph a level shows at an instant and when it next
    /// changes: what the core's `Odometer` was for the pair of two-stroke
    /// ternary glyphs this glyph replaced (the owner, 2026-12-08: "replace a
    /// pair of ternary glyphs with a single 2-digit quinary everywhere").
    struct QuinaryGlyph: Equatable, Sendable {
        /// Strokes of the glyph: 2, 48 states.
        let strokes: Int
        /// The state shown: its index 0..<4M, its value, its dot.
        let state: QuinaryState
        /// When the next state begins, strictly after the instant read;
        /// `nil` when nothing comes later (the catalogue's closing instant),
        /// as `Odometer.nextChange`. Redraw then, do not poll.
        let nextChange: Instant?
        /// The balanced quinary digits of the value, least significant first.
        var digits: [Int] { quinaryDigits(state.value, strokes: strokes) }
    }

    /// The `strokes`-stroke quinary glyph of `level` at `instant` (the web's
    /// `quinaryAt`, the same rule): the state is floor(4M × phase), worked in
    /// integers from the core's phase (`Cycle.phase.raw`, 0.32 fixed point);
    /// the next state begins at the core's first microsecond of the phase
    /// ceil((state + 1) × 2^32 / 4M) (`frc_time_at_phase`), the last state's
    /// successor at the cycle's end (also when the core has no such instant).
    /// - Throws: what `clock.cycle(_:at:)` throws (`.outOfRange` outside the
    ///   catalogue); `.invalidArgument` for strokes outside 1...3.
    /// Replace with `frc_glyph5_at`.
    static func quinaryGlyph(_ clock: Catalogue, _ level: Level, at instant: Instant,
                             strokes: Int = 2) throws -> QuinaryGlyph {
        guard (1 ... 3).contains(strokes) else { throw FractonicaError.invalidArgument }
        let cycle = try clock.cycle(level, at: instant)
        let states = UInt64(quinaryStateCount(strokes: strokes))
        let index = (UInt64(cycle.phase.raw) * states) >> 32
        var next: Instant? = cycle.end
        if index + 1 < states {
            // The first phase of the next state, rounded up: always < 2^32 here.
            let phase = (((index + 1) << 32) + states - 1) / states
            next = clock.instant(level, index: cycle.index, atPhase: Fraction(raw: UInt32(phase))) ?? cycle.end
        }
        return QuinaryGlyph(strokes: strokes, state: quinaryState(index: Int(index), strokes: strokes),
                            nextChange: next.flatMap { $0 > instant ? $0 : nil })
    }

    /// The Sun's glyphs at an instant: the sync's phase as a row of two-stroke
    /// quinary glyphs, which replaced the core's three two-stroke ternary
    /// ones (`Catalogue.syncOdometer`; the owner, 2026-12-08).
    struct QuinaryOdometer: Equatable, Sendable {
        /// The glyphs' states, coarsest first: 0..<48 each.
        let digits: [Int]
        /// When the next state begins, strictly after the instant read; `nil`
        /// when nothing comes later. Redraw then, do not poll.
        let nextChange: Instant?
        /// The states to draw, coarsest first.
        var states: [QuinaryState] { digits.map { quinaryState(index: $0, strokes: 2) } }
    }

    /// Glyphs of the Sun's odometer: 48 × 48 = 2 304 states of a sync (about
    /// four civil days), about 2.5 minutes each.
    static let sunQuinaryDigits = 2

    /// The sync at `instant` as `digits` two-stroke quinary glyphs (the web's
    /// `quinarySyncOdometer`, the same rule; SPEC §7.3's sync odometer with
    /// base 48 for the ternary glyphs' 16): the state is
    /// floor(48^digits × phase), worked in integers from the core's sync
    /// phase (`Sync.phase.raw`, 0.32 fixed point); the digits are its base-48
    /// digits, coarsest first; the next state begins at the core's first
    /// microsecond of the phase ceil((state + 1) × 2^32 / 48^digits)
    /// (`frc_time_at_sync_phase`), the last state's successor at the sync's
    /// end (also when the core has no such instant).
    /// - Throws: what `clock.sync(at:)` throws (`.outOfRange` outside the
    ///   catalogue and in its first and last partial sync);
    ///   `.invalidArgument` for digits outside 1...3.
    /// Replace with `frc_sync_glyph5_odometer`.
    static func quinarySyncOdometer(_ clock: Catalogue, at instant: Instant,
                                    digits: Int = sunQuinaryDigits) throws -> QuinaryOdometer {
        guard (1 ... 3).contains(digits) else { throw FractonicaError.invalidArgument }
        let sync = try clock.sync(at: instant)
        let base = UInt64(quinaryStateCount(strokes: 2))
        var states: UInt64 = 1
        for _ in 0 ..< digits { states *= base }
        let index = (UInt64(sync.phase.raw) * states) >> 32
        var shown: [Int] = []
        var rest = index
        for _ in 0 ..< digits {
            shown.insert(Int(rest % base), at: 0)
            rest /= base
        }
        var next: Instant? = sync.end
        if index + 1 < states {
            // The first phase of the next state, rounded up: always < 2^32 here.
            let phase = (((index + 1) << 32) + states - 1) / states
            next = clock.instant(sync: sync.number, atPhase: Fraction(raw: UInt32(phase))) ?? sync.end
        }
        return QuinaryOdometer(digits: shown, nextChange: next.flatMap { $0 > instant ? $0 : nil })
    }

    /// The state a cycle shows from the threshold that ends `quarter` on: M
    /// at Peak, 2M at Node, 3M at Valley, 0 at End (12, 24, 36, 0 for two
    /// strokes), as `Glyph(at:)` (`frc_glyph_at_quarter`) gives M, 2M, 3M, 0
    /// for the ternary glyphs (the web's `quinaryAtQuarter`).
    /// Replace with `frc_glyph5_at_quarter`.
    static func quinaryState(at quarter: Quarter, strokes: Int = 2) -> QuinaryState {
        let m = quinaryExtreme(strokes: strokes)
        switch quarter {
        case .peak: return quinaryState(index: m, strokes: strokes)
        case .node: return quinaryState(index: 2 * m, strokes: strokes)
        case .valley: return quinaryState(index: 3 * m, strokes: strokes)
        case .end: return quinaryState(index: 0, strokes: strokes)
        }
    }

    // MARK: Octant (SPEC §18)

    /// Octal digits NOW draws as one-stroke glyphs: the first four, as the
    /// DIARY's canvas pages (the owner, 2026-12-15: "4 single stroke
    /// digits"); the fourth lasts about 2.1 hours.
    static let octantGlyphs = 4
    /// Octal digits NOW writes of the phase and of the slip: the first six,
    /// two groups of three; the phase's sixth lasts about 2 minutes.
    static let octantDigitsWritten = 6

    /// An octal digit (0...7) drawn as a one-stroke balanced quinary glyph:
    /// SPEC §18.2 draws digit k as state k of §4.1 with M = 2,
    /// `0 1 2 1• 0• −1• −2 −1`. Replace with `frc_glyph5_state(digit, 1, …)`.
    static func octalGlyph(_ digit: Int) -> QuinaryState {
        quinaryState(index: digit, strokes: 1)
    }

    /// `414`: the Octant's ordinal, its index + 1 (SPEC §18.1), as the core
    /// writes a count. Replace with `frc_format_octant`.
    static func octantOrdinal(_ octant: Octant) -> String {
        Fractonica.count(UInt64(octant.index) + 1)
    }

    /// `144 520`: the first `digits` of a number of fifteen octal digits (an
    /// Octant's value or its slip), in SPEC §18.2's groups of three; a
    /// negative slip (no real series has one) keeps its sign. The core
    /// writes the digits (`frc_format_octal`); the cut is made here.
    /// Replace with `frc_format_octant` / `frc_format_octant_slip`.
    static func octalLeading(_ value: Int64, digits: Int) -> String {
        let digits = min(max(digits, 1), Octant.digitCount)
        let leading = Int64(bitPattern: value.magnitude >> UInt64(3 * (Octant.digitCount - digits)))
        return (try? Fractonica.octal(value < 0 ? -leading : leading, digits: digits)) ?? ""
    }

    /// When the first `digits` octal digits of the Octant's value next
    /// change, strictly after `instant`: the core's first microsecond of the
    /// υ cycle that begins their next state (`frc_time_at_phase` at level
    /// 19), the υ index being the Octant's index and value side by side
    /// (SPEC §18.1); the Octant's end when the core has no such instant.
    /// `nil` outside the catalogue and when nothing comes later.
    /// Replace with `frc_octant_next_change`.
    static func octantNextChange(_ clock: Catalogue, at instant: Instant, digits: Int) -> Instant? {
        guard let octant = try? clock.octant(at: instant) else { return nil }
        let shift = UInt64(3 * (Octant.digitCount - min(max(digits, 1), Octant.digitCount)))
        let cycle = UInt64(octant.index) << UInt64(Octant.bits) | octant.value
        let next = ((cycle >> shift) + 1) << shift
        let at = clock.instant(Octant.level, index: next, atPhase: .zero) ?? octant.end
        return at.flatMap { $0 > instant ? $0 : nil }
    }

    /// What is drawn for a state of a one- or two-stroke glyph, in its units:
    /// the stem and the strokes as one path to stroke `QuinaryMeasure.ink`
    /// wide, and the dot to fill (empty unless `dotted`). The settled
    /// defaults: the low digit at the top end, plus to the left, the ends
    /// level (an end that bulges out is drawn in by its radius), the zero a
    /// bar that crosses the stem. (Three strokes, with their longer stem and
    /// merged arcs, are not drawn by the app.)
    static func quinaryOutline(value: Int, dotted: Bool, strokes: Int) -> (strokes: CGPath, dot: CGPath) {
        typealias Q = QuinaryMeasure
        let digits = quinaryDigits(value, strokes: min(max(strokes, 1), 2))
        let top = digits[0]
        let bottom: Int? = digits.count > 1 ? digits[1] : nil
        // Where an end is: a digit of ±1 bulges out, so it is drawn in by its radius.
        func level(_ digit: Int?, top isTop: Bool) -> CGFloat {
            let inward: CGFloat = digit.map { abs($0) == 1 ? Q.reach / 2 : 0 } ?? 0
            return isTop ? inward : Q.stem - inward
        }
        let path = CGMutablePath()
        path.move(to: CGPoint(x: 0, y: level(top, top: true)))
        path.addLine(to: CGPoint(x: 0, y: level(bottom, top: false)))
        for (digit, isTop) in [(top, true), (bottom, false)] {
            guard let digit else { continue }
            let y = level(digit, top: isTop)
            if digit == 0 {
                let crossing = y + (isTop ? Q.cross : -Q.cross)
                path.move(to: CGPoint(x: -Q.bar, y: crossing))
                path.addLine(to: CGPoint(x: Q.bar, y: crossing))
                continue
            }
            // Plus to the left; ±1 bulges away from the glyph (up at the
            // top), ±2 into it. y runs down, so −π/2 is up.
            let side: CGFloat = digit > 0 ? -1 : 1
            let outward: CGFloat = isTop ? -1 : 1
            let bulge = abs(digit) == 1 ? outward : -outward
            let radius = Q.reach / 2
            let center = CGPoint(x: side * radius, y: y)
            path.move(to: CGPoint(x: 0, y: y))
            path.addRelativeArc(center: center, radius: radius, startAngle: side < 0 ? 0 : .pi,
                                delta: -.pi * bulge * side)
        }
        let dot = CGMutablePath()
        if dotted {
            dot.addEllipse(in: CGRect(x: -Q.dotRadius, y: Q.dotY - Q.dotRadius, width: 2 * Q.dotRadius,
                                      height: 2 * Q.dotRadius))
        }
        return (path, dot)
    }

    // MARK: Earth mode only

    /// A device that makes a rung (SPEC §16.4): the timer and the oscillator
    /// the lens quotes. The numbers are the core's (`frc_device_ticks`,
    /// `frc_device_step`); the rates are this app's choice of example and
    /// are written by the core's quantity formatter.
    static let timerRate: UInt64 = 1_000_000
    static let sampleRate: UInt64 = 48_000
    static let phaseBits = 32

    /// `44 417 ticks at 1 MHz`: one period on a timer; `nil` when the core
    /// refuses (a period under half a tick). The core's count and rate with
    /// the words between them. Replace with `frc_format_device_ticks`.
    static func timerTicks(_ level: Level, interval: SarosInterval) -> String? {
        guard let ticks = try? level.deviceTicks(rate: timerRate, interval: interval),
              let rate = Quantity(digits: timerRate, exponent: 0)
        else { return nil }
        return "\(Fractonica.count(ticks)) ticks at \(rate.text(.frequency, digits: 1))"
    }

    /// `step 2 014 490 at 48 kHz`: the phase increment per sample of a
    /// 32-bit oscillator; `nil` when the core refuses the rung at that rate.
    /// Replace with `frc_format_device_step`.
    static func oscillatorStep(_ level: Level, interval: SarosInterval) -> String? {
        guard let step = try? level.deviceStep(rate: sampleRate, bits: phaseBits, interval: interval),
              let rate = Quantity(digits: sampleRate, exponent: 0)
        else { return nil }
        return "step \(Fractonica.count(step)) at \(rate.text(.frequency, digits: 2))"
    }

    /// The Octant's slip as a length of time, in microseconds, cut: its
    /// ticks are Y / 2⁴⁵ long, Y the mean tropical year (SPEC §18.3), so the
    /// slip is slip × Y / 2⁴⁵, worked in 128 bits. Replace with
    /// `frc_octant_slip_us`.
    static func octantSlipMicroseconds(_ slip: Int64) -> Int64 {
        let product = slip.magnitude.multipliedFullWidth(by: UInt64(Octant.yearMicroseconds))
        let bits = UInt64(Octant.bits)
        let microseconds = Int64(clamping: product.high << (64 - bits) | product.low >> bits)
        return slip < 0 ? -microseconds : microseconds
    }

    /// A whole hour of the wall clock (minute and second zero), and whether
    /// it is the first instant of its civil day.
    struct CivilHour: Equatable, Sendable {
        let instant: Instant
        /// 0...23 on the wall clock.
        let hour: Int
        /// The day's first instant: midnight, or the hour that replaces a
        /// midnight a daylight-saving change skips.
        let startsDay: Bool
    }

    /// Every whole hour of the zone's wall clock strictly after `start` and
    /// before `end`, with the first instant of each civil day marked. The
    /// calendar is Foundation's, so a change of offset by half an hour (Lord
    /// Howe) or one at midnight (Cairo) puts the hours and days where the
    /// local clock has them. At most 200 (a sync is about 96 hours).
    /// Replace with `frc_civil_step`.
    static func civilHours(from start: Instant, to end: Instant, zone: TimeZone) -> [CivilHour] {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = zone
        var hours: [CivilHour] = []
        calendar.enumerateDates(
            startingAfter: start.date, matching: DateComponents(minute: 0, second: 0, nanosecond: 0),
            matchingPolicy: .nextTime
        ) { date, _, stop in
            guard let date, Instant(date) < end, hours.count < 200 else {
                stop = true
                return
            }
            hours.append(CivilHour(instant: Instant(date), hour: calendar.component(.hour, from: date),
                                   startsDay: calendar.startOfDay(for: date) == date))
        }
        return hours
    }

    /// The instant `steps` whole Earth units of `field` away from `instant`,
    /// in the calendar of `zone` (an Earth tumbler of the WAVE screen): a
    /// month later is the same day of the next month (the last one when
    /// that month is shorter), an hour later is the next hour on the wall
    /// clock. Calendar arithmetic is Foundation's; the core has none.
    /// `nil` when Foundation cannot say. Replace with `frc_civil_step`.
    static func step(_ instant: Instant, field: EarthField, by steps: Int, zone: TimeZone) -> Instant? {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = zone
        let component: Calendar.Component
        switch field {
        case .day: component = .day
        case .month: component = .month
        case .year: component = .year
        case .hour: component = .hour
        case .minute: component = .minute
        case .second: component = .second
        }
        return calendar.date(byAdding: component, value: steps, to: instant.date).map(Instant.init)
    }
}
