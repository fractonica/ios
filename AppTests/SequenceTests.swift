import XCTest
import FractonicaKit
@testable import Fractonica

/// SEQUENCE: the names of a Nuclide's Helions (SPEC §15.7) as the core gives
/// them, gathered in its ζ cycles, going round without end; where the wheel
/// and the dial put them; and that pure mode says nothing Earthly.
final class SequenceTests: XCTestCase {
    private let clock = Catalogue.saros141
    /// SPEC vector A: `… ε#7 34η …`, Jesse.
    private let a = Instant(unixSeconds: 1_791_460_800)!
    private var utc: TimeZone { TimeZone(identifier: "UTC")! }

    // MARK: The reading

    func testTheSequenceAtVectorA() throws {
        let reading = SequenceReading.read(clock, at: a)
        XCTAssertEqual(reading.entries.count, 77)
        XCTAssertEqual(reading.entries.map(\.number), Array(1 ... 77))
        XCTAssertEqual(reading.groupLetter, "ζ")
        // Every name is the core's, in order: Adam first, Jesus last; every
        // one has its meaning (the closing entry the meaning of the name it
        // is shown by).
        for entry in reading.entries {
            XCTAssertEqual(entry.name, Fractonica.helionName(entry.number))
            XCTAssertEqual(entry.term, "\(entry.number)η")
            XCTAssertEqual(entry.meaning, entry.isClosing
                           ? ShimCoreGaps.closingMeaning : ShimCoreGaps.helionMeaning(entry.number))
        }
        XCTAssertEqual(reading.entries[0].meaning, "man, of the ground")
        XCTAssertEqual(reading.entries[33].meaning, "gift")
        XCTAssertEqual(reading.entries.first?.name, "Adam")
        XCTAssertEqual(reading.entries.last?.name, "Jesus")

        // The running Helion is 34η, Jesse: the first of the fourth ζ.
        let running = try XCTUnwrap(reading.running)
        let jesse = reading.entries[running]
        XCTAssertEqual(jesse.name, "Jesse")
        XCTAssertEqual(jesse.place, "1 of 11")
        XCTAssertEqual(jesse.groupPlace, "4 of 7")
        XCTAssertTrue(jesse.opensGroup)
        XCTAssertTrue(jesse.start <= a && a < jesse.end)

        // Seven ζ of eleven, each opened by its first Helion.
        XCTAssertEqual(Set(reading.entries.map(\.group)), Set(0 ..< 7))
        for group in 0 ..< 7 {
            let members = reading.entries.filter { $0.group == group }
            XCTAssertEqual(members.count, 11)
            XCTAssertEqual(members.map(\.local), Array(0 ..< 11))
            XCTAssertTrue(members.allSatisfy { $0.siblings == 11 && $0.groupPlace == "\(group + 1) of 7" })
            XCTAssertEqual(members.filter(\.opensGroup).count, 1)
        }

        // One entry closes the circle: the 77th, Jesus, shown as YHWH.
        XCTAssertEqual(reading.entries.filter(\.isClosing).count, 1)
        XCTAssertEqual(reading.entries.last?.closing, "YHWH")
        XCTAssertEqual(reading.entries.last?.meaning, "he who is")
        XCTAssertEqual(reading.entries.last?.place, "11 of 11")
        XCTAssertEqual(reading.entries.last?.groupPlace, "7 of 7")
        XCTAssertEqual(SequenceRenderer.subtitle(reading), "Adam to YHWH · Luke 3.23–38")
        XCTAssertEqual(SequenceRenderer.displayName(reading.entries[76]), "YHWH")
        XCTAssertEqual(SequenceRenderer.displayName(reading.entries[33]), "Jesse")
        XCTAssertEqual(SequenceRenderer.subtitle(.empty), "")
    }

    /// Round the circle from the running Helion, each name runs right after
    /// the one before it: the names before the running one, in the next
    /// Nuclide.
    func testTheTimesGoForwardRoundTheCircle() throws {
        let starts = [
            a,
            try clock.instant(byStepping: .helion, by: 43, from: a), // 77η, Jesus
            try clock.instant(byStepping: .helion, by: 44, from: a), // 1η, Adam
        ]
        let names = ["Jesse", "Jesus", "Adam"]
        for (instant, name) in zip(starts, names) {
            let reading = SequenceReading.read(clock, at: instant)
            XCTAssertEqual(reading.entries.count, 77, name)
            let running = try XCTUnwrap(reading.running, name)
            XCTAssertEqual(reading.entries[running].name, name)
            XCTAssertTrue(reading.entries[running].start <= instant && instant < reading.entries[running].end, name)
            for step in 1 ..< 77 {
                let previous = reading.entries[(running + step - 1) % 77]
                let entry = reading.entries[(running + step) % 77]
                XCTAssertEqual(entry.start, previous.end, "\(name): \(previous.name) → \(entry.name)")
            }
        }
    }

    func testTheCircleHasNoEnds() throws {
        let reading = SequenceReading.read(clock, at: a)
        XCTAssertEqual(reading.entryIndex(at: 0), 0)
        XCTAssertEqual(reading.entryIndex(at: 76), 76)
        XCTAssertEqual(reading.entryIndex(at: 77), 0)
        XCTAssertEqual(reading.entryIndex(at: 155), 1)
        XCTAssertEqual(reading.entryIndex(at: -1), 76)
        XCTAssertEqual(reading.entryIndex(at: -77), 0)
        XCTAssertEqual(reading.entryIndex(at: -78), 76)
        XCTAssertNil(SequenceReading.empty.entryIndex(at: 0))
    }

    func testOutsideTheCatalogueTheNamesStayAndNoneRuns() throws {
        let far = Instant(unixSeconds: 40_000_000_000)!
        XCTAssertFalse(clock.contains(far))
        let reading = SequenceReading.read(clock, at: far)
        XCTAssertEqual(reading.entries.count, 77)
        XCTAssertNil(reading.running)
        XCTAssertEqual(reading.entries.last?.closing, "YHWH")
    }

    /// The shim's meanings: one for each of the 77 names, none outside them.
    func testEveryNameHasAMeaning() {
        XCTAssertEqual(ShimCoreGaps.helionMeanings.count, 77)
        for number in 1 ... 77 {
            let meaning = ShimCoreGaps.helionMeaning(number)
            XCTAssertFalse(meaning?.isEmpty ?? true, "\(number)")
            XCTAssertEqual(meaning, meaning?.trimmingCharacters(in: .whitespaces), "\(number)")
        }
        for number in [0, 78, -1, 255] {
            XCTAssertNil(ShimCoreGaps.helionMeaning(number), "\(number)")
        }
        XCTAssertEqual(ShimCoreGaps.helionMeaning(21), "father of many") // Abraham
        XCTAssertEqual(ShimCoreGaps.helionMeaning(77), "YHWH saves") // Jesus
        // Only the last of the core's names closes the circle; it is shown
        // as YHWH, and its meaning is that name's.
        XCTAssertEqual((-1 ... 80).filter(ShimCoreGaps.isClosing), [77])
        XCTAssertEqual(ShimCoreGaps.shownMeaning(77), "he who is")
        XCTAssertEqual(ShimCoreGaps.shownMeaning(34), "gift")
        XCTAssertNil(ShimCoreGaps.shownMeaning(78))
    }

    // MARK: Speech

    func testSpeech() throws {
        let reading = SequenceReading.read(clock, at: a)
        let running = try XCTUnwrap(reading.running)
        XCTAssertEqual(SequenceSpeech.label, "Helion")
        XCTAssertEqual(SequenceSpeech.value(reading, at: running, zone: nil), "34η, Jesse, gift, 1 of 11, ζ 4 of 7, Now")
        // The closing entry, reached either way round.
        XCTAssertEqual(SequenceSpeech.value(reading, at: -1, zone: nil), "77η, YHWH, he who is, 11 of 11, ζ 7 of 7")
        XCTAssertEqual(SequenceSpeech.value(reading, at: 76 + 77, zone: nil), SequenceSpeech.value(reading, at: -1, zone: nil))
        XCTAssertEqual(SequenceSpeech.value(reading, at: 77, zone: nil), "1η, Adam, man, of the ground, 1 of 11, ζ 1 of 7")
        // Earth mode adds when the Helion runs.
        let earth = SequenceSpeech.value(reading, at: running, zone: utc)
        let day = EarthText.dayClock(reading.entries[running].start, zone: utc, seconds: false)
        XCTAssertEqual(earth, "34η, Jesse, gift, 1 of 11, ζ 4 of 7, Now, Earth \(day)")
        XCTAssertTrue(day.contains("OCT"), day)
        XCTAssertEqual(SequenceSpeech.value(.empty, at: 0, zone: utc), "")
    }

    func testPureSequenceCarriesNoEarthText() throws {
        var texts: [String] = []
        for instant in [a, Instant(unixSeconds: 40_000_000_000)!] {
            let reading = SequenceReading.read(clock, at: instant)
            texts += [reading.groupLetter, SequenceRenderer.subtitle(reading)]
            for (index, entry) in reading.entries.enumerated() {
                texts += [entry.term, entry.name, entry.closing ?? "", entry.meaning, entry.place, entry.groupPlace,
                          SequenceRenderer.displayName(entry), SequenceSpeech.value(reading, at: index, zone: nil)]
            }
        }
        XCTAssertGreaterThan(texts.count, 1000)
        for text in texts {
            for fragment in earthly {
                XCTAssertFalse(text.contains(fragment), "\"\(text)\" contains \"\(fragment)\"")
            }
            XCTAssertNil(text.range(of: earthUnit, options: .regularExpression), "\"\(text)\"")
        }
    }

    private let earthly = [":", "UTC", "GMT", "OCT", "2026", "Earth", "⊕", "%", "Hz"]
    private let earthUnit = #"[0-9] ?(s|ms|min|h|d|y|m|nm|µm|mm|km|Mm|Gm|Tm|Pm|Hz)\b"#

    // MARK: Geometry

    func testTheWheelTurnsLikeTheLadders() {
        for geometry in [SequenceGeometry.phone, .desktop] {
            XCTAssertEqual(geometry.wheel, geometry.layout == .desktop ? LadderGeometry.desktop : .phone)
            // The middle row is the place the wheel is turned to, on any lap.
            for position in [0.0, 33, 76, -1, 160] {
                let rows = geometry.rows(at: position)
                XCTAssertEqual(rows.count, 2 * geometry.wheel.span + 1, "\(position)")
                XCTAssertEqual(geometry.place(atY: geometry.wheel.focusY, position: position), Int(position))
                XCTAssertTrue(rows.contains { $0.place == Int(position) && $0.offset == 0 })
            }
            // The rows' hit frame stops short of the dial; the dial's own is clear of the rows.
            if let dial = geometry.dial {
                XCTAssertLessThanOrEqual(geometry.wheelHitFrame.maxX, dial.hitFrame.minX + 1)
            }
        }
    }

    func testTheDialAndTheSpineFindTheirEntries() throws {
        let dial = try XCTUnwrap(SequenceGeometry.desktop.dial)
        XCTAssertNil(SequenceGeometry.phone.dial)
        // The seam between the last entry and the first is at the top.
        XCTAssertEqual(dial.angle(-0.5, count: 77), -.pi / 2, accuracy: 1e-9)
        XCTAssertEqual(dial.angle(76.5, count: 77), 3 * .pi / 2, accuracy: 1e-9)
        for index in 0 ..< 77 {
            let point = dial.point(dial.angle(Double(index), count: 77), radius: dial.radius)
            XCTAssertEqual(dial.index(toward: point, count: 77), Double(index), accuracy: 1e-6)
            XCTAssertEqual(SequenceGeometry.phone.spineIndex(atY: SequenceGeometry.phone.spineY(Double(index), count: 77), count: 77),
                           Double(index), accuracy: 1e-6)
        }
        // Past the spine's ends, the end entries.
        XCTAssertEqual(SequenceGeometry.phone.spineIndex(atY: -1000, count: 77), 0)
        XCTAssertEqual(SequenceGeometry.phone.spineIndex(atY: 5000, count: 77), 76)
    }

    // MARK: The model

    @MainActor
    func testTurningTheSequence() throws {
        var arguments = LaunchArguments(["x", "--t", "1791460800", "--screen", "sequence"])
        XCTAssertEqual(arguments.screen, .sequence)
        arguments.layout = .phone
        let model = AppModel(arguments: arguments)
        XCTAssertEqual(model.screen, .sequence)
        // Nothing to turn until the screen has placed the wheel.
        model.step(by: 1)
        XCTAssertNil(model.sequenceEntry)
        model.sequenceEntry = 33
        model.step(by: 1)
        XCTAssertEqual(model.sequenceEntry, 34)
        // It goes on past either end; the reading takes it round.
        model.step(by: -40)
        XCTAssertEqual(model.sequenceEntry, -6)
        XCTAssertEqual(SequenceReading.read(model.clock, at: model.instant).entryIndex(at: -6), 71)
        // The focus and the rung of interest stay where they were.
        XCTAssertEqual(model.focus, .helion)
        XCTAssertEqual(model.lensLevel, .helion)
    }
}
