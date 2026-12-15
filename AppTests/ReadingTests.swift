import XCTest
import FractonicaKit
@testable import Fractonica

/// The readings the screens draw, held against SPEC test vector A
/// (Unix 1791460800 s, stamp `α#6 β#4 γ#4 δ#2 ε#7 34η 29ι 8λ 8ν`).
final class ReadingTests: XCTestCase {
    private let clock = Catalogue.saros141
    private let a = Instant(unixSeconds: 1_791_460_800)!

    func testHelionInstrumentAtVectorA() throws {
        let reading = InstrumentReading.read(clock, at: a, focus: .helion, depth: 3)
        let live = try XCTUnwrap(reading.live)
        XCTAssertEqual(reading.title, "34η")
        // The centre: one two-stroke quinary glyph in place of the pair of
        // ternary glyphs. The Helion is 0.8146 through: state 39 of 48,
        // value −9 (digits 1, −2), rising, no dot.
        XCTAssertEqual(live.glyph.state.index, 39)
        XCTAssertEqual(live.glyph.state.value, -9)
        XCTAssertEqual(live.glyph.digits, [1, -2])
        XCTAssertFalse(live.glyph.state.dotted)
        // θ is 8 of 9: eight beads lit on the Helion's carrier.
        XCTAssertEqual(reading.beadCount, 9)
        XCTAssertEqual(reading.beadsLit, 8)
        // 36 Preons graduate the bezel; 29 are complete (the 29ι of the reading).
        XCTAssertEqual(reading.graduationCount, 36)
        XCTAssertEqual(reading.graduationsPerBead, 4)
        XCTAssertEqual(live.graduationsLit, 29)
        XCTAssertEqual(reading.slotCount, 18)
        XCTAssertEqual(live.nested.map(\.level.index), [7, 8, 9])
        XCTAssertEqual(live.nextThreshold.quarter, .end)
        XCTAssertEqual(live.nextSpan, "6ι 16λ")
    }

    /// The shim's quinary glyph of a level (`ShimCoreGaps.quinaryGlyph`, until
    /// `frc_glyph5_at`): floor(48 × phase) from the core's phase, the next
    /// state at the core's instant of its first phase, the last state's
    /// successor at the cycle's end; the states from each threshold on.
    func testQuinaryGlyphAndItsNextChange() throws {
        let glyph = try ShimCoreGaps.quinaryGlyph(clock, .helion, at: a)
        XCTAssertEqual(glyph.strokes, 2)
        XCTAssertEqual(glyph.state.index, 39)
        // The same count as the phase says, in integers.
        let cycle = try clock.cycle(.helion, at: a)
        XCTAssertEqual(glyph.state.index, Int(48 * cycle.phase.value))
        XCTAssertEqual(try ShimCoreGaps.quinaryGlyph(clock, Level(7)!, at: a).state.index, 15)

        // State 39 until its next change, 40 from it on.
        let next = try XCTUnwrap(glyph.nextChange)
        XCTAssertGreaterThan(next, a)
        XCTAssertLessThan(next, cycle.end)
        XCTAssertEqual(try ShimCoreGaps.quinaryGlyph(clock, .helion, at: next.advanced(byMicroseconds: -1)).state.index, 39)
        let after = try ShimCoreGaps.quinaryGlyph(clock, .helion, at: next)
        XCTAssertEqual(after.state.index, 40)
        XCTAssertGreaterThan(try XCTUnwrap(after.nextChange), next)

        // The last state (47) gives way at the cycle's end, to state 0 of the next.
        let last = try XCTUnwrap(clock.instant(.helion, index: cycle.index,
                                               atPhase: Fraction(raw: UInt32(((47 << 32) + 47) / 48))))
        let final = try ShimCoreGaps.quinaryGlyph(clock, .helion, at: last)
        XCTAssertEqual(final.state.index, 47)
        XCTAssertEqual(final.nextChange, cycle.end)
        XCTAssertEqual(try ShimCoreGaps.quinaryGlyph(clock, .helion, at: cycle.end).state.index, 0)
        XCTAssertEqual(try ShimCoreGaps.quinaryGlyph(clock, .helion, at: cycle.end.advanced(byMicroseconds: -1))
            .state.index, 47)

        // From each threshold on: M, 2M, 3M and 0 (M = 12), as Glyph(at:) for the ternary glyphs.
        XCTAssertEqual(Quarter.allCases.map { ShimCoreGaps.quinaryState(at: $0).index }, [12, 24, 36, 0])
        // Outside the catalogue there is no glyph.
        XCTAssertThrowsError(try ShimCoreGaps.quinaryGlyph(clock, .helion, at: Instant(unixSeconds: 40_000_000_000)!))
    }

    /// The Sun's two quinary glyphs (`ShimCoreGaps.quinarySyncOdometer`,
    /// until `frc_sync_glyph5_odometer`): floor(48 × 48 × the sync's phase)
    /// in base 48, coarsest first, the next state at the core's instant of
    /// its first phase, the last state's successor at the sync's end.
    func testSunQuinaryOdometerAndItsNextChange() throws {
        let odometer = try ShimCoreGaps.quinarySyncOdometer(clock, at: a)
        XCTAssertEqual(odometer.digits, [17, 10])
        XCTAssertEqual(odometer.states.map(\.index), [17, 10])
        let sync = try clock.sync(at: a)
        XCTAssertEqual(17 * 48 + 10, Int(2304 * sync.phase.value))

        // 17 10 until its next change, 17 11 from it on: about 2.5 minutes a step.
        let next = try XCTUnwrap(odometer.nextChange)
        XCTAssertGreaterThan(next, a)
        XCTAssertEqual(try ShimCoreGaps.quinarySyncOdometer(clock, at: next.advanced(byMicroseconds: -1)).digits,
                       [17, 10])
        let after = try ShimCoreGaps.quinarySyncOdometer(clock, at: next)
        XCTAssertEqual(after.digits, [17, 11])
        let step = try XCTUnwrap(after.nextChange).microseconds - next.microseconds
        XCTAssertGreaterThan(step, 140_000_000)
        XCTAssertLessThan(step, 160_000_000)

        // B and C, and the carry at C: 36 47 becomes 37 0.
        XCTAssertEqual(try ShimCoreGaps.quinarySyncOdometer(clock, at: Instant(unixSeconds: 946_684_800)!).digits,
                       [43, 38])
        let atC = try ShimCoreGaps.quinarySyncOdometer(clock, at: Instant(unixSeconds: 2_886_085_800)!)
        XCTAssertEqual(atC.digits, [36, 47])
        XCTAssertEqual(try ShimCoreGaps.quinarySyncOdometer(clock, at: XCTUnwrap(atC.nextChange)).digits, [37, 0])

        // The last state gives way at the sync's end, to 0 0 of the next.
        let final = try ShimCoreGaps.quinarySyncOdometer(clock, at: sync.end.advanced(byMicroseconds: -1))
        XCTAssertEqual(final.digits, [47, 47])
        XCTAssertEqual(final.nextChange, sync.end)
        XCTAssertEqual(try ShimCoreGaps.quinarySyncOdometer(clock, at: sync.end).digits, [0, 0])
        // Outside the catalogue there is no Sun.
        XCTAssertThrowsError(try ShimCoreGaps.quinarySyncOdometer(clock, at: Instant(unixSeconds: 40_000_000_000)!))
    }

    func testCounterRingsAtVectorA() throws {
        let reading = InstrumentReading.read(clock, at: a, focus: .helion)
        // One ring per ancestor, nearest first: ζ ε δ γ β α.
        XCTAssertEqual(reading.counters.map(\.level.name), ["ζ", "ε", "δ", "γ", "β", "α"])
        let zeta = try XCTUnwrap(reading.counters.first)
        // ζ's ring is the Helion's sibling counter: 1 of 11 lit.
        XCTAssertEqual(zeta.slots, 11)
        XCTAssertEqual(zeta.live?.child.local, 0)
        XCTAssertFalse(zeta.isMajor)
        XCTAssertEqual(reading.counters.filter(\.isMajor).count, 4)
    }

    func testSunAtVectorA() throws {
        let sun = try XCTUnwrap(InstrumentReading.read(clock, at: a, focus: .helion).live?.sun)
        XCTAssertEqual(sun.sync.number, 4820)
        // Two quinary glyphs (the shim's): state 826 of 2 304 = 17 × 48 + 10.
        XCTAssertEqual(sun.odometer.digits, [17, 10])
        XCTAssertEqual(sun.slots, 19)
        XCTAssertEqual(sun.pentadStarts, [0, 5, 10, 15])
        // Pentad II, 2nd Helion: the seventh Helion of the sync.
        XCTAssertEqual(sun.currentSlot, 6)
        // A focus coarser than the Helion has no Sun's ring.
        XCTAssertFalse(InstrumentReading.read(clock, at: a, focus: .nuclide).showsSunRing)
        XCTAssertNil(InstrumentReading.read(clock, at: a, focus: .nuclide).live?.sun)
    }

    func testNowReadingAtVectorA() throws {
        let reading = NowReading.read(clock, at: a, focus: .helion)
        let live = try XCTUnwrap(reading.live)
        XCTAssertEqual(live.terms, ["ε#7", "34η", "29ι", "8λ", "8ν"])
        XCTAssertEqual(live.majors.map(\.name), ["Alpha Hexafracton", "Beta Tetrafracton", "Gamma Tetrafracton", "Delta Difracton"])
        XCTAssertEqual(live.majors.map(\.quarter), [.valley, .valley, .node, .node])
        XCTAssertEqual(live.countdowns.map(\.level.index), [6, 7])
        // The core counts spans, it does not round them: 16λ 56ν, not 17λ.
        XCTAssertEqual(live.countdowns.map(\.span), ["6ι 16λ", "16λ 56ν"])
        XCTAssertEqual(live.countdowns.map(\.threshold.quarter), [.end, .node])
        XCTAssertEqual(live.countdowns.map { $0.cycle.local + 1 }, [1, 8])
        // Each countdown's quinary glyph (the desktop's period pair): η in
        // state 39, θ (level 7) in state 15 (value 9, falling, dotted).
        XCTAssertEqual(live.countdowns.map(\.glyph.state.index), [39, 15])
        XCTAssertEqual(live.countdowns.map(\.glyph.state.value), [-9, 9])
        XCTAssertEqual(live.countdowns.map(\.glyph.state.dotted), [false, true])
        XCTAssertEqual(live.countdowns.map(\.cycle.siblings), [11, 9])
        let sun = try XCTUnwrap(live.sun)
        XCTAssertEqual(Fractonica.ascii(sun.number).filter(\.isNumber), "4820")
        // The drift in whole Flavons, cut (frc_format_span_in_unit): −48 469.99 s
        // is 2 398.4 Flavons of 20.21 s (the design's −6 236λ is the same drift
        // in the Flavons of SPEC 2.x, rounded); it was the two-part span
        // "−2η 23ι" before the core had the form.
        XCTAssertEqual(sun.drift, "−2\u{202F}398λ")
        XCTAssertEqual(sun.nextSpan, "2η 24ι")
        XCTAssertEqual(reading.pentad?.name, "Pentad II")
        XCTAssertEqual(reading.pentad?.helion, 2)
        XCTAssertEqual(reading.pentadNumeral, "II")
        // Next thresholds: the Sun and the four coarser levels, soonest first.
        XCTAssertEqual(live.upcoming.map { $0.level?.name ?? "sun" }, ["ζ", "sun", "ε", "δ", "γ"])
        XCTAssertEqual(live.upcoming.map(\.span), ["1η 33ι", "2η 24ι", "4η 24ι", "4η 24ι", "1δ 4η"])
        // δ's Node is ε's: A is in the seventh of the Delta's 13 Nuclides,
        // whose middle is the Delta's (SPEC 3.0.0).
        XCTAssertEqual(live.upcoming.map(\.threshold.quarter), [.peak, .node, .node, .node, .node])
        XCTAssertEqual(live.upcoming[2].threshold.instant, live.upcoming[3].threshold.instant)
    }

    func testNowReadingNamesTheHelion() throws {
        // SPEC §15.7: vector A is in 34η, Jesse.
        let atA = try XCTUnwrap(NowReading.read(clock, at: a, focus: .helion).live)
        XCTAssertEqual(atA.terms[1], "34η")
        XCTAssertEqual(atA.helionName, "Jesse")
        // What it means, under it (the shim's table until the core has one).
        XCTAssertEqual(atA.helionMeaning, "gift")
        // 42 Helions on, the same Nuclide's 76η: the third Joseph.
        let later = try clock.instant(byStepping: .helion, by: 42, from: a)
        let at76 = try XCTUnwrap(NowReading.read(clock, at: later, focus: .helion).live)
        XCTAssertEqual(at76.terms[0 ... 1], ["ε#7", "76η"])
        XCTAssertEqual(at76.helionName, "Joseph III")
        XCTAssertEqual(at76.helionMeaning, "he will add")
        // The last Helion of the Nuclide, which closes the circle of names:
        // shown as YHWH, in place of the core's Jesus (as on SEQUENCE).
        let last = try clock.instant(byStepping: .helion, by: 43, from: a)
        let at77 = try XCTUnwrap(NowReading.read(clock, at: last, focus: .helion).live)
        XCTAssertEqual(at77.terms[1], "77η")
        XCTAssertEqual(at77.date.helionName, "Jesus")
        XCTAssertEqual(at77.helionName, "YHWH")
        XCTAssertEqual(at77.helionMeaning, "he who is")
        // Then the first of the next.
        let next = try clock.instant(byStepping: .helion, by: 44, from: a)
        let first = try XCTUnwrap(NowReading.read(clock, at: next, focus: .helion).live)
        XCTAssertEqual(first.terms[0 ... 1], ["ε#8", "1η"])
        XCTAssertEqual(first.helionName, "Adam")
        XCTAssertEqual(first.helionMeaning, "man, of the ground")
        // Outside the catalogue there is no reading, so no name.
        XCTAssertNil(NowReading.read(clock, at: Instant(unixSeconds: 40_000_000_000)!, focus: .helion).live)
    }

    func testEveryFocusLevelReads() throws {
        for index in AppModel.focusRange {
            let level = try XCTUnwrap(Level(index))
            let reading = InstrumentReading.read(clock, at: a, focus: level, depth: 3)
            let live = try XCTUnwrap(reading.live, "\(level)")
            XCTAssertEqual(live.nested.count, 3, "\(level)")
            XCTAssertEqual(reading.counters.count, index, "\(level)")
            XCTAssertTrue((1 ... reading.beadCount).contains(reading.beadsLit), "\(level)")
            XCTAssertTrue((0 ..< reading.graduationCount).contains(live.graduationsLit), "\(level)")
            XCTAssertFalse(reading.title.isEmpty)
            XCTAssertNotNil(NowReading.read(clock, at: a, focus: level).live, "\(level)")
        }
    }

    func testOutOfCatalogue() throws {
        let far = Instant(unixSeconds: 40_000_000_000)!
        XCTAssertFalse(clock.contains(far))
        let reading = InstrumentReading.read(clock, at: far, focus: .helion)
        XCTAssertNil(reading.live)
        // The instrument stays engraved: the rings are there, nothing is lit.
        XCTAssertEqual(reading.counters.count, 6)
        XCTAssertTrue(reading.counters.allSatisfy { $0.live == nil })
        XCTAssertEqual(reading.beadsLit, 0)
        let now = NowReading.read(clock, at: far, focus: .helion)
        XCTAssertNil(now.live)
        XCTAssertEqual(now.outOfCatalogue, "OUT OF CATALOGUE · α#1 – α#18")
    }

    func testEarthTexts() throws {
        let utc = try XCTUnwrap(TimeZone(identifier: "UTC"))
        XCTAssertTrue(EarthText.dateLine(a, zone: utc).hasPrefix("THU 8 OCT 2026 · 12:00:00"))
        let reading = NowReading.read(clock, at: a, focus: .helion)
        let earth = NowEarth.read(reading, at: a, zone: utc)
        XCTAssertEqual(earth.countdownTimes, ["12:56:12", "12:05:41"])
        XCTAssertEqual(earth.countdownDurations, ["56 min 12 s", "5 min 41 s"])
        // The Octant began 2026-07-28T15:52:02.605733Z and ends
        // 2027-07-29T01:47:16.949049Z (SPEC §18.4); its slip is 0.19 of it.
        XCTAssertEqual(earth.octantStart, "28 JUL 15:52")
        XCTAssertEqual(earth.octantEnd, "29 JUL 01:47")
        XCTAssertEqual(earth.octantSlip, Fractonica.duration(microseconds: 6_042_202_851_180, maxParts: 2))
        let layer = EarthLayer.read(InstrumentReading.read(clock, at: a, focus: .helion), clock: clock, at: a, zone: utc)
        // Four civil days hang on the Sun's ring: midnights of the 8th to the 11th.
        XCTAssertEqual(layer.sunTicks.compactMap(\.label), ["8", "9", "10", "11"])
    }
}

/// Pure mode says nothing Earthly, also to assistive technology.
final class PureSpeechTests: XCTestCase {
    private let clock = Catalogue.saros141
    private let a = Instant(unixSeconds: 1_791_460_800)!
    /// Fragments that only an Earth translation would contain.
    private let earthly = [":", "UTC", "GMT", "OCT", "THU", "2026", "Earth", "⊕", "%", "Hz"]
    /// A number followed by an Earth unit: `12 s`, `5 min`, `4 h`.
    private let earthUnit = #"[0-9] (s|min|h|d|y|m|nm|Hz)\b"#

    func testPureSpeechCarriesNoEarthText() throws {
        for index in AppModel.focusRange {
            let level = try XCTUnwrap(Level(index))
            let reading = InstrumentReading.read(clock, at: a, focus: level)
            let now = NowReading.read(clock, at: a, focus: level)
            var spoken = [
                InstrumentSpeech.heroLabel(reading),
                InstrumentSpeech.heroValue(reading, outOfCatalogue: now.outOfCatalogue, zone: nil),
                InstrumentSpeech.sunLabel,
                InstrumentSpeech.sunValue(now, zone: nil),
                now.live?.date.text(.full) ?? "",
                now.pentad?.text(.full, withHelion: true) ?? "",
            ]
            for counter in reading.counters {
                spoken.append(InstrumentSpeech.counterLabel(counter))
                spoken.append(InstrumentSpeech.counterValue(counter, outOfCatalogue: now.outOfCatalogue))
            }
            for text in spoken {
                for fragment in earthly {
                    XCTAssertFalse(text.contains(fragment), "\"\(text)\" contains \"\(fragment)\" (focus \(index))")
                }
                XCTAssertNil(text.range(of: earthUnit, options: .regularExpression), "\"\(text)\" (focus \(index))")
            }
        }
    }

    func testEarthSpeechAddsTheTranslation() throws {
        let utc = try XCTUnwrap(TimeZone(identifier: "UTC"))
        let reading = InstrumentReading.read(clock, at: a, focus: .helion)
        let now = NowReading.read(clock, at: a, focus: .helion)
        XCTAssertEqual(InstrumentSpeech.heroLabel(reading), "Helion ring")
        XCTAssertEqual(InstrumentSpeech.heroValue(reading, outOfCatalogue: "", zone: nil), "ε#7 34η, End in 6ι 16λ")
        XCTAssertEqual(InstrumentSpeech.heroValue(reading, outOfCatalogue: "", zone: utc), "ε#7 34η, End in 6ι 16λ, Earth 12:56:12")
        XCTAssertTrue(InstrumentSpeech.sunValue(now, zone: nil).hasSuffix("Pentad II, 2nd Helion, Node in 2η 24ι"))
        XCTAssertEqual(InstrumentSpeech.counterLabel(reading.counters[1]), "Nuclide ring")
        XCTAssertEqual(InstrumentSpeech.counterValue(reading.counters[2], outOfCatalogue: ""), "Delta Difracton, Node")
    }
}
