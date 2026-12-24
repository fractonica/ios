package org.fractonica.kit

/**
 * A fraction of a whole in unsigned 0.32 fixed point (the core's `frc_frac_t`): [raw] 0 is 0 and 2^32 would be 1.
 *
 * Used for the phase of a cycle or sync (how much of it is done) and for the part of a Blink in a [Span]. It is for drawing
 * (how much of an arc is lit). Decisions use indices, quarters and instants, never a phase (core/AGENTS.md).
 */
@JvmInline
value class Fraction(
    /** The 32 fraction bits. Unsigned: compare fractions, not these. */
    val raw: Int,
) : Comparable<Fraction> {
    /** The fraction as a number in 0 ..< 1, exact. */
    val value: Double get() = Native.fracToDouble(raw)

    override fun compareTo(other: Fraction): Int = Integer.compareUnsigned(raw, other.raw)

    companion object {
        val zero = Fraction(0)

        /** One half (`FRC_FRAC_HALF`). */
        val half = Fraction(0x80000000.toInt())

        /** One quarter (`FRC_FRAC_QUARTER`). */
        val quarter = Fraction(0x40000000)
    }
}
