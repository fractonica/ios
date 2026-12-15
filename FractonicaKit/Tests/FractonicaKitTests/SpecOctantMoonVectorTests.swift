import FractonicaKit
import XCTest

/// SPEC.md §18.4 (the Octant) and §19.3 (the Earth from the Moon), typed in
/// literally and read through the kit, and the kit's raster wrappers.
final class SpecOctantMoonVectorTests: XCTestCase {
    /// A value of fifteen octal digits as SPEC prints it.
    private func octal(_ text: String) -> UInt64 {
        UInt64(text, radix: 8)!
    }

    // MARK: §18 Octant

    func testOctantAtVectorA() throws {
        let octant = try clock.octant(at: Vector.a)
        XCTAssertEqual(octant.index, 413)
        XCTAssertEqual(octant.value, octal("144520400136437"))
        XCTAssertEqual(octant.slip, Int64(octal("142020545373020")))
        XCTAssertEqual(octant.slip, 6_736_749_917_712)
        XCTAssertEqual(octant.start.microseconds, 1_785_253_922_605_733)
        XCTAssertEqual(octant.end?.microseconds, 1_816_825_636_949_049)
        // Digit 1 counts eighths of the Octant, digit 15 the υ cycles.
        XCTAssertEqual((1 ... 15).map(octant.digit), [1, 4, 4, 5, 2, 0, 4, 0, 0, 1, 3, 6, 4, 3, 7])
        XCTAssertEqual(octant.digit(0), 0)
        XCTAssertEqual(octant.digit(16), 0)
        XCTAssertEqual(Octant.digit(1, of: UInt64(octant.slip)), 1)
    }

    func testOctantAtVectorBAndTheEdges() throws {
        let b = try clock.octant(at: Vector.b)
        XCTAssertEqual(b.index, 386)
        XCTAssertEqual(b.value, octal("340705012465125"))
        XCTAssertEqual(b.slip, 6_295_521_295_900)
        XCTAssertEqual(b.start.microseconds, 932_817_613_829_541)

        let first = try clock.octant(at: clock.first)
        XCTAssertEqual(first.index, 0)
        XCTAssertEqual(first.value, 0)
        XCTAssertEqual(first.slip, 0)
        XCTAssertEqual(first.end?.microseconds, -11_222_224_035_096_129)

        // The catalogue ends inside the 1244th Octant: it has no end.
        let last = try clock.octant(at: clock.last)
        XCTAssertEqual(last.index, 1243)
        XCTAssertEqual(last.value, octal("373123315521142"))
        XCTAssertNil(last.end)

        let byIndex = try clock.octant(index: 413)
        XCTAssertEqual(byIndex.value, 0)
        XCTAssertEqual(byIndex.start.microseconds, 1_785_253_922_605_733)
        XCTAssertThrowsError(try clock.octant(index: 1244))
        XCTAssertThrowsError(try clock.octant(at: Instant(microseconds: clock.first.microseconds - 1)))

        XCTAssertEqual(Octant.level.index, 19)
        XCTAssertEqual(Octant.digitCount, 15)
        XCTAssertEqual(Octant.bits, 45)
        XCTAssertEqual(Octant.yearMicroseconds, 31_556_925_216_000)
    }

    /// SPEC §18.2: fifteen digits in fives of three, U+202F between them.
    func testOctalText() throws {
        let value = Int64(octal("302421515004700"))
        XCTAssertEqual(try Fractonica.octal(value, digits: 15), "302\u{202F}421\u{202F}515\u{202F}004\u{202F}700")
        XCTAssertEqual(try Fractonica.octal(value, digits: 15, grouped: false), "302421515004700")
        XCTAssertEqual(try Fractonica.octal(0o144520, digits: 6), "144\u{202F}520")
        XCTAssertEqual(try Fractonica.octal(5, digits: 3), "005")
        XCTAssertEqual(try Fractonica.octal(-8, digits: 1, grouped: false), "\u{2212}10")
        XCTAssertThrowsError(try Fractonica.octal(1, digits: 0))
        XCTAssertThrowsError(try Fractonica.octal(1, digits: 23))
    }

    // MARK: §19 The Earth from the Moon

    func testLibrationVectors() throws {
        let cases: [(Instant, Float, Float, Int)] = [
            (clock.first, -4.0329, -1.8020, 0o45),
            (Vector.b, 5.5654, -6.7730, 0o71),
            (Vector.a, 4.7408, 2.2964, 0o21),
            (Vector.c, -2.3293, -4.2179, 0o65),
        ]
        for (instant, l, b, cell) in cases {
            let view = try MoonView(at: instant)
            XCTAssertEqual(view.libration.l, l, accuracy: 0.01, "\(instant)")
            XCTAssertEqual(view.libration.b, b, accuracy: 0.01, "\(instant)")
            XCTAssertEqual(view.cell, cell, "\(instant)")
            XCTAssertEqual(view.cell, 8 * view.row + view.column)
            XCTAssertEqual(view.instant, instant)
        }
    }

    func testViewRange() {
        // After 3000-01-01 the model has no Delta T (SPEC §19.2): 3000-01-02.
        XCTAssertThrowsError(try MoonView(at: Instant(unixSeconds: 32_503_766_400)!))
        XCTAssertThrowsError(try MoonView(at: Vector.a, siteLatitude: 91))
    }

    /// A picture is inks: the disc in the middle, space in the corners, the
    /// limb between; a band is exactly those rows of the whole picture.
    func testEarthRaster() throws {
        let view = try MoonView(at: Vector.a)
        let side = 112
        let style = EarthStyle(draw: [.land, .night, .shadow, .limb], radius: Float(side) / 2.24, line: 2)
        let whole = try view.rasterEarth(width: side, height: side, style: style)
        XCTAssertEqual(whole.count, side * side)
        XCTAssertEqual(whole[0], EarthInk.space)
        XCTAssertNotEqual(whole[(side / 2) * side + side / 2] & EarthInk.earth, 0)
        XCTAssertTrue(whole.contains(EarthInk.limb))
        XCTAssertTrue(whole.allSatisfy { Int($0) < EarthInk.count })

        let band = try view.rasterEarth(width: side, height: side, rows: 40 ..< 60, style: style)
        XCTAssertEqual(band, Array(whole[40 * side ..< 60 * side]))

        XCTAssertThrowsError(try view.rasterEarth(width: side, height: side, rows: 100 ..< 120, style: style))
        XCTAssertThrowsError(try view.rasterEarth(width: 0, height: side, style: style))
    }

    /// The mirror pair: each disc fills one square half of a picture twice
    /// as tall as it is wide when its radius is the width over 2.24; each
    /// disc is symmetric about the middle line.
    func testMirrorRaster() throws {
        let view = try MoonView(at: Vector.a)
        let side = 112
        let style = EarthStyle(draw: [.land, .night, .limb], radius: Float(side) / 2.24)
        let pair = try view.rasterMirror(width: side, height: 2 * side, style: style)
        let upper = try view.rasterMirror(width: side, height: 2 * side, rows: 0 ..< side, style: style)
        let lower = try view.rasterMirror(width: side, height: 2 * side, rows: side ..< 2 * side, style: style)
        XCTAssertEqual(upper + lower, pair)
        for half in [upper, lower] {
            XCTAssertNotEqual(half[(side / 2) * side + side / 2] & EarthInk.earth, 0)
            XCTAssertEqual(half[0], EarthInk.space)
            for row in stride(from: 0, to: side, by: 7) {
                for column in 0 ..< side / 2 {
                    XCTAssertEqual(half[row * side + column], half[row * side + side - 1 - column])
                }
            }
        }
        // The middle line comes only with the axis (fractonica.h, frc_raster_mirror).
        XCTAssertFalse(pair.contains(EarthInk.mirror))
        var axis = style
        axis.draw.insert(.axis)
        XCTAssertTrue(try view.rasterMirror(width: side, height: 2 * side, style: axis).contains(EarthInk.mirror))
    }

    /// SPEC §19.1: the frame's measures, and the cell of a libration is the
    /// view's.
    func testFrameAndCells() throws {
        XCTAssertEqual(MoonFrame.cells, 8)
        XCTAssertEqual(MoonFrame.half, 8.25)
        XCTAssertEqual(MoonFrame.cellDegrees, 2.0625)
        for instant in [clock.first, Vector.a, Vector.b, Vector.c] {
            let view = try MoonView(at: instant)
            let cell = view.point.cell
            XCTAssertEqual(cell, MoonCell(column: view.column, row: view.row, index: view.cell), "\(instant)")
        }
        // Outside the frame: the nearest edge cell (row 0 north, column 0 east).
        XCTAssertEqual(Libration(l: 20, b: 20).cell, MoonCell(column: 0, row: 0, index: 0))
        XCTAssertEqual(Libration(l: -20, b: -20).cell, MoonCell(column: 7, row: 7, index: 0o77))
    }

    /// A Nuclide's path (`frc_moon_path`): 309 points, 4 a Helion, from the
    /// view at its start to the view at its end.
    func testNuclidePath() throws {
        let nuclide = try clock.cycle(.nuclide, at: Vector.a)
        let path = try MoonView.path(from: nuclide.start, to: nuclide.end, steps: 308)
        XCTAssertEqual(path.count, 309)
        for (point, instant) in [(path[0], nuclide.start), (path[308], nuclide.end)] {
            let view = try MoonView(at: instant)
            XCTAssertEqual(point.l, view.libration.l, accuracy: 1e-4)
            XCTAssertEqual(point.b, view.libration.b, accuracy: 1e-4)
        }
        XCTAssertTrue(path.allSatisfy { abs($0.l) <= MoonFrame.half && abs($0.b) <= MoonFrame.half })
        XCTAssertThrowsError(try MoonView.path(from: nuclide.start, to: nuclide.end, steps: 0))
        XCTAssertThrowsError(try MoonView.path(from: nuclide.start, to: nuclide.end, steps: 70_000))
        XCTAssertThrowsError(try MoonView.path(from: nuclide.end, to: nuclide.start, steps: 8))
    }
}
