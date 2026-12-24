package org.fractonica.kit

/**
 * A moment said in Fractonica terms (`frc_date_t`, SPEC §15.3): ordinals of the major periods and the Nuclide, the Helion
 * **numbered from 1**, and **counts from 0** of completed Preons, Flavons and Blinks.
 *
 *     val date = Catalogue.saros141.date(at = instant)
 *     date.text(DateForm.Full)                       // "Alpha Hexafracton Valley, …, ε#7 34η 29ι 8λ 8ν"
 *     date.text(DateForm.Short, finest = Unit.Preon) // "Delta Difracton Node ε#7 34η 29ι"
 *     date.stamp                                     // "α#6 β#4 γ#4 δ#2 ε#7 34η 29ι 8λ 8ν"
 *
 * A date names a Blink; [Catalogue.instant] gives its first microsecond.
 */
data class FractonicaDate(
    /** 1 ... Alphas in the catalogue (global). */
    val alpha: Int,
    /** 1...5 in its Alpha. */
    val beta: Int,
    /** 1...5 in its Beta. */
    val gamma: Int,
    /** 1...5 in its Gamma. */
    val delta: Int,
    /** 1...13: the Nuclide in its Delta. */
    val epsilon: Int,
    /** 1...77: the Helion in its Nuclide. */
    val eta: Int = 1,
    /** 0...35: Preons completed in the Helion. */
    val iota: Int = 0,
    /** 0...24: Flavons completed in the Preon. */
    val lambda: Int = 0,
    /** 0...64: Blinks completed in the Flavon. */
    val nu: Int = 0,
    /**
     * The quarters the four major periods are in (the words after their names). [Catalogue.instant] ignores them: the counts
     * imply them.
     */
    val alphaQuarter: Quarter = Quarter.Peak,
    val betaQuarter: Quarter = Quarter.Peak,
    val gammaQuarter: Quarter = Quarter.Peak,
    val deltaQuarter: Quarter = Quarter.Peak,
) {
    internal constructor(raw: IntArray) : this(
        raw[0], raw[1], raw[2], raw[3], raw[4], raw[5], raw[6], raw[7], raw[8],
        Quarter.of(raw[9]), Quarter.of(raw[10]), Quarter.of(raw[11]), Quarter.of(raw[12]),
    )

    /** The date as the glue takes it. It clamps a field that does not fit its C type; the core then refuses that. */
    internal val raw: IntArray
        get() = intArrayOf(
            alpha, beta, gamma, delta, epsilon, eta, iota, lambda, nu,
            alphaQuarter.ordinal, betaQuarter.ordinal, gammaQuarter.ordinal, deltaQuarter.ordinal,
        )

    // Fields by unit (for the stamp's tumblers)

    /**
     * The field of [unit]: an ordinal from 1 for Alpha ... Nuclide and the Helion, a count from 0 for Preon, Flavon and Blink.
     */
    operator fun get(unit: Unit): Int = when (unit) {
        Unit.Alpha -> alpha
        Unit.Beta -> beta
        Unit.Gamma -> gamma
        Unit.Delta -> delta
        Unit.Nuclide -> epsilon
        Unit.Helion -> eta
        Unit.Preon -> iota
        Unit.Flavon -> lambda
        Unit.Blink -> nu
    }

    /** The same date with the field of [unit] set to [value]. */
    fun with(unit: Unit, value: Int): FractonicaDate = when (unit) {
        Unit.Alpha -> copy(alpha = value)
        Unit.Beta -> copy(beta = value)
        Unit.Gamma -> copy(gamma = value)
        Unit.Delta -> copy(delta = value)
        Unit.Nuclide -> copy(epsilon = value)
        Unit.Helion -> copy(eta = value)
        Unit.Preon -> copy(iota = value)
        Unit.Flavon -> copy(lambda = value)
        Unit.Blink -> copy(nu = value)
    }

    /** The quarter of a major period; `null` for a minor unit. */
    fun quarter(of: Unit): Quarter? = when (of) {
        Unit.Alpha -> alphaQuarter
        Unit.Beta -> betaQuarter
        Unit.Gamma -> gammaQuarter
        Unit.Delta -> deltaQuarter
        else -> null
    }

    // Text

    /**
     * The date written out.
     * @param form see [DateForm].
     * @param finest the last unit shown, `Delta` ... `Blink` (a coarser value is treated as `Delta`).
     */
    fun text(form: DateForm = DateForm.Full, finest: Unit = Unit.Blink): String =
        Native.formatDate(raw, form.ordinal, finest.ordinal)

    /**
     * The stamp (SPEC §15.3): letters down to the Blink, `"α#6 β#4 γ#4 δ#2 ε#7 34η 29ι 8λ 8ν"`. It identifies a moment exactly and
     * reads back with [parse].
     */
    val stamp: String get() = text(DateForm.Letters, Unit.Blink)

    /**
     * One term of the stamp, exactly as the stamp writes it: `"α#6"`, `"ε#7"` for Alpha ... Nuclide, `"34η"`, `"29ι"`, `"8ν"` for
     * Helion ... Blink. The quarters are not read.
     */
    fun term(unit: Unit): String = Native.formatDateTerm(raw, unit.ordinal)

    /** The nine terms of the stamp, Alpha first: joined by single spaces they are [stamp]. */
    val terms: List<String> get() = Unit.entries.map(::term)

    /**
     * The name of the Helion the date is in: [Fractonica.helionName] of [eta]. `null` only for a date whose `eta` is outside
     * 1...77 (a date the core returned always has a name).
     */
    val helionName: String? get() = Fractonica.helionName(eta)

    companion object {
        /**
         * Reads a date from any form [text] writes, and from plain ASCII shorthand (`"a#6 b#4 g#4 d#2 e#7 34h 29i"`); see
         * `frc_parse_date` for the rules. A leading Pentad and quarter words are skipped. The quarters of the result are `Peak`:
         * pass it through [Catalogue.instant] and [Catalogue.date] to normalise.
         * @param context supplies the parts a short form leaves out at the coarse end; `null` requires a full date.
         * @throws FractonicaException.Unparsable for text that is not a date.
         * @throws FractonicaException.InvalidArgument for a field out of range.
         */
        fun parse(text: String, context: FractonicaDate? = null): ParsedDate {
            val raw = Native.parseDate(text.encodeToByteArray(), context?.raw)
            return ParsedDate(FractonicaDate(raw), Unit.entries[raw[13]])
        }
    }
}

/** A date read from a text, and the finest unit that was written. */
data class ParsedDate(val date: FractonicaDate, val finest: Unit)

/** How a date is written (`frc_date_form_t`, SPEC §15.3). */
enum class DateForm {
    /** `Alpha Hexafracton Valley, Beta Tetrafracton Valley, Gamma Tetrafracton Node, Delta Difracton Node, ε#7 34η 29ι` */
    Full,

    /** `Delta Difracton Node ε#7 34η 29ι` */
    Short,

    /** `α#6 β#4 γ#4 δ#2 ε#7 34η 29ι` (down to the Blink: the stamp) */
    Letters,

    /** `δ#2 ε#7 34η 29ι` */
    ShortLetters,
}
