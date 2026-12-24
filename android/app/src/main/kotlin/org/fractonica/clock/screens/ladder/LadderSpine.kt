package org.fractonica.clock.screens.ladder

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import org.fractonica.kit.Band
import org.fractonica.kit.Level
import org.fractonica.kit.SarosInterval
import org.fractonica.look.Ink
import org.fractonica.look.TextAnchor
import org.fractonica.look.letter
import org.fractonica.look.text
import kotlin.math.max
import kotlin.math.min

/**
 * The spine of the LADDER (DESIGN.md §8): the whole ladder at the right edge. 63 ticks, the unit rungs lettered, the window of
 * the wheel bracketed in lumen, the instrument's focus ringed. It is also a scrubber ([LadderScreen] takes the touches).
 */
object LadderSpine {
    /** What the spine shows of one rung: all of it static, read once. */
    data class Mark(val name: String, val isUnit: Boolean, val hasBand: Boolean, val isVisibleLight: Boolean) {
        companion object {
            fun read(interval: SarosInterval): List<Mark> = Level.all.map { level ->
                val band = level.band(interval)
                Mark(level.name, isUnit = level.unit != null, hasBand = band != Band.NoBand, isVisibleLight = band == Band.Visible)
            }
        }
    }

    /**
     * @param position the scale position at the wheel's middle (fractional while it turns).
     * @param focus the level the instrument is focused on.
     */
    fun draw(marks: List<Mark>, geometry: LadderGeometry, position: Double, focus: Level, ink: Ink) {
        val palette = ink.palette
        val theme = ink.theme
        val x = geometry.spineX
        val letters = theme.letter(7.5f, palette.ash)
        marks.forEachIndexed { index, mark ->
            val y = geometry.spineY(index.toDouble())
            // The rung that is visible light keeps its red here too.
            val color = when {
                mark.isVisibleLight -> palette.hAlpha
                mark.isUnit -> palette.ash
                mark.hasBand -> palette.etch3
                else -> palette.etch2
            }
            ink.line(Offset(x - if (mark.isUnit) 7f else 3.5f, y), Offset(x, y), color, if (mark.isVisibleLight) 1.6f else theme.line.tick)
            if (mark.isUnit) ink.text(mark.name, Offset(x - 11, y + 2.6f), letters, TextAnchor.End)
        }
        // The window of the wheel: a bracket around the rungs in view, with a notch at the rung in the middle.
        val last = Level.count - 1.0
        val top = geometry.spineY(max(position - geometry.span, 0.0)) - 4
        val bottom = geometry.spineY(min(position + geometry.span, last)) + 4
        val middle = geometry.spineY(position.coerceIn(0.0, last))
        val bracket = Path().apply {
            moveTo(x + 3, top)
            lineTo(x + 7, top)
            lineTo(x + 7, bottom)
            lineTo(x + 3, bottom)
            moveTo(x + 7, middle)
            lineTo(x + 10, middle)
        }
        ink.stroke(bracket, palette.lumen, theme.line.sigil)
        // The level the instrument is focused on.
        ink.circle(Offset(x - 22, geometry.spineY(focus.index.toDouble())), 2.6f, stroke = palette.lumen, width = 0.9f)
    }
}
