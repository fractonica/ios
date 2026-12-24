package org.fractonica.kit

/**
 * A time-lapse preset (`frc_rate_t`, SPEC §15.5): a whole count of a unit shown per Blink of real time. There are eleven, from
 * real time up to a Gamma per Blink.
 */
@ConsistentCopyVisibility
data class TimeLapseRate internal constructor(
    /** The unit shown per Blink. */
    val unit: Unit,
    /** How many of it; 0 for real time. */
    val count: Int,
    /** Displayed time per real time: 1, 13, 65, 325, 1 625 ... */
    val factor: Long,
) {
    internal constructor(raw: LongArray) : this(Unit.entries[raw[0].toInt()], raw[1].toInt(), raw[2])

    /** Whether this is real time. */
    val isRealTime: Boolean get() = count == 0

    /** `"real time"`, `"4ι per Blink"`. */
    val text: String get() = Native.formatRate(unit.ordinal, count, factor)

    companion object {
        /** The eleven presets in order: real time, 13ν, λ, 5λ, ι, 4ι, η, 11η, ε, δ, γ per Blink (`FRC_RATE_COUNT`). */
        val presets: List<TimeLapseRate> = List(11) { TimeLapseRate(Native.ratePreset(it)) }

        /** Real time: one Blink per Blink. */
        val realTime: TimeLapseRate get() = presets[0]
    }
}

/**
 * A frequency said in cycles per Blink, **pB** (SPEC §15.5), as the exact ratio `numerator / denominator`. This is how pure mode
 * says a rate.
 */
data class BlinkRate(val numerator: Long, val denominator: Long) {
    /**
     * `"7 pB"`, `"2 772 pB"`, `"34.2 pB"`, `"0.75 pB"`; a rate below 1 pB whose reciprocal is whole, and any rate slower than 1 per
     * 25 Blinks, `"1 per N Blinks"` (`"1 per 5 Blinks"`, `"1 per 58 500 Blinks"`; design ruling 3); `"—"` for a zero part.
     */
    val text: String get() = Native.formatPerBlink(numerator, denominator)
}
