package org.fractonica.clock.screens.wave

import org.fractonica.clock.model.readings.NowReading
import org.fractonica.clock.model.readings.WaveEarth
import org.fractonica.clock.model.readings.WaveReading
import org.fractonica.clock.model.readings.title
import org.fractonica.kit.DateForm

/**
 * What assistive technology says for each block of the WAVE screen. Built from the core's own texts; the Earth translation is appended
 * only when one is passed, and one is made only in Earth mode, so pure mode has nothing Earthly to say. The translation is introduced
 * by the WORD `Earth`, as on every other screen; the drawn sign `⊕` is for the eye only.
 */
object WaveSpeech {
    /** `Earth 12:56:12`: an Earth text as it is spoken. */
    fun earth(text: String): String = "Earth $text"

    /** The wave: `34η, End in 6ι 16λ` (+ `, Earth 12:56:12`). */
    fun wave(reading: WaveReading, earth: WaveEarth?): String {
        val live = reading.live ?: return reading.outOfCatalogue
        // At the catalogue's closing instant nothing comes next.
        if (live.next.instant == null) return live.cycle.name
        return listOfNotNull(
            live.cycle.name, "${live.next.quarter.name} in ${live.nextSpan}", earth?.waveQuarters?.getOrNull(live.next.quarter.ordinal)?.let(::earth),
        ).joinToString(", ")
    }

    /** The Sun's lane: `Solar sync 4 820, drift −2η 23ι, Pentad II, Node in 2η 24ι`. */
    fun sun(reading: WaveReading, earth: WaveEarth?): String {
        val live = reading.live ?: return reading.outOfCatalogue
        val sun = live.sun ?: return ""
        val next = sun.sync.next
        val lane = listOfNotNull("Solar sync ${sun.number}", "drift ${sun.drift}", sun.currentPentad?.let(sun.pentads::getOrNull)?.name)
        val coming = if (next.instant == null) emptyList() else {
            listOfNotNull("${next.quarter.name} in ${sun.nextSpan}", earth?.sunQuarters?.getOrNull(next.quarter.ordinal)?.let(::earth))
        }
        return (lane + coming).joinToString(", ")
    }

    /** The label of a row of the list: `Preon Node`, `Sun Node`. */
    fun rowLabel(row: NowReading.Upcoming): String = "${row.level?.title ?: "Sun"} ${row.threshold.quarter.name}"

    /** Its value: the span, and in Earth mode when it falls. */
    fun rowValue(row: NowReading.Upcoming, earthLine: String?): String =
        if (earthLine.isNullOrEmpty()) row.span else "${row.span}, ${earth(earthLine)}"

    /** The whole moment: the date in words, and in Earth mode the date line. */
    fun moment(reading: WaveReading, earth: WaveEarth?): String {
        val date = reading.live?.date?.text(DateForm.Full) ?: return reading.outOfCatalogue
        return if (earth == null || earth.dateLine.isEmpty()) date else "$date, ${earth(earth.dateLine)}"
    }
}
