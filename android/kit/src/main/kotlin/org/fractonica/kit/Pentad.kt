package org.fractonica.kit

/**
 * A Pentad: about a day, one of the four runs of Helions of a solar sync (`frc_pentad_t`, SPEC §7.5). A sync is Pentad I, II, III
 * (5 Helions each) and the Hypopentad (4). A date on screen leads with its Pentad, as a civil date leads with its weekday.
 *
 * The Hypopentad is drawn as a square wherever a Pentad is drawn as a pentagon (design/README.md, ruling 10): ask
 * [isHypopentad].
 */
@ConsistentCopyVisibility
data class Pentad internal constructor(
    /** Number of the sync it belongs to. */
    val sync: Int,
    /** 0 Pentad I, 1 Pentad II, 2 Pentad III, 3 Hypopentad. */
    val index: Int,
    /** The running Helion's place in the Pentad, 1...5 (1...4 in the Hypopentad). 0 for a Pentad asked for by number. */
    val helion: Int,
    /** Helions in this Pentad: 5, or 4 for the Hypopentad. */
    val helions: Int,
    /**
     * The place in the sync of its first Helion, 0, 5, 10 or 15: where the Pentad starts on the Sun's ring and lane. The same for
     * a Pentad cut at the catalogue's edge.
     */
    val first: Int,
    /** Start and end, cut at the catalogue's edges. */
    val start: Instant,
    val end: Instant,
) {
    internal constructor(raw: LongArray) : this(
        raw[0].toInt(), raw[1].toInt(), raw[2].toInt(), raw[3].toInt(), raw[4].toInt(), Instant(raw[5]), Instant(raw[6]),
    )

    /** Whether this is the fourth, shorter run (fractonica.h: index 3). */
    val isHypopentad: Boolean get() = index == 3

    /**
     * The Pentad in words or signs.
     *
     * | form | name | with the Helion |
     * |---|---|---|
     * | `Full` | `Pentad II` | `Pentad II, 3rd Helion` |
     * | `Short` | `⬠II` (Hypopentad `◻`) | `⬠II·3` |
     * | `Ascii` | `P2` (Hypopentad `H`) | `P2.3` |
     * | `Numeral` | `II` (Hypopentad: empty) | the same: never the Helion |
     *
     * `null` when [withHelion] is asked of a Pentad that has no running Helion (one asked for by number).
     */
    fun text(form: PentadForm = PentadForm.Full, withHelion: Boolean = false): String? =
        attempt { Native.formatPentad(sync, index, helion, helions, first, form.ordinal, withHelion) }

    /** `"Pentad II"`, `"Hypopentad"`. */
    val name: String get() = text(PentadForm.Full) ?: ""

    /** `"⬠II"`, `"◻"`. */
    val mark: String get() = text(PentadForm.Short) ?: ""

    /**
     * The numeral inside a drawn Pentad mark, `"I"`, `"II"`, `"III"`, and `""` for the Hypopentad, whose drawn square is the whole
     * mark.
     */
    val numeral: String get() = text(PentadForm.Numeral) ?: ""

    companion object {
        /** Pentads per sync, the Hypopentad included: [index] runs 0...3. */
        const val perSync = 4
    }
}

/** How a Pentad is written (`frc_pentad_form_t`). */
enum class PentadForm {
    /** `Pentad II` */
    Full,

    /** `⬠II` */
    Short,

    /** `P2` */
    Ascii,

    /** `II` alone (empty for the Hypopentad): the numeral of a drawn mark */
    Numeral,
}
