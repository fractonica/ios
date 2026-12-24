package org.fractonica.kit

/**
 * The nine named units, longest first (SPEC §15.1, `frc_unit_t`).
 *
 * Alpha, Beta, Gamma, Delta are the major periods (said in words); Nuclide, Helion, Preon, Flavon, Blink the minor units (said
 * in letters and counts). Dates and spans are written over this ladder. [name] is the core's own word, `"Helion"` (a test
 * holds the two equal).
 *
 * It hides Kotlin's own `Unit` wherever it is imported: a file that also writes `() -> Unit` imports this one under another
 * name (`import org.fractonica.kit.Unit as ClockUnit`) or writes `() -> kotlin.Unit`.
 */
enum class Unit {
    Alpha, Beta, Gamma, Delta, Nuclide, Helion, Preon, Flavon, Blink;

    /** A number, so that making the units does not make the levels, which are named after them. */
    private val levelIndex = Native.unitLevel(ordinal)

    /** The level the unit sits on: 0 1 2 3 4 6 8 10 12. */
    val level: Level get() = Level(levelIndex)

    /** Exact length in Blinks: 1 for the Blink, 65 for the Flavon, 58 500 for the Helion ... */
    val blinks: Long = Native.unitBlinks(ordinal)

    /** How many of the next finer unit make one of this unit: 36 Preons in a Helion; 0 for the Blink. */
    val parts: Int = Native.unitParts(ordinal)

    /** The Greek letter, e.g. `"η"`. */
    val symbol: String = Native.formatUnitSymbol(ordinal)

    /** The next finer unit; `null` for the Blink. */
    val finer: Unit? get() = entries.getOrNull(ordinal + 1)

    /** The next coarser unit; `null` for Alpha. */
    val coarser: Unit? get() = entries.getOrNull(ordinal - 1)

    /** `"Helion"` or `"Helions"`. */
    fun name(plural: Boolean): String = Native.formatUnitName(ordinal, plural)

    /**
     * How many of this unit make the next coarser unit, with that unit's symbol: the Helion is `"77 in ε"` (where its parent
     * LEVEL ζ holds 11), the Blink `"65 in λ"`. `null` for Alpha.
     */
    val inParentText: String? get() = attempt { Native.formatUnitInParent(ordinal) }
}
