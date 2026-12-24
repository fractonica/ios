package org.fractonica.kit

import kotlin.math.roundToLong

/**
 * A moment: Unix time in **microseconds** (UTC, every day 86 400 s). This is the core's `frc_time_t`, and the only time type
 * the kit takes or returns.
 *
 * The core's "no such instant" answer (a boundary beyond the catalogue) never appears as an `Instant`: the kit gives `null`.
 */
@JvmInline
value class Instant(
    /** Unix microseconds. */
    val microseconds: Long,
) : Comparable<Instant> {
    /** The same moment in Unix seconds, as the records have it. */
    val unixSeconds: Double get() = microseconds / 1_000_000.0

    /** This instant moved by a signed number of microseconds. */
    fun advanced(byMicroseconds: Long): Instant = Instant(microseconds + byMicroseconds)

    /**
     * Microseconds from [since] to this instant (negative when earlier). For scheduling a redraw; a length to SHOW is a [Span]
     * instead.
     */
    fun microseconds(since: Instant): Long = microseconds - since.microseconds

    override fun compareTo(other: Instant): Int = microseconds.compareTo(other.microseconds)

    /** Developer-facing. Never show it in pure mode. */
    override fun toString(): String = "Instant($microseconds µs)"

    companion object {
        /** The device clock, now. */
        val now: Instant
            get() = java.time.Instant.now().let { Instant(it.epochSecond * 1_000_000 + it.nano / 1_000) }

        /** Unix milliseconds as an instant; `null` when the value does not fit microseconds. */
        fun ofUnixMilliseconds(milliseconds: Long): Instant? = orNull(Native.timeFromMs(milliseconds))

        /** Unix seconds as an instant; `null` when the value does not fit microseconds. */
        fun ofUnixSeconds(seconds: Long): Instant? = orNull(Native.timeFromS(seconds))

        /**
         * The instant of a number of seconds, to the NEAREST microsecond (a `Double` of today's seconds cannot hold every one).
         * One beyond what microseconds can count is the first or last instant there is, far outside any catalogue.
         */
        fun ofUnixSeconds(seconds: Double): Instant =
            Instant(if (seconds.isNaN()) 0 else (seconds * 1_000_000).roundToLong())

        /** A value the core returned. */
        internal fun orNull(raw: Long): Instant? = if (raw == Native.NO_TIME) null else Instant(raw)
    }
}
