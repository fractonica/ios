package org.fractonica.clock.drawing

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import org.fractonica.clock.design.InstrumentMetrics
import org.fractonica.kit.Arc
import org.fractonica.look.Ink
import org.fractonica.look.TextAnchor
import org.fractonica.look.Theme
import org.fractonica.look.letter
import org.fractonica.look.polar
import org.fractonica.look.text

/**
 * A counter ring (DESIGN.md §5): one plain ring for one level, cut into its children as slots, lit through the current
 * one, carrying one "planet" at the level's phase. The Sun's ring is the same object with 19 slots and wider gaps before
 * each Pentad.
 */
object CounterRingRenderer {
    /** How a ring is painted. */
    data class Style(
        val width: Float,
        /** Completed slots / the lit part of the current slot / what is left. */
        val lit: Color,
        val current: Color,
        val rest: Color,
        val planet: Color,
        val planetRadius: Float,
        val planetGlow: Float,
        val letterColor: Color,
        val letterSize: Float,
        /** How far along the ring past the planet its letter sits, in points. */
        val letterOffset: Float,
        /** Gap between slots, in points along the ring. */
        val gap: Float = 3.2f,
    )

    /** The style of an ancestor's ring: the four major periods are engraved more faintly than the minor levels. */
    fun style(major: Boolean, metrics: InstrumentMetrics, theme: Theme): Style {
        val palette = theme.palette
        val large = metrics.isLarge
        return Style(
            width = if (major) theme.line.counterMajor else theme.line.counterMinor,
            lit = if (major) palette.lumenEtch else palette.lumenDim,
            current = if (major) palette.lumenMajor else palette.lumenMid,
            rest = palette.etch2,
            planet = if (major) palette.lumenMid else palette.lumen,
            planetRadius = if (major) (if (large) 2f else 1.6f) else (if (large) 2.4f else 1.9f),
            planetGlow = theme.glow.planet,
            letterColor = if (major) palette.majorLabel else palette.ash,
            letterSize = metrics.ringLetterSize,
            letterOffset = metrics.ringLetterOffset,
        )
    }

    /** The style of the Sun's ring. */
    fun sunStyle(metrics: InstrumentMetrics, theme: Theme): Style {
        val palette = theme.palette
        return Style(
            width = theme.line.counterMinor, lit = palette.solDim, current = palette.sol, rest = palette.solEmpty, planet = palette.sol,
            planetRadius = if (metrics.isLarge) 2.6f else 2.1f, planetGlow = theme.glow.planet, letterColor = palette.sol,
            letterSize = metrics.ringLetterSize, letterOffset = metrics.ringLetterOffset, gap = 2.4f,
        )
    }

    /**
     * Draws a ring.
     *
     * @param slots how many slots the ring is cut into, starting at 12 o'clock.
     * @param currentSlot the slot being lit (slots before it are complete); `null` leaves the whole ring engraved, without a planet.
     * @param slotFill how much of the current slot is lit, 0..1.
     * @param planetPhase the ring's own phase, 0..1: where the planet sits.
     * @param groupStarts slots that begin a group and get a wider gap before them (the Pentads on the Sun's ring).
     * @param letter the level's letter beside the planet; `null` for none.
     */
    fun draw(
        center: Offset, radius: Float, slots: Int, currentSlot: Int?, slotFill: Double, planetPhase: Double, groupStarts: List<Int> = emptyList(),
        letter: String?, style: Style, ink: Ink,
    ) {
        if (slots <= 0 || radius <= 0f) return
        val gap = style.gap / radius
        val slotAngle = 2 * PI_F / slots
        val lit = Path()
        val current = Path()
        val rest = Path()
        for (slot in 0 until slots) {
            val extra = if (slot in groupStarts) gap * 1.4f else 0f
            val arc = Arc(center.x, center.y, radius, start = -PI_F / 2 + slot * slotAngle + gap / 2 + extra, sweep = slotAngle - gap - extra)
            when {
                currentSlot == null || slot > currentSlot -> arc.addPath(rest)
                slot < currentSlot -> arc.addPath(lit)
                else -> {
                    val fill = slotFill.coerceIn(0.0, 1.0).toFloat()
                    arc.addPath(current, 0f, fill)
                    arc.addPath(rest, fill, 1f)
                }
            }
        }
        ink.stroke(rest, style.rest, style.width)
        ink.stroke(lit, style.lit, style.width)
        ink.stroke(current, style.current, style.width * ink.theme.line.currentSlotFactor)

        if (currentSlot == null) return
        // The planet, knocked out of the ring by a stroke of the void.
        val angle = -PI_F / 2 + planetPhase.toFloat() * 2 * PI_F
        val planet = center.polar(radius, angle)
        ink.circle(planet, style.planetRadius, fill = style.planet, glow = style.planetGlow)
        ink.circle(planet, 3.4f, stroke = ink.palette.void, width = 1.4f)
        ink.circle(planet, style.planetRadius, fill = style.planet)
        if (letter == null) return
        val position = center.polar(radius, angle + style.letterOffset / radius)
        ink.text(
            letter, Offset(position.x, position.y + style.letterSize * 0.34f), ink.theme.letter(style.letterSize, style.letterColor),
            TextAnchor.Middle, knockout = 3.5f)
    }
}
