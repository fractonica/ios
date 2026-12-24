package org.fractonica.clock.screens.lens

import androidx.compose.ui.geometry.Offset
import org.fractonica.clock.drawing.ClockMark
import org.fractonica.clock.drawing.Marks
import org.fractonica.clock.drawing.SealRenderer
import org.fractonica.clock.model.Screen
import org.fractonica.clock.model.readings.LensReading
import org.fractonica.clock.model.readings.title
import org.fractonica.look.Ink
import org.fractonica.look.InkTextStyle
import org.fractonica.look.TextAnchor
import org.fractonica.look.Weight
import org.fractonica.look.earthText
import org.fractonica.look.engraved
import org.fractonica.look.fitting
import org.fractonica.look.letter
import org.fractonica.look.text
import org.fractonica.look.value
import org.fractonica.look.width
import kotlin.math.min

/**
 * Draws the LENS (DESIGN.md §7, §9; design/astrolabe/screen4.png and screen4_pure.png): the title block, the ring ([LensRing]), the
 * lineage strip of seals, the data rows and the seven media. The straight limb at the bottom is a `LimbControl` laid over this by
 * [LensScreen].
 *
 * `earth` is 0 in pure mode and 1 in Earth mode. An Earth value never replaces a Fractonica one here (DESIGN.md §1, principle 5): it
 * is set beside it, in the Earth colour, led by the Earth sign; a column that is wholly Earth carries the sign once, in its heading.
 */
object LensRenderer {
    fun draw(reading: LensReading, layout: LensLayout, outOfCatalogue: String?, earth: Float, ink: Ink) {
        drawTitle(reading, layout, outOfCatalogue, ink)
        if (reading.ring != null) LensRing.draw(reading.ring, layout, earth, ink) else LensRing.drawSeal(reading.rung, layout, ink)
        drawLineage(reading, layout, ink)
        drawRows(reading.rows, layout, earth, ink)
        drawMedia(reading, layout, earth, ink)
    }

    // Title

    private fun drawTitle(reading: LensReading, l: LensLayout, outOfCatalogue: String?, ink: Ink) {
        val palette = ink.palette
        val theme = ink.theme
        ink.text(Screen.Lens.word, Offset(l.titleX + ClockMark.TITLE_SHIFT, l.titleY), theme.engraved(8.5f, palette.ash))
        ink.text(reading.ordinalLine, Offset(l.titleX, l.titleY + 14), theme.engraved(6.5f, palette.etch3))
        // design/README.md ruling 7: said once, where the screen begins.
        if (outOfCatalogue != null) ink.text(outOfCatalogue, Offset(l.titleX, l.titleY + 27), theme.engraved(6.5f, palette.ash))
        ink.text(reading.rung.name, l.letter, theme.letter(l.letterSize, palette.bone, Weight.THIN))
        ink.text(reading.rung.level.title, Offset(l.titleX, l.nameY), theme.engraved(l.nameSize, palette.bone, tracking = 0.34f))
        ink.text(reading.kindLine, Offset(l.titleX, l.kindY), theme.engraved(6.6f, palette.ash, tracking = 0.2f))
        val epithet = reading.epithet ?: return
        val color = when (epithet.tone) {
            LensReading.Epithet.Tone.Sun -> palette.solLabel
            LensReading.Epithet.Tone.VisibleLight -> palette.hAlpha
            LensReading.Epithet.Tone.Plain -> palette.etch3
        }
        ink.text(epithet.text, Offset(l.titleX, l.epithetY), theme.engraved(6.6f, color, tracking = 0.2f))
    }

    // Lineage

    /**
     * The exact prefix, then the factors that lead from the Alpha down to this rung, each level as its seal. A deep rung shows the last
     * few levels of its lineage; the dots say that it goes on upwards.
     */
    private fun drawLineage(reading: LensReading, l: LensLayout, ink: Ink) {
        val palette = ink.palette
        val theme = ink.theme
        val labelStyle = theme.engraved(7f, palette.ash)
        ink.text(reading.prefixLabel, Offset(l.lineageLeft, l.prefixY), labelStyle)
        val room = l.lineageRight - l.lineageLeft - ink.width(reading.prefixLabel, labelStyle) - 14
        // The exact digits of a deep rung are long: they are set smaller rather than cut.
        val style = prefixSizes.map { theme.value(it) }.let { styles ->
            styles.firstOrNull { style -> reading.prefix.any { ink.width(it, style) <= room } } ?: styles.last()
        }
        ink.text(ink.fitting(reading.prefix, style, room), Offset(l.lineageRight, l.prefixY + 1), style, TextAnchor.End)

        val shown = reading.lineage.takeLast(l.sealCount)
        val isCut = shown.size < reading.lineage.size
        val y = l.lineageY
        shown.forEachIndexed { slot, level ->
            val x = l.sealX + slot * l.sealPitch
            val isSelf = level == reading.rung.level
            val goesOn = slot == 0 && isCut
            if (goesOn) {
                // The lineage goes on upwards.
                for (dot in -1..1) ink.circle(Offset(x + dot * 5, y), 0.9f, fill = palette.etch3)
            } else {
                val color = if (!isSelf) palette.seal else if (reading.rung.isVisibleLight) palette.hAlpha else palette.lumen
                SealRenderer.draw(
                    level, Offset(x, y), extent = 11f, color = color, width = if (isSelf) 1f else 0.8f,
                    glow = if (isSelf && theme.glow.arc > 0) 0.5f else null, ink = ink)
                ink.text(level.name, Offset(x, y + 26), theme.letter(12f, if (isSelf) palette.bone else palette.ash), TextAnchor.Middle)
            }
            if (isSelf) return@forEachIndexed
            // The connector to the next level carries this level's factor.
            ink.line(Offset(x + 15, y), Offset(x + l.sealPitch - 15, y), palette.etch2, theme.line.engraving)
            if (!goesOn) {
                ink.text("${level.factor}", Offset(x + l.sealPitch / 2, y - 6), theme.letter(9.5f, palette.ash, Weight.REGULAR), TextAnchor.Middle)
            }
        }
    }

    private val prefixSizes = listOf(12.5f, 10.5f, 9f, 7.5f)

    // Data rows

    private fun drawRows(rows: List<LensReading.Row>, l: LensLayout, earth: Float, ink: Ink) {
        val palette = ink.palette
        val theme = ink.theme
        val labelStyle = theme.engraved(7f, palette.ash)
        val valueStyle = theme.value(12.5f)
        val earthStyle = theme.earthText(10.5f)
        val gap = 14f
        rows.take(l.maxRows).forEachIndexed { index, row ->
            val y = l.rowsY + index * l.rowPitch
            ink.text(row.label, Offset(l.rowsLeft, y), labelStyle)
            ink.line(Offset(l.rowsLeft, y + 9.5f), Offset(l.rowsRight, y + 9.5f), palette.etch1, 1f)
            val room = l.rowsRight - l.rowsLeft - ink.width(row.label, labelStyle) - 16
            val translations = if (earth > 0) row.earth.map(Ink::earth) else emptyList()
            val (pure, translation) = fit(row.pure, translations, room, gap, valueStyle, earthStyle, ink)
            var right = l.rowsRight
            if (pure != null) {
                ink.text(pure, Offset(right, y + 1), valueStyle, TextAnchor.End)
                right -= ink.width(pure, valueStyle) + gap
            }
            if (translation != null) ink.text(translation, Offset(right, y + 0.5f), earthStyle, TextAnchor.End, opacity = earth)
        }
    }

    /**
     * The most detailed wordings of a value and of its translation that fit the row together: the translation is kept whole while some
     * wording of the value still fits beside it.
     */
    private fun fit(
        pure: List<String>, earth: List<String>, room: Float, gap: Float, pureStyle: InkTextStyle, earthStyle: InkTextStyle, ink: Ink,
    ): Pair<String?, String?> {
        if (earth.isEmpty()) return (if (pure.isEmpty()) null else ink.fitting(pure, pureStyle, room)) to null
        if (pure.isEmpty()) return null to ink.fitting(earth, earthStyle, room)
        for (translation in earth) {
            val left = room - ink.width(translation, earthStyle) - gap
            val value = pure.firstOrNull { ink.width(it, pureStyle) <= left } ?: continue
            return value to translation
        }
        return pure.last() to earth.last()
    }

    // Media

    /**
     * One cycle of travel in the seven media of SPEC §16.3, on a logarithmic rule: pure as spans of light, Earth adds the metres in a
     * column of their own.
     */
    private fun drawMedia(reading: LensReading, l: LensLayout, earth: Float, ink: Ink) {
        val palette = ink.palette
        val theme = ink.theme
        val columnStyle = theme.engraved(7f, palette.etch3)
        val spanStyle = theme.value(12f)
        val wordStyle = theme.letter(9f, palette.ash, Weight.REGULAR)
        val earthStyle = theme.earthText(11f)
        val wordGap = 3.5f

        // Column widths: the spans of light at the right edge, the metres to their left, and the rule gives way to both.
        fun spanWidth(row: LensReading.MediumRow): Float =
            ink.width(row.span, spanStyle) + if (row.word.isEmpty()) 0f else wordGap + ink.width(row.word, wordStyle)
        val pureWidth = reading.media.maxOfOrNull(::spanWidth) ?: 0f
        val earthWidth = reading.media.maxOfOrNull { row -> row.earth?.let { ink.width(it, earthStyle) } ?: 0f } ?: 0f
        val earthRight = l.rowsRight - pureWidth - 16
        val ruleEndPure = min(l.ruleEnd, l.rowsRight - pureWidth - 12)
        val ruleEndEarth = min(l.ruleEnd, earthRight - earthWidth - 12)
        val ruleEnd = ruleEndPure + (ruleEndEarth - ruleEndPure) * if (earthWidth > 0) earth else 0f

        ink.text(reading.travelTitle, Offset(l.rowsLeft, l.mediaY), theme.engraved(7f, palette.ash))
        ink.text("length", Offset(l.rowsRight, l.mediaY), columnStyle, TextAnchor.End)
        if (earth > 0 && earthWidth > 0) {
            // A column wholly in Earth units: one Earth sign, in its heading.
            ink.text("length", Offset(earthRight, l.mediaY), columnStyle, TextAnchor.End, opacity = earth)
            Marks.earthSign(Offset(earthRight - ink.width("length", columnStyle) - 7, l.mediaY - 2.6f), earth, ink)
        }

        reading.media.forEachIndexed { index, row ->
            val y = l.mediaRowsY + index * l.mediaPitch
            val leads = index == 0
            ink.text(row.name, Offset(l.rowsLeft, y), theme.letter(11.5f, if (leads) palette.bone else palette.listText))
            if (ruleEnd - l.ruleStart >= 24) {
                val color = if (leads) palette.lumen else palette.lumenMid
                val mark = l.ruleStart + (ruleEnd - l.ruleStart) * row.place.toFloat()
                ink.line(Offset(l.ruleStart, y - 3.5f), Offset(ruleEnd, y - 3.5f), palette.etch1, 1f)
                ink.line(Offset(l.ruleStart, y - 3.5f), Offset(mark, y - 3.5f), color, if (leads) 1.3f else 1f)
                ink.circle(Offset(mark, y - 3.5f), 1.6f, fill = color)
            }
            var right = l.rowsRight
            if (row.word.isNotEmpty()) {
                ink.text(row.word, Offset(right, y), wordStyle, TextAnchor.End)
                right -= ink.width(row.word, wordStyle) + wordGap
            }
            ink.text(row.span, Offset(right, y), spanStyle, TextAnchor.End)
            if (row.earth != null) ink.text(row.earth, Offset(earthRight, y), earthStyle, TextAnchor.End, opacity = earth)
        }
    }
}
