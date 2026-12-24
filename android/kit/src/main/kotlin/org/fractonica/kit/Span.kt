package org.fractonica.kit

/**
 * A length of time said in Fractonica terms (`frc_span_t`, SPEC §15.4): a signed count of Blinks plus a fraction of one. Spans
 * are measured in **position**, never in seconds, so they stay exact across eclipses.
 *
 *     val next = clock.nextThreshold(Level.helion, after = now)
 *     clock.span(from = now, to = next.instant!!).text()      // "6ι 16λ"
 *     Level.helion.span.text()                                // "1η"
 *
 * This is how pure mode says every countdown, offset and period.
 */
data class Span(
    val isNegative: Boolean = false,
    /** Whole Blinks. */
    val blinks: Long,
    /** The part of a Blink beyond them. */
    val fraction: Fraction = Fraction.zero,
) {
    internal constructor(raw: LongArray) : this(raw[0] != 0L, raw[1], Fraction(raw[2].toInt()))

    /** Whether the span has no length at all. */
    val isZero: Boolean get() = blinks == 0L && fraction == Fraction.zero

    /**
     * The span as counts over the unit ladder, greedily from the largest unit that fits.
     * @param maxParts at most this many parts (1...9).
     * @param keepZeros `false` gives up to [maxParts] non-zero parts; `true` the next [maxParts] consecutive units, zeros included.
     * @return at least one part (a sub-Blink span gives 0 Blinks).
     */
    fun parts(maxParts: Int = Unit.entries.size, keepZeros: Boolean = false): List<SpanPart> {
        val raw = Native.spanParts(isNegative, blinks, fraction.raw, maxParts, keepZeros)
        return List(raw.size / 2) { SpanPart(Unit.entries[raw[2 * it].toInt()], raw[2 * it + 1]) }
    }

    /**
     * The span as text: `"6ι 16λ"`, `"3η 5λ"` (zero parts skipped), `"−2ε 5η"`; led by the Blink and shorter than 10 Blinks it keeps
     * a decimal, `"2.6ν"`, `"0.14ν"`.
     * @param maxParts how many non-zero parts; `null` is the default precision of SPEC §15.4, two.
     */
    fun text(maxParts: Int? = null): String = Native.formatSpan(isNegative, blinks, fraction.raw, maxParts ?: 0, signed = false)

    /**
     * The span with its direction always said: `"+6ι 16λ"`, `"−20ι 8λ"`. A text that shows no digit of the span, `"0ν"` or
     * `"<0.001ν"`, has no sign. Parts as [text].
     */
    fun signedText(maxParts: Int? = null): String =
        Native.formatSpan(isNegative, blinks, fraction.raw, maxParts ?: 0, signed = true)

    /**
     * The span counted in whole units of ONE unit, cut toward zero: a drift of −6 236.9 Flavons is `"−6 236λ"`; never `"−0λ"`.
     */
    fun text(unit: Unit): String = Native.formatSpanInUnit(isNegative, blinks, fraction.raw, unit.ordinal)

    companion object {
        /** The zero span. */
        val zero = Span(blinks = 0)
    }
}

/** One count of a span over the unit ladder (`frc_span_part_t`): 6 Preons. */
data class SpanPart(val unit: Unit, val count: Long)
