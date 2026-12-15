import SwiftUI
import FractonicaKit

/// Phase glyphs (DESIGN.md §6). Every glyph the app draws is a balanced
/// quinary glyph: the two-stroke one (48 states), which replaced the core's
/// ternary glyphs (the owner, 2026-12-08), one for every pair, two for the
/// Sun's three; and the one-stroke one (8 states), an octal digit of the
/// Octant on NOW (SPEC §18.2). Its outline comes from the shim (`ShimCoreGaps.quinaryOutline`)
/// until the core draws it: `drawQuinary`, `drawQuinaryRow`, sized with
/// `quinaryScale` from the core's bounds of the ternary glyphs (ink 0.3
/// units, round caps and joins, the dot above a falling glyph).
enum GlyphRenderer {
    /// How much larger a unit of the quinary glyph is drawn than a unit of
    /// the pair of two-stroke ternary glyphs it replaced, so that it stands
    /// as tall as the pair did: the core's ink height of a two-stroke glyph,
    /// dot included (`frc_glyph_bounds`), over the quinary glyph's
    /// (`QuinaryMeasure.bounds2`): 8.35 / 7.2. A pair drawn at `unit` points
    /// per unit is replaced by a quinary glyph at `unit * quinaryScale`.
    static let quinaryScale: CGFloat =
        Glyph.inkBounds(strokes: 2, unit: 1).height / ShimCoreGaps.QuinaryMeasure.bounds2.height

    /// Draws one balanced quinary glyph with the centre of its ink box
    /// (`QuinaryMeasure.bounds2`, the same for every state, and for one
    /// stroke too: the stem is as long) at `center`.
    /// - Parameters:
    ///   - strokes: 2 (48 states) or 1 (8: an octal digit).
    ///   - unit: points per unit of the quinary glyph (the pair's unit times
    ///     ``quinaryScale``).
    ///   - snap: for the big glyph: the ink is rounded to whole device pixels
    ///     and the stem placed on the pixel grid, so that it is crisp.
    static func drawQuinary(
        _ state: ShimCoreGaps.QuinaryState, strokes: Int = 2, center: CGPoint, unit: CGFloat, color: Color,
        glow: Double? = nil, opacity: Double = 1, snap: Bool = false, in ink: inout Ink
    ) {
        typealias Q = ShimCoreGaps.QuinaryMeasure
        var unit = unit
        var x = center.x
        if snap {
            let width = unit * Q.ink
            let snapped = ink.snappedWidth(width)
            unit *= snapped / width
            x = ink.snappedStem(x: x, width: snapped)
        }
        let outline = ShimCoreGaps.quinaryOutline(value: state.value, dotted: state.dotted, strokes: strokes)
        // The glyph's origin (the top of its stem) sits this far above the box's centre.
        var place = CGAffineTransform(translationX: x, y: center.y - Q.bounds2.midY * unit).scaledBy(x: unit, y: unit)
        let strokes = outline.strokes.copy(using: &place) ?? outline.strokes
        let dot = outline.dot.copy(using: &place) ?? outline.dot
        ink.stroke(strokes, color, width: Q.ink * unit, opacity: opacity, glow: glow)
        ink.fill(dot, color, opacity: opacity)
    }

    /// Draws quinary glyphs side by side, the row centred on `center`: the
    /// Sun's odometer (two two-stroke glyphs, which replaced its three
    /// ternary ones), the Octant's first digits (one-stroke).
    /// - Parameters:
    ///   - unit: points per unit of the quinary glyph.
    ///   - pitch: distance between stems in units (6.4 for the Sun's).
    static func drawQuinaryRow(
        _ states: [ShimCoreGaps.QuinaryState], strokes: Int = 2, center: CGPoint, unit: CGFloat, pitch: CGFloat,
        color: Color, glow: Double? = nil, opacity: Double = 1, in ink: inout Ink
    ) {
        let step = pitch * unit
        let first = center.x - step * CGFloat(states.count - 1) / 2
        for (index, state) in states.enumerated() {
            drawQuinary(state, strokes: strokes, center: CGPoint(x: first + CGFloat(index) * step, y: center.y), unit: unit,
                        color: color, glow: glow, opacity: opacity, in: &ink)
        }
    }
}
