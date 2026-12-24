package org.fractonica.clock.screens.now

import androidx.compose.ui.geometry.Offset
import org.fractonica.clock.drawing.GlyphRenderer
import org.fractonica.clock.drawing.Marks
import org.fractonica.clock.model.readings.NowReading
import org.fractonica.look.Ink
import org.fractonica.look.TextAnchor
import org.fractonica.look.TextPiece
import org.fractonica.look.earthText
import org.fractonica.look.engraved
import org.fractonica.look.letter
import org.fractonica.look.line
import org.fractonica.look.text
import org.fractonica.look.value
import org.fractonica.look.width

/** The blocks both arrangements of the NOW screen share: the Pentad mark, the reading line, the Octant's block. Positions are the caller's. */
object NowPieces {
    /** The Pentad mark: the polygon with its vertices lit through the running Helion, the numeral inside it, and the words beside it. */
    fun pentadMark(reading: NowReading, center: Offset, words: String, wordsX: Float, wordSize: Float, baseline: Float, ink: Ink) {
        val pentad = reading.pentad ?: return
        val sol = ink.palette.sol
        Marks.pentad(center, radius = 10f, sides = pentad.helions, lit = pentad.helion, ink = ink)
        ink.text(reading.pentadNumeral, Offset(center.x, center.y + 3.2f), ink.theme.engraved(8f, sol, tracking = 0.05f), TextAnchor.Middle)
        ink.text(words, Offset(wordsX, baseline), ink.theme.engraved(wordSize, sol))
    }

    /**
     * The reading: `ε#7 34η 29ι` large, `8λ 8ν` at half size in ash.
     *
     * @param size the large size (38 phone, 50 desktop); the small is `trail`.
     * @param gap the space between large terms; `trailGap` between small ones.
     * @param width the room the line has; a longer one (`ε#13 77η 35ι 24λ 64ν` on the desktop) is set smaller, sizes and
     *   gaps alike.
     */
    fun readingLine(
        terms: List<String>, at: Offset, anchor: TextAnchor, size: Float, trail: Float, gap: Float, trailGap: Float, width: Float, ink: Ink,
    ) {
        val theme = ink.theme
        fun pieces(scale: Float): List<TextPiece> {
            val large = theme.value(size * scale, theme.type.readingWeight)
            val small = theme.value(trail * scale, theme.type.valueWeight, digits = ink.palette.ash)
            // The Nuclide, the Helion and the Preon are the reading proper; the Flavon and the Blink trail it.
            return terms.mapIndexed { index, term ->
                if (index < 3) TextPiece(term, large, (if (index == 0) 0f else gap) * scale)
                else TextPiece(term, small, (if (index == 3) gap else trailGap) * scale)
            }
        }
        val whole = pieces(1f)
        val natural = whole.fold(0f) { sum, piece -> sum + piece.gapBefore + ink.width(piece.text, piece.style) }
        ink.line(if (natural > width) pieces(width / natural) else whole, at, anchor)
    }

    /**
     * The running Helion's name (SPEC §15.7) at the top of NOW, large in the reading's face, and what it means in ash
     * capitals under it (`Jesse` over `GIFT`).
     *
     * @param at the name's baseline (centred on the phone, the panel's left edge on the desktop).
     * @param width the room the name and the meaning have; a longer one is set smaller.
     * @param meaningGap from the name's baseline down to the meaning's.
     */
    fun helionTitle(
        live: NowReading.Live, at: Offset, anchor: TextAnchor, nameSize: Float, width: Float, meaningSize: Float, meaningGap: Float, ink: Ink,
    ) {
        if (live.helionName.isEmpty()) return
        val theme = ink.theme
        fun fitted(size: Float, natural: Float) = if (natural > width) size * width / natural else size
        fun name(size: Float) = theme.letter(size, ink.palette.bone, theme.type.readingWeight)
        fun meaning(size: Float) = theme.engraved(size, ink.palette.ash, theme.type.dateTracking)
        ink.text(live.helionName, at, name(fitted(nameSize, ink.width(live.helionName, name(nameSize)))), anchor)
        if (live.helionMeaning.isEmpty()) return
        val size = fitted(meaningSize, ink.width(live.helionMeaning, meaning(meaningSize)))
        ink.text(live.helionMeaning, Offset(at.x, at.y + meaningGap), meaning(size), anchor)
    }

    /**
     * The Octant's block (SPEC §18), where the Sun's stood: the first four octal digits of its phase as one-stroke quinary
     * glyphs, then OCTANT (its ordinal), PHASE and SLIP (the first six octal digits of each), with their Earth lines (when
     * it began and ends, the slip as a length of time).
     *
     * @param glyphUnit the unit of a pair of ternary glyphs (the Sun's were drawn so).
     * @param pitch the distance between stems in quinary units.
     * @param columns the x of the three value columns.
     */
    fun octantBlock(
        octant: NowReading.OctantFigures?, earth: NowEarth?, earthOpacity: Float, glyphCentre: Offset, glyphUnit: Float, pitch: Float,
        columns: List<Float>, labelY: Float, valueY: Float, earthY: Float, valueSize: Float, earthSize: Float, ink: Ink,
    ) {
        if (octant == null) return
        val palette = ink.palette
        val theme = ink.theme
        GlyphRenderer.drawQuinaryRow(
            octant.glyphs, strokes = 1, glyphCentre, glyphUnit * GlyphRenderer.quinaryScale, pitch, palette.lumen, glow = theme.glow.glyph * 0.85f,
            ink = ink)
        val rows = listOf(
            Triple("Octant", octant.ordinal, earth?.octantStart), Triple("Phase", octant.phase, earth?.octantEnd), Triple("Slip", octant.slip, earth?.octantSlip))
        for ((x, row) in columns.zip(rows)) {
            val (label, value, line) = row
            ink.text(label, Offset(x, labelY), theme.engraved(7.2f, palette.ash))
            ink.text(value, Offset(x, valueY), theme.value(valueSize))
            if (!line.isNullOrEmpty() && earthOpacity > 0) ink.text(Ink.earth(line), Offset(x, earthY), theme.earthText(earthSize), opacity = earthOpacity)
        }
    }

    /**
     * One row of "next thresholds" (the desktop NOW column, the WAVE list): where on its ring the threshold sits, the
     * level's letter (or the Sun's sign), the quarter word, a dotted leader, the Earth time when there is one, and the span
     * until it.
     *
     * @param earthLine the Earth text, and `earth` its opacity (0: pure mode).
     * @param from the row's left edge, `to` its right one; `earthX`: where the Earth text ends.
     */
    fun upcomingRow(
        row: NowReading.Upcoming, earthLine: String?, earth: Float, from: Float, to: Float, earthX: Float, baseline: Float, ink: Ink,
    ) {
        val palette = ink.palette
        val theme = ink.theme
        val level = row.level
        Marks.quarter(row.threshold.quarter, Offset(from + 6, baseline - 4), if (level == null) palette.sol else palette.lumen, ink)
        if (level != null) {
            ink.text(level.name, Offset(from + 31, baseline), theme.letter(15f, palette.bone), TextAnchor.Middle)
        } else {
            // The Sun's sign: a ring with its centre.
            ink.circle(Offset(from + 31, baseline - 4.5f), radius = 4.6f, stroke = palette.sol, width = 1f)
            ink.circle(Offset(from + 31, baseline - 4.5f), radius = 1.1f, fill = palette.sol)
        }
        ink.text(
            row.threshold.quarter.name, Offset(from + 50, baseline - 1.5f), theme.engraved(7.5f, if (level == null) palette.solLabel else palette.ash))
        if (!earthLine.isNullOrEmpty() && earth > 0) {
            ink.text(Ink.earth(earthLine), Offset(earthX, baseline - 1), theme.earthText(10f), TextAnchor.End, opacity = earth)
        }
        ink.text(row.span, Offset(to, baseline), theme.value(15f), TextAnchor.End)
        // The leader stops short of whatever stands to its right.
        val leaderEnd = (to - 74) + ((earthX - 92) - (to - 74)) * earth
        ink.line(Offset(from + 88, baseline - 4), Offset(leaderEnd, baseline - 4), palette.etch1, width = 1f, dash = listOf(1f, 4f))
    }

    /** The label of a countdown: `η  END  IN`. */
    fun countdownLabel(countdown: NowReading.Countdown, withLetter: Boolean): String {
        val words = "${countdown.threshold.quarter.name} in"
        return if (withLetter) "${countdown.level.name} $words" else words
    }
}
