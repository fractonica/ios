package org.fractonica.clock.screens.wave

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import org.fractonica.clock.drawing.Marks
import org.fractonica.clock.drawing.WaveArcs
import org.fractonica.clock.drawing.addPath
import org.fractonica.clock.drawing.offset
import org.fractonica.clock.drawing.polyline
import org.fractonica.clock.model.readings.WaveReading
import org.fractonica.kit.Quarter
import org.fractonica.kit.Sync
import org.fractonica.look.Ink
import org.fractonica.look.TextAnchor
import org.fractonica.look.earthText
import org.fractonica.look.engraved
import org.fractonica.look.rect
import org.fractonica.look.text
import kotlin.math.max

/**
 * The Sun's lane of the WAVE screen (DESIGN.md §7–9, "Timeline"): one solar sync laid as a wave of its 19 Helions, lit up to the
 * moment shown; the four Pentads bracketed above it (the Hypopentad a square); the sync's quarters named under it; and the window of
 * the wave below marked on it. Solar yellow, and nothing else is.
 */
object WaveSunRenderer {
    /**
     * @param sun `null` in a partial sync or outside the catalogue: the lane is then engraved and unlabelled.
     * @param window where the wave's window falls on the lane, in Helions from the sync's start (may reach beyond the lane).
     * @param quarterDates Earth mode: the dates of the four quarters.
     */
    fun draw(
        sun: WaveReading.SunLane?, layout: WaveLayout, y: Float, window: ClosedFloatingPointRange<Double>?, quarterDates: List<String>?,
        earth: Float, ink: Ink,
    ) {
        val palette = ink.palette
        val theme = ink.theme
        val x0 = layout.sunLeft
        val x1 = layout.sunRight
        val helion = layout.helionWidth

        // The lane: two half-cycle arcs per Helion, lit through the running one.
        val lit = Path()
        val rest = Path()
        var point: Offset? = null
        val running = sun?.let { 2 * it.slot + if (it.helion.isInSecondHalf) 1 else 0 } ?: -1
        for (half in 0 until 2 * Sync.helions) {
            val arc = WaveArcs.half(half, helion / 4, Offset(x0, y))
            when {
                half < running -> arc.addPath(lit)
                half == running && sun != null -> {
                    val progress = sun.helion.halfProgress.value.toFloat()
                    arc.addPath(lit, 0f, progress)
                    arc.addPath(rest, progress, 1f)
                    point = arc.offset(progress)
                }
                else -> arc.addPath(rest)
            }
        }
        ink.stroke(rest, palette.solDim, 1f)
        ink.stroke(lit, palette.sol, 1.2f, glow = 0.4f)
        if (sun == null) return
        val label = theme.engraved(6.8f, palette.solLabel)
        ink.text("Solar sync ${sun.number}", Offset(x0 - 2, y - 34), label)
        ink.text("Drift ${sun.drift}", Offset(x1 + 2, y - 34), label, TextAnchor.End)

        // The Pentads: a bracket over its Helions, the polygon and numeral in a gap.
        val bracketY = y - 13
        sun.pentads.forEachIndexed { index, pentad ->
            val color = if (index == sun.currentPentad) palette.sol else palette.solDim
            val from = x0 + pentad.start * helion + 2
            val to = x0 + (pentad.start + pentad.helions) * helion - 2
            ink.stroke(
                polyline(listOf(Offset(from, bracketY + 4), Offset(from, bracketY), Offset(to, bracketY), Offset(to, bracketY + 4))), color, 0.9f)
            val middle = (from + to) / 2
            ink.fill(Path().apply { addRect(rect(middle - 13, bracketY - 6, 26f, 12f)) }, palette.void)
            val hasNumeral = pentad.numeral.isNotEmpty()
            Marks.pentad(Offset(middle - if (hasNumeral) 5 else 0, bracketY + 0.5f), 4.6f, pentad.helions, lit = null, color = color, ink = ink)
            if (hasNumeral) ink.text(pentad.numeral, Offset(middle + 3, bracketY + 3), theme.engraved(7f, color, tracking = 0.06f))
        }

        // The sync's quarters, a quarter of the lane each; the next one lit.
        Quarter.entries.forEachIndexed { index, quarter ->
            val x = x0 + (x1 - x0) * (index + 1) / Quarter.entries.size
            val color = if (sun.sync.next.quarter == quarter) palette.sol else palette.solDim
            val anchor = if (index == Quarter.entries.size - 1) TextAnchor.End else TextAnchor.Middle
            ink.line(Offset(x, y + 9), Offset(x, y + 14), color, 1f)
            ink.text(quarter.name, Offset(x, y + 24), theme.engraved(6.2f, color, tracking = 0.18f), anchor)
            quarterDates?.getOrNull(index)?.let { ink.text(it, Offset(x, y + 35), theme.earthText(7.5f), anchor, opacity = earth) }
        }

        point?.let { Marks.nowPoint(it, 1.9f, palette.sol, ink) }

        // The window of the wave below, marked on the lane.
        if (window == null) return
        val from = (x0 + window.start.toFloat() * helion).coerceIn(x0, x1)
        val to = (x0 + window.endInclusive.toFloat() * helion).coerceIn(x0, x1)
        if (to <= from && (window.start < 0 || window.endInclusive > Sync.helions)) return
        val end = max(to, from + 1)
        ink.stroke(polyline(listOf(Offset(from, y + 6), Offset(from, y + 9.5f), Offset(end, y + 9.5f), Offset(end, y + 6))), palette.lumen, 0.9f)
    }
}
