import XCTest
import CoreGraphics
import FractonicaKit
@testable import Fractonica

/// NUCLIDE: the flower's reading from the core's cycles (its 13 stops the
/// Nuclides of the core's Delta, SPEC 3.0.0; the anchor, filling or
/// clearing and the running bin the shim's), the balanced quinary glyphs the
/// shim draws, the flower's equal bins, and the period the glyph shows.
final class NuclideTests: XCTestCase {
    private let clock = Catalogue.saros141
    /// SPEC vector A: `… δ#2 ε#7 34η 29ι 8λ 8ν`, the seventh Nuclide of its
    /// Delta, the fourth ζ's first Helion.
    private let a = Instant(unixSeconds: 1_791_460_800)!

    // MARK: The reading

    func testTheReadingAtVectorA() throws {
        let reading = NuclideReading.read(clock, at: a)
        let delta = try clock.cycle(.delta, at: a)
        let nuclide = try clock.cycle(.nuclide, at: a)
        // ε#7 is the seventh of the Delta's 13 Nuclides (stop 6); 34η is the
        // first Helion of the fourth ζ; 29ι is the eighth θ's second Preon.
        XCTAssertEqual(reading.stops, 13)
        XCTAssertEqual(reading.stops, nuclide.siblings)
        XCTAssertEqual(reading.stop, 6)
        XCTAssertEqual(reading.stop, nuclide.local)
        XCTAssertEqual(reading.step, 3)
        XCTAssertEqual(reading.steps, 7)
        XCTAssertEqual(reading.region, 0)
        XCTAssertEqual(reading.regions, 11)
        XCTAssertEqual(reading.bin, 29)
        XCTAssertEqual(reading.bins, 36)
        // The fourth ζ clears (the second, fourth and sixth do), from the far end back.
        XCTAssertTrue(reading.clearing)
        XCTAssertEqual(reading.runningBin, 6)
        XCTAssertEqual(reading.wholeRegions, 1 ..< 11)
        // The fourth ζ (step 3): the anchor three times two stops on, round 13.
        XCTAssertEqual(reading.anchor, 12)
        XCTAssertTrue((0 ..< 1).contains(reading.fraction))

        XCTAssertEqual(reading.periods.map(\.letter), ["ε", "ζ", "η", "θ", "ι"])
        XCTAssertEqual(reading.periods.map(\.count), [13, 7, 11, 9, 4])
        XCTAssertEqual(reading.periods.map(\.place), ["7 of 13", "4 of 7", "1 of 11", "8 of 9", "2 of 4"])
        XCTAssertEqual(reading.periods[0].place, nuclide.placeText)
        // Each period's phase is its cycle's: the Delta, the Nuclide, the ζ, the Helion, the θ.
        let zeta = try clock.cycle(Level.nuclide.child!, at: a)
        let helion = try clock.cycle(.helion, at: a)
        let theta = try clock.cycle(Level.helion.child!, at: a)
        XCTAssertEqual(reading.periods[0].phase, delta.phase.value)
        // The Delta's phase is the Nuclides before this one and the running one's phase, of 13.
        XCTAssertEqual(reading.periods[0].phase, (6 + nuclide.phase.value) / 13, accuracy: 1e-9)
        XCTAssertEqual(reading.periods[1].phase, nuclide.phase.value, accuracy: 1e-12)
        XCTAssertEqual(reading.periods[2].phase, zeta.phase.value, accuracy: 1e-12)
        XCTAssertEqual(reading.periods[3].phase, helion.phase.value, accuracy: 1e-12)
        XCTAssertEqual(reading.periods[4].phase, theta.phase.value, accuracy: 1e-12)
        // The Nuclide is 3/7 and a little through: the ζ glyph is in state 20 or 21 of 48.
        XCTAssertEqual(reading.glyphState(period: 1, states: 48), Int(48 * nuclide.phase.value))
        XCTAssertEqual(NuclideRenderer.subtitle(reading), "13 Nuclides of a Delta · 7 ζ · 11 η · 36 ι")
        XCTAssertEqual(NuclideSpeech.figure(reading), "ε 7 of 13, ζ 4 of 7, η 1 of 11, θ 8 of 9, ι 2 of 4, Clearing")
    }

    func testTheReadingThroughANuclide() throws {
        // Every ζ step: the anchor moves two stops, odd steps clear, the reading follows the core.
        let nuclide = try clock.cycle(.nuclide, at: a)
        let zetas = try clock.children(of: nuclide)
        XCTAssertEqual(zetas.count, 7)
        let first = NuclideReading.read(clock, at: zetas[0].start)
        for (step, zeta) in zetas.enumerated() {
            let reading = NuclideReading.read(clock, at: zeta.start)
            XCTAssertEqual(reading.step, step)
            XCTAssertEqual(reading.stop, first.stop)
            XCTAssertEqual(reading.anchor, (first.stop + 2 * step) % 13)
            XCTAssertEqual(reading.clearing, step % 2 == 1)
            XCTAssertEqual(reading.region, 0)
            XCTAssertEqual(reading.bin, 0)
            // A step begins empty when it fills, full when it clears.
            XCTAssertEqual(reading.wholeRegions, reading.clearing ? 1 ..< 11 : 0 ..< 0)
            XCTAssertEqual(reading.runningBin, reading.clearing ? 35 : 0)
        }
        // The next Nuclide is the next stop.
        let next = NuclideReading.read(clock, at: nuclide.end)
        XCTAssertEqual(next.stop, (first.stop + 1) % 13)
        XCTAssertEqual(next.anchor, next.stop)
        XCTAssertEqual(next.periods.first?.place, "8 of 13")
    }

    func testTheStopsAreTheDeltasNuclides() throws {
        // SPEC 3.0.0: a Delta holds 13 Nuclides. The flower's stops are the
        // core's: each Delta's first Nuclide is stop 0, `1 of 13`, at the
        // Delta's start; its last is stop 12, `13 of 13`, ending with it.
        XCTAssertEqual(Level.delta.factor, 13)
        XCTAssertEqual(Level.nuclide.siblings, 13)
        let delta = try clock.cycle(.delta, at: a)
        for index in [delta.index, delta.index + 1] {
            let cycle = try clock.cycle(.delta, index: index)
            let firstNuclide = try XCTUnwrap(cycle.firstDescendantIndex(at: .nuclide))
            let first = try clock.cycle(.nuclide, index: firstNuclide)
            let last = try clock.cycle(.nuclide, index: firstNuclide + 12)
            XCTAssertEqual(first.start, cycle.start)
            XCTAssertEqual(last.end, cycle.end)
            let atFirst = NuclideReading.read(clock, at: first.start)
            XCTAssertEqual(atFirst.stop, 0)
            XCTAssertEqual(atFirst.periods.first?.place, "1 of 13")
            XCTAssertEqual(atFirst.periods.first?.phase ?? 1, 0, accuracy: 1e-9)
            let atLast = NuclideReading.read(clock, at: last.start)
            XCTAssertEqual(atLast.stop, 12)
            XCTAssertEqual(atLast.periods.first?.place, "13 of 13")
            XCTAssertEqual(atLast.periods.first?.phase ?? 0, 12.0 / 13, accuracy: 1e-9)
        }
        // The figure's rule, still the shim's: the anchor two stops on per ζ, round 13.
        XCTAssertEqual((0 ..< 7).map { ShimCoreGaps.anchorStop(stop: 9, step: $0, of: 13) }, [9, 11, 0, 2, 4, 6, 8])
        XCTAssertEqual(ShimCoreGaps.runningBin(0, of: 36, clearing: false), 0)
        XCTAssertEqual(ShimCoreGaps.runningBin(0, of: 36, clearing: true), 35)
        XCTAssertEqual(ShimCoreGaps.glyphState(phase: 0, states: 48), 0)
        XCTAssertEqual(ShimCoreGaps.glyphState(phase: 0.5, states: 48), 24)
        XCTAssertEqual(ShimCoreGaps.glyphState(phase: 0.999_999, states: 48), 47)
        XCTAssertEqual(ShimCoreGaps.glyphState(phase: 1, states: 48), 47)
    }

    // MARK: The quinary glyphs

    func testQuinaryStatesAndDigits() {
        XCTAssertEqual([1, 2, 3].map { ShimCoreGaps.quinaryExtreme(strokes: $0) }, [2, 12, 62])
        XCTAssertEqual([1, 2, 3].map { ShimCoreGaps.quinaryStateCount(strokes: $0) }, [8, 48, 248])
        let states = (0 ..< 48).map { ShimCoreGaps.quinaryState(index: $0, strokes: 2) }
        // Up from 0 to 12, down to −12 (dotted on the way down), up to 0.
        XCTAssertEqual(states.map(\.value), Array(0 ... 12) + Array((-12 ... 11).reversed()) + Array(-11 ... -1))
        XCTAssertEqual(states.filter(\.dotted).map(\.index), Array(13 ..< 36))
        XCTAssertEqual(states[12].derivative, 0)
        XCTAssertEqual(states[36].derivative, 0)
        XCTAssertEqual(states[36].value, -12)
        XCTAssertEqual(ShimCoreGaps.quinaryState(index: 48, strokes: 2), states[0])
        XCTAssertEqual(ShimCoreGaps.quinaryState(index: -1, strokes: 2), states[47])
        // Balanced quinary, least significant first.
        XCTAssertEqual(ShimCoreGaps.quinaryDigits(12, strokes: 2), [2, 2])
        XCTAssertEqual(ShimCoreGaps.quinaryDigits(-12, strokes: 2), [-2, -2])
        XCTAssertEqual(ShimCoreGaps.quinaryDigits(7, strokes: 2), [2, 1])
        XCTAssertEqual(ShimCoreGaps.quinaryDigits(3, strokes: 2), [-2, 1])
        XCTAssertEqual(ShimCoreGaps.quinaryDigits(-1, strokes: 1), [-1])
        for value in -12 ... 12 {
            let digits = ShimCoreGaps.quinaryDigits(value, strokes: 2)
            XCTAssertEqual(digits[0] + 5 * digits[1], value)
        }
    }

    func testQuinaryOutlines() {
        typealias Q = ShimCoreGaps.QuinaryMeasure
        func box(_ value: Int) -> CGRect {
            ShimCoreGaps.quinaryOutline(value: value, dotted: false, strokes: 2).strokes.boundingBoxOfPath
        }
        func near(_ r: CGRect, _ x: CGFloat, _ y: CGFloat, _ w: CGFloat, _ h: CGFloat) -> Bool {
            abs(r.minX - x) < 1e-6 && abs(r.minY - y) < 1e-6 && abs(r.width - w) < 1e-6 && abs(r.height - h) < 1e-6
        }
        // 0: the stem with a bar across it 0.75 in from each end.
        XCTAssertTrue(near(box(0), -1, 0, 2, 5), "\(box(0))")
        // 12 = 2 2: both arcs on the left (plus), each bulging into the glyph.
        XCTAssertTrue(near(box(12), -2, 0, 2, 5), "\(box(12))")
        XCTAssertTrue(near(box(-12), 0, 0, 2, 5), "\(box(-12))")
        // 1 = 1 0: the top arc bulges out, so its end is drawn in by its radius and its crown is level with the top.
        XCTAssertTrue(near(box(1), -2, 0, 3, 5), "\(box(1))")
        // 5 = 0 1: the bottom arc bulges out, down to the bottom.
        XCTAssertTrue(near(box(5), -2, 0, 3, 5), "\(box(5))")
        // Every two-stroke state fits the box, and no two values look alike.
        let paths = (-12 ... 12).map { ShimCoreGaps.quinaryOutline(value: $0, dotted: false, strokes: 2).strokes }
        for (i, path) in paths.enumerated() {
            let inked = path.boundingBoxOfPath.insetBy(dx: -Q.ink / 2, dy: -Q.ink / 2)
            XCTAssertTrue(Q.bounds2.insetBy(dx: -1e-6, dy: -1e-6).contains(inked), "\(i - 12): \(inked)")
            for other in paths[(i + 1)...] { XCTAssertFalse(path == other, "\(i - 12) looks like another value") }
        }
        // The falling half's dot, above the stem.
        let dotted = ShimCoreGaps.quinaryOutline(value: 3, dotted: true, strokes: 2).dot.boundingBoxOfPath
        XCTAssertEqual(dotted.midY, Q.dotY, accuracy: 1e-9)
        XCTAssertEqual(dotted.width, 2 * Q.dotRadius, accuracy: 1e-9)
        XCTAssertTrue(ShimCoreGaps.quinaryOutline(value: 3, dotted: false, strokes: 2).dot.isEmpty)
        XCTAssertEqual(Q.bounds2.minY, Q.dotY - Q.dotRadius, accuracy: 1e-9)
        XCTAssertEqual(Q.bounds2.maxY, Q.stem + Q.ink / 2, accuracy: 1e-9)
    }

    // MARK: The flower

    func testTheFlowersBinsAreEqual() {
        let flower = NuclideRenderer.flower
        XCTAssertEqual(flower.petals, 13)
        XCTAssertEqual(flower.bins, 36)
        XCTAssertEqual(flower.radius, 1 / cos(.pi / 13) + tan(.pi / 13), accuracy: 1e-12)
        XCTAssertEqual((0 ..< 11).map { flower.cell(ofRegion: $0) }, Array((1 ... 11).reversed()))
        for cell in [1, 6, 11] {
            let whole = NuclideFlower.area(flower.part(cell: cell, from: 0, to: 36))
            XCTAssertEqual(whole, NuclideFlower.area(NuclideFlower.band(13, cell, from: 0, to: NuclideFlower.fullWay(13))),
                           accuracy: 1e-12)
            for bin in 0 ..< 36 {
                XCTAssertEqual(NuclideFlower.area(flower.part(cell: cell, from: bin, to: bin + 1)), whole / 36,
                               accuracy: whole * 1e-9, "cell \(cell) bin \(bin)")
            }
            // The ways rise from the anchor to the petal's tip, crossing the rim on the way.
            let ways = (0 ... 36).map { flower.way(cell: cell, bin: $0) }
            XCTAssertEqual(ways, ways.sorted())
            XCTAssertEqual(ways.last ?? 0, NuclideFlower.fullWay(13), accuracy: 1e-12)
            XCTAssertTrue(ways.contains { $0 < 1 } && ways.contains { $0 > 1 })
        }
        // The regions together: every cell's whole area.
        let all = NuclideFlower.area(NuclideFlower.whole(13, first: 1, last: 11))
        let sum = (1 ... 11).reduce(0.0) { $0 + NuclideFlower.area(flower.part(cell: $1, from: 0, to: 36)) }
        XCTAssertEqual(all, sum, accuracy: 1e-9)
    }

    func testTheRingOfStops() {
        let g = NuclideGeometry.phone
        // Stop 0 at the top, then clockwise.
        XCTAssertEqual(g.stop(0, of: 13).x, g.center.x, accuracy: 1e-9)
        XCTAssertEqual(g.stop(0, of: 13).y, g.center.y - g.ring, accuracy: 1e-9)
        XCTAssertGreaterThan(g.stop(1, of: 13).x, g.center.x)
        // The flower turned to its anchor: the anchor point lands on the anchor's stop, at the flower's scale.
        let flower = NuclideRenderer.flower
        for anchor in 0 ..< 13 {
            let t = g.flowerTransform(anchor: anchor, of: 13, flowerRadius: flower.radius)
            let tip = CGPoint(x: 0, y: -1).applying(t)
            let stop = g.stop(anchor, of: 13, distance: g.flowerScale(flowerRadius: flower.radius) - g.ring)
            XCTAssertEqual(tip.x, stop.x, accuracy: 1e-9)
            XCTAssertEqual(tip.y, stop.y, accuracy: 1e-9)
        }
        // Everything on the phone stays inside the design, above the sigils.
        for geometry in [NuclideGeometry.phone, .desktop] {
            let size = geometry.layout.designSize
            let reach = geometry.ring + geometry.numeralDistance + 4 * geometry.numeralUnit
            XCTAssertGreaterThan(geometry.center.x - reach, geometry.layout == .desktop ? 88 : 0)
            XCTAssertLessThan(geometry.center.x + reach, size.width)
            XCTAssertGreaterThan(geometry.center.y - reach, geometry.titleY + 14)
            XCTAssertLessThan(geometry.rowFrame(NuclideReading.periodCount).maxY, geometry.layout == .phone ? 760 : size.height)
        }
    }

    // MARK: The model

    @MainActor
    func testPickingThePeriod() {
        var arguments = LaunchArguments(["x", "--t", "1791460800", "--screen", "nuclide"])
        XCTAssertEqual(arguments.screen, .nuclide)
        arguments.layout = .phone
        let model = AppModel(arguments: arguments)
        XCTAssertEqual(model.screen, .nuclide)
        XCTAssertEqual(model.nuclidePeriod, 0)
        model.step(by: 1)
        XCTAssertEqual(model.nuclidePeriod, 1)
        model.step(by: 10)
        XCTAssertEqual(model.nuclidePeriod, 4)
        model.step(by: -10)
        XCTAssertEqual(model.nuclidePeriod, 0)
        // The focus and the rung of interest stay where they were.
        XCTAssertEqual(model.focus, .helion)
        XCTAssertEqual(model.lensLevel, .helion)
        let reading = NuclideReading.read(model.clock, at: model.instant)
        XCTAssertTrue(NuclideSpeech.glyph(reading, period: 1).hasPrefix("ζ 7, "))
        XCTAssertTrue(NuclideRenderer.caption(reading, period: 4).hasPrefix("ι 4 · "))
        // Seven sigils on the phone (HUB opens from JOURNAL's head), inside
        // the design and clear of each other.
        let places = ChromePlaces(layout: .phone)
        let frames = places.sigils.map { places.hitFrame(of: $0) }
        XCTAssertEqual(frames.count, 7)
        XCTAssertGreaterThanOrEqual(frames.first?.minX ?? -1, 0)
        XCTAssertLessThanOrEqual(frames.last?.maxX ?? 999, 393)
        for (left, right) in zip(frames, frames.dropFirst()) { XCTAssertLessThanOrEqual(left.maxX, right.minX) }
        XCTAssertTrue(frames.allSatisfy { $0.width * 0.88 >= 44 })
    }
    // MARK: The other figure: the Earth's path in the Moon's frame

    /// At A the path is the core's over ε#7, four points a Helion, half run
    /// (ζ 4 of 7, its first Helion), and the Earth is in cell 21 (SPEC §19.3).
    func testTheEarthsPathOverTheNuclide() throws {
        let sky = try XCTUnwrap(NuclideSky.read(clock, at: a))
        let nuclide = try clock.cycle(.nuclide, at: a)
        XCTAssertEqual(sky.path.count, 4 * 77 + 1)
        XCTAssertEqual(sky.pointsPerHelion, 4)
        XCTAssertEqual(sky.pointsPerStep, 44)
        XCTAssertEqual(sky.path, try MoonView.path(from: nuclide.start, to: nuclide.end, steps: 308))
        XCTAssertEqual(sky.elapsed, nuclide.phase.value)
        // 33 of 77 Helions done: points 0 ... 132 passed, 133 to come.
        XCTAssertEqual(sky.lastPassed, Int((nuclide.phase.value * 308).rounded(.down)))
        XCTAssertEqual(sky.lastPassed / 4, 33)
        let view = try MoonView(at: a)
        XCTAssertEqual(sky.now, view.point)
        XCTAssertEqual(sky.cell, MoonCell(column: 1, row: 2, index: 0o21))
        XCTAssertEqual(NuclideSkyRenderer.cellText(sky.cell), "21")
        XCTAssertEqual(NuclideSkyRenderer.subtitle(sky), "The Earth from the Moon · cell 21")
        XCTAssertEqual(NuclideSpeech.sky(sky), "The Earth from the Moon, cell 21, its path over the Nuclide")
        // At the Nuclide's first instant nothing is passed but its start.
        XCTAssertEqual(try XCTUnwrap(NuclideSky.read(clock, at: nuclide.start)).lastPassed, 0)
    }

    /// The frame as the Moon's sky is drawn (SPEC §19.1): lunar north up,
    /// the Moon's east on the left; a cell's square holds the points of that
    /// cell, and the Earth at A is drawn inside its own.
    func testTheFrameOnTheScreen() throws {
        for g in [NuclideGeometry.phone, .desktop] {
            let frame = g.skyFrame
            XCTAssertEqual(g.skyPoint(Libration(l: 0, b: 0)), g.center)
            let northEast = g.skyPoint(Libration(l: MoonFrame.half, b: MoonFrame.half))
            XCTAssertEqual(northEast.x, frame.minX, accuracy: 0.001)
            XCTAssertEqual(northEast.y, frame.minY, accuracy: 0.001)
            XCTAssertEqual(g.skyCellRect(column: 0, row: 0).origin, frame.origin)
            XCTAssertEqual(g.skyCellRect(column: 7, row: 7).maxX, frame.maxX, accuracy: 0.001)
            let sky = try XCTUnwrap(NuclideSky.read(clock, at: a))
            XCTAssertTrue(g.skyCellRect(column: sky.cell.column, row: sky.cell.row).contains(g.skyPoint(sky.now)))
            // The Earth at its size is smaller than a cell; the frame and its
            // digits stay inside the flower's frame.
            XCTAssertLessThan(2 * NuclideSkyRenderer.earthRadius(sky, geometry: g), g.skyCell)
            XCTAssertTrue(g.flowerFrame.contains(frame))
            XCTAssertLessThan(g.columnDigitsY, g.flowerFrame.maxY)
            XCTAssertLessThan(g.rowDigitsX + 10, g.flowerFrame.maxX)
            // Clear of the reading's tappable lines and of the glyph.
            for line in 0 ..< NuclideReading.periodCount {
                XCTAssertFalse(g.flowerFrame.intersects(g.rowFrame(line)), "\(g.layout) line \(line)")
            }
            XCTAssertFalse(g.flowerFrame.intersects(g.glyphFrame), "\(g.layout)")
        }
    }

    /// A tap on the figure turns to the other one; a launch can pin it.
    @MainActor
    func testTurningTheFigure() {
        let model = AppModel(arguments: LaunchArguments(["Fractonica", "--t", "1791460800"]))
        XCTAssertEqual(model.nuclideFigure, .flower)
        model.toggleNuclideFigure()
        XCTAssertEqual(model.nuclideFigure, .earth)
        model.toggleNuclideFigure()
        XCTAssertEqual(model.nuclideFigure, .flower)
        let pinned = AppModel(arguments: LaunchArguments(["Fractonica", "--t", "1791460800", "--figure", "earth"]))
        XCTAssertEqual(pinned.nuclideFigure, .earth)
        XCTAssertEqual(NuclideSpeech.figureHint(.flower), "Shows the Earth's path seen from the Moon")
    }
}
