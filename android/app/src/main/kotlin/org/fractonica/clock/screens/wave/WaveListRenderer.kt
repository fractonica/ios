package org.fractonica.clock.screens.wave

import androidx.compose.ui.geometry.Offset
import org.fractonica.clock.model.readings.NowReading
import org.fractonica.clock.screens.now.NowPieces
import org.fractonica.look.Ink
import org.fractonica.look.engraved
import org.fractonica.look.text

/**
 * The list under the wave (DESIGN.md §7, §9): the next thresholds of the levels around the focus and of the Sun, soonest first, each
 * with the span from the moment shown. Earth mode adds when it falls, led by the Earth sign. The row itself is the one the NOW screen
 * draws ([NowPieces]).
 */
object WaveListRenderer {
    fun draw(rows: List<NowReading.Upcoming>, layout: WaveLayout, earthLines: List<String>?, earth: Float, ink: Ink) {
        // Outside the catalogue there is nothing to come: no heading over nothing.
        if (rows.isEmpty()) return
        ink.text(
            "Next thresholds", Offset(layout.listTitle.x, layout.listTitle.y + layout.lowerShift(earth)), ink.theme.engraved(6.8f, ink.palette.ash))
        rows.take(layout.maxRows).forEachIndexed { index, row ->
            val column = layout.rowColumn(index)
            NowPieces.upcomingRow(
                row, earthLines?.getOrNull(index), earth, from = column.start, to = column.endInclusive,
                earthX = column.endInclusive - layout.listEarthInset, baseline = layout.rowBaseline(index, earth), ink = ink)
        }
    }
}
