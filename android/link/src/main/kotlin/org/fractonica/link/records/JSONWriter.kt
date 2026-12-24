package org.fractonica.link.records

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.truncate

internal fun StringBuilder.write(value: JSONValue) {
    when (value) {
        JSONValue.Null -> append("null")
        is JSONValue.Bool -> append(value.value)
        is JSONValue.Number -> append(ecmaScript(value.value))
        is JSONValue.String -> quote(value.value)
        is JSONValue.Array -> {
            append('[')
            value.value.forEachIndexed { index, item ->
                if (index > 0) append(',')
                write(item)
            }
            append(']')
        }
        is JSONValue.Object -> {
            append('{')
            value.value.members.forEachIndexed { index, member ->
                if (index > 0) append(',')
                quote(member.key)
                append(':')
                write(member.value)
            }
            append('}')
        }
    }
}

/**
 * A string as `JSON.stringify` quotes it: `"` and `\` escaped, the control characters under U+0020 as `\b \t \n \f \r` or
 * `\u00xx`, everything else as it is. Half a surrogate pair (an emoji cut in two) has no UTF-8 and is written as U+FFFD,
 * which is also how it is read.
 */
private fun StringBuilder.quote(text: String) {
    append('"')
    text.forEachIndexed { index, unit ->
        when {
            unit == '"' -> append("\\\"")
            unit == '\\' -> append("\\\\")
            unit == '\b' -> append("\\b")
            unit == '\t' -> append("\\t")
            unit == '\n' -> append("\\n")
            unit == '\u000C' -> append("\\f")
            unit == '\r' -> append("\\r")
            unit < ' ' -> append("\\u").append(unit.code.toString(16).padStart(4, '0'))
            unit.isHighSurrogate() && text.getOrNull(index + 1)?.isLowSurrogate() != true -> append('\uFFFD')
            unit.isLowSurrogate() && text.getOrNull(index - 1)?.isHighSurrogate() != true -> append('\uFFFD')
            else -> append(unit)
        }
    }
    append('"')
}

/**
 * A number as ECMAScript writes it (ECMA-262, Number::toString in base 10, and `JSON.stringify` for what is not finite): the
 * shortest digits that read back as the same double, as a plain decimal from 1e-6 up to 1e21 and with an exponent outside
 * (`1e+21`, `1.5e-7`), and `0` for both zeros.
 */
internal fun ecmaScript(value: Double): String {
    if (!value.isFinite()) return "null"
    // Below 2^53 a whole number is its own shortest text.
    if (value == truncate(value) && abs(value) < 9007199254740992.0) return value.toLong().toString()
    val (digits, point) = shortestDigits(abs(value))
    val sign = if (value < 0) "-" else ""
    return sign + when {
        digits.length <= point && point <= 21 -> digits.padEnd(point, '0')
        point in 1..21 -> digits.take(point) + "." + digits.drop(point)
        point in -5..0 -> "0." + "0".repeat(-point) + digits
        else -> {
            val exponent = point - 1
            digits.take(1) + (if (digits.length > 1) "." + digits.drop(1) else "") + (if (exponent < 0) "e-" else "e+") + abs(exponent)
        }
    }
}

/**
 * The shortest decimal digits that name `value` (positive, finite), the closest to it when several do, and where the point
 * stands: the value is `0.<digits> × 10^point`.
 *
 * `Double.toString` is no help: on Java 17 and on Android it often gives a digit too many (`2.0E-3`, `2.2E-322`).
 */
private fun shortestDigits(value: Double): Pair<String, Int> {
    val exact = BigDecimal(value)
    // Of the decimals with 15 digits or fewer at most one reads back as a given double, so 15 digits without their zeros are
    // the shortest where any do. Only the smallest numbers (subnormal, below 2^-1022) hold less and are tried from one digit on.
    val least = if (value < java.lang.Double.MIN_NORMAL) 1 else 15
    for (precision in least..16) {
        // Both neighbours are asked: at a power of two the closer one can be out of reach and the farther one not.
        listOf(RoundingMode.DOWN, RoundingMode.UP).map { exact.round(MathContext(precision, it)) }
            .filter { it.toString().toDouble() == value }
            .minByOrNull { (it - exact).abs() }
            ?.let { return digits(it) }
    }
    return digits(exact.round(MathContext(17, RoundingMode.HALF_EVEN)))
}

private fun digits(of: BigDecimal): Pair<String, Int> {
    val digits = of.unscaledValue().toString()
    return digits.trimEnd('0') to digits.length - of.scale()
}
