package org.fractonica.clock.instrument

import org.fractonica.clock.model.EarthText
import org.fractonica.clock.model.readings.CounterReading
import org.fractonica.clock.model.readings.InstrumentReading
import org.fractonica.clock.model.readings.NowReading
import org.fractonica.kit.PentadForm
import java.time.ZoneId

/**
 * What assistive technology says for the rings of the instrument: each ring is one element whose description is its name
 * and whose state is its reading in the current mode.
 *
 * The readings are the core's texts, as on screen. Pure mode says nothing Earthly: the Earth parts are appended only when
 * `zone` is given, which the caller does in Earth mode alone.
 */
object InstrumentSpeech {
    /** The Sun's ring. */
    const val SUN_LABEL = "Sun ring"

    /** The hero ring: `Helion ring`. */
    fun heroLabel(reading: InstrumentReading): String = "${reading.spokenName} ring"

    /** `ε#7 34η, End in 6ι 16λ` (Earth mode adds `, Earth 12:56:12`). */
    fun heroValue(reading: InstrumentReading, outOfCatalogue: String, zone: ZoneId?): String {
        val live = reading.live ?: return outOfCatalogue
        val value = "${live.cycle.name}, ${live.nextThreshold.quarter.name} in ${live.nextSpan}"
        val instant = live.nextThreshold.instant
        return if (zone == null || instant == null) value else "$value, Earth ${EarthText.clock(instant, zone, seconds = true)}"
    }

    /** A counter ring: `Nuclide ring`, `Zeta ring`. */
    fun counterLabel(counter: CounterReading): String = "${counter.level.unit?.name ?: counter.level.word} ring"

    /** `Delta Difracton, Node`. */
    fun counterValue(counter: CounterReading, outOfCatalogue: String): String =
        counter.live?.let { "${it.cycle.name}, ${it.cycle.quarter.name}" } ?: outOfCatalogue

    /** `Solar sync 4 820, Pentad II, 2nd Helion, Node in 2η 24ι`. */
    fun sunValue(now: NowReading, zone: ZoneId?): String {
        val sun = now.live?.sun ?: return now.pentad?.name ?: now.outOfCatalogue
        val next = sun.sync.next
        return listOfNotNull(
            "Solar sync ${sun.number}",
            now.pentad?.text(PentadForm.Full, withHelion = true),
            "${next.quarter.name} in ${sun.nextSpan}",
            next.instant?.takeIf { zone != null }?.let { "Earth ${EarthText.dayClock(it, zone!!, seconds = true)}" },
        ).joinToString(", ")
    }
}
