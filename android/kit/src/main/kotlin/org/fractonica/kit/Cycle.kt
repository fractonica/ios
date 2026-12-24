package org.fractonica.kit

/**
 * One cycle of one level, and where an instant sits in it (`frc_cycle_t`, SPEC §3.2, §6.1).
 *
 * `start ..< end` is half-open; the end of cycle `c` is the start of `c + 1`. One exception: the catalogue's closing instant
 * belongs to the last cycle, so a reading taken exactly there has its instant at [end].
 *
 * Levels 19...21 have cycles shorter than a microsecond; read the note on `frc_cycle_t` in fractonica.h before relying on
 * `start < end` there.
 */
@ConsistentCopyVisibility
data class Cycle internal constructor(
    val level: Level,
    /** Global index of the cycle in the catalogue, 0-based. */
    val index: Long,
    /**
     * Index inside the parent cycle, 0-based. This is also the **sibling counter** of SPEC §6.1: light markers `0 ... local` of
     * [siblings]. For Alpha (no parent) it equals [index].
     */
    val local: Int,
    /** Cycles per parent; for Alpha, the number of Alphas in the catalogue. */
    val siblings: Int,
    /** The quarter the instant is in (`Peak` for a cycle asked for by index). */
    val quarter: Quarter,
    /**
     * Fraction of the cycle done, linear in position (zero for a cycle asked for by index). For lighting arcs; not for logic.
     */
    val phase: Fraction,
    /** First microsecond of the cycle. */
    val start: Instant,
    /** First microsecond after it; the closing instant when [isClipped]. */
    val end: Instant,
    /** Whether the catalogue ends inside this cycle. */
    val isClipped: Boolean,
) {
    internal constructor(raw: LongArray) : this(
        level = Level(raw[0].toInt()),
        index = raw[1],
        local = raw[2].toInt(),
        siblings = raw[3].toInt(),
        quarter = Quarter.of(raw[4].toInt()),
        phase = Fraction(raw[5].toInt()),
        start = Instant(raw[6]),
        end = Instant(raw[7]),
        isClipped = raw[8] != 0L,
    )

    // The header's navigation recipes (fractonica.h, "Navigating the tree")

    /** Global index of the parent cycle, one level coarser. `null` for Alpha. */
    val parentIndex: Long? get() = level.parent?.let(::ancestorIndex)

    /**
     * Global index of the first child cycle, one level finer. The children are the next [Level.factor] indices. `null` if it
     * does not fit 64 bits.
     */
    val firstChildIndex: Long? get() = times(index, level.factor)

    /**
     * Global index of this cycle's first descendant at a finer level: the first-child recipe applied once per level on the way
     * down. A running descendant's index minus this is how many of them are complete inside this cycle (at vector A: Preon index
     * − the Helion's first Preon = 29, the `29ι` of the reading and the lit graduations of the bezel). `null` for a coarser level
     * or when the index does not fit 64 bits.
     */
    fun firstDescendantIndex(at: Level): Long? {
        if (at < level) return null
        var descendant = index
        for (step in level.index until at.index) descendant = times(descendant, Level(step).factor) ?: return null
        return descendant
    }

    /**
     * Global index of the ancestor of this cycle at a coarser level: the parent recipe applied once per level on the way up. Two
     * cycles belong to the same ancestor when these agree. `null` for a finer level.
     */
    fun ancestorIndex(at: Level): Long? {
        if (at > level) return null
        var ancestor = index.toULong()
        for (step in level.index downTo at.index + 1) ancestor /= Level(step).siblings.toULong()
        return ancestor.toLong()
    }

    // Half-cycles, the unit of the arc geometry (fractonica.h, same place)

    /** Whether the instant is in the second half of the cycle. */
    val isInSecondHalf: Boolean get() = phase >= Fraction.half

    private val halfStep: Int get() = if (isInSecondHalf) 1 else 0

    /** Global half-cycle index: `2 * index + (phase >= half)`. Its parity is the `odd` argument of [Arc.child]. */
    val halfIndex: Long get() = 2 * index + halfStep

    /**
     * The running half-cycle's place among the half-cycles of the parent cycle: `2 * local + (phase >= half)`, in
     * `0 ..< 2 * siblings`. On a ring whose carrier is the parent cycle this is the slot being lit.
     */
    val localHalfIndex: Int get() = 2 * local + halfStep

    /**
     * The running half-cycle's place inside the parent's running HALF: [localHalfIndex] counted from the start of whichever half
     * of the parent the instant is in, in `0 ..< siblings`. A half-cycle arc of the parent level carries [siblings] half-cycle
     * arcs of this level (see [Arc]); this is the one being lit on it. (The parent is in its second half exactly when
     * `localHalfIndex >= siblings`.)
     */
    val halfIndexInParentHalf: Int get() = localHalfIndex.let { if (it >= siblings) it - siblings else it }

    /** How much of the running half-cycle is done: `phase << 1`. */
    val halfProgress: Fraction get() = Fraction(phase.raw shl 1)

    // Name

    /**
     * The cycle's name (SPEC §15.3): `"Delta Trifracton"` for a major level, `"ε#2"` for a Nuclide, and for a finer cycle where it
     * starts in its Nuclide, `"ε#2 5η 9ι"`.
     */
    val name: String get() = level.cycleName(index)

    /** The short name: `"δ#3"`, `"ε#2"`, or the finest placing count alone (`"9ι"`). */
    val shortName: String get() = level.cycleName(index, short = true)

    /**
     * Which of its siblings the cycle is, counted from one: `"8 of 9"` for [local] 7 of 9 siblings; an Alpha counts the Alphas of
     * the catalogue (`"6 of 18"`).
     */
    val placeText: String get() = Native.formatCyclePlace(level.index, index, local, siblings)

    private companion object {
        /** An unsigned product, or `null` when it does not fit. */
        fun times(index: Long, factor: Int): Long? {
            val unsigned = index.toULong()
            return if (unsigned > ULong.MAX_VALUE / factor.toULong()) null else (unsigned * factor.toULong()).toLong()
        }
    }
}

/** The five quarter points of a cycle. A point beyond the catalogue is `null`. */
@ConsistentCopyVisibility
data class CyclePoints internal constructor(
    val start: Instant?,
    val peak: Instant?,
    val node: Instant?,
    val valley: Instant?,
    val end: Instant?,
) {
    internal constructor(raw: LongArray) : this(
        Instant.orNull(raw[0]), Instant.orNull(raw[1]), Instant.orNull(raw[2]), Instant.orNull(raw[3]), Instant.orNull(raw[4]),
    )

    /** The instant of the threshold that ends [quarter]. */
    operator fun get(quarter: Quarter): Instant? = when (quarter) {
        Quarter.Peak -> peak
        Quarter.Node -> node
        Quarter.Valley -> valley
        Quarter.End -> end
    }
}

/** A threshold: which quarter boundary, and when (`frc_threshold_t`, SPEC §6.2). */
@ConsistentCopyVisibility
data class Threshold internal constructor(
    /** The quarter this boundary ends (a `Node` threshold is the node). */
    val quarter: Quarter,
    /**
     * When; `null` when it falls after the catalogue (asked at the closing instant) or does not apply ([Sync.next] of a sync
     * asked for by number).
     */
    val instant: Instant?,
) {
    internal constructor(quarter: Long, instant: Long) : this(Quarter.of(quarter.toInt()), Instant.orNull(instant))
}
