package org.fractonica.clock.instrument

import org.fractonica.clock.model.ShimCoreGaps
import org.fractonica.clock.model.WaveTrack
import org.fractonica.clock.model.readings.InstrumentReading
import org.fractonica.kit.Catalogue
import org.fractonica.kit.CivilTime
import org.fractonica.kit.Sync
import java.time.ZoneId

/**
 * The Earth-mode additions on the instrument (DESIGN.md §9): the civil days of the running sync hung on the Sun's ring (hour
 * ticks, 6-hour ticks, midnight ticks with the day of the month): 19 Helions against 4 days.
 *
 * EARTH MODE ONLY: built and drawn only when the mode is Earth (or fading out of it). Pure mode never constructs one.
 */
data class EarthLayer(
    /** The ticks on the Sun's ring. */
    val sunTicks: List<SunTick> = emptyList(),
) {
    data class SunTick(
        /** Where the tick sits on the ring, 0..1 of the sync: the place of its instant among the sync's 19 Helions, read from the core. */
        val fraction: Double,
        val kind: Kind,
        /** The day of the month, on a midnight tick. */
        val label: String?,
    ) {
        enum class Kind { Hour, SixHours, Midnight }
    }

    companion object {
        fun read(reading: InstrumentReading, clock: Catalogue, zone: ZoneId): EarthLayer =
            EarthLayer(reading.live?.sun?.sync?.let { sunTicks(it, clock, zone) }.orEmpty())

        /**
         * One tick per whole hour of the zone's wall clock inside the sync; the first instant of each civil day is a midnight
         * tick (also on a day whose midnight a daylight-saving change skips, which starts at 01:00).
         */
        private fun sunTicks(sync: Sync, clock: Catalogue, zone: ZoneId): List<SunTick> =
            ShimCoreGaps.civilHours(sync.start, sync.end, zone).mapNotNull { hour ->
                // In Helions from the sync's start: the running Helion's place and its phase, the core's (the Sun's lane uses the same line).
                val place = WaveTrack.cycles(clock, Sync.level, sync.start, hour.instant) ?: return@mapNotNull null
                val kind = when {
                    hour.startsDay -> SunTick.Kind.Midnight
                    hour.hour % 6 == 0 -> SunTick.Kind.SixHours
                    else -> SunTick.Kind.Hour
                }
                // The day of the month, a plain number (fractonica.h, `frc_format_civil_text`).
                SunTick(place / Sync.helions, kind, if (hour.startsDay) CivilTime(hour.instant, zone).day.toString() else null)
            }
    }
}
