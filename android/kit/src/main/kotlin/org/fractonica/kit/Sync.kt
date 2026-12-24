package org.fractonica.kit

/**
 * One solar sync and where an instant sits in it (`frc_sync_t`, SPEC §7): 19 Helions, about 4 civil days, counted from the
 * catalogue's anchor eclipse. It is the unit that locks the clock to the Sun.
 *
 * Do not derive the digits or the quarter from [phase], [start] or [end]: use [Catalogue.syncOdometer] and [quarter]
 * (core/AGENTS.md, "Common mistakes").
 */
@ConsistentCopyVisibility
data class Sync internal constructor(
    /** The sync's number: 0 at the anchor, negative before it. */
    val number: Int,
    /** The quarter of the sync the instant is in (`Peak` when asked by number). */
    val quarter: Quarter,
    /** The running Helion's place in the sync, 0...18: its slot on the Sun's ring and lane. 0 for a sync asked for by number. */
    val helion: Int,
    /** Fraction of the sync done, linear in **time** (zero when asked by number). */
    val phase: Fraction,
    val start: Instant,
    val end: Instant,
    /** Where the sync would start if a sync were exactly four days: anchor eclipse + [number] × 4 days. */
    val nominal: Instant,
    /**
     * `start − nominal` in microseconds: the drift against civil days. To SAY it in Fractonica terms measure [Catalogue.span] from
     * [nominal] to [start].
     */
    val driftMicroseconds: Long,
    /** The next quarter boundary of the sync, about a day away. Its instant is `null` for a sync asked for by number. */
    val next: Threshold,
) {
    internal constructor(raw: LongArray) : this(
        number = raw[0].toInt(),
        quarter = Quarter.of(raw[1].toInt()),
        helion = raw[2].toInt(),
        phase = Fraction(raw[3].toInt()),
        start = Instant(raw[4]),
        end = Instant(raw[5]),
        nominal = Instant(raw[6]),
        driftMicroseconds = raw[7],
        next = Threshold(raw[8], raw[9]),
    )

    companion object {
        /** The level a sync is counted in: 6, the Helion (`FRC_SYNC_LEVEL`). */
        val level = Level(6)

        /** Helions per sync, 19 (`FRC_SYNC_CYCLES`). */
        const val helions = 19

        /** Civil days a sync nominally lasts, 4 (`FRC_SYNC_DAYS`). */
        const val nominalDays = 4
    }
}
