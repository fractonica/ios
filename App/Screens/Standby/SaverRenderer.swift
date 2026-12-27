import SwiftUI
import FractonicaKit

/// Draws the screen saver's faces, each about (0, 0) in a box of its own
/// (docs/design/standby.md, S1). They are the app's own figures without its
/// words: the instrument, the reading, the mirrored Earth, the flower, the
/// Earth's path, the Octant's glyphs.
enum SaverRenderer {
    /// How large a face is, in design points. On a wide display the figures
    /// are the desktop's, and what is stacked on a phone stands side by side.
    static func size(_ variant: SaverVariant, wide: Bool) -> CGSize {
        switch variant {
        case .ring:
            let side = 2 * metrics(wide).maxOuterRadius + 6
            return CGSize(width: side, height: side)
        case .reading: return wide ? CGSize(width: 460, height: 130) : CGSize(width: 366, height: 130)
        case .earths:
            let disc = GlobeRenderer.box * earth
            return wide ? CGSize(width: 2 * disc + 2 * between(wide), height: disc) : CGSize(width: disc, height: 2 * disc + 2 * between(wide))
        case .flower: return NuclideGeometry.figure(wide ? .desktop : .phone).flowerFrame.size
        case .sky:
            let g = NuclideGeometry.figure(wide ? .desktop : .phone), side = 2 * (g.skyHalf + 22 * g.unit)
            return CGSize(width: side, height: side)
        case .glyphs: return CGSize(width: 330, height: 196)
        }
    }

    /// The radius of each of the two discs, and half the room between them.
    private static let earth: CGFloat = 124
    private static func between(_ wide: Bool) -> CGFloat { wide ? 112 : 38 }

    private static func metrics(_ wide: Bool) -> InstrumentMetrics {
        var metrics = InstrumentMetrics.standard(wide ? .desktop : .phone)
        metrics.center = .zero
        return metrics
    }

    /// - Parameter zone: the Earth's date line is drawn in this zone; `nil` in pure mode.
    @MainActor
    static func draw(_ variant: SaverVariant, _ clock: Catalogue, at instant: Instant, zone: TimeZone?, wide: Bool, in ink: inout Ink) {
        let theme = ink.theme, pixels = ink.pixelsPerPoint
        func globe(_ picture: CentreEarth, radius: CGFloat) -> CGImage? {
            GlobeRenderer.image(clock, at: instant, picture: picture, radius: radius, pixelsPerPoint: pixels, theme: theme)
        }
        switch variant {
        case .ring:
            let geometry = InstrumentGeometry(metrics: metrics(wide), focus: .helion)
            let reading = InstrumentReading.read(clock, at: instant, focus: .helion, depth: geometry.metrics.nestDepth)
            InstrumentRenderer.draw(reading, geometry: geometry, centre: .earth(globe(.whole, radius: geometry.earthRadius)), in: &ink)
        case .reading:
            let reading = NowReading.read(clock, at: instant, focus: .helion), width = size(variant, wide: wide).width
            guard let live = reading.live else { return outside(reading, in: &ink) }
            NowPieces.helionTitle(live, at: CGPoint(x: 0, y: -22), anchor: .middle, nameSize: 40, width: width, meaningSize: 9, meaningGap: 18, in: &ink)
            // From the Helion down to the Blink; the longer periods stand still for weeks.
            NowPieces.readingLine(
                Array(live.terms.dropFirst()), at: CGPoint(x: 0, y: 40), anchor: .middle, size: 40, trail: 24, gap: 12, trailGap: 8, width: width, in: &ink)
            if let zone { ink.text(Ink.earth(EarthText.dateLine(instant, zone: zone)), at: CGPoint(x: 0, y: 62), theme.earthText(11.5, tracking: 0.04), anchor: .middle) }
        case .earths:
            let away = GlobeRenderer.box * earth / 2 + between(wide)
            for (picture, side) in [(CentreEarth.leftHalf, CGFloat(-1)), (.rightHalf, 1)] {
                guard let image = globe(picture, radius: earth) else { continue }
                GlobeRenderer.draw(image, center: wide ? CGPoint(x: side * away, y: 0) : CGPoint(x: 0, y: side * away), radius: earth, in: &ink)
            }
            if let live = NowReading.read(clock, at: instant, focus: .helion).live {
                NowPieces.helionTitle(
                    live, at: CGPoint(x: 0, y: 5), anchor: .middle, nameSize: 34, width: wide ? 2 * between(wide) - 24 : 240, meaningSize: 8, meaningGap: 15,
                    in: &ink)
            }
        case .flower:
            NuclideRenderer.drawFigure(.read(clock, at: instant), geometry: .figure(wide ? .desktop : .phone), in: &ink)
        case .sky:
            let g = NuclideGeometry.figure(wide ? .desktop : .phone), sky = NuclideSky.read(clock, at: instant)
            let earth = sky.flatMap { globe(.whole, radius: NuclideSkyRenderer.earthRadius($0, geometry: g)) }
            NuclideSkyRenderer.draw(sky, earth: earth, geometry: g, in: &ink)
        case .glyphs:
            let reading = NowReading.read(clock, at: instant, focus: .helion), palette = theme.palette
            guard let octant = reading.live?.octant else { return outside(reading, in: &ink) }
            GlyphRenderer.drawQuinaryRow(
                octant.glyphs, strokes: 1, center: CGPoint(x: 0, y: -30), unit: 15, pitch: 5.2, color: palette.lumen, glow: theme.glow.glyph, in: &ink)
            for (index, figure) in [octant.ordinal, octant.phase, octant.slip].enumerated() {
                let x = [-108, -8, 104][index]
                ink.text(["Octant", "Phase", "Slip"][index], at: CGPoint(x: x, y: 62), theme.engraved(7.2, palette.ash), anchor: .middle)
                ink.text(figure, at: CGPoint(x: x, y: 86), theme.value(20), anchor: .middle)
            }
        }
    }

    /// Outside the catalogue there is one line to say.
    private static func outside(_ reading: NowReading, in ink: inout Ink) {
        ink.text(reading.outOfCatalogue, at: .zero, ink.theme.engraved(9.5, ink.palette.ash), anchor: .middle)
    }
}
