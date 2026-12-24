package org.fractonica.clock.screens.now

import androidx.compose.ui.geometry.Offset
import org.fractonica.clock.drawing.Marks
import org.fractonica.clock.model.readings.NowReading
import org.fractonica.look.Ink
import org.fractonica.look.TextAnchor
import org.fractonica.look.earthText
import org.fractonica.look.engraved
import org.fractonica.look.text
import org.fractonica.look.value
import kotlin.math.max
import kotlin.math.min

/**
 * The words and numbers of the NOW screen on the phone (DESIGN.md §7, 393 × 852): Pentad mark, date words, the reading, two
 * countdown columns with bead counters, and the Octant. The instrument and the limb are drawn by their own composables above
 * this.
 *
 * `earth` is 0 in pure mode and 1 in Earth mode; in between the Earth lines fade in and the blocks slide the few points the
 * design moves them (date words 534 → 528, reading 580 → 570 …).
 */
object NowPhoneRenderer {
    private const val CENTRE = 196.5f

    /**
     * @param top the design height at the view's top edge: 0 where the design's top band is on screen, up to 59 where the
     *   view gives it back (a screen with no safe area at its top).
     */
    fun draw(reading: NowReading, earthLines: NowEarth?, earth: Float, top: Float = 0f, ink: Ink) {
        val palette = ink.palette
        val theme = ink.theme
        NowPieces.pentadMark(reading, Offset(31f, 82f), reading.pentad?.name ?: "", wordsX = 50f, wordSize = 8f, baseline = 84.6f, ink = ink)
        // The running Helion's name at the top, between the Pentad and the mode, with what it means under it on the Pentad's
        // line: the band above the outermost ring (α at r 186.3, its top at y 90.7). Where the design's top band is not on
        // screen the name is set smaller, to stay below the view's edge.
        reading.live?.let { live ->
            val roomy = top < 50
            NowPieces.helionTitle(
                live, Offset(CENTRE, if (roomy) 74.5f else 77.5f), TextAnchor.Middle, nameSize = if (roomy) 24f else 19f, width = 140f,
                meaningSize = if (roomy) 6.5f else 6.2f, meaningGap = if (roomy) 12f else 10f, ink = ink)
        }

        val wordsY = 534 - 6 * earth
        val readingY = wordsY + 46 - 4 * earth
        val countY = readingY + 34 + 16 * earth
        // The foot of the screen: the Octant's block.
        val footY = 708 + 6 * earth
        Marks.fadingRule(Offset(20f, footY - 34), Offset(373f, footY - 34), ink)

        val live = reading.live
        if (live == null) {
            // Outside the catalogue the reading is replaced by one line.
            ink.text(
                reading.outOfCatalogue, Offset(CENTRE, readingY - 12), theme.engraved(9.5f, palette.ash, theme.type.dateTracking), TextAnchor.Middle)
            return
        }

        // The date: words for the finest major period, counts for the minors.
        live.majors.lastOrNull()?.let { delta ->
            ink.text(
                "${delta.name} · ${delta.quarter.name}", Offset(CENTRE, wordsY), theme.engraved(9.5f, palette.ash, theme.type.dateTracking),
                TextAnchor.Middle)
        }
        NowPieces.readingLine(
            live.terms, Offset(CENTRE, readingY), TextAnchor.Middle, size = 38f, trail = 19f, gap = 12f, trailGap = 6f, width = 393f - 2 * 20,
            ink = ink)
        if (earthLines != null && earth > 0) {
            ink.text(Ink.earth(earthLines.dateLine), Offset(CENTRE, readingY + 22), theme.earthText(11.5f, 0.04f), TextAnchor.Middle, opacity = earth)
        }

        // The next thresholds of the two periods on the instrument.
        live.countdowns.take(2).forEachIndexed { index, countdown ->
            val x = CENTRE + if (index == 0) -90 else 90
            val count = countdown.cycle.siblings
            Marks.beads(Offset(x, countY), count, countdown.cycle.local, pitch = min(8.2f, 150f / max(count - 1, 1)), ink = ink)
            ink.text(NowPieces.countdownLabel(countdown, withLetter = true), Offset(x, countY + 17), theme.engraved(7.5f, palette.ash), TextAnchor.Middle)
            ink.text(countdown.span, Offset(x, countY + 39), theme.value(19f), TextAnchor.Middle)
            val time = earthLines?.countdownTimes?.getOrNull(index)
            if (time != null && earth > 0) {
                ink.text(
                    Ink.earth("$time · ${earthLines.countdownDurations[index]}"), Offset(x, countY + 54), theme.earthText(9.5f), TextAnchor.Middle,
                    opacity = earth)
            }
        }
        // The rule between the two columns, when there are two (at the catalogue's closing instant nothing comes later and
        // none is listed).
        if (live.countdowns.size > 1) {
            ink.line(Offset(CENTRE, countY - 2), Offset(CENTRE, countY + 42 + 14 * earth), palette.etch2, theme.line.engraving)
        }

        NowPieces.octantBlock(
            live.octant, earthLines, earth, glyphCentre = Offset(62f, footY + 1), glyphUnit = 3.7f, pitch = 5f, columns = listOf(122f, 200f, 292f),
            labelY = footY - 10, valueY = footY + 12, earthY = footY + 27, valueSize = 18f, earthSize = 9f, ink = ink)
    }
}
