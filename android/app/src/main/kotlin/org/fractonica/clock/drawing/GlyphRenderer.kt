package org.fractonica.clock.drawing

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import org.fractonica.clock.model.ShimCoreGaps
import org.fractonica.kit.Glyph
import org.fractonica.look.Ink

/**
 * Phase glyphs (DESIGN.md §6). Every glyph the app draws is a balanced quinary glyph: the two-stroke one (48 states), one
 * for every pair of the core's ternary glyphs, two for the Sun's three; and the one-stroke one (8 states), an octal digit
 * of the Octant on NOW (SPEC §18.2). Its outline comes from the shim until the core draws it; it is sized with
 * [quinaryScale] from the core's bounds of the ternary glyphs.
 */
object GlyphRenderer {
    /**
     * How much larger a unit of the quinary glyph is drawn than a unit of the pair of two-stroke ternary glyphs it
     * replaced, so that it stands as tall as the pair did: the core's ink height of a two-stroke glyph, dot included, over
     * the quinary glyph's (8.35 / 7.2). A pair drawn at `unit` points per unit is replaced by a quinary glyph at
     * `unit * quinaryScale`.
     */
    val quinaryScale: Float by lazy { Glyph.inkBounds(2, unit = 1f).height / ShimCoreGaps.QuinaryMeasure.bounds2.height }

    /**
     * Draws one balanced quinary glyph with the centre of its ink box (the same for every state, and for one stroke too:
     * the stem is as long) at `center`.
     *
     * @param strokes 2 (48 states) or 1 (8: an octal digit).
     * @param unit points per unit of the quinary glyph (the pair's unit times [quinaryScale]).
     * @param snap for the big glyph: the ink is rounded to whole device pixels and the stem placed on the pixel grid.
     */
    fun drawQuinary(
        state: ShimCoreGaps.QuinaryState, strokes: Int = 2, center: Offset, unit: Float, color: Color, glow: Float? = null, opacity: Float = 1f,
        snap: Boolean = false, ink: Ink,
    ) {
        val measure = ShimCoreGaps.QuinaryMeasure
        var size = unit
        var x = center.x
        if (snap) {
            val width = unit * measure.ink
            val snapped = ink.snappedWidth(width)
            size *= snapped / width
            x = ink.snappedStem(x, snapped)
        }
        val outline = ShimCoreGaps.quinaryOutline(state.value, state.dotted, strokes)
        // The glyph's origin (the top of its stem) sits this far above the box's centre.
        val origin = Offset(x, center.y - measure.bounds2.center.y * size)
        ink.stroke(outline.strokes.placed(origin, size), color, measure.ink * size, opacity, glow)
        ink.fill(outline.dot.placed(origin, size), color, opacity)
    }

    /**
     * Draws quinary glyphs side by side, the row centred on `center`: the Sun's odometer (two two-stroke glyphs), the
     * Octant's first digits (one-stroke).
     *
     * @param unit points per unit of the quinary glyph.
     * @param pitch distance between stems in units (6.4 for the Sun's).
     */
    fun drawQuinaryRow(
        states: List<ShimCoreGaps.QuinaryState>, strokes: Int = 2, center: Offset, unit: Float, pitch: Float, color: Color, glow: Float? = null,
        opacity: Float = 1f, ink: Ink,
    ) {
        val step = pitch * unit
        val first = center.x - step * (states.size - 1) / 2
        states.forEachIndexed { index, state ->
            drawQuinary(state, strokes, Offset(first + index * step, center.y), unit, color, glow, opacity, ink = ink)
        }
    }
}
