import CoreGraphics
import FractonicaKit

/// Where everything on the NUCLIDE screen is: the flower and its ring of
/// stops, the reading (a line per period, then filling or clearing) and the
/// phase glyph of the period picked. The phone stacks them in its column;
/// the desktop puts the flower right of the rail and the glyph and the
/// reading in a column of their own.
struct NuclideGeometry: Equatable, Sendable {
    let layout: LayoutClass
    /// The title's left edge and baseline.
    let titleX: CGFloat
    let titleY: CGFloat
    /// The flower's centre, and the ring of stops round its petals.
    let center: CGPoint
    let ring: CGFloat
    /// The marks' scale: 1 at the lab's base size.
    let unit: CGFloat
    /// The reading: the letters' centre, where the places start, the first
    /// line's baseline and the pitch.
    let letterX: CGFloat
    let placeX: CGFloat
    let readingY: CGFloat
    let pitch: CGFloat
    /// The tappable band of a line: its left edge and width.
    let rowX: CGFloat
    let rowWidth: CGFloat
    /// The phase glyph: the middle of its stem's top end, design points per
    /// glyph unit, and its caption's baseline.
    let glyphTop: CGPoint
    let glyphUnit: CGFloat
    let captionY: CGFloat

    static let phone = NuclideGeometry(
        layout: .phone, titleX: 20, titleY: 85, center: CGPoint(x: 196.5, y: 318), ring: 132, unit: 0.72,
        letterX: 46, placeX: 64, readingY: 552, pitch: 24, rowX: 24, rowWidth: 190,
        glyphTop: CGPoint(x: 300, y: 562), glyphUnit: 10, captionY: 642
    )
    static let desktop = NuclideGeometry(
        layout: .desktop, titleX: 132, titleY: 58, center: CGPoint(x: 560, y: 410), ring: 262, unit: 1,
        letterX: 996, placeX: 1018, readingY: 452, pitch: 30, rowX: 966, rowWidth: 240,
        glyphTop: CGPoint(x: 1080, y: 296), glyphUnit: 13, captionY: 400
    )

    /// The figure alone, centred on (0, 0): the screen saver's.
    static func figure(_ layout: LayoutClass) -> NuclideGeometry {
        let g = standard(layout)
        return NuclideGeometry(
            layout: layout, titleX: 0, titleY: 0, center: .zero, ring: g.ring, unit: g.unit, letterX: 0, placeX: 0, readingY: 0, pitch: 0,
            rowX: 0, rowWidth: 0, glyphTop: .zero, glyphUnit: g.glyphUnit, captionY: 0)
    }

    static func standard(_ layout: LayoutClass) -> NuclideGeometry {
        layout == .desktop ? .desktop : .phone
    }

    // MARK: The ring of stops

    /// The point of stop `k` of `stops` (0 at the top, then clockwise),
    /// `distance` out from the ring.
    func stop(_ k: Int, of stops: Int, distance: CGFloat = 0) -> CGPoint {
        let angle = 2 * CGFloat.pi * CGFloat(k) / CGFloat(max(stops, 1))
        return CGPoint(x: center.x + sin(angle) * (ring + distance), y: center.y - cos(angle) * (ring + distance))
    }

    /// The tick marks (others, the running one) and the numerals, out from the ring.
    var tick: (from: CGFloat, to: CGFloat) { (10 * unit, 20 * unit) }
    var nowTick: (from: CGFloat, to: CGFloat) { (8 * unit, 32 * unit) }
    var numeralDistance: CGFloat { 48 * unit }
    /// Design points per glyph unit of the numerals (22 points tall at the base size).
    var numeralUnit: CGFloat { 4.4 * unit }

    /// Places the flower, said at radius 1 with its anchor at the top, on the
    /// screen: its petals' tips reach the ring and its anchor is at `anchor`.
    func flowerTransform(anchor: Int, of stops: Int, flowerRadius: CGFloat) -> CGAffineTransform {
        let scale = ring / flowerRadius
        return CGAffineTransform(translationX: center.x, y: center.y)
            .rotated(by: 2 * .pi * CGFloat(anchor) / CGFloat(max(stops, 1)))
            .scaledBy(x: scale, y: scale)
    }

    /// The flower's scale: design points per flower unit.
    func flowerScale(flowerRadius: CGFloat) -> CGFloat { ring / flowerRadius }

    // MARK: The Earth's path (the other figure)

    /// Half the side of the Moon's frame of 8 × 8 cells, centred where the
    /// flower is: the ring of stops' radius, so the frame stands as wide as
    /// the flower's petals reach.
    var skyHalf: CGFloat { ring }
    /// The frame's square.
    var skyFrame: CGRect {
        CGRect(x: center.x - skyHalf, y: center.y - skyHalf, width: 2 * skyHalf, height: 2 * skyHalf)
    }
    /// A cell's side.
    var skyCell: CGFloat { 2 * skyHalf / CGFloat(MoonFrame.cells) }

    /// A libration on the screen, as the Moon's sky is drawn (SPEC §19.1):
    /// lunar north up, the Moon's east (positive `l`) on the left.
    func skyPoint(_ point: Libration) -> CGPoint {
        let scale = skyHalf / CGFloat(MoonFrame.half)
        return CGPoint(x: center.x - CGFloat(point.l) * scale, y: center.y - CGFloat(point.b) * scale)
    }

    /// The square of a cell: column 0 (east) at the left, row 0 (north) at the top.
    func skyCellRect(column: Int, row: Int) -> CGRect {
        let frame = skyFrame, side = skyCell
        return CGRect(x: frame.minX + CGFloat(column) * side, y: frame.minY + CGFloat(row) * side, width: side, height: side)
    }

    /// An angle of the sky in design points (the Earth's radius).
    func skyLength(degrees: Float) -> CGFloat {
        CGFloat(degrees) * skyHalf / CGFloat(MoonFrame.half)
    }

    /// The digits' baseline under the frame, and their left edge right of it.
    var columnDigitsY: CGFloat { skyFrame.maxY + 14 * unit }
    var rowDigitsX: CGFloat { skyFrame.maxX + 8 * unit }

    // MARK: The reading

    /// The baseline of reading line `index` (the periods, then filling or clearing).
    func lineY(_ index: Int) -> CGFloat { readingY + CGFloat(index) * pitch }

    /// The tappable band of line `index`.
    func rowFrame(_ index: Int) -> CGRect {
        CGRect(x: rowX, y: lineY(index) - pitch * 0.72, width: rowWidth, height: pitch)
    }

    /// The flower and its stops, for its accessibility element.
    var flowerFrame: CGRect {
        let reach = ring + numeralDistance + 12
        return CGRect(x: center.x - reach, y: center.y - reach, width: 2 * reach, height: 2 * reach)
    }

    /// The glyph and its caption, for their accessibility element.
    var glyphFrame: CGRect {
        CGRect(x: glyphTop.x - 70, y: glyphTop.y - 3 * glyphUnit, width: 140, height: captionY + 8 - (glyphTop.y - 3 * glyphUnit))
    }
}
