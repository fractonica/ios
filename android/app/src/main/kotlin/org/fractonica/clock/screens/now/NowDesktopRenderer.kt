package org.fractonica.clock.screens.now

import androidx.compose.ui.geometry.Offset
import org.fractonica.clock.drawing.GlyphRenderer
import org.fractonica.clock.drawing.Marks
import org.fractonica.clock.model.readings.NowReading
import org.fractonica.kit.Level
import org.fractonica.kit.LevelKind
import org.fractonica.kit.PentadForm
import org.fractonica.look.Ink
import org.fractonica.look.TextAnchor
import org.fractonica.look.earthText
import org.fractonica.look.engraved
import org.fractonica.look.letter
import org.fractonica.look.text
import org.fractonica.look.value
import kotlin.math.max
import kotlin.math.min

/**
 * The words and numbers of the NOW screen on the desktop (DESIGN.md §7, 1280 × 800): the panel right of the instrument, from
 * the Helion's name at its top down to what comes next across the levels. `earth` as in [NowPhoneRenderer].
 */
object NowDesktopRenderer {
    const val LEFT = 842f
    const val RIGHT = 1224f

    fun draw(reading: NowReading, earthLines: NowEarth?, earth: Float, ink: Ink) {
        val palette = ink.palette
        val theme = ink.theme

        // The running Helion's name at the top, with what it means under it.
        reading.live?.let { live ->
            NowPieces.helionTitle(
                live, Offset(LEFT - 1, 46f), TextAnchor.Start, nameSize = 32f, width = RIGHT - LEFT, meaningSize = 8f, meaningGap = 17f, ink = ink)
        }

        reading.pentad?.let { pentad ->
            // The core's own wording: `Pentad II, 2nd Helion`.
            val words = pentad.text(PentadForm.Full, withHelion = true) ?: pentad.name
            NowPieces.pentadMark(reading, Offset(LEFT + 10, 89f), words, wordsX = LEFT + 32, wordSize = 9f, baseline = 92f, ink = ink)
        }

        val live = reading.live
        if (live == null) {
            ink.text(reading.outOfCatalogue, Offset(LEFT, 296f), theme.engraved(11f, palette.ash, theme.type.dateTracking))
            return
        }

        // The four major periods with their quarter words.
        var y = 132f
        for (major in live.majors) {
            val isFinest = major.level == live.majors.last().level
            ink.text(major.level.name, Offset(LEFT, y), theme.letter(15f, palette.ash))
            ink.text(major.name, Offset(LEFT + 30, y - 1), theme.engraved(11f, if (isFinest) palette.bone else palette.majorName, 0.26f))
            ink.text(major.quarter.name, Offset(RIGHT, y - 1), theme.engraved(9f, palette.ash), TextAnchor.End)
            ink.line(Offset(LEFT, y + 11), Offset(RIGHT, y + 11), palette.etch1, width = 1f)
            y += 30
        }

        // The reading.
        y += 44
        NowPieces.readingLine(
            live.terms, Offset(LEFT, y), TextAnchor.Start, size = 50f, trail = 24f, gap = 14f, trailGap = 8f, width = RIGHT - LEFT, ink = ink)
        if (earthLines != null && earth > 0) ink.text(Ink.earth(earthLines.dateLine), Offset(LEFT, y + 26), theme.earthText(13f), opacity = earth)
        y += 26 * earth

        // The period pair of the display model (SPEC §8).
        y += 62
        live.countdowns.take(2).forEachIndexed { index, countdown ->
            val x = LEFT + index * 196
            // The level's quinary glyph, as tall as the pair it replaced, where the pair stood.
            GlyphRenderer.drawQuinary(
                countdown.glyph.state, center = Offset(x + 30, y + 28), unit = 5.2f * GlyphRenderer.quinaryScale, color = palette.lumen,
                glow = theme.glow.glyph * 0.85f, ink = ink)
            ink.text(countdown.level.name, Offset(x + 78, y + 8), theme.letter(20f, palette.bone))
            ink.text(kindWord(countdown.level), Offset(x + 96, y + 7), theme.engraved(7.2f, palette.ash))
            val count = countdown.cycle.siblings
            val pitch = min(9.5f, 104f / max(count - 1, 1))
            Marks.beads(Offset(x + 81 + (count - 1) * pitch / 2, y + 22), count, countdown.cycle.local, pitch, ink = ink)
            ink.text(NowPieces.countdownLabel(countdown, withLetter = false), Offset(x + 78, y + 44), theme.engraved(7.2f, palette.ash))
            ink.text(countdown.span, Offset(x + 78, y + 62), theme.value(17f))
            val time = earthLines?.countdownTimes?.getOrNull(index)
            if (time != null && earth > 0) ink.text(Ink.earth(time), Offset(x + 78, y + 77), theme.earthText(10f), opacity = earth)
        }

        // The Octant, where the Sun's block was (the Sun stays on its ring).
        y += 132
        ink.line(Offset(LEFT, y - 30), Offset(RIGHT, y - 30), palette.etch2, theme.line.engraving)
        NowPieces.octantBlock(
            live.octant, earthLines, earth, glyphCentre = Offset(LEFT + 52, y + 22), glyphUnit = 4.6f, pitch = 5f,
            columns = listOf(LEFT + 122, LEFT + 208, LEFT + 302), labelY = y + 8, valueY = y + 32, earthY = y + 48, valueSize = 19f, earthSize = 10f,
            ink = ink)

        // What comes next, across the levels, soonest first (nothing at the closing instant: then no heading either).
        y += 104
        if (live.upcoming.isEmpty()) return
        ink.line(Offset(LEFT, y - 28), Offset(RIGHT, y - 28), palette.etch2, theme.line.engraving)
        ink.text("Next thresholds", Offset(LEFT, y - 8), theme.engraved(7.2f, palette.ash))
        live.upcoming.forEachIndexed { index, row ->
            NowPieces.upcomingRow(
                row, earthLines?.upcoming?.getOrNull(index), earth, from = LEFT, to = RIGHT, earthX = RIGHT - 100, baseline = y + 16 + index * 27,
                ink = ink)
        }
    }

    /**
     * What a level is, in the pair's heading: the unit's name, or "between" for a level between units (design/README.md
     * ruling 4). A level finer than the Blink has no word.
     */
    private fun kindWord(level: Level): String =
        level.unit?.name ?: if (level.kind == LevelKind.Between) level.kind.text else ""
}
