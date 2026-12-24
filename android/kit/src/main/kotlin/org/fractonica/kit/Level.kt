package org.fractonica.kit

/**
 * A rung of the harmonic hierarchy, **zero-based**: level 0 is Alpha, level 6 the Helion, level 62 the last rung of the
 * spectral ladder (SPEC §3, §16.1).
 *
 * The API always takes levels. The user-facing number is [depth] (`index + 1`): "depth 7" is level 6 (SPEC pitfall 6).
 *
 * Two limits matter: static facts (name, factor, period, length) exist for all 63 levels; a reading at an instant (cycle,
 * glyph, odometer) exists for [isClockLevel] levels only, 0...21.
 */
@JvmInline
value class Level internal constructor(
    /** 0...62. */
    val index: Int,
) : Comparable<Level> {
    // Neighbours

    /** The user-facing number of the rung: `index + 1` (SPEC §3). */
    val depth: Int get() = index + 1

    /** The next coarser level; `null` for Alpha. */
    val parent: Level? get() = of(index - 1)

    /** The next finer level; `null` for the last rung. */
    val child: Level? get() = of(index + 1)

    /** The level [by] rungs finer (negative: coarser); `null` off the ladder. */
    fun offset(by: Int): Level? = of(index + by)

    /** Whether the clock reads this level at an instant (levels 0...21). */
    val isClockLevel: Boolean get() = index <= clockMax.index

    // Facts from the core

    /** Greek name (SPEC §3.4): `"α"` ... `"ω"`, then `"α1"` ... `"ο2"`. */
    val name: String get() = Rungs.names[index]

    /** The letter's English word: `"Alpha"` ... `"Omega"`, then `"Alpha1"` ... */
    val word: String get() = Rungs.words[index]

    /** What the level is in the notation: major, unit, between or sub-Blink. */
    val kind: LevelKind get() = LevelKind.entries[Native.levelKind(index)]

    /** How many cycles of the next finer level one cycle of this level contains: 5, 5, 5, 13, 7, 11, 9, 4, repeating. */
    val factor: Int get() = Rungs.factors[index]

    /** How many cycles of this level one cycle of its parent contains; 0 for Alpha, which has no parent. */
    val siblings: Int get() = Rungs.siblings[index]

    /**
     * P(level): cycles of this level per 4 Saros. `null` when the value does not fit 64 bits (levels above 22): use
     * [prefixText].
     */
    val prefix: Long? get() = Native.prefix(index).takeIf { it != 0L }

    /** P(level) as an exact decimal string, any level. */
    val prefixText: String get() = Native.formatPrefix(index)

    /** The named unit that sits on this level; `null` for a level that is not a unit (ζ θ κ μ and everything below the Blink). */
    val unit: Unit? get() = Unit.entries.getOrNull(Native.unitOfLevel(index))

    // Pure wording (design/README.md, rulings 2 and 3): what a level is, said without an Earth unit

    /**
     * How many of [unit] one cycle of this level holds, with the unit's symbol: the Helion is `"58 500ν"`, `"2 340λ"`, `"36ι"`
     * and `"1η"`; ζ is `"11η"`. `null` when the level is finer than the Blink (it holds no whole unit) or [unit] is coarser than
     * the level.
     */
    fun countText(unit: Unit): String? = attempt { Native.formatLevelInUnit(index, unit.ordinal) }

    /**
     * What one cycle of this level is made of, counted in LEVELS: `"9 θ"` for the Helion, `"5 β"` for Alpha, `"11 η1"` for ζ1.
     * `null` for the last rung.
     */
    val childrenText: String? get() = attempt { Native.formatLevelChildren(index) }

    /** How many cycles of this level its parent holds, with the parent's name: `"11 in ζ"` for the Helion. `null` for Alpha. */
    val inParentText: String? get() = attempt { Native.formatLevelInParent(index) }

    /** P(level) and the factors that make it: `"125 125 = 5 · 5 · 5 · 13 · 7 · 11"` for the Helion, `"1"` for Alpha. */
    val prefixFactorsText: String get() = Native.formatPrefixFactors(index)

    /**
     * The rate of this rung in cycles per Blink, from the exact ratio, for every level. Down to the Blink it is the text of
     * [BlinkRate.text]: `"1 pB"`, `"1 per 58 500 Blinks"` (the Helion). Finer than the Blink it is a whole number: `"7 pB"`,
     * `"2 772 pB"`, and in full for ζ1 `"142 033 641 750 000 pB"`.
     * @param digits `null` writes the number in full. 2...9 writes a rate of a million or more as a power of ten with that many
     *   significant digits, `"1.420 × 10¹⁴ pB"`. Other values are brought into 2...9.
     */
    fun rateText(digits: Int? = null): String = Native.formatLevelRate(index, digits?.coerceIn(2, 9) ?: 0)

    /**
     * A LENGTH said without metres: the span light in vacuum needs to cover the distance a wave in [medium] covers in one
     * period of this level. One Helion in the seven media reads `"1η"`, `"24ι 26ν"`, `"3.5ν"`, `"2.05ξ"`, `"5.15ο"`, `"1.80ο"`,
     * `"6.15χ"`. [withWord] appends `" light"`.
     */
    fun lightSpanText(medium: Medium = Medium.Vacuum, withWord: Boolean = true): String = lightSpanText(medium.speed, withWord)

    /**
     * The same for a speed of the caller's own.
     * @throws FractonicaException.InvalidArgument for a speed with a zero part.
     * @throws FractonicaException.Overflow for a span no [Span] can hold.
     */
    fun lightSpanText(speed: Speed, withWord: Boolean = true): String =
        Native.formatLightSpan(index, speed.numerator, speed.denominator, withWord)

    /**
     * The nominal length of one cycle of this level: ζ is `11η`, θ `4ι`, ξ `0.14ν`, ρ `<0.001ν`. Exact down to the Blink;
     * below it the length is cut to 2⁻³² Blink and from level 24 it is the zero span, so for a rung finer than the Blink say
     * its rate instead ([cyclesPerBlink]).
     */
    val span: Span get() = Span(Native.spanOfLevel(index))

    /**
     * The true rate of this level in cycles per Blink, exact and reduced: ξ 7, ο 77, π 693, ρ 2 772; Helion 1 / 58 500.
     * @throws FractonicaException.Overflow when the value does not fit 64 bits (levels above 35).
     */
    fun cyclesPerBlink(): BlinkRate = Native.levelPerBlink(index).let { BlinkRate(it[0], it[1]) }

    /**
     * The name of cycle [index] of this level; see [Cycle.name]. With [short]: `"δ#3"`, `"ε#2"`, `"9ι"`.
     * @throws FractonicaException.InvalidArgument for a level above [clockMax].
     */
    fun cycleName(index: Long, short: Boolean = false): String = Native.formatCycleName(this.index, index, short)

    // The spectral ladder (SPEC §16): what one cycle of a level IS in Earth units, for all 63 levels, laid from an interval,
    // `reference` (SPEC's tables) unless the caller says otherwise. EARTH MODE ONLY: the pure wordings of the same facts are
    // above.

    /**
     * T(L), the period of one cycle in seconds, to 17 digits.
     * @throws FractonicaException.InvalidArgument for an interval with a zero part.
     */
    fun period(interval: SarosInterval = SarosInterval.reference): Quantity =
        Quantity(Native.period(index, interval.numerator, interval.denominator))

    /** f(L), the frequency in hertz. */
    fun frequency(interval: SarosInterval = SarosInterval.reference): Quantity =
        Quantity(Native.frequency(index, interval.numerator, interval.denominator))

    /** The distance covered in one period at [speed], in metres. */
    fun length(interval: SarosInterval = SarosInterval.reference, speed: Speed = Speed.light): Quantity =
        Quantity(Native.length(index, interval.numerator, interval.denominator, speed.numerator, speed.denominator))

    /** `"5.052 h"`, `"310.9 ms"`, `"2.454 × 10⁻²⁵ s"`, with 1...9 significant digits. Empty for an interval with a zero part. */
    fun periodText(interval: SarosInterval = SarosInterval.reference, digits: Int = 4): String =
        attempt { Native.formatPeriod(index, interval.numerator, interval.denominator, digits.coerceIn(1, 9)) } ?: ""

    /** `"54.98 µHz"`, `"3.216 Hz"`. */
    fun frequencyText(interval: SarosInterval = SarosInterval.reference, digits: Int = 4): String =
        attempt { Native.formatFrequency(index, interval.numerator, interval.denominator, digits.coerceIn(1, 9)) } ?: ""

    /** `"93.21 Mm"`, `"656.3 nm"`. */
    fun lengthText(interval: SarosInterval = SarosInterval.reference, speed: Speed = Speed.light, digits: Int = 4): String =
        attempt {
            Native.formatLength(
                index, interval.numerator, interval.denominator, speed.numerator, speed.denominator, digits.coerceIn(1, 9),
            )
        } ?: ""

    /** The period in seconds as the nearest double, for a logarithmic rule, never for text; 0 for an interval with a zero part. */
    fun periodSeconds(interval: SarosInterval = SarosInterval.reference): Double =
        Native.periodSeconds(index, interval.numerator, interval.denominator)

    /** The frequency in hertz as the nearest double. */
    fun frequencyHertz(interval: SarosInterval = SarosInterval.reference): Double =
        Native.frequencyHz(index, interval.numerator, interval.denominator)

    /** The length in metres as the nearest double. */
    fun lengthMetres(interval: SarosInterval = SarosInterval.reference, speed: Speed = Speed.light): Double =
        Native.lengthMetres(index, interval.numerator, interval.denominator, speed.numerator, speed.denominator)

    /** The band the rung's frequency falls in, compared exactly. On the reference interval ζ1 (level 29) is [Band.Visible]. */
    fun band(interval: SarosInterval = SarosInterval.reference): Band =
        Band.entries[Native.band(index, interval.numerator, interval.denominator)]

    /**
     * One period counted by a timer that runs at [rate] ticks per second, rounded once from the exact value (SPEC §16.4).
     * @throws FractonicaException.Refused for a period under half a tick.
     * @throws FractonicaException.Overflow if the count does not fit 64 bits.
     * @throws FractonicaException.InvalidArgument for a zero rate.
     */
    fun deviceTicks(rate: Long, interval: SarosInterval = SarosInterval.reference): Long =
        Native.deviceTicks(index, interval.numerator, interval.denominator, rate)

    /**
     * The phase increment per sample of an oscillator with a phase of [bits] bits at [rate] samples per second.
     * @throws FractonicaException.Refused for a frequency above half the rate or a step that rounds to nothing.
     * @throws FractonicaException.InvalidArgument for a zero rate or bits outside 1...64.
     */
    fun deviceStep(rate: Long, bits: Int, interval: SarosInterval = SarosInterval.reference): Long =
        Native.deviceStep(index, interval.numerator, interval.denominator, rate, bits)

    override fun compareTo(other: Level): Int = index.compareTo(other.index)

    /** Developer-facing, e.g. `"Level 6 (η)"`. */
    override fun toString(): String = "Level $index ($name)"

    companion object {
        /** Number of rungs, 63 (`FRC_LEVEL_COUNT`). */
        const val count = 63

        /** Every rung, coarsest first. */
        val all: List<Level> = List(count, ::Level)

        /** The deepest level the clock reads at an instant, 21 (`FRC_CLOCK_MAX_LEVEL`). */
        val clockMax = Level(21)

        /** Levels 0...21, the ones with cycles, glyphs and odometers. */
        val clockLevels: List<Level> = all.subList(0, clockMax.index + 1)

        val alpha = Unit.Alpha.level
        val beta = Unit.Beta.level
        val gamma = Unit.Gamma.level
        val delta = Unit.Delta.level

        /** ε, level 4. */
        val nuclide = Unit.Nuclide.level

        /** η, level 6: the basic reading and the solar-sync level. */
        val helion = Unit.Helion.level

        /** ι, level 8. */
        val preon = Unit.Preon.level

        /** λ, level 10. */
        val flavon = Unit.Flavon.level

        /** ν, level 12: the finest unit. */
        val blink = Unit.Blink.level

        /** `null` unless [index] is 0...62. */
        fun of(index: Int): Level? = if (index in 0 until count) Level(index) else null
    }
}

/** What every frame asks of a rung, asked of the core once. */
private object Rungs {
    val names = Array(Level.count, Native::formatLevelName)
    val words = Array(Level.count, Native::formatLevelWord)
    val factors = IntArray(Level.count, Native::factor)
    val siblings = IntArray(Level.count, Native::siblings)
}

/** What a level is in the notation of SPEC §15 (`frc_level_kind_t`). */
enum class LevelKind {
    /** α β γ δ: said in words, with a fracton ordinal and a quarter word. */
    Major,

    /** ε η ι λ ν: the minor units, said in letters and counts. */
    Unit,

    /** ζ θ κ μ: levels of the hierarchy that are not units. */
    Between,

    /** ξ and finer: shorter than a Blink. */
    SubBlink;

    /** The kind in the words of design ruling 4: `"major"`, `"unit"`, `"between"`, `"sub-Blink"`. */
    val text: String get() = Native.formatLevelKind(ordinal)
}
