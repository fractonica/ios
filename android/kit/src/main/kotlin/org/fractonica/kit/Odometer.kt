package org.fractonica.kit

/**
 * Several glyphs side by side (`frc_odometer_t`, SPEC §5): the first digit is the coarse phase and each next one runs a full
 * cycle inside one state of its left neighbour. Two 2-stroke glyphs are 16 × 16 = 256 states per Helion (SPEC §15.3).
 *
 * **Redraw at [nextChange], do not poll**: the reading taken at that instant already shows the new state.
 */
@ConsistentCopyVisibility
data class Odometer internal constructor(
    /** Strokes per glyph. */
    val strokes: Int,
    /** States per digit, `4M`. */
    val stateCount: Int,
    /** Glyph state indices, coarsest first. */
    val digits: List<Int>,
    /**
     * When the finest digit next changes, strictly after the instant read. `null` at the catalogue's closing instant and for an
     * odometer of a bare phase: nothing to schedule.
     */
    val nextChange: Instant?,
) {
    internal constructor(raw: LongArray) : this(
        strokes = raw[0].toInt(),
        stateCount = raw[1].toInt(),
        digits = List(raw.size - 3) { raw[it + 3].toInt() },
        nextChange = Instant.orNull(raw[2]),
    )

    /**
     * The odometer of a bare fraction of a cycle.
     * @throws FractonicaException.InvalidArgument for strokes outside 1...5 or digits outside 1...4.
     */
    constructor(phase: Fraction, strokes: Int = 2, digits: Int = 2) : this(Native.odometerOfPhase(phase.raw, strokes, digits))

    /** The digits as glyphs, ready to draw, coarsest first. */
    val glyphs: List<Glyph> get() = digits.map { Glyph(it, strokes) }

    companion object {
        /** Most digits an odometer can have, 4 (`FRC_MAX_DIGITS`). */
        const val maxDigits = 4
    }
}
