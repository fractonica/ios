package org.fractonica.clock.screens.wave

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.fractonica.clock.model.EarthField
import org.fractonica.kit.Sync
import org.fractonica.look.LayoutClass
import org.fractonica.look.rect
import kotlin.math.min
import org.fractonica.kit.Unit as ClockUnit

/**
 * Where everything on the WAVE screen is (DESIGN.md §7, "Timeline").
 *
 * Phone, as designed: stamp y 136, Sun lane axis y 232, wave axis y 380 (half-cycle radius 52, so one cycle is 208 pt), threshold
 * rule y 468, straight limb y 522, list from y 583 at pitch 22.4. In Earth mode the row of Earth tumblers needs room under the
 * stamp, so everything below the stamp slides down by [earthShift] and the list closes up a little.
 *
 * The desktop arrangement is this app's own (the design draws none): the stamp top left with the Sun's lane beside it, the wave
 * across the whole width under one hairline, the limb under it and the list in two columns. Nothing moves there when the mode
 * changes.
 *
 * `earth` in the functions below is 0 in pure mode, 1 in Earth mode, and in between while the mode cross-fades.
 */
data class WaveLayout(
    val layout: LayoutClass,

    /** Left and right margins of the text. */
    val left: Float,
    val right: Float,
    /** Baseline of the screen's title. */
    val title: Offset,

    // The "go to" field: its whole frame and the text's baseline.
    val goToFrame: Rect,
    val goToBaseline: Float,

    // The stamp: nine columns from `stampLeft` to `stampRight`.
    val stampLeft: Float,
    val stampRight: Float,
    /** Baselines of the caption row (MOMENT … NOW) and of the terms. */
    val captionY: Float,
    val stampY: Float,
    val stampSize: Float,
    /** A ghosted neighbour: its size, and how far apart the values of a tumbler sit (one step of a drag). */
    val ghostSize: Float,
    val tumblerPitch: Float,
    /** The Earth row under the stamp, on the same nine columns. */
    val earthRowY: Float,
    val earthSize: Float,
    val earthGhostSize: Float,
    val earthPitch: Float,
    /** Where the NOW mark ends (its right edge), on the caption row. */
    val nowMarkRight: Float,

    // The Sun's lane: one sync from `sunLeft` to `sunRight` on the axis `sunY`.
    val sunLeft: Float,
    val sunRight: Float,
    val sunY: Float,

    // The wave: the window it is seen through, the fixed hairline, the axis, the radius of one half-cycle.
    val waveLeft: Float,
    val waveRight: Float,
    val hairlineX: Float,
    val waveY: Float,
    val halfRadius: Float,
    /** Nested levels wanted on the wave, and cycles read each side of the hairline. */
    val depth: Int,
    val reach: Int,

    // The straight limb.
    val limb: Offset,
    val limbSpan: Int,

    // The list of next thresholds: its title, its columns, its rows.
    val listTitle: Offset,
    val listColumns: List<ClosedFloatingPointRange<Float>>,
    val listY: Float,
    val listPitch: Float,
    /** The pitch in Earth mode (the phone closes the rows up to make room). */
    val listEarthPitch: Float,
    val rowsPerColumn: Int,
    /** How far inside a column's right edge the Earth text ends. */
    val listEarthInset: Float,

    /** How far everything below the stamp slides down in Earth mode. */
    val earthShift: Float,
    /**
     * How much further the limb and the list slide: the clock times under the wave's thresholds need the room the limb's ticks
     * stand in.
     */
    val earthLimbDrop: Float,
) {
    // Derived measures

    /** The wave's own scale against the design's half-cycle radius of 52: the heights around the axis grow with it. */
    val waveScale: Float get() = halfRadius / 52

    /** Points per cycle of the focused level: two half-cycle diameters. */
    val cycleWidth: Float get() = 4 * halfRadius

    /** Width of one of the nine stamp columns. */
    val columnWidth: Float get() = (stampRight - stampLeft) / ClockUnit.entries.size

    /** Points per Helion on the Sun's lane. */
    val helionWidth: Float get() = (sunRight - sunLeft) / Sync.helions

    /** How far the lower part of the screen has slid for the Earth row. */
    fun shift(earth: Float): Float = earthShift * earth

    /** The same for the limb and the list under it. */
    fun lowerShift(earth: Float): Float = (earthShift + earthLimbDrop) * earth

    /** Centre of stamp column `index` (0 is the Alpha). */
    fun columnX(index: Int): Float = stampLeft + columnWidth * (index + 0.5f)

    /** The column an Earth field stands in: the weekday leads in column 0, the six fields follow in the order they are written. */
    fun earthColumn(field: EarthField): Int = field.ordinal + 1

    /** The term of the stamp at `x`: the nearest one beyond its ends. */
    fun unit(atX: Float): ClockUnit = ClockUnit.entries.let { it[column(atX).coerceIn(it.indices)] }

    /** The Earth field at `x`, the same way. */
    fun earthField(atX: Float): EarthField = EarthField.entries.let { it[(column(atX) - 1).coerceIn(it.indices)] }

    private fun column(atX: Float): Int = ((atX - stampLeft) / columnWidth).toInt()

    /** Baseline of list row `index` (soonest first, down the first column). */
    fun rowBaseline(index: Int, earth: Float): Float {
        val pitch = listPitch + (listEarthPitch - listPitch) * earth
        return listY + lowerShift(earth) + index % rowsPerColumn * pitch
    }

    fun rowColumn(index: Int): ClosedFloatingPointRange<Float> = listColumns[min(index / rowsPerColumn, listColumns.size - 1)]

    /** Rows that fit. */
    val maxRows: Int get() = rowsPerColumn * listColumns.size

    // Frames (hit areas, accessibility elements)

    /** One tumbler of the stamp. */
    fun stampFrame(index: Int): Rect = rect(stampLeft + columnWidth * index, stampY - 28, columnWidth, 54f)

    /** The whole stamp row (a drag starts on the column under the finger). */
    val stampRowFrame: Rect get() = rect(stampLeft, stampY - 28, stampRight - stampLeft, 54f)

    /** One Earth tumbler. */
    fun earthFrame(field: EarthField): Rect = rect(stampLeft + columnWidth * earthColumn(field), earthRowY - 18, columnWidth, 32f)

    val earthRowFrame: Rect get() = rect(stampLeft + columnWidth, earthRowY - 18, columnWidth * EarthField.entries.size, 32f)

    /** Below the mode toggle's own area, down into the ghost row. */
    val nowMarkFrame: Rect get() = rect(nowMarkRight - 110, captionY - 8, 116f, 22f)

    fun sunFrame(earth: Float): Rect = rect(sunLeft - 8, sunY + shift(earth) - 24, sunRight - sunLeft + 16, 54f)

    /** The band the wave is dragged in: from above the cycle names down to the threshold words. */
    fun waveFrame(earth: Float): Rect = rect(waveLeft, waveY + shift(earth) - 90 * waveScale, waveRight - waveLeft, 190 * waveScale)

    fun rowFrame(index: Int, earth: Float): Rect {
        val column = rowColumn(index)
        return rect(column.start, rowBaseline(index, earth) - 15, column.endInclusive - column.start, 20f)
    }

    val titleFrame: Rect get() = rect(title.x, title.y - 12, 70f, 18f)

    companion object {
        val phone = WaveLayout(
            LayoutClass.Phone, left = 20f, right = 373f, title = Offset(20f, 85f), goToFrame = rect(96f, 68f, 190f, 30f), goToBaseline = 85f,
            stampLeft = 20f, stampRight = 373f, captionY = 103f, stampY = 136f, stampSize = 15f, ghostSize = 12f, tumblerPitch = 23f,
            earthRowY = 183f, earthSize = 10.5f, earthGhostSize = 9f, earthPitch = 17f, nowMarkRight = 373f,
            sunLeft = 22f, sunRight = 371f, sunY = 232f,
            waveLeft = 0f, waveRight = 393f, hairlineX = 196.5f, waveY = 380f, halfRadius = 52f, depth = 2, reach = 1,
            limb = Offset(196.5f, 522f), limbSpan = 4,
            listTitle = Offset(20f, 560f), listColumns = listOf(20f..373f), listY = 583f, listPitch = 22.4f, listEarthPitch = 19f,
            rowsPerColumn = 8, listEarthInset = 105f, earthShift = 27f, earthLimbDrop = 8f,
        )
        val desktop = WaveLayout(
            LayoutClass.Desktop, left = 132f, right = 1224f, title = Offset(132f, 58f), goToFrame = rect(212f, 40f, 300f, 32f), goToBaseline = 58f,
            stampLeft = 132f, stampRight = 636f, captionY = 92f, stampY = 130f, stampSize = 18f, ghostSize = 13.5f, tumblerPitch = 26f,
            earthRowY = 186f, earthSize = 12f, earthGhostSize = 10f, earthPitch = 19f, nowMarkRight = 636f,
            sunLeft = 716f, sunRight = 1224f, sunY = 126f,
            waveLeft = 89f, waveRight = 1280f, hairlineX = 684f, waveY = 400f, halfRadius = 70f, depth = 3, reach = 3,
            limb = Offset(684f, 596f), limbSpan = 7,
            listTitle = Offset(132f, 652f), listColumns = listOf(132f..640f, 716f..1224f), listY = 678f, listPitch = 24f, listEarthPitch = 24f,
            rowsPerColumn = 4, listEarthInset = 110f, earthShift = 0f, earthLimbDrop = 0f,
        )

        fun standard(layout: LayoutClass): WaveLayout = if (layout == LayoutClass.Desktop) desktop else phone
    }
}
