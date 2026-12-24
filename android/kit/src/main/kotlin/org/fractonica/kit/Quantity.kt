package org.fractonica.kit

/**
 * An exact-to-17-digits decimal value, `mantissa × 10^exponent` (`frc_sci_t`): a period in seconds, a frequency in hertz or a
 * length in metres, rounded half-to-even once from the exact rational.
 *
 * **Earth mode only.** These are Earth units; pure mode says the same facts as spans and rates ([Span], [BlinkRate], and the pure
 * wording of [Level]).
 */
@ConsistentCopyVisibility
data class Quantity internal constructor(
    /** Exactly 17 significant digits: `10^16 <= mantissa < 10^17`. */
    val mantissa: Long,
    /** The power of ten. */
    val exponent: Int,
) {
    internal constructor(raw: LongArray, at: Int = 0) : this(raw[at], raw[at + 1].toInt())

    /** The nearest double. For plotting on a logarithmic rule; text comes from [text]. */
    val value: Double get() = Native.sciToDouble(mantissa, exponent)

    /**
     * The value the way SPEC §16.1 tabulates it: `"310.9 ms"`, `"5.052 h"`, `"72.12 y"`, `"3.216 Hz"`, `"93.21 Mm"`, and outside the
     * SI prefixes `"2.454 × 10⁻²⁵ s"`.
     * @param digits significant digits, 1...9.
     */
    fun text(kind: QuantityKind, digits: Int = 4): String =
        Native.formatQuantity(mantissa, exponent, kind.ordinal, digits.coerceIn(1, 9))

    companion object {
        /**
         * A value of the caller's own, to be written by the core's formatter ([text]): a device's rate, a band's edge. The mantissa
         * is brought to the 17 significant digits the core requires by moving the power of ten (`Quantity.of(48, 3)` is 48 kHz), so
         * the value is unchanged. `null` for a zero mantissa or one of more than 17 digits.
         */
        fun of(digits: Long, exponent: Int): Quantity? {
            if (digits !in 1 until 100_000_000_000_000_000) return null
            var mantissa = digits
            var power = exponent
            while (mantissa < 10_000_000_000_000_000) {
                mantissa *= 10
                power -= 1
            }
            return Quantity(mantissa, power)
        }
    }
}

/** What a [Quantity] measures; it selects the unit ladder of its text (`frc_quantity_t`). */
enum class QuantityKind {
    /** Seconds: ys ... ms, s, min, h, d, y. */
    Time,

    /** Hertz: pHz ... YHz. */
    Frequency,

    /** Metres: ym ... Pm. */
    Length,
}
