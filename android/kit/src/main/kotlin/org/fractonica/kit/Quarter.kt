package org.fractonica.kit

/**
 * The four quarters of a cycle, each **named by the threshold that ends it** (SPEC §6.2, `frc_quarter_t`): a cycle "in its
 * Peak quarter" is rising towards its peak.
 *
 * The same type names a threshold ([Threshold.quarter]): the Peak threshold is the instant at 1/4 of the cycle, End the
 * instant the next cycle begins. [name] is the core's own word, `"Peak"` (a test holds the two equal).
 */
enum class Quarter {
    /** Ends at 1/4: the glyph value reaches +M. */
    Peak,

    /** Ends at 2/4: value 0, falling. */
    Node,

    /** Ends at 3/4: value −M. */
    Valley,

    /** Ends at 4/4: the next cycle begins. */
    End;

    /** `"Peak"`, `"Node"` ..., or `"peak"`, `"node"` ... when [lowercase]. */
    fun name(lowercase: Boolean): String = Native.formatQuarter(ordinal, lowercase)

    internal companion object {
        /** A value outside the enum reads as `Peak`, which is also what the core stores when a quarter does not apply. */
        fun of(raw: Int): Quarter = entries.getOrElse(raw) { Peak }
    }
}
