package org.fractonica.clock.screens.wave

import androidx.compose.ui.geometry.Offset
import org.fractonica.clock.model.EarthField
import org.fractonica.clock.model.EarthText
import org.fractonica.clock.model.StampField
import org.fractonica.clock.model.readings.StampGhosts
import org.fractonica.clock.model.readings.WaveReading
import org.fractonica.look.Ink
import org.fractonica.look.InkTextStyle
import org.fractonica.look.TextAnchor
import org.fractonica.look.earthText
import org.fractonica.look.engraved
import org.fractonica.look.text
import org.fractonica.look.value
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The stamp of the WAVE screen (DESIGN.md §8, "Through time"): the moment as a row of nine tumblers, `α#6 β#4 γ#4 δ#2 ε#7 34η 29ι
 * 8λ 8ν`, each on its own rule; the selected one shows its neighbours ghosted above and below. In Earth mode a second row stands
 * under it on the same columns: the Earth date-time, whose six fields are tumblers too.
 *
 * This file only draws. The gestures are in `WaveScreen.kt`, the stepping in `model/AppModelTimeTravel.kt`.
 */
object WaveStampRenderer {
    /** A tumbler in the hand: which one, and how far its column has been pulled from rest, in points (positive: downwards). */
    data class Pull(val field: StampField, val offset: Float)

    /**
     * @param selected the tumbler whose neighbours are shown.
     * @param ghosts its neighbours' texts.
     * @param pull the drag in progress, if any.
     * @param earthFields the Earth row's texts, and `earth` its opacity (0: pure mode).
     */
    fun draw(
        reading: WaveReading, layout: WaveLayout, selected: StampField, ghosts: StampGhosts, pull: Pull?, earthFields: EarthText.EarthFields?,
        earth: Float, ink: Ink,
    ) {
        val palette = ink.palette
        val theme = ink.theme
        ink.text("Moment", Offset(layout.stampLeft, layout.captionY), theme.engraved(6.8f, palette.etch3))
        val live = reading.live
        if (live == null) {
            // Outside the catalogue the stamp is replaced by one line.
            ink.text(
                reading.outOfCatalogue, Offset(layout.stampLeft, layout.stampY - 2), theme.engraved(9.5f, palette.ash, theme.type.dateTracking))
            return
        }

        val half = layout.columnWidth / 2 - 5
        val style = theme.value(layout.stampSize)
        val ghostStyle = theme.value(layout.ghostSize, digits = palette.etch3, letters = palette.etch3)
        live.terms.forEachIndexed { index, term ->
            val field = StampField.Unit(term.unit)
            val at = Offset(layout.columnX(index), layout.stampY)
            val column = Column(layout.tumblerPitch, lift = 4f, offset = pull?.takeIf { it.field == field }?.offset ?: 0f)
            drawTumbler(term.text, ghosts.takeIf { selected == field }, at, column, style, ghostStyle, ink)
            drawRule(at.x, half, layout.stampY + layout.stampSize * 0.6f, isSelected = selected == field, ink)
        }
        if (earthFields != null) ink.layer(earth) { drawEarthRow(earthFields, layout, selected, ghosts, pull, ink = this) }
    }

    /**
     * The Earth date-time on the stamp's columns: the weekday led by the Earth sign, then day, month, year, hour, minute and second,
     * each a tumbler on its own rule, then the zone, shown here and nowhere else.
     */
    private fun drawEarthRow(
        fields: EarthText.EarthFields, layout: WaveLayout, selected: StampField, ghosts: StampGhosts, pull: Pull?, ink: Ink,
    ) {
        val y = layout.earthRowY
        val style = ink.theme.earthText(layout.earthSize)
        val ghostStyle = ink.theme.earthText(layout.earthGhostSize).copy(color = ink.palette.etch3)
        ink.text(Ink.earth(fields.weekday), Offset(layout.columnX(0), y), style, TextAnchor.Middle)
        val half = layout.columnWidth / 2 - 7
        for (name in EarthField.entries) {
            val field = StampField.Earth(name)
            val at = Offset(layout.columnX(layout.earthColumn(name)), y)
            val column = Column(layout.earthPitch, lift = 2f, offset = pull?.takeIf { it.field == field }?.offset ?: 0f)
            drawTumbler(fields[name], ghosts.takeIf { selected == field }, at, column, style, ghostStyle, ink)
            drawRule(at.x, half, y + layout.earthSize * 0.6f, isSelected = selected == field, ink)
        }
        // The marks between the fields, as the date line writes them.
        val mark = style.copy(color = ink.palette.etch3)
        fun drawMark(sign: String, before: EarthField, y: Float) =
            ink.text(sign, Offset(layout.stampLeft + layout.columnWidth * layout.earthColumn(before), y), mark, TextAnchor.Middle)
        drawMark("·", EarthField.Hour, y)
        drawMark(":", EarthField.Minute, y - 0.6f)
        drawMark(":", EarthField.Second, y - 0.6f)
        ink.text(fields.zone, Offset(layout.columnX(layout.earthColumn(EarthField.Second) + 1), y), style, TextAnchor.Middle)
    }

    private fun drawRule(x: Float, half: Float, y: Float, isSelected: Boolean, ink: Ink) = ink.line(
        Offset(x - half, y), Offset(x + half, y), if (isSelected) ink.palette.lumen else ink.palette.etch2,
        if (isSelected) 1.2f else ink.theme.line.engraving)

    /**
     * A tumbler's column of values: the distance between neighbouring ones, how much lower than that the ghosts sit (the design sets
     * them 19 above and 27 below a 15 pt term: clear of its rule), and how far it is pulled from rest.
     */
    private class Column(val pitch: Float, val lift: Float, val offset: Float)

    /**
     * One tumbler: the value on its baseline and, when selected, the value one step earlier above it and one step later below it.
     * Pulled, the column slides and the value nearest the baseline is the bright one.
     */
    private fun drawTumbler(text: String, ghosts: StampGhosts?, at: Offset, column: Column, style: InkTextStyle, ghostStyle: InkTextStyle, ink: Ink) {
        if (ghosts == null) return ink.text(text, at, style, TextAnchor.Middle)
        fun value(value: String?, step: Int) {
            if (value == null) return
            // Distance from the baseline in steps: 0 is the value read.
            val distance = step + column.offset / column.pitch
            val away = min(abs(distance), 1f)
            val place = Offset(at.x, at.y + distance * column.pitch + column.lift * away)
            ink.text(value, place, style, TextAnchor.Middle, opacity = 1 - away)
            ink.text(value, place, ghostStyle, TextAnchor.Middle, opacity = (away * max(0f, 1.6f - abs(distance)) / 0.6f).coerceIn(0f, 1f))
        }
        value(ghosts.above, -1)
        value(text, 0)
        value(ghosts.below, 1)
    }
}
