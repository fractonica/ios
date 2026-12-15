import XCTest
import CoreGraphics
import FractonicaKit
@testable import Fractonica

/// NOW's centre and foot since 2026-12-15: the Earth seen from the Moon at
/// the instrument's centre (the core's rasters, SPEC §19, painted by
/// `GlobeRenderer`), and the Octant (SPEC §18) where the Sun's block was.
final class OctantAndGlobeTests: XCTestCase {
    private let clock = Catalogue.saros141
    /// SPEC vector A: Octant 413 (the 414th), value 144 520 400 136 437,
    /// slip 142 020 545 373 020 (SPEC §18.4).
    private let a = Instant(unixSeconds: 1_791_460_800)!

    // MARK: The Octant on NOW

    func testOctantFiguresAtVectorA() throws {
        let octant = try XCTUnwrap(NowReading.read(clock, at: a, focus: .helion).live?.octant)
        XCTAssertEqual(octant.octant.index, 413)
        XCTAssertEqual(octant.ordinal, "414")
        XCTAssertEqual(octant.phase, "144\u{202F}520")
        XCTAssertEqual(octant.slip, "142\u{202F}020")
        // Digits 1 4 4 5 as one-stroke glyphs: SPEC §18.2's 0 1 2 1• 0• −1• −2 −1.
        XCTAssertEqual(octant.glyphs.map(\.index), [1, 4, 4, 5])
        XCTAssertEqual(octant.glyphs.map(\.value), [1, 0, 0, -1])
        XCTAssertEqual(octant.glyphs.map(\.dotted), [false, true, true, true])
    }

    /// The states of an octal digit drawn as a one-stroke glyph (SPEC §18.2).
    func testOctalGlyphStates() {
        let states = (0 ..< 8).map(ShimCoreGaps.octalGlyph)
        XCTAssertEqual(states.map(\.value), [0, 1, 2, 1, 0, -1, -2, -1])
        XCTAssertEqual(states.map(\.dotted), [false, false, false, true, true, true, false, false])
        XCTAssertEqual(ShimCoreGaps.octalGlyph(8), states[0])
    }

    func testOctalLeadingDigits() throws {
        let value = Int64(try XCTUnwrap(UInt64("144520400136437", radix: 8)))
        XCTAssertEqual(ShimCoreGaps.octalLeading(value, digits: 6), "144\u{202F}520")
        XCTAssertEqual(ShimCoreGaps.octalLeading(value, digits: 1), "1")
        XCTAssertEqual(ShimCoreGaps.octalLeading(value, digits: 15), "144\u{202F}520\u{202F}400\u{202F}136\u{202F}437")
        XCTAssertEqual(ShimCoreGaps.octalLeading(0, digits: 6), "000\u{202F}000")
        XCTAssertEqual(ShimCoreGaps.octalLeading(-value, digits: 3), "\u{2212}144")
    }

    /// The next change of the first six digits is the core's instant of the
    /// next state: the reading there shows the next six digits, a
    /// microsecond before it the same six.
    func testOctantNextChange() throws {
        let six = ShimCoreGaps.octantDigitsWritten
        let next = try XCTUnwrap(ShimCoreGaps.octantNextChange(clock, at: a, digits: six))
        XCTAssertGreaterThan(next, a)
        let before = try clock.octant(at: Instant(microseconds: next.microseconds - 1))
        let after = try clock.octant(at: next)
        let shift = UInt64(3 * (Octant.digitCount - six))
        XCTAssertEqual(before.value >> shift, (try clock.octant(at: a)).value >> shift)
        XCTAssertEqual(after.value >> shift, (before.value >> shift) + 1)
        // A state of the sixth digit lasts about 2.007 minutes (SPEC §18.2).
        XCTAssertLessThanOrEqual(next.microseconds(since: a), 121_000_000)
        // The schedule wakes for it.
        let wake = try XCTUnwrap(ClockSchedule.nextChange(in: clock, after: a, focus: .helion, nestDepth: 2))
        XCTAssertLessThanOrEqual(wake, next)
        // At the last instant nothing comes later.
        XCTAssertNil(ShimCoreGaps.octantNextChange(clock, at: clock.last, digits: six))
    }

    /// The slip as a length of time: slip × Y / 2⁴⁵ (SPEC §18.3), exact in
    /// 128 bits: 69.93 days at vector A.
    func testSlipAsALengthOfTime() {
        XCTAssertEqual(ShimCoreGaps.octantSlipMicroseconds(6_736_749_917_712), 6_042_202_851_180)
        XCTAssertEqual(ShimCoreGaps.octantSlipMicroseconds(-6_736_749_917_712), -6_042_202_851_180)
        XCTAssertEqual(ShimCoreGaps.octantSlipMicroseconds(1 << 45), Octant.yearMicroseconds)
        XCTAssertEqual(ShimCoreGaps.octantSlipMicroseconds(0), 0)
    }

    // MARK: The Earth at the centre

    func testTheThreeViewsTurnRound() {
        XCTAssertEqual(CentreEarth.whole.next, .leftHalf)
        XCTAssertEqual(CentreEarth.leftHalf.next, .rightHalf)
        XCTAssertEqual(CentreEarth.rightHalf.next, .whole)
    }

    /// The picture is the core's raster painted: clear in the corners, the
    /// Earth in the middle, at least four pixels a point; kept for a Flavon.
    func testPictures() throws {
        for picture in CentreEarth.allCases {
            let image = try XCTUnwrap(GlobeRenderer.image(clock, at: a, picture: picture, radius: 37,
                                                          pixelsPerPoint: 3, theme: .astrolabe))
            XCTAssertEqual(image.width, image.height)
            XCTAssertEqual(image.width, Int((GlobeRenderer.box * 37 * GlobeRenderer.minimumPixelsPerPoint).rounded()))
            let pixels = try rgba(image)
            XCTAssertEqual(pixels[0], 0, "a corner is clear")
            let middle = (image.height / 2) * image.width + image.width / 2
            XCTAssertEqual(pixels[middle] & 0xFF, 0xFF, "the middle is the Earth")
        }
        // The same Flavon gives the same picture; the next another.
        let flavon = try clock.cycle(.flavon, at: a)
        let one = GlobeRenderer.image(clock, at: a, picture: .whole, radius: 37, pixelsPerPoint: 3, theme: .astrolabe)
        let same = GlobeRenderer.image(clock, at: flavon.start, picture: .whole, radius: 37, pixelsPerPoint: 3, theme: .astrolabe)
        let next = GlobeRenderer.image(clock, at: flavon.end, picture: .whole, radius: 37, pixelsPerPoint: 3, theme: .astrolabe)
        XCTAssertTrue(one === same)
        XCTAssertFalse(one === next)
    }

    /// Every surface ink has an opaque colour, empty space none; the shadow
    /// darkens what it falls on.
    func testInkColours() {
        let table = GlobeRenderer.colours(Theme.astrolabe.globe)
        XCTAssertEqual(table.count, EarthInk.count)
        XCTAssertEqual(table[Int(EarthInk.space)], 0)
        let sea = Int(EarthInk.earth), land = Int(EarthInk.earth | EarthInk.land)
        XCTAssertEqual(table[sea], Theme.astrolabe.globe.sea << 8 | 0xFF)
        XCTAssertEqual(table[land], Theme.astrolabe.globe.land << 8 | 0xFF)
        let shaded = table[Int(EarthInk.earth | EarthInk.land | EarthInk.penumbra)]
        XCTAssertLessThan(shaded >> 24, table[land] >> 24)
        XCTAssertEqual(table[Int(EarthInk.limb)], Theme.astrolabe.globe.limb << 8 | 0xFF)
    }

    /// On NOW (no name at the centre since 2026-12-15) the Earth fills the
    /// bezel, clear of the threshold ticks, at the instrument's centre.
    /// Under the name (the design's instrument) it stands as tall as the pair
    /// of ternary glyphs did, inside the bezel, under the name.
    func testTheEarthFitsTheCentre() {
        for layout in LayoutClass.allCases {
            let metrics = InstrumentMetrics.standard(layout)
            for focus in AppModel.focusRange.compactMap(Level.init) {
                let geometry = InstrumentGeometry(metrics: metrics, focus: focus)
                XCTAssertEqual(geometry.centrePoint, metrics.center)
                XCTAssertLessThan(geometry.earthRadius, geometry.bezelRadius - metrics.thresholdTickLength,
                                  "\(layout) \(focus)")
                XCTAssertGreaterThan(geometry.earthRadius, geometry.bezelRadius * 0.8 - metrics.thresholdTickLength,
                                     "\(layout) \(focus)")

                let named = InstrumentGeometry(metrics: metrics.withOrrery, focus: focus)
                let offset = named.centrePoint.y - metrics.center.y
                XCTAssertLessThan(named.earthRadius + offset, named.bezelRadius, "\(layout) \(focus)")
                // The name's baseline (5.05 units above the centre) is above the disc.
                XCTAssertLessThan(named.earthRadius - offset, named.glyphUnit * 5.05, "\(layout) \(focus)")
            }
        }
        // Larger than the 37 points of the glyph it replaced on the phone.
        XCTAssertGreaterThan(InstrumentGeometry(metrics: .phone, focus: .helion).earthRadius, 80)
    }

    /// The mirror pair's discs come without their middle line (the owner,
    /// 2026-12-15): the face asks for no axis, which draws it.
    func testTheMirroredEarthHasNoMiddleLine() throws {
        XCTAssertFalse(GlobeRenderer.face.contains(.axis))
        let flavon = try clock.cycle(.flavon, at: a)
        for picture in [CentreEarth.leftHalf, .rightHalf] {
            let image = try XCTUnwrap(GlobeRenderer.image(clock, at: flavon.start, picture: picture, radius: 37,
                                                         pixelsPerPoint: 3, theme: .astrolabe))
            let mirror = Theme.astrolabe.globe.mirror << 8 | 0xFF
            XCTAssertFalse(try rgba(image).contains(mirror), "\(picture)")
        }
    }

    /// Pixels as 0xRRGGBBAA.
    private func rgba(_ image: CGImage) throws -> [UInt32] {
        var bytes = [UInt8](repeating: 0, count: image.width * image.height * 4)
        let space = try XCTUnwrap(CGColorSpace(name: CGColorSpace.sRGB))
        let context = try XCTUnwrap(CGContext(
            data: &bytes, width: image.width, height: image.height, bitsPerComponent: 8, bytesPerRow: 4 * image.width,
            space: space, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
        ))
        context.draw(image, in: CGRect(x: 0, y: 0, width: image.width, height: image.height))
        return stride(from: 0, to: bytes.count, by: 4).map {
            UInt32(bytes[$0]) << 24 | UInt32(bytes[$0 + 1]) << 16 | UInt32(bytes[$0 + 2]) << 8 | UInt32(bytes[$0 + 3])
        }
    }
}
