import SwiftUI
import FractonicaKit

/// Draws the NUCLIDE screen (web/lab/nuclide-phase, the owner's look of
/// 2026-12-07 and 2026-12-08): the title; the flower turned to its anchor,
/// its engraving, the regions lit whole, the lit bins of the running region
/// and the running bin, which grows as it fills and fades as it clears; the
/// 13 stops round it (the Nuclides done, the running one, those to come),
/// the anchor's bead and stem, the stops' numerals as two-stroke quinary
/// glyphs 0 to 12; the reading; and the 48-state phase glyph of the period
/// picked. In place of the flower and its stops the screen's other figure,
/// the Earth's path through the Moon's frame (``NuclideSkyRenderer``), the
/// two cross-faded by `figure` (0 the flower, 1 the path).
///
/// Fractonica only, in either mode: there is no Earth text on this screen.
enum NuclideRenderer {
    /// The flower of a Delta (a petal per Nuclide: the core's 13 siblings of
    /// a Nuclide, SPEC 3.0.0), its bins worked out once.
    static let flower = NuclideFlower(petals: Level.nuclide.siblings, bins: Unit.helion.parts)

    /// The states of the phase glyph: 48 (two strokes).
    static let glyphStrokes = 2
    static var glyphStates: Int { ShimCoreGaps.quinaryStateCount(strokes: glyphStrokes) }

    static func draw(
        _ reading: NuclideReading, period: Int, geometry g: NuclideGeometry,
        figure: Double = 0, sky: NuclideSky? = nil, earth: CGImage? = nil, in ink: inout Ink
    ) {
        drawTitle(reading, figure: figure, sky: sky, geometry: g, in: &ink)
        guard reading.stops > 0 else { return }
        ink.layer(opacity: 1 - figure) { layer in drawFigure(reading, geometry: g, in: &layer) }
        ink.layer(opacity: figure) { layer in
            NuclideSkyRenderer.draw(sky, earth: earth, geometry: g, in: &layer)
        }
        drawReading(reading, period: period, geometry: g, in: &ink)
        drawPhaseGlyph(reading, period: period, geometry: g, in: &ink)
    }

    /// The flower and its stops alone (the screen saver shows nothing else).
    static func drawFigure(_ reading: NuclideReading, geometry g: NuclideGeometry, in ink: inout Ink) {
        guard reading.stops > 0 else { return }
        let flower = reading.stops == flower.petals && reading.bins == flower.bins
            ? flower : NuclideFlower(petals: reading.stops, bins: reading.bins)
        drawFlower(reading, flower: flower, geometry: g, in: &ink)
        drawStops(reading, flower: flower, geometry: g, in: &ink)
    }

    /// `Nuclide`, and what the figure is: the Delta's Nuclides on the
    /// flower, or the Earth from the Moon and its cell.
    private static func drawTitle(_ reading: NuclideReading, figure: Double, sky: NuclideSky?, geometry g: NuclideGeometry,
                                  in ink: inout Ink) {
        let palette = ink.palette, theme = ink.theme
        ink.text(FractonicaKit.Unit.nuclide.name, at: CGPoint(x: g.titleX + ClockMark.titleShift, y: g.titleY), theme.engraved(8.5, palette.ash))
        guard reading.stops > 0 else { return }
        let at = CGPoint(x: g.titleX, y: g.titleY + 14), style = theme.engraved(6.5, palette.etch3)
        ink.text(subtitle(reading), at: at, style, opacity: 1 - figure)
        ink.text(NuclideSkyRenderer.subtitle(sky), at: at, style, opacity: figure)
    }

    /// `13 Nuclides of a Delta · 7 ζ · 11 η · 36 ι`: what the stops, the
    /// steps, the regions and the bins are.
    static func subtitle(_ reading: NuclideReading) -> String {
        let letters = reading.periods.map(\.letter)
        guard letters.count == 5 else { return "" }
        return "\(reading.stops) \(FractonicaKit.Unit.nuclide.name(plural: true)) of a \(Level.delta.word) · "
            + "\(reading.steps) \(letters[1]) · \(reading.regions) \(letters[2]) · \(reading.bins) \(letters[4])"
    }

    // MARK: The flower

    private static func drawFlower(_ reading: NuclideReading, flower: NuclideFlower, geometry g: NuclideGeometry,
                                   in ink: inout Ink) {
        let palette = ink.palette, theme = ink.theme
        let n = flower.petals
        let transform = g.flowerTransform(anchor: reading.anchor, of: reading.stops, flowerRadius: flower.radius)
        func path(_ arcs: [NuclideFlower.Arc], closed: Bool = true) -> CGPath {
            NuclideFlower.path(arcs, closed: closed, transform: transform)
        }
        let cells = Array(1 ... n - 2)

        // The engraving: the rim between the anchor's two neighbours the long
        // way round, the petals, the ribs from the anchor.
        var engraving = [NuclideFlower.rim(n, 1, Double(n - 1))]
        engraving += cells.map { NuclideFlower.petal(n, $0) }
        engraving += (cells + [n - 1]).map { NuclideFlower.rib(n, $0) }
        ink.stroke(path(engraving.compactMap { $0 }, closed: false), palette.etch3, width: theme.line.engraving)

        // What is lit covers it: the whole regions as one shape, the lit
        // bins of the running region, the running bin.
        let whole = reading.wholeRegions
        let cell = flower.cell(ofRegion: reading.region)
        let running = reading.runningBin
        let high = flower.cell(ofRegion: whole.lowerBound)
        let low = flower.cell(ofRegion: whole.upperBound - 1)
        if !whole.isEmpty {
            ink.fill(path(NuclideFlower.whole(n, first: low, last: high)), palette.lumenDim)
        }
        if running > 0 {
            ink.fill(path(flower.part(cell: cell, from: 0, to: running)), palette.lumenMid)
        }
        let level = reading.runningLevel
        ink.fill(path(flower.part(cell: cell, from: running, to: running + 1)), palette.lumen,
                 opacity: 0.35 + 0.65 * level, glow: theme.glow.now * (0.4 + 0.6 * level))

        // Dark seams over the light: the ribs between two whole regions, the
        // rim under a lit petal.
        var seams: [NuclideFlower.Arc?] = []
        if !whole.isEmpty {
            if low + 1 <= high { seams += (low + 1 ... high).map { NuclideFlower.rib(n, $0) } }
            seams += (low ... high).map { NuclideFlower.rim(n, Double($0), Double($0 + 1)) }
        }
        if flower.way(cell: cell, bin: running) > 1 {
            seams.append(NuclideFlower.rim(n, Double(cell), Double(cell + 1)))
        }
        ink.stroke(path(seams.compactMap { $0 }, closed: false), palette.void, width: 1.2)
    }

    // MARK: The stops

    private static func drawStops(_ reading: NuclideReading, flower: NuclideFlower, geometry g: NuclideGeometry,
                                  in ink: inout Ink) {
        let palette = ink.palette, theme = ink.theme
        let stops = reading.stops
        // The Nuclides done, those to come; the running one long and lit.
        for k in 0 ..< stops where k != reading.stop {
            ink.line(from: g.stop(k, of: stops, distance: g.tick.from), to: g.stop(k, of: stops, distance: g.tick.to),
                     k < reading.stop ? palette.lumenDim : palette.etch2, width: 1.4 * g.unit)
        }
        let now = CGMutablePath()
        now.move(to: g.stop(reading.stop, of: stops, distance: g.nowTick.from))
        now.addLine(to: g.stop(reading.stop, of: stops, distance: g.nowTick.to))
        ink.stroke(now, palette.lumen, width: 5 * g.unit, glow: theme.glow.now)

        // The anchor: a lit bead at the flower's tip, a stem out to its stop.
        let scale = g.flowerScale(flowerRadius: flower.radius)
        let bead = g.stop(reading.anchor, of: stops, distance: scale - g.ring)
        let stem = CGMutablePath()
        stem.move(to: bead)
        stem.addLine(to: g.stop(reading.anchor, of: stops, distance: 2 * g.unit))
        ink.stroke(stem, palette.lumen, width: 3 * g.unit, glow: theme.glow.now)
        ink.circle(bead, radius: 5 * g.unit, fill: palette.nowCore, glow: theme.glow.now)

        // The numerals: upright two-stroke quinary glyphs, 0 to 12, their
        // middle on the stop.
        let unit = g.numeralUnit
        for k in 0 ..< stops {
            let outline = ShimCoreGaps.quinaryOutline(value: k, dotted: false, strokes: 2)
            let at = g.stop(k, of: stops, distance: g.numeralDistance)
            let place = CGAffineTransform(translationX: at.x, y: at.y - ShimCoreGaps.QuinaryMeasure.stem / 2 * unit)
                .scaledBy(x: unit, y: unit)
            let drawn = placed(outline.strokes, place)
            let color = k == reading.anchor ? palette.bone : k == reading.stop ? palette.ash : palette.etch3
            ink.stroke(drawn, color, width: max(ShimCoreGaps.QuinaryMeasure.ink * unit, 1))
        }
    }

    // MARK: The reading

    private static func drawReading(_ reading: NuclideReading, period: Int, geometry g: NuclideGeometry, in ink: inout Ink) {
        let palette = ink.palette, theme = ink.theme
        let size: CGFloat = g.layout == .desktop ? 13 : 12
        for (index, line) in reading.periods.enumerated() {
            let y = g.lineY(index)
            let picked = index == period
            if picked {
                // The picked line: its letter lit, a short lumen rule before it.
                ink.line(from: CGPoint(x: g.rowX + 2, y: y - size * 0.35), to: CGPoint(x: g.rowX + 10, y: y - size * 0.35),
                         palette.lumen, width: 1.4)
            }
            ink.text(line.letter, at: CGPoint(x: g.letterX, y: y), theme.letter(size * 1.1, picked ? palette.lumen : palette.ash),
                     anchor: .middle)
            ink.text(line.place, at: CGPoint(x: g.placeX, y: y), theme.value(size, digits: picked ? palette.bone : palette.ash))
        }
        let y = g.lineY(reading.periods.count)
        ink.text(Screen.now.word, at: CGPoint(x: g.letterX - 8, y: y), theme.engraved(6.5, palette.etch3))
        ink.text(reading.clearing ? "Clearing" : "Filling", at: CGPoint(x: g.placeX, y: y),
                 theme.letter(size, palette.bone))
    }

    // MARK: The phase glyph

    /// `ζ 7 · 18 of 48`: the period whose phase the glyph shows, and its state.
    static func caption(_ reading: NuclideReading, period: Int) -> String {
        guard reading.periods.indices.contains(period) else { return "" }
        let line = reading.periods[period]
        let state = reading.glyphState(period: period, states: glyphStates)
        return "\(line.letter) \(line.count) · \(state + 1) of \(glyphStates)"
    }

    private static func drawPhaseGlyph(_ reading: NuclideReading, period: Int, geometry g: NuclideGeometry, in ink: inout Ink) {
        let palette = ink.palette, theme = ink.theme
        guard reading.periods.indices.contains(period) else { return }
        let index = reading.glyphState(period: period, states: glyphStates)
        let state = ShimCoreGaps.quinaryState(index: index, strokes: glyphStrokes)
        let outline = ShimCoreGaps.quinaryOutline(value: state.value, dotted: state.dotted, strokes: glyphStrokes)
        let unit = g.glyphUnit
        let place = CGAffineTransform(translationX: g.glyphTop.x, y: g.glyphTop.y).scaledBy(x: unit, y: unit)
        ink.stroke(placed(outline.strokes, place), palette.lumen, width: ShimCoreGaps.QuinaryMeasure.ink * unit,
                   glow: theme.glow.glyph)
        ink.fill(placed(outline.dot, place), palette.lumen, glow: theme.glow.glyph)
        ink.text(caption(reading, period: period), at: CGPoint(x: g.glyphTop.x, y: g.captionY),
                 theme.engraved(g.layout == .desktop ? 7 : 6.5, palette.ash), anchor: .middle)
    }

    /// A path in glyph units, placed on the screen.
    private static func placed(_ path: CGPath, _ transform: CGAffineTransform) -> CGPath {
        var transform = transform
        return path.copy(using: &transform) ?? path
    }
}
