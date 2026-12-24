package org.fractonica.kit

/**
 * A circular arc (`frc_arc_t`): the one ornament of the instrument. Every curve on screen is a carrier circle or an arc made from
 * one by [child] (design/astrolabe/DESIGN.md §1, §5).
 *
 * **The unit is the half-cycle.** Each half of a cycle is one arc, and the two halves bulge to opposite sides, so a cycle is an
 * S-shaped wave. A half-cycle of level L carries `Level.factor` half-cycles of level L + 1, standing on it and alternating
 * outward / inward; every arc is the carrier of the next:
 *
 *     // The focused cycle (level F) as a closed ring:
 *     val carrier = Arc.fullCircle(cx = 196.5f, cy = 277f, radius = 102f)
 *     val slots = 2 * focus.factor                        // half-cycles of level F + 1
 *     val child = carrier.child(m = slots, local = j, odd = j % 2 == 1)
 *     // Half-cycles of level F + 2 on that child:
 *     val m = focus.child!!.factor
 *     val grandchild = child.child(m = m, local = k, odd = (j * m + k) % 2 == 1)
 *
 * `odd` is the parity of the child's global half-cycle index ([Cycle.halfIndex]); even bulges outward. Which slot is being lit,
 * and how far, comes from [Cycle.localHalfIndex] and [Cycle.halfProgress] of the child level's running cycle: never from a
 * multiplied phase.
 *
 * Angles are radians measured like `atan2` with **y down** (screen coordinates): 0 is 3 o'clock and a positive sweep runs
 * clockwise.
 */
data class Arc(
    /** Centre. */
    val cx: Float,
    val cy: Float,
    val radius: Float,
    /** Angle of the arc's first point. */
    val start: Float,
    /** Signed angle travelled; negative is counter-clockwise. */
    val sweep: Float,
) {
    private constructor(raw: FloatArray) : this(raw[0], raw[1], raw[2], raw[3], raw[4])

    /**
     * Child [local] (0-based) of this arc divided into [m] slots: the circle through the two ends of its slot that meets this arc
     * at right angles.
     * @param m number of slots, the parent level's factor (twice it on a full-circle carrier). 1 returns this arc unchanged.
     * @param local which slot, `0 ..< m`.
     * @param odd the bulge side: the parity of the child's global half-cycle index.
     * @return the empty arc (all fields zero, [isEmpty]) when [m] is 0 or a slot would span π or more.
     */
    fun child(m: Int, local: Int, odd: Boolean): Arc =
        Arc(FloatArray(5).also { Native.arcChild(cx, cy, radius, start, sweep, m, local, odd, it) })

    /** The point at fraction 0...1 along the arc: where the point of now sits on the arc being lit. */
    fun point(at: Float): ArcPoint {
        val packed = Native.arcPoint(cx, cy, radius, start, sweep, at)
        return ArcPoint(Float.fromBits((packed ushr 32).toInt()), Float.fromBits(packed.toInt()))
    }

    /** Whether this is the empty arc the core returns for an impossible child. */
    val isEmpty: Boolean get() = radius == 0f && sweep == 0f

    companion object {
        /**
         * π as the core's arc functions use it (`FRC_PI`), the float nearest to it: build arcs that the core will divide from this
         * one, so that "half a turn" means the same on both sides.
         */
        const val pi = 3.14159265358979323846f

        /**
         * A full-circle carrier that starts at 12 o'clock and runs clockwise: the focused cycle of the hero ring (DESIGN.md §5: start
         * −π/2, sweep 2π). Give it `2 * factor` children (it needs at least 3).
         */
        fun fullCircle(cx: Float, cy: Float, radius: Float): Arc = Arc(cx, cy, radius, start = -pi / 2, sweep = 2 * pi)

        /**
         * Level-0 "wave" root: half-cycle [half] is a unit semicircle centred at `(2 * half + 1, 0)`, alternating above and below the
         * axis. Scale and translate it in the view for the wave screen.
         */
        fun waveRoot(half: Int): Arc = Arc(FloatArray(5).also { Native.arcWaveRoot(half, it) })
    }
}

/** A point of an [Arc]. */
data class ArcPoint(val x: Float, val y: Float)
