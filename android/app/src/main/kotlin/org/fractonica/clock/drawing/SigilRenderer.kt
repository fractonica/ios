package org.fractonica.clock.drawing

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import org.fractonica.clock.model.Screen
import org.fractonica.clock.screens.nuclide.NuclideFlower
import org.fractonica.look.Ink
import org.fractonica.look.PhoneMark
import org.fractonica.look.polar
import org.fractonica.look.radians
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The sigils of the navigation (DESIGN.md §8), drawn with the same 1 pt line as everything else: ring-with-planet (NOW),
 * rungs (LADDER), reticle (LENS), two half-arcs (WAVE), a ring of seven arcs (SEQUENCE: the seven ζ of a Nuclide, eleven
 * names each), a small flower with its anchor's bead (NUCLIDE), a written leaf (JOURNAL), a hub with three spokes (HUB), a
 * pentagon (CLOCK: the five it holds), a crescent (STANDBY), a board with its pins (BOARDS), a small toothed wheel (SETTINGS, the small tab). No
 * bar, no background, no badge.
 */
object SigilRenderer {
    /** The flower's outline on seven points of a rim (the screen's has thirteen): a rib from the anchor, five petals, a rib back. */
    private val flower by lazy { NuclideFlower.whole(7, first = 1, last = 5) }

    fun draw(screen: Screen, center: Offset, color: Color, ink: Ink) {
        val width = ink.theme.line.sigil
        val x = center.x
        val y = center.y
        when (screen) {
            Screen.Now -> {
                ink.circle(center, 7f, stroke = color, width = width)
                ink.circle(center.polar(7f, (-50f).radians), 1.9f, fill = color)
            }
            Screen.Ladder -> listOf(14f, 11f, 8f, 5f).forEachIndexed { rung, length ->
                val at = y - 6 + rung * 4
                ink.line(Offset(x - 7, at), Offset(x - 7 + length, at), color, width)
            }
            Screen.Lens -> {
                ink.circle(center, 4.5f, stroke = color, width = width)
                for (quarter in 0 until 4) {
                    val angle = quarter * PI_F / 2
                    ink.line(center.polar(6.5f, angle), center.polar(9f, angle), color, width)
                }
            }
            Screen.Wave -> {
                // Two half-arcs: one half-cycle over the axis, the next under it.
                val path = Path()
                path.arcTo(Rect(Offset(x - 4.5f, y), 4.5f), 180f, 180f, forceMoveTo = true)
                path.arcTo(Rect(Offset(x + 4.5f, y), 4.5f), 180f, -180f, forceMoveTo = false)
                ink.stroke(path, color, width)
            }
            Screen.Sequence -> {
                // Seven arcs round a circle, a small gap between each, the first starting at the top.
                val gap = 18.3f
                val path = Path()
                for (arc in 0 until 7) path.arcTo(Rect(center, 7.5f), -90 + arc * 360 / 7f + gap / 2, 360 / 7f - gap, forceMoveTo = true)
                ink.stroke(path, color, width)
            }
            Screen.Nuclide -> {
                val scale = 4.6f
                val at = Offset(x, y + 0.8f)
                ink.stroke(NuclideFlower.path(flower, closed = true, at, scale), color, width)
                // The anchor's bead at the top.
                ink.circle(Offset(x, at.y - scale), 1.6f, fill = color)
            }
            Screen.Journal -> {
                // A leaf with its corner turned and three lines written on it.
                val leaf = listOf(
                    Offset(x - 5.5f, y - 7.5f), Offset(x + 2, y - 7.5f), Offset(x + 5.5f, y - 4), Offset(x + 5.5f, y + 7.5f), Offset(x - 5.5f, y + 7.5f))
                ink.stroke(polyline(leaf, closed = true), color, width)
                listOf(5f, 6f, 4f).forEachIndexed { line, length ->
                    val at = y - 1.5f + line * 3
                    ink.line(Offset(x - 3, at), Offset(x - 3 + length, at), color, width)
                }
            }
            Screen.Hub -> HubMark.draw(center, 7.5f, color, ink)
            // A pentagon, a corner at the top, set a little low so that it sits level with the round sigils beside it.
            Screen.Clock -> ink.stroke(ClockMark.outline(Offset(x, y + 0.7f), 8.2f), color, width)
            Screen.Alarms -> NodeMark.draw(center, 7.5f, color, ink)
            Screen.Standby -> StandbyMark.draw(center, 7.5f, color, ink)
            Screen.Device -> PhoneMark.draw(center, 7.5f, color, ink)
            Screen.Boards, Screen.Board, Screen.Instrument -> BoardMark.draw(center, 7.5f, color, ink)
            Screen.Settings -> {
                // A toothed wheel, smaller than the others: the small tab.
                ink.circle(center, 2.6f, stroke = color, width = width)
                for (tooth in 0 until 8) {
                    val angle = tooth * PI_F / 4
                    ink.line(center.polar(4.4f, angle), center.polar(6f, angle), color, width)
                }
            }
        }
    }
}

/**
 * The mark of the alarms: a Helion's wave over its zero line, with a bead at each of the two nodes that ring: its start,
 * where the wave rises through zero, and its Node, where it falls through it.
 */
object NodeMark {
    private const val STEPS = 24

    fun draw(center: Offset, radius: Float, color: Color, ink: Ink) {
        val wave = List(STEPS + 1) { step ->
            val along = step / STEPS.toFloat()
            Offset(center.x - radius + along * 2 * radius, center.y - sin(along * 2 * PI_F) * radius * 0.62f)
        }
        ink.stroke(polyline(wave), color, ink.theme.line.sigil)
        ink.circle(Offset(center.x - radius, center.y), radius * 0.2f, fill = color)
        ink.circle(center, radius * 0.2f, fill = color)
    }
}

/** The mark of standby: a crescent. */
object StandbyMark {
    /** Where the crescent's tips are, in degrees from its middle's right. */
    private const val TIP = 65f

    fun draw(center: Offset, radius: Float, color: Color, ink: Ink) {
        // Two arcs through the same two points: the disc's own, and the one that takes the rest of it.
        val inner = radius * 0.82f
        val tip = center.polar(radius, TIP.radians)
        val half = min(tip.y - center.y, inner)
        val other = Offset(tip.x + sqrt(inner * inner - half * half), center.y)
        val reach = hypot(tip.x - other.x, tip.y - other.y)
        val angle = atan2(tip.y - other.y, tip.x - other.x) * 180 / PI_F
        val crescent = Path().apply {
            arcTo(Rect(center, radius), TIP, 360 - 2 * TIP, forceMoveTo = true)
            arcTo(Rect(other, reach), -angle, 2 * angle - 360, forceMoveTo = false)
            close()
        }
        ink.stroke(crescent, color, ink.theme.line.sigil)
    }
}

/** The mark of the boards: a small board with three pins on either side and a bead on it, its light. */
object BoardMark {
    fun draw(center: Offset, radius: Float, color: Color, ink: Ink) {
        val width = ink.theme.line.sigil
        val half = radius * 0.6f
        val body = Path().apply {
            addRoundRect(RoundRect(center.x - half, center.y - radius, center.x + half, center.y + radius, CornerRadius(radius * 0.2f)))
        }
        ink.stroke(body, color, width)
        for (side in listOf(-1, 1)) {
            for (pin in -1..1) {
                val y = center.y + pin * radius * 0.55f
                ink.line(Offset(center.x + side * half, y), Offset(center.x + side * radius, y), color, width)
            }
        }
        ink.circle(Offset(center.x, center.y - radius * 0.4f), radius * 0.2f, fill = color)
    }
}

/**
 * The mark of the hub: a small ring with three spokes, each ending in a bead (the devices and apps it serves). The sigil of
 * HUB, and the mark in JOURNAL's head that opens it.
 */
object HubMark {
    fun draw(center: Offset, radius: Float, color: Color, ink: Ink) {
        val width = ink.theme.line.sigil
        ink.circle(center, radius * 0.36f, stroke = color, width = width)
        for (spoke in 0 until 3) {
            val angle = -PI_F / 2 + spoke * 2 * PI_F / 3
            ink.line(center.polar(radius * 0.36f, angle), center.polar(radius * 0.78f, angle), color, width)
            ink.circle(center.polar(radius, angle), radius * 0.22f, fill = color)
        }
    }
}
