package org.fractonica.kit

import java.util.concurrent.ConcurrentHashMap

/**
 * One state of a phase glyph (`frc_glyph_t`, SPEC §4): the phase of a cycle written as a balanced-ternary numeral of 1...5
 * strokes.
 *
 * A glyph of `d` strokes has `4M` states, `M = (3^d − 1) / 2`: 16 states for 2 strokes, 52 for 3. To draw one see [path], and in
 * the app `Glyph.outline(unit, origin)`.
 */
class Glyph internal constructor(raw: IntArray) {
    /** State index, `0 ..< 4M`. */
    val index: Int = raw[0]

    /** The value, `−M ... +M`. */
    val value: Int = raw[1]

    /** +1 rising, 0 at peak and valley, −1 falling. */
    val derivative: Int = raw[2]

    /** Whether the dot is drawn: on the falling branch only (SPEC pitfall 5). */
    val isDotted: Boolean = raw[3] != 0

    /** Number of strokes, 1...5. */
    val strokes: Int = raw[4]

    /**
     * The balanced-ternary digits, −1 / 0 / +1, **least significant first** (the first is drawn at the top, SPEC §9.1). [strokes]
     * entries.
     */
    val trits: List<Int> = raw.drop(5)

    /**
     * State [index] (taken modulo the number of states) of a glyph of [strokes] strokes.
     * @throws FractonicaException.InvalidArgument for strokes outside 1...5.
     */
    constructor(index: Int, strokes: Int = 2) : this(Native.glyphFromIndex(index, strokes))

    /**
     * The glyph state a cycle shows at the threshold that ends a quarter (SPEC §6.2): the Peak is state M (phase ¼), the Node 2M
     * (½), the Valley 3M (¾) and the End state 0, the next cycle's start. With 2 strokes: 4, 8, 12 and 0.
     * @throws FractonicaException.InvalidArgument for strokes outside 1...5.
     */
    constructor(at: Quarter, strokes: Int = 2) : this(Native.glyphAtQuarter(at.ordinal, strokes))

    /** The same state in the descending family, `(index + 2M) mod 4M`. */
    val descending: Glyph get() = Glyph(Native.glyphIndexDescending(index, strokes), strokes)

    /**
     * The outline as the core lists it: the stem, one stroke per trit, then the dot if the glyph has one. Made once a state, for
     * a glyph is drawn many times.
     */
    val path: List<GlyphPathElement>
        get() = paths.getOrPut(this) { GlyphPathElement.list(Native.glyphPath(index, strokes)) }

    /**
     * The same glyph flattened to straight segments, each curve cut into [curveSteps] pieces (1...32). The dot is not included:
     * draw it from [path].
     */
    fun segments(curveSteps: Int = 8): List<GlyphSegment> {
        val raw = Native.glyphSegments(index, strokes, curveSteps)
        return List(raw.size / 4) { GlyphSegment(GlyphPoint(raw[4 * it], raw[4 * it + 1]), GlyphPoint(raw[4 * it + 2], raw[4 * it + 3])) }
    }

    /** Ink bounds of this glyph. */
    val bounds: GlyphBounds get() = bounds(strokes)

    /** The state and the number of strokes are the whole glyph; the rest follows from them. */
    override fun equals(other: Any?): Boolean = other is Glyph && other.index == index && other.strokes == strokes

    override fun hashCode(): Int = 31 * strokes + index

    override fun toString(): String = "Glyph(index=$index, strokes=$strokes)"

    companion object {
        private val paths = ConcurrentHashMap<Glyph, List<GlyphPathElement>>()

        /** Most strokes a glyph can have, 5 (`FRC_MAX_STROKES`). */
        const val maxStrokes = 5

        /** Coordinate units per design unit, 100 (`FRC_GLYPH_UNIT`). */
        const val unitsPerDesignUnit = 100

        /** Stroke thickness in the same units, 30 = 0.3 u (`FRC_GLYPH_INK`). Round caps and joins. */
        const val inkThickness = 30

        /** Radius of the dot in the same units, 30 (`FRC_GLYPH_DOT_RADIUS`). */
        const val dotRadius = 30

        /** The glyph of a bare fraction of a cycle: state `floor(phase * 4M)`. */
        fun ofPhase(phase: Fraction, strokes: Int = 2): Glyph = Glyph(Native.glyphIndexOfPhase(phase.raw, strokes), strokes)

        /** `M`, the extreme value of a glyph of [strokes] strokes; 0 for an invalid stroke count. */
        fun extreme(strokes: Int): Int = Native.glyphExtreme(strokes)

        /** `4M`, the number of states: 16, 52, 160 ... */
        fun stateCount(strokes: Int): Int = Native.glyphStates(strokes)

        /** Ink bounds of any glyph of [strokes] strokes: x −215...215, y −220...(300 × strokes + 15). All zero for an invalid count. */
        fun bounds(strokes: Int): GlyphBounds = Native.glyphBounds(strokes).let { GlyphBounds(it[0], it[1], it[2], it[3]) }
    }
}
