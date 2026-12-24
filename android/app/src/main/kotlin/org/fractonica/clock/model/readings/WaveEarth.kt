package org.fractonica.clock.model.readings

import org.fractonica.clock.model.EarthText
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.kit.Quarter
import org.fractonica.kit.Sync
import org.fractonica.kit.attempt
import java.time.ZoneId

/**
 * The Earth translations of the WAVE screen (DESIGN.md §9, "Timeline"), made from the instants of a [WaveReading].
 *
 * EARTH MODE ONLY: built only while the mode is Earth (or fading out of it). Every string comes from [EarthText], which takes the core's
 * Earth forms.
 */
data class WaveEarth(
    /** The Earth date-time row, field by field (the Earth tumblers). */
    val fields: EarthText.EarthFields? = null,
    /** The same as one line, for speech: `THU 8 OCT 2026 · 12:00:00 UTC`. */
    val dateLine: String = "",
    /** Under the Sun's quarters (Peak, Node, Valley, End): `9 OCT 01:34`. */
    val sunQuarters: List<String> = emptyList(),
    /** Under the wave's quarters: `12:56:12`, or a date for a long cycle. */
    val waveQuarters: List<String> = emptyList(),
    /** When each upcoming threshold falls, in the order of `Live.upcoming`. */
    val upcoming: List<String> = emptyList(),
) {
    companion object {
        fun read(reading: WaveReading, clock: Catalogue, at: Instant, zone: ZoneId): WaveEarth {
            val live = reading.live ?: return WaveEarth()
            fun falls(threshold: Instant?) = threshold?.let { EarthText.`when`(it, from = at, zone = zone) }.orEmpty()
            return WaveEarth(
                fields = EarthText.earthFields(at, zone),
                dateLine = EarthText.dateLine(at, zone),
                sunQuarters = live.sun?.let { sunQuarters(clock, of = it.sync) }.orEmpty().map { quarter ->
                    quarter?.let { EarthText.dayClock(it, zone, seconds = false) }.orEmpty()
                },
                waveQuarters = Quarter.entries.map { falls(live.points[it]) },
                upcoming = live.upcoming.map { falls(it.threshold.instant) },
            )
        }

        /**
         * The four quarter boundaries of a sync, each asked of the core: the next boundary after the sync's start is its Peak, the next
         * after that its Node, and so on to its End.
         */
        private fun sunQuarters(clock: Catalogue, of: Sync): List<Instant?> {
            var from: Instant? = of.start
            return Quarter.entries.map {
                from = from?.let { boundary -> attempt { clock.sync(at = boundary).next.instant } }
                from
            }
        }
    }
}
