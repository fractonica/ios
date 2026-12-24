package org.fractonica.clock.drawing

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import org.fractonica.kit.Quarter
import org.fractonica.look.Ink
import org.fractonica.look.polar

/**
 * The small marks of the instrument and its panels: the point of now, bead counters, the Pentad polygon, the quarter mark,
 * the Earth sign of the mode toggle.
 */
object Marks {
    /**
     * The point of now: a disc with glow, a white core and a hairline halo (DESIGN.md §5). It never pulses.
     *
     * @param color `null` is the cold light; the Sun's lane passes its own.
     */
    fun nowPoint(at: Offset, radius: Float, color: Color? = null, ink: Ink) {
        val light = color ?: ink.palette.now
        ink.circle(at, radius * 2.6f, stroke = light, width = 0.6f, opacity = 0.55f)
        ink.circle(at, radius, fill = light, glow = ink.theme.glow.now)
        ink.circle(at, radius * 0.45f, fill = ink.palette.nowCore)
    }

    /**
     * A sibling counter laid straight (SPEC §6.1): `count` beads centred on `center`, lit through bead `local`.
     *
     * @param fresh how far the newest lit bead has turned from hollow to lit, 0..1 (a completing child fades in over 400 ms).
     */
    fun beads(center: Offset, count: Int, local: Int?, pitch: Float = 9f, color: Color? = null, fresh: Float = 1f, ink: Ink) {
        val light = color ?: ink.palette.lumen
        for (bead in 0 until count) {
            val position = Offset(center.x + (bead - (count - 1) / 2f) * pitch, center.y)
            val lit = when {
                local == null || bead > local -> 0f
                bead < local -> 1f
                else -> fresh
            }
            if (lit < 1f) ink.circle(position, 1.6f, fill = ink.palette.void, stroke = ink.palette.etch3, width = 0.8f)
            if (lit > 0f) ink.circle(position, 1.9f, fill = light, stroke = light, width = 0.8f, opacity = lit)
        }
    }

    /**
     * The Pentad mark: a pentagon whose vertices count its Helions, lit through the running one. The Hypopentad (four
     * Helions) is a square (design/README.md ruling 10).
     *
     * @param lit vertices to light; `null` draws the bare polygon.
     * @param color `null` is the Sun's colour; a Pentad that is not the running one is drawn in the dimmed one.
     */
    fun pentad(center: Offset, radius: Float, sides: Int, lit: Int?, color: Color? = null, ink: Ink) {
        if (sides < 3) return
        val light = color ?: ink.palette.sol
        val turn = if (sides == 4) PI_F / 4 else 0f
        val vertices = List(sides) { center.polar(radius, -PI_F / 2 + it * 2 * PI_F / sides + turn) }
        ink.stroke(polyline(vertices, closed = true), light, 0.9f)
        if (lit == null) return
        vertices.forEachIndexed { index, vertex ->
            val isLit = index < lit
            ink.circle(vertex, if (isLit) 1.9f else 1.5f, fill = if (isLit) light else ink.palette.void, stroke = light, width = 0.7f)
        }
    }

    /** Where on a ring a threshold sits: a small circle with a dot at the quarter's place (end 12, peak 3, node 6, valley 9 o'clock). */
    fun quarter(quarter: Quarter, center: Offset, color: Color, ink: Ink) {
        ink.circle(center, 5f, stroke = ink.palette.etch3, width = 0.8f)
        ink.circle(center.polar(5f, angle(quarter)), 1.9f, fill = color)
    }

    /**
     * The angle of a threshold on a ring that starts at 12 o'clock and runs clockwise: a quarter of a turn per quarter, the
     * End back at the top.
     */
    fun angle(of: Quarter): Float = when (of) {
        Quarter.Peak -> 0f
        Quarter.Node -> PI_F / 2
        Quarter.Valley -> PI_F
        Quarter.End -> -PI_F / 2
    }

    /**
     * The mode toggle's sign: an empty ring in pure mode; in Earth mode the ring gains its cross and becomes the Earth
     * symbol.
     *
     * @param earth 0 pure .. 1 Earth (cross-faded over 200 ms).
     */
    fun modeSign(center: Offset, earth: Float, ink: Ink) {
        val radius = 7.5f
        val width = ink.theme.line.sigil
        ink.circle(center, radius, stroke = ink.palette.etch3, width = width, opacity = 1 - earth)
        ink.circle(center, radius, stroke = ink.palette.bone, width = width, opacity = earth)
        ink.stroke(cross(center, radius), ink.palette.bone, width, opacity = earth)
    }

    /**
     * The Earth sign as furniture: a small ring with its cross, heading a column that is wholly Earth units (DESIGN.md §9,
     * "the ⊕ rule"). In a line of text the sign is a character ([Ink.earth]).
     */
    fun earthSign(center: Offset, opacity: Float = 1f, ink: Ink) {
        if (opacity <= 0f) return
        val radius = 3.4f
        ink.circle(center, radius, stroke = ink.palette.etch3, width = ink.theme.line.tick, opacity = opacity)
        ink.stroke(cross(center, radius), ink.palette.etch3, ink.theme.line.engraving, opacity = opacity)
    }

    private fun cross(center: Offset, radius: Float): Path = Path().apply {
        moveTo(center.x - radius, center.y)
        lineTo(center.x + radius, center.y)
        moveTo(center.x, center.y - radius)
        lineTo(center.x, center.y + radius)
    }

    /** A rule that fades out towards both ends (the registers of the panels). */
    fun fadingRule(from: Offset, to: Offset, ink: Ink) {
        val color = ink.palette.etch2
        val clear = color.copy(alpha = 0f)
        ink.stroke(polyline(listOf(from, to)), listOf(0f to clear, 0.15f to color, 0.85f to color, 1f to clear), from, to, ink.theme.line.engraving)
    }
}
