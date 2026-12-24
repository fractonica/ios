package org.fractonica.kit

/**
 * An exact position in Saros units: `ordinal + numerator / denominator` (the core's `frc_position_t`, SPEC §2.2).
 *
 * Eclipse `k` is position `k`; between eclipses position is linear in time. The app rarely needs it: cycles, dates and spans
 * are read directly.
 */
@ConsistentCopyVisibility
data class Position internal constructor(
    /** The eclipse at or before the instant. */
    val ordinal: Int,
    /** Time elapsed inside that Saros interval, in microseconds. */
    val numerator: Long,
    /** Length of that Saros interval, in microseconds. */
    val denominator: Long,
) {
    internal constructor(raw: LongArray) : this(raw[0].toInt(), raw[1], raw[2])

    /** The position as a number, about 1e-14 Saros of error. Display only. */
    val value: Double get() = Native.positionToDouble(ordinal, numerator, denominator)
}
