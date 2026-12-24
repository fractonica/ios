package org.fractonica.clock.model

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import org.fractonica.kit.BlinkRate
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Fraction
import org.fractonica.kit.Fractonica
import org.fractonica.kit.FractonicaException
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.kit.Octant
import org.fractonica.kit.Quantity
import org.fractonica.kit.QuantityKind
import org.fractonica.kit.Quarter
import org.fractonica.kit.SarosInterval
import org.fractonica.kit.Span
import org.fractonica.kit.attempt
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.roundToLong

/**
 * **TEMPORARY: the ONE place where the app composes what the core does not yet provide** (AGENTS.md hard rule 1). A view or a
 * reading that needs one of these calls it here. Each names the core function it waits for; what is asked of the core, with the
 * signatures, is in the iPhone app's `ShimCoreGaps.swift`, which this one follows line for line.
 *
 * Everything may be called in either mode, but for what stands under "Earth mode only".
 */
object ShimCoreGaps {
    /**
     * Whether the core writes a span as a number (`0.14ν`) rather than as the bound `<0.001ν` or `0ν` (fractonica.h,
     * `frc_format_span`: below a thousandth of a Blink). A period that would read as a bound is not said on the lens; the rung's
     * rate says it instead. Replace with `frc_span_is_legible`.
     */
    fun spanIsLegible(span: Span): Boolean = span.blinks > 0 || span.fraction.value >= 0.001

    /**
     * A length of time a board tells in milliseconds or seconds, as the span it is at an instant: the one that ends there, or that
     * begins there where the catalogue has only just begun. Replace with `frc_span_of_us`.
     */
    fun span(ofMicroseconds: Long, clock: Catalogue, at: Instant): Span? =
        attempt { clock.span(from = at.advanced(-ofMicroseconds), to = at) }
            ?: attempt { clock.span(from = at, to = at.advanced(ofMicroseconds)) }

    /**
     * A frequency a board tells in hertz, as cycles per Blink at an instant: hertz × the Blink's length there, kept as a ratio over
     * 10⁹ for the core to write. Never negative: the core writes magnitudes. Replace with `frc_hertz_per_blink`.
     */
    fun rate(hertz: Double, clock: Catalogue, at: Instant): BlinkRate? {
        val interval = attempt { clock.interval(at) } ?: return null
        val cycles = abs(hertz) * Level.blink.periodSeconds(interval)
        if (!cycles.isFinite() || cycles >= 1e9) return null
        return BlinkRate(numerator = (cycles * 1e9).roundToLong(), denominator = 1_000_000_000)
    }

    /**
     * Where a rung sits between the edges of its band, 0...1 on a logarithmic rule (the mark on the ladder's band rule). Unitless,
     * so it may be drawn in pure mode; a position on a drawing, never a text. The edges and the frequency are the core's; only the
     * logarithm is taken here. Replace with `frc_band_place`.
     */
    fun placeInBand(level: Level, interval: SarosInterval): Double? {
        val edges = level.band(interval).edges ?: return null
        val floor = edges.low.value
        val ceiling = edges.high.value
        val frequency = level.frequencyHertz(interval)
        if (floor <= 0 || ceiling <= floor || frequency <= 0) return null
        return (ln(frequency / floor) / ln(ceiling / floor)).coerceIn(0.0, 1.0)
    }

    // The Helions' names

    /**
     * What the name of Helion [number] (1...77, SPEC §15.7) means in Hebrew: `gift` for Jesse (34). The usual glosses of the names
     * of Luke 3.23–38 (most are Greek forms of Hebrew names; a few, such as Admin, Arphaxad, Menna, Melea, Maath, Esli, are of
     * uncertain origin and carry the traditional gloss). `null` outside 1...77, as [Fractonica.helionName]. Replace with
     * `frc_format_helion_meaning`.
     */
    fun helionMeaning(number: Int): String? = helionMeanings.getOrNull(number - 1)

    /** The meanings, in the order of the core's names (Adam … Jesus). */
    val helionMeanings: List<String> = listOf(
        "man, of the ground", "appointed", "mortal man", "possession", "praise of God", // Adam … Mahalaleel
        "descent", "dedicated", "man of the spear", "powerful", "rest", // Jared … Noah
        "name, renown", "healer", "possession", "sprout", "from beyond", // Shem … Eber
        "division", "friend", "branch", "breathing hard", "wanderer", // Peleg … Terah
        "father of many", "he laughs", "he holds the heel", "praise", "breach", // Abraham … Perez
        "enclosed", "exalted", "red", "my kinsman is noble", "enchanter", // Hezron … Nahshon
        "garment", "in him is strength", "servant", "gift", "beloved", // Sala … David
        "he gave", "gift of YHWH", "numbered", "fullness", "God raises up", // Nathan … Eliakim
        "YHWH is gracious", "he will add", "praise", "he has heard", "joined", // Jonam … Levi I
        "gift", "YHWH is exalted", "my God is help", "YHWH is salvation", "watchful", // Matthat I … Er
        "God of measure", "diviner", "my witness", "my king", "my lamp", // Elmadam … Neri
        "I asked of God", "seed of Babylon", "head, prince", "YHWH has been gracious", "praised", // Shealtiel … Joda
        "he will add", "heard", "gift of YHWH", "small", "brightness", // Josech … Naggai
        "reserved by YHWH", "comfort", "carried", "gift of YHWH", "he will add", // Esli … Joseph II
        "he answers", "my king", "joined", "gift", "ascent", // Jannai … Heli
        "he will add", "YHWH saves", // Joseph III, Jesus
    )

    /**
     * Whether Helion [number] is the last of the core's names (77, Jesus), the one that closes the circle of names and is shown as
     * [closingName]: on NOW in its Helion and as SEQUENCE's last entry.
     */
    fun isClosing(number: Int): Boolean = Fractonica.helionName(number) != null && Fractonica.helionName(number + 1) == null

    /**
     * The name the circle of the Helions' names closes on, shown in place of the last name (Jesus): the owner's choice, the Name
     * itself, in capitals. SPEC §15.7 names 77 Helions and no core function writes this. Replace with
     * `frc_format_helion_closing`.
     */
    const val closingName = "YHWH"

    /** What the closing name means (from the verb "to be"). */
    const val closingMeaning = "he who is"

    /** What the name Helion [number] is shown by means: `gift` for Jesse, `he who is` for the closing `YHWH`; `null` outside 1...77. */
    fun shownMeaning(number: Int): String? = if (isClosing(number)) closingMeaning else helionMeaning(number)

    // The NUCLIDE figure (`frc_nuclide_figure`)
    //
    // The stops round the flower are the core's: the Nuclides of a Delta (its `siblings`, 13), the running one at its `local`. What
    // follows is the figure's rule, which the core does not have.

    /**
     * The stop the fan is drawn from: the Nuclide's own stop, moved two stops on at each ζ of the Nuclide ([step] from 0), round the
     * [of] stops of the flower. Two is prime to 13, so the seven steps visit seven different stops.
     */
    fun anchorStop(stop: Int, step: Int, of: Int): Int = if (of > 0) (stop + 2 * step).mod(of) else 0

    /**
     * Whether the figure is being cleared at ζ [step] (from 0): every Nuclide begins empty and fills first, so the first, third,
     * fifth and seventh ζ fill and the others clear.
     */
    fun isClearing(step: Int): Boolean = step % 2 == 1

    /**
     * The bin of the running region that is changing, from 0: filling takes a region's bins from the anchor outward ([bin] itself),
     * clearing takes them from the far end back. The bins before it are lit either way.
     */
    fun runningBin(bin: Int, of: Int, clearing: Boolean): Int = if (clearing) of - 1 - bin else bin

    /**
     * The state of a glyph of [states] states that shows [phase] (0..<1): the phase cut into equal states. Replace with
     * `frc_glyph5_state_at`.
     */
    fun glyphState(phase: Double, states: Int): Int = floor(phase * states).toInt().coerceIn(0, states - 1)

    // The balanced quinary glyphs

    /**
     * One state of a balanced quinary glyph: a glyph of `strokes` strokes counts a cycle of 4M states, M = (5^s − 1)/2 (8, 48, 248):
     * up from 0 to M, down to −M, up to 0 again. The value is drawn, the falling half carries the dot.
     */
    data class QuinaryState(
        val index: Int,
        val value: Int,
        /** +1 rising, −1 falling, 0 at either turn. */
        val derivative: Int,
        val dotted: Boolean,
    )

    /** M, the largest value of [strokes] strokes: 2, 12 or 62. */
    fun quinaryExtreme(strokes: Int): Int {
        var power = 1
        repeat(strokes) { power *= 5 }
        return (power - 1) / 2
    }

    /** The states in one cycle of [strokes] strokes: 4M. */
    fun quinaryStateCount(strokes: Int): Int = 4 * quinaryExtreme(strokes)

    /** State [index] of the cycle (taken round it). Replace with `frc_glyph5_state`. */
    fun quinaryState(index: Int, strokes: Int): QuinaryState {
        val m = quinaryExtreme(strokes)
        val i = index.mod(4 * m)
        return when {
            i < m -> QuinaryState(i, value = i, derivative = 1, dotted = false)
            i == m -> QuinaryState(i, value = m, derivative = 0, dotted = false)
            i < 3 * m -> QuinaryState(i, value = 2 * m - i, derivative = -1, dotted = true)
            i == 3 * m -> QuinaryState(i, value = -m, derivative = 0, dotted = false)
            else -> QuinaryState(i, value = i - 4 * m, derivative = 1, dotted = false)
        }
    }

    /** The balanced quinary digits (−2...2) of [value], least significant first. */
    fun quinaryDigits(value: Int, strokes: Int): List<Int> {
        var rest = value
        return List(strokes) {
            val digit = (rest + 2).mod(5) - 2
            rest = (rest - digit) / 5
            digit
        }
    }

    /**
     * The glyph's measures, in its own units (the owner's settled defaults): the stem runs down from y 0 to [stem], an arc reaches
     * [reach] from it, the zero bar is [bar] each side of it and crosses it [cross] in from the end, the line is [ink] wide, the dot
     * of the falling half is at (0, [dotY]).
     */
    object QuinaryMeasure {
        const val stem = 5f
        const val reach = 2f
        const val bar = 1f
        const val cross = 0.75f
        const val ink = 0.3f
        const val dotY = -1.75f
        const val dotRadius = 0.3f

        /** The box every state of a two-stroke glyph fits, ink and dot included. */
        val bounds2 = Rect(left = -reach - ink / 2, top = dotY - dotRadius, right = reach + ink / 2, bottom = stem + ink / 2)
    }

    /**
     * The quinary glyph a level shows at an instant and when it next changes: what the core's `Odometer` was for the pair of
     * two-stroke ternary glyphs this glyph replaced.
     */
    data class QuinaryGlyph(
        /** Strokes of the glyph: 2, 48 states. */
        val strokes: Int,
        /** The state shown: its index 0..<4M, its value, its dot. */
        val state: QuinaryState,
        /**
         * When the next state begins, strictly after the instant read; `null` when nothing comes later (the catalogue's closing
         * instant). Redraw then, do not poll.
         */
        val nextChange: Instant?,
    ) {
        /** The balanced quinary digits of the value, least significant first. */
        val digits: List<Int> get() = quinaryDigits(state.value, strokes)
    }

    /**
     * The [strokes]-stroke quinary glyph of [level] at an instant: the state is floor(4M × phase), worked in integers from the
     * core's phase; the next state begins at the core's first microsecond of the phase ceil((state + 1) × 2^32 / 4M)
     * (`frc_time_at_phase`), the last state's successor at the cycle's end (also when the core has no such instant). Replace with
     * `frc_glyph5_at`.
     * @throws FractonicaException what `clock.cycle(level, at)` throws; `InvalidArgument` for strokes outside 1...3.
     */
    fun quinaryGlyph(clock: Catalogue, level: Level, at: Instant, strokes: Int = 2): QuinaryGlyph {
        if (strokes !in 1..3) throw FractonicaException.InvalidArgument()
        val cycle = clock.cycle(level, at)
        val states = quinaryStateCount(strokes).toLong()
        val state = stateOf(cycle.phase, states)
        val next = phaseAfter(state, states)?.let { clock.instant(level, cycle.index, atPhase = it) } ?: cycle.end
        return QuinaryGlyph(strokes, quinaryState(state.toInt(), strokes), nextChange = next.takeIf { it > at })
    }

    /** floor(states × phase), exact: the product is below 2^50. */
    private fun stateOf(phase: Fraction, states: Long): Long = (phase.raw.toUInt().toLong() * states) ushr 32

    /** The first phase of the state after [state], rounded up; `null` when that is the end of the cycle. */
    private fun phaseAfter(state: Long, states: Long): Fraction? =
        if (state + 1 < states) Fraction(((((state + 1) shl 32) + states - 1) / states).toInt()) else null

    /**
     * The Sun's glyphs at an instant: the sync's phase as a row of two-stroke quinary glyphs, which replaced the core's three
     * two-stroke ternary ones ([Catalogue.syncOdometer]).
     */
    data class QuinaryOdometer(
        /** The glyphs' states, coarsest first: 0..<48 each. */
        val digits: List<Int>,
        /** When the next state begins, strictly after the instant read; `null` when nothing comes later. Redraw then, do not poll. */
        val nextChange: Instant?,
    ) {
        /** The states to draw, coarsest first. */
        val states: List<QuinaryState> get() = digits.map { quinaryState(it, strokes = 2) }
    }

    /** Glyphs of the Sun's odometer: 48 × 48 = 2 304 states of a sync (about four civil days), about 2.5 minutes each. */
    const val sunQuinaryDigits = 2

    /**
     * The sync at an instant as [digits] two-stroke quinary glyphs (SPEC §7.3's sync odometer with base 48 for the ternary glyphs'
     * 16): the state is floor(48^digits × phase), worked in integers from the core's sync phase; the digits are its base-48 digits,
     * coarsest first; the next state begins as in [quinaryGlyph], from `frc_time_at_sync_phase`. Replace with
     * `frc_sync_glyph5_odometer`.
     * @throws FractonicaException what `clock.sync(at)` throws (`OutOfRange` outside the catalogue and in its first and last partial
     *   sync); `InvalidArgument` for digits outside 1...3.
     */
    fun quinarySyncOdometer(clock: Catalogue, at: Instant, digits: Int = sunQuinaryDigits): QuinaryOdometer {
        if (digits !in 1..3) throw FractonicaException.InvalidArgument()
        val sync = clock.sync(at)
        val base = quinaryStateCount(strokes = 2).toLong()
        var states = 1L
        repeat(digits) { states *= base }
        val state = stateOf(sync.phase, states)
        var rest = state
        val shown = List(digits) { (rest % base).toInt().also { rest /= base } }.reversed()
        val next = phaseAfter(state, states)?.let { clock.instant(sync.number, atPhase = it) } ?: sync.end
        return QuinaryOdometer(shown, nextChange = next.takeIf { it > at })
    }

    /**
     * The state a cycle shows from the threshold that ends a quarter on: M at Peak, 2M at Node, 3M at Valley, 0 at End (12, 24, 36, 0
     * for two strokes). Replace with `frc_glyph5_at_quarter`.
     */
    fun quinaryState(at: Quarter, strokes: Int = 2): QuinaryState = quinaryState(
        when (at) {
            Quarter.Peak -> 1
            Quarter.Node -> 2
            Quarter.Valley -> 3
            Quarter.End -> 0
        } * quinaryExtreme(strokes),
        strokes,
    )

    // The Octant (SPEC §18)

    /** Octal digits NOW draws as one-stroke glyphs: the first four; the fourth lasts about 2.1 hours. */
    const val octantGlyphs = 4

    /**
     * Octal digits NOW writes of the phase and of the slip: the first six, two groups of three; the phase's sixth lasts about
     * 2 minutes.
     */
    const val octantDigitsWritten = 6

    /**
     * An octal digit (0...7) drawn as a one-stroke balanced quinary glyph: SPEC §18.2 draws digit k as state k of §4.1 with M = 2,
     * `0 1 2 1• 0• −1• −2 −1`. Replace with `frc_glyph5_state(digit, 1, …)`.
     */
    fun octalGlyph(digit: Int): QuinaryState = quinaryState(digit, strokes = 1)

    /**
     * `414`: the Octant's ordinal, its index + 1 (SPEC §18.1), as the core writes a count. Replace with `frc_format_octant`.
     */
    fun octantOrdinal(octant: Octant): String = Fractonica.count(octant.index.toLong() + 1)

    /**
     * `144 520`: the first [digits] of a number of fifteen octal digits (an Octant's value or its slip), in SPEC §18.2's groups of
     * three; a negative slip (no real series has one) keeps its sign. The core writes the digits; the cut is made here. Replace with
     * `frc_format_octant` / `frc_format_octant_slip`.
     */
    fun octalLeading(value: Long, digits: Int): String {
        val shown = digits.coerceIn(1, Octant.digitCount)
        val leading = abs(value) ushr (3 * (Octant.digitCount - shown))
        return attempt { Fractonica.octal(if (value < 0) -leading else leading, shown) } ?: ""
    }

    /**
     * When the first [digits] octal digits of the Octant's value next change, strictly after an instant: the core's first microsecond
     * of the υ cycle that begins their next state (`frc_time_at_phase` at level 19), the υ index being the Octant's index and value
     * side by side (SPEC §18.1); the Octant's end when the core has no such instant. `null` outside the catalogue and when nothing
     * comes later. Replace with `frc_octant_next_change`.
     */
    fun octantNextChange(clock: Catalogue, at: Instant, digits: Int): Instant? {
        val octant = attempt { clock.octant(at) } ?: return null
        val shift = 3 * (Octant.digitCount - digits.coerceIn(1, Octant.digitCount))
        val cycle = (octant.index.toLong() shl Octant.bits) or octant.value
        val next = ((cycle ushr shift) + 1) shl shift
        return (clock.instant(Octant.level, next, atPhase = Fraction.zero) ?: octant.end)?.takeIf { it > at }
    }

    // Drawing a quinary glyph

    /** What is drawn for a state, in the glyph's units: [strokes] to stroke [QuinaryMeasure.ink] wide, [dot] to fill. */
    class QuinaryOutline(val strokes: Path, val dot: Path)

    /**
     * What is drawn for a state of a one- or two-stroke glyph, in its units: the stem and the strokes as one path, and the dot (empty
     * unless [dotted]). The settled defaults: the low digit at the top end, plus to the left, the ends level (an end that bulges out
     * is drawn in by its radius), the zero a bar that crosses the stem. (Three strokes, with their longer stem and merged arcs, are
     * not drawn by the app.) Replace with `frc_glyph5_path`.
     */
    fun quinaryOutline(value: Int, dotted: Boolean, strokes: Int): QuinaryOutline {
        val digits = quinaryDigits(value, strokes.coerceIn(1, 2))
        val top = GlyphEnd(digits.first(), isTop = true)
        val bottom = GlyphEnd(digits.getOrNull(1), isTop = false)
        val path = Path()
        path.moveTo(0f, top.y)
        path.lineTo(0f, bottom.y)
        top.addTo(path)
        bottom.addTo(path)
        val dot = Path()
        if (dotted) dot.addOval(Rect(center = Offset(0f, QuinaryMeasure.dotY), radius = QuinaryMeasure.dotRadius))
        return QuinaryOutline(path, dot)
    }

    /** One end of the stem and the [digit] on it, if there is one. */
    private class GlyphEnd(private val digit: Int?, private val isTop: Boolean) {
        private val outward = if (isTop) -1 else 1

        /** Where the end is: a digit of ±1 bulges out, so it is drawn in by its radius. */
        val y: Float = (if (isTop) 0f else QuinaryMeasure.stem) - outward * (if (digit != null && abs(digit) == 1) radius else 0f)

        fun addTo(path: Path) {
            if (digit == null) return
            if (digit == 0) {
                val crossing = y - outward * QuinaryMeasure.cross
                path.moveTo(-QuinaryMeasure.bar, crossing)
                path.lineTo(QuinaryMeasure.bar, crossing)
                return
            }
            // Plus to the left; ±1 bulges away from the glyph (up at the top), ±2 into it. y runs down, so a turn is clockwise.
            val side = if (digit > 0) -1 else 1
            val bulge = if (abs(digit) == 1) outward else -outward
            path.arcTo(
                Rect(center = Offset(side * radius, y), radius = radius),
                startAngleDegrees = if (side < 0) 0f else 180f, sweepAngleDegrees = -180f * bulge * side, forceMoveTo = true,
            )
        }

        private companion object {
            const val radius = QuinaryMeasure.reach / 2
        }
    }

    // EARTH MODE ONLY from here on

    // A device that makes a rung (SPEC §16.4): the timer and the oscillator the lens quotes. The numbers are the core's; the rates
    // are this app's choice of example and are written by the core's quantity formatter.
    const val timerRate = 1_000_000L
    const val sampleRate = 48_000L
    const val phaseBits = 32

    /**
     * `44 417 ticks at 1 MHz`: one period on a timer; `null` when the core refuses (a period under half a tick). Replace with
     * `frc_format_device_ticks`.
     */
    fun timerTicks(level: Level, interval: SarosInterval): String? {
        val ticks = attempt { level.deviceTicks(timerRate, interval) } ?: return null
        val rate = Quantity.of(timerRate, exponent = 0) ?: return null
        return "${Fractonica.count(ticks)} ticks at ${rate.text(QuantityKind.Frequency, digits = 1)}"
    }

    /**
     * `step 2 014 490 at 48 kHz`: the phase increment per sample of a 32-bit oscillator; `null` when the core refuses the rung at that
     * rate. Replace with `frc_format_device_step`.
     */
    fun oscillatorStep(level: Level, interval: SarosInterval): String? {
        val step = attempt { level.deviceStep(sampleRate, phaseBits, interval) } ?: return null
        val rate = Quantity.of(sampleRate, exponent = 0) ?: return null
        return "step ${Fractonica.count(step)} at ${rate.text(QuantityKind.Frequency, digits = 2)}"
    }

    /**
     * The Octant's slip as a length of time, in microseconds, cut: its ticks are Y / 2⁴⁵ long, Y the mean tropical year (SPEC §18.3),
     * so the slip is slip × Y / 2⁴⁵, a product of more than 64 bits. Replace with `frc_octant_slip_us`.
     */
    fun octantSlipMicroseconds(slip: Long): Long {
        val length = (slip.toBigInteger().abs() * Octant.yearMicroseconds.toBigInteger()) shr Octant.bits
        val microseconds = length.min(Long.MAX_VALUE.toBigInteger()).toLong()
        return if (slip < 0) -microseconds else microseconds
    }

    /** A whole hour of the wall clock (minute and second zero), and whether it is the first instant of its civil day. */
    data class CivilHour(
        val instant: Instant,
        /** 0...23 on the wall clock. */
        val hour: Int,
        /** The day's first instant: midnight, or the hour that replaces a midnight a daylight-saving change skips. */
        val startsDay: Boolean,
    )

    /**
     * Every whole hour of the zone's wall clock strictly after [from] and before [to], with the first instant of each civil day
     * marked. The calendar is `java.time`'s, so a change of offset by half an hour (Lord Howe) or one at midnight (Cairo) puts the
     * hours and days where the local clock has them; an hour the clock shows twice is there once, the first time. At most 200 (a sync
     * is about 96 hours). Replace with `frc_civil_step`.
     */
    fun civilHours(from: Instant, to: Instant, zone: ZoneId): List<CivilHour> = buildList {
        var local = LocalDateTime.ofInstant(from.toJava(), zone).truncatedTo(ChronoUnit.HOURS)
        while (size < 200) {
            local = local.plusHours(1)
            // An hour the clock skips has no offset; one it repeats has two, the first of them first.
            val offset = zone.rules.getValidOffsets(local).firstOrNull() ?: continue
            val hour = Instant.ofUnixSeconds(local.toEpochSecond(offset)) ?: break
            if (hour >= to) break
            if (hour > from) {
                val dayStart = local.toLocalDate().atStartOfDay(zone).toLocalDateTime()
                add(CivilHour(hour, local.hour, startsDay = local == dayStart))
            }
        }
    }

    /**
     * The instant [by] whole Earth units of [field] away from [instant], in the calendar of [zone] (an Earth tumbler of the WAVE
     * screen): a month later is the same day of the next month (the last one when that month is shorter), an hour later is the next
     * hour on the wall clock. Calendar arithmetic is `java.time`'s; the core has none. `null` when it cannot say. Replace with
     * `frc_civil_step`.
     */
    fun step(instant: Instant, field: EarthField, by: Int, zone: ZoneId): Instant? {
        val unit = when (field) {
            EarthField.Day -> ChronoUnit.DAYS
            EarthField.Month -> ChronoUnit.MONTHS
            EarthField.Year -> ChronoUnit.YEARS
            EarthField.Hour -> ChronoUnit.HOURS
            EarthField.Minute -> ChronoUnit.MINUTES
            EarthField.Second -> ChronoUnit.SECONDS
        }
        return attempt {
            val stepped = instant.toJava().atZone(zone).plus(by.toLong(), unit).toInstant()
            Instant(ChronoUnit.MICROS.between(java.time.Instant.EPOCH, stepped))
        }
    }

    private fun Instant.toJava(): java.time.Instant = java.time.Instant.EPOCH.plus(microseconds, ChronoUnit.MICROS)
}
