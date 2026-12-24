package org.fractonica.kit

/**
 * An Octant: 8¹⁵ = 2⁴⁵ cycles of the υ rung, about a year (365.41 days), counted from the catalogue's FIRST eclipse
 * (`frc_octant_t`, SPEC §18). Its [value] is fifteen octal digits; its [slip] says how far it has fallen behind a year that keeps
 * step with the Sun, in the same ticks.
 */
@ConsistentCopyVisibility
data class Octant internal constructor(
    /** 0 for the 1st Octant, which begins at the catalogue's first eclipse. */
    val index: Int,
    /** υ cycles since the Octant began, 0 ..< 2⁴⁵: fifteen octal digits ([digit]). */
    val value: Long,
    /**
     * floor(2⁴⁵ (t − E[0]) / [yearMicroseconds]) minus the υ index: how far the reading is behind a year that keeps step with the
     * Sun, in υ ticks (SPEC §18.3).
     */
    val slip: Long,
    /** The Octant's first microsecond. */
    val start: Instant,
    /** The next Octant's first microsecond; `null` when the catalogue ends first. */
    val end: Instant?,
) {
    internal constructor(raw: LongArray) : this(raw[0].toInt(), raw[1], raw[2], Instant(raw[3]), Instant.orNull(raw[4]))

    /** Digit [k] of the value, 1 (eighths of the Octant) ... 15 (υ), 0...7; 0 for [k] outside 1...15. */
    fun digit(k: Int): Int = digit(k, value)

    companion object {
        /** The rung an Octant counts: υ, level 19 (`FRC_OCTANT_LEVEL`). */
        val level = Level(19)

        /** Octal digits of a value: 15 (`FRC_OCTANT_DIGITS`). */
        const val digitCount = 15

        /** Bits of a value: 45 (`FRC_OCTANT_BITS`). */
        const val bits = 45

        /**
         * The year the slip is measured against, the mean tropical year 365.24219 days, in microseconds (`FRC_OCTANT_YEAR_US`).
         */
        const val yearMicroseconds = 31_556_925_216_000L

        /** Digit [k] of any value in an Octant's fifteen digits (a slip's too). */
        fun digit(k: Int, of: Long): Int = Native.octantDigit(of, k)
    }
}
