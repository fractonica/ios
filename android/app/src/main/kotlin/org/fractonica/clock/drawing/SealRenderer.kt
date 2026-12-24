package org.fractonica.clock.drawing

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import org.fractonica.kit.Arc
import org.fractonica.kit.Level
import org.fractonica.look.Ink
import kotlin.math.hypot

/**
 * A level's seal: its ring in miniature (DESIGN.md §5, "Seals"). The carrier and its `2 × factor` first-level arcs, scaled
 * so that the outer extent is constant. It is the icon of a level wherever a level is listed (ladder rows, the lens's
 * lineage strip): β and γ1 look different because 13 ≠ 5.
 */
object SealRenderer {
    /**
     * Draws the seal of `level` inside a circle of radius `extent`.
     *
     * @param extent the outer extent in points (11 in a list, 30 when focused).
     * @param glow opacity of a glow under the arcs (`null`: none).
     * @return the carrier's radius, for callers that add marks to it.
     */
    fun draw(
        level: Level, center: Offset, extent: Float, color: Color, width: Float = 0.8f, opacity: Float = 1f, glow: Float? = null, ink: Ink,
    ): Float {
        val slots = 2 * level.factor
        // The outward arcs reach the carrier's radius times a factor that depends on the slot count only; measure it on a
        // unit carrier with the core's own construction and scale to the wanted extent.
        val unit = Arc.fullCircle(0f, 0f, 1f).child(slots, local = 0, odd = false)
        val reach = hypot(unit.cx, unit.cy) + unit.radius
        val radius = if (reach > 0) extent / reach else extent
        val carrier = Arc.fullCircle(center, radius)
        val arcs = Path()
        for (slot in 0 until slots) carrier.child(slots, local = slot, odd = slot % 2 == 1).addPath(arcs)
        ink.circle(center, radius, stroke = color, width = ink.theme.line.hairline, opacity = 0.35f * opacity)
        ink.stroke(arcs, color, width, opacity, glow)
        return radius
    }
}
