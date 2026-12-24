package org.fractonica.clock.drawing

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import org.fractonica.clock.model.Screen
import org.fractonica.look.Ink
import org.fractonica.look.polar

/**
 * The pentagon of CLOCK: its five corners, a corner at the top, and the small mark that stands for it.
 *
 * The five that CLOCK holds stand at the corners in the owner's order, clockwise from the top ([Screen.pentagon]):
 * LADDER, LENS, WAVE, SEQUENCE, NUCLIDE. The same figure is CLOCK's sigil, the page's drawing, and the mark in the head
 * of each of the five, where the corner of the screen shown is lit and a press leads back to the page.
 */
object ClockMark {
    /** How far the title of one of the five stands to the right of its column's edge, to leave room for the mark before it. */
    const val TITLE_SHIFT = 18f

    /** The mark's radius in a head. */
    const val RADIUS = 5.5f

    /** Corner `index` (0 at the top, then clockwise) of the pentagon. */
    fun corner(index: Int, center: Offset, radius: Float): Offset = center.polar(radius, -PI_F / 2 + index * 2 * PI_F / 5)

    /** The corner a screen of the five stands at; `null` for any other. */
    fun corner(of: Screen, center: Offset, radius: Float): Offset? =
        Screen.pentagon.indexOf(of).takeIf { it >= 0 }?.let { corner(it, center, radius) }

    /** The pentagon's outline. */
    fun outline(center: Offset, radius: Float): Path = polyline(List(5) { corner(it, center, radius) }, closed = true)

    /** The mark in a head: the outline, and the corner of `lit` as a bead. */
    fun draw(center: Offset, lit: Screen, ink: Ink) {
        ink.stroke(outline(center, RADIUS), ink.palette.etch3, ink.theme.line.sigil)
        corner(lit, center, RADIUS)?.let { ink.circle(it, 1.9f, fill = ink.palette.lumen) }
    }
}
