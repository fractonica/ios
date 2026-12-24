package org.fractonica.clock.fleet

import org.fractonica.clock.journal.RecordTime
import org.fractonica.clock.model.DisplayMode
import org.fractonica.clock.model.EarthText
import org.fractonica.clock.model.ShimCoreGaps
import org.fractonica.kit.Catalogue
import org.fractonica.kit.DateForm
import org.fractonica.kit.Fractonica
import org.fractonica.kit.Instant
import org.fractonica.kit.Unit
import org.fractonica.kit.attempt
import org.fractonica.link.client.CatalogField
import org.fractonica.link.records.JSONValue
import org.fractonica.look.Ink
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * What a value of a board says on screen. Pure mode shows only Fractonica (rule 2 of AGENTS.md), so what a board tells in an Earth unit
 * is said in another way there, as the dashboard of `devices` says it (`device-units.ts`):
 *
 * - a time is a span, a rate is cycles per Blink, both the core's words;
 * - a share is light on a hairline and never a number;
 * - a quantity the core has no unit for (a voltage, a weight, a temperature) is the bare number the board told;
 * - counts are counts.
 *
 * Earth mode adds the value in its own unit.
 */
data class QuantityText(
    /** The value in either mode; `null` for a share. */
    val text: String? = null,
    /** `⊕ 200 ms`: Earth mode only. */
    val earth: String? = null,
    /** How much of the line is lit, 0...1, for a share. */
    val share: Double? = null,
    /** `0xRRGGBB`, for a colour. */
    val colour: Long? = null,
) {
    /** What assistive technology says: the same, and a share as so many of 100. */
    val spoken: String get() = listOfNotNull(text ?: share?.let { "${(it * 100).roundToInt()} of 100" }, earth).joinToString(", ")

    companion object {
        /** A value the board has not told yet. */
        val untold = QuantityText("—")

        /** [value] is as the board tells it: a number in the catalog's unit, a word, a yes or no. */
        fun write(value: JSONValue?, of: CatalogField, capability: String, clock: Catalogue, now: Instant, mode: DisplayMode): QuantityText {
            if (value == null || value.isNull) return untold
            of.choice(value)?.let { return QuantityText(InstrumentWords.choice(capability, of.name, it)) }
            value.bool?.let { yes -> return QuantityText(InstrumentWords.yes(of.name).let { if (yes) it.yes else it.no }) }
            value.string?.let { return QuantityText(it.ifEmpty { "—" }) }
            val number = value.number?.takeIf { it.isFinite() } ?: return untold
            if (of.kind == CatalogField.Kind.Colour) return QuantityText(colour = number.toLong())
            if (of.name == "unix") {
                // A board's clock: its moment, as every moment is written.
                val moment = RecordTime.instant(number)
                return QuantityText(
                    text = attempt { clock.date(moment) }?.text(DateForm.Letters, finest = Unit.Flavon) ?: "—",
                    earth = if (mode == DisplayMode.Earth) Ink.earth(EarthText.`when`(moment, from = now, zone = ZoneOffset.UTC)) else null)
            }
            val member = InstrumentWords.member(capability, of.name, unit = of.unit)
            return write(number * member.scale, member.unit, member.earthUnit, clock, now, mode)
        }

        fun write(number: Double, unit: String?, earthUnit: String? = null, clock: Catalogue, now: Instant, mode: DisplayMode): QuantityText {
            fun earth(symbol: String, value: Double = number): String? =
                if (mode == DisplayMode.Earth) Ink.earth("${plain(value)} ${earthUnit ?: symbol}") else null
            return when (unit) {
                "ms", "s", "us" -> {
                    val microseconds = number * mapOf("ms" to 1_000, "s" to 1_000_000, "us" to 1).getValue(unit)
                    if (abs(microseconds) >= 1e17) return QuantityText(plain(number))
                    val span = ShimCoreGaps.span(ofMicroseconds = microseconds.toLong(), clock, at = now)
                    QuantityText(span?.text(maxParts = 2) ?: "—", earth(if (unit == "us") "µs" else unit))
                }
                "Hz" -> {
                    if (number == 0.0) return QuantityText(Fractonica.count(0), earth("Hz"))
                    val rate = ShimCoreGaps.rate(hertz = number, clock, at = now)?.text ?: "—"
                    QuantityText(if (number < 0) "−$rate" else rate, earth("Hz"))
                }
                "%" -> QuantityText(earth = earth("%"), share = (number / 100).coerceIn(0.0, 1.0))
                "degC/10" -> QuantityText(plain(number), earth("°C", number / 10))
                "dBFS/10" -> QuantityText(plain(number), earth("dBFS", number / 10))
                "ohm" -> QuantityText(plain(number), earth("Ω"))
                null, "", "px", "B" -> QuantityText(plain(number), if (earthUnit == null) null else earth(""))
                else -> QuantityText(plain(number), earth(unit))
            }
        }

        /** A number as the core groups it, with a decimal only where there is one. */
        fun plain(number: Double): String {
            if (!(abs(number) < 9e15)) return "—"
            if (number == floor(number)) return Fractonica.countSigned(number.toLong())
            val tenths = (abs(number) * 10).roundToLong()
            return "${if (number < 0) "−" else ""}${Fractonica.count(tenths / 10)}.${tenths % 10}"
        }
    }
}

/**
 * Where a number stands on a slider. A short range is laid out evenly; a long one has more of the line for its small numbers, where a
 * step says more (a pitch, a length of time).
 */
data class SliderScale(val range: LongRange) {
    private val low get() = range.first.toDouble()
    private val high get() = range.last.toDouble()
    private val isBent: Boolean get() = range.last - range.first > 1_000

    /** The number the small ones are near: 0 where the range holds it, else its lower end. */
    private val origin: Double get() = if (0 in range) 0.0 else low

    fun place(of: Long): Double {
        if (high <= low) return 0.0
        val value = of.toDouble().coerceIn(low, high)
        if (!isBent) return (value - low) / (high - low)
        return (cbrt(value - origin) - cbrt(low - origin)) / (cbrt(high - origin) - cbrt(low - origin))
    }

    fun value(at: Double): Long {
        val place = at.coerceIn(0.0, 1.0)
        if (!isBent) return (low + place * (high - low)).roundToLong().coerceIn(range)
        val from = cbrt(low - origin)
        val bent = from + place * (cbrt(high - origin) - from)
        return (origin + bent * bent * bent).roundToLong().coerceIn(range)
    }

    /** One step of the arrows and of TalkBack: a twentieth of the line, and never none. */
    fun stepped(value: Long, by: Int): Long {
        val next = value(at = place(of = value) + by / 20.0)
        return if (next == value) (value + by).coerceIn(range) else next
    }

    companion object {
        /** More numbers than this are typed, not slid. */
        const val mostSteps = 100_000L
    }
}
