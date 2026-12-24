package org.fractonica.clock.screens.now

import org.fractonica.clock.model.EarthText
import org.fractonica.clock.model.ShimCoreGaps
import org.fractonica.clock.model.readings.NowReading
import org.fractonica.kit.Fractonica
import org.fractonica.kit.Instant
import java.time.ZoneId

/**
 * The Earth translations of the NOW screen (DESIGN.md §9), made from the instants of a [NowReading].
 *
 * EARTH MODE ONLY: built only while the mode is Earth (or fading out of it). Every string comes from [EarthText] (the core's
 * Earth forms), the Octant's slip from the core's duration of the shim's microseconds.
 */
data class NowEarth(
    /** `THU 8 OCT 2026  ·  12:00:00 UTC`, under the reading. */
    val dateLine: String = "",
    /** Under each countdown: when the threshold falls (`12:56:12` on the day shown, `9 OCT 01:34` or `3 FEB 2028` further away). */
    val countdownTimes: List<String> = emptyList(),
    /** The duration until it (`56 min 12 s`). */
    val countdownDurations: List<String> = emptyList(),
    /** Under the Octant's values: when it began (`28 JUL 15:52`), when it ends (`29 JUL 01:47`, with its year beyond 300 days), … */
    val octantStart: String = "",
    val octantEnd: String = "",
    /** … and its slip as a length of time (`69 d 22 h`). */
    val octantSlip: String = "",
    /** When each upcoming threshold falls, in the order of `Live.upcoming`. */
    val upcoming: List<String> = emptyList(),
) {
    companion object {
        fun read(reading: NowReading, at: Instant, zone: ZoneId): NowEarth {
            val live = reading.live ?: return NowEarth()
            val octant = live.octant?.octant
            // A time of day alone only when the threshold is on the day shown.
            fun time(of: Instant?, seconds: Boolean = true) = of?.let { EarthText.`when`(it, from = at, zone, seconds) } ?: ""
            return NowEarth(
                dateLine = EarthText.dateLine(at, zone),
                countdownTimes = live.countdowns.map { time(it.threshold.instant) },
                countdownDurations = live.countdowns.map { row -> row.threshold.instant?.let { EarthText.duration(from = at, to = it) } ?: "" },
                octantStart = time(octant?.start, seconds = false),
                octantEnd = time(octant?.end, seconds = false),
                octantSlip = octant?.let { Fractonica.duration(ShimCoreGaps.octantSlipMicroseconds(it.slip), maxParts = 2) } ?: "",
                upcoming = live.upcoming.map { time(it.threshold.instant) },
            )
        }
    }
}
