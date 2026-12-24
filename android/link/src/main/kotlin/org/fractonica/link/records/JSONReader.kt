package org.fractonica.link.records

/** Why a text is not JSON. */
class JSONError(
    val reason: String,
    /** The character the reader stopped at. */
    val offset: Int,
) : Exception("not JSON at character $offset: $reason")

/** Arrays and objects inside one another, at most: a text nested deeper is refused rather than read on the stack. */
private const val MAX_DEPTH = 256

internal class JSONReader(private val text: String) {
    private var index = 0

    fun document(): JSONValue {
        skipSpace()
        val value = value(0)
        skipSpace()
        if (index != text.length) throw fail("text after the value")
        return value
    }

    private fun fail(reason: String) = JSONError(reason, index)

    /** The character here, or NUL at the end, which no rule takes. */
    private val peek: Char get() = if (index < text.length) text[index] else '\u0000'

    private fun skipSpace() {
        while (peek == ' ' || peek == '\n' || peek == '\r' || peek == '\t') index += 1
    }

    private fun value(depth: Int): JSONValue {
        if (index == text.length) throw fail("the text ends where a value should be")
        return when (peek) {
            '{' -> JSONValue.Object(objectAt(depth))
            '[' -> JSONValue.Array(arrayAt(depth))
            '"' -> JSONValue.String(string())
            't' -> word("true", JSONValue.Bool(true))
            'f' -> word("false", JSONValue.Bool(false))
            'n' -> word("null", JSONValue.Null)
            '-', in '0'..'9' -> JSONValue.Number(number())
            else -> throw fail("a value cannot start here")
        }
    }

    private fun word(word: String, value: JSONValue): JSONValue {
        if (!text.startsWith(word, index)) throw fail("an unknown word")
        index += word.length
        return value
    }

    private fun objectAt(depth: Int): JSONObject {
        if (depth >= MAX_DEPTH) throw fail("nested too deep")
        index += 1
        skipSpace()
        if (peek == '}') {
            index += 1
            return JSONObject()
        }
        val members = mutableListOf<Pair<String, JSONValue>>()
        while (true) {
            skipSpace()
            if (peek != '"') throw fail("a key must be a string")
            val key = string()
            skipSpace()
            if (peek != ':') throw fail("a colon must follow a key")
            index += 1
            skipSpace()
            members += key to value(depth + 1)
            skipSpace()
            when (peek) {
                ',' -> index += 1
                '}' -> {
                    index += 1
                    return JSONObject(members)
                }
                else -> throw fail("a comma or the object's end must follow a member")
            }
        }
    }

    private fun arrayAt(depth: Int): List<JSONValue> {
        if (depth >= MAX_DEPTH) throw fail("nested too deep")
        index += 1
        skipSpace()
        if (peek == ']') {
            index += 1
            return emptyList()
        }
        val items = mutableListOf<JSONValue>()
        while (true) {
            skipSpace()
            items += value(depth + 1)
            skipSpace()
            when (peek) {
                ',' -> index += 1
                ']' -> {
                    index += 1
                    return items
                }
                else -> throw fail("a comma or the array's end must follow an element")
            }
        }
    }

    private fun number(): Double {
        val start = index
        if (peek == '-') index += 1
        val first = peek
        digits("a number needs a digit", most = if (first == '0') 1 else Int.MAX_VALUE)
        if (peek == '.') {
            index += 1
            digits("a digit must follow the point")
        }
        if (peek == 'e' || peek == 'E') {
            index += 1
            if (peek == '+' || peek == '-') index += 1
            digits("a digit must follow the exponent")
        }
        return text.substring(start, index).toDouble()
    }

    private fun digits(orElse: String, most: Int = Int.MAX_VALUE) {
        val start = index
        while (peek in '0'..'9' && index - start < most) index += 1
        if (index == start) throw fail(orElse)
    }

    private fun string(): String {
        index += 1
        val start = index
        // Most strings have no escape: they are taken in one piece.
        var out: StringBuilder? = null
        var run = start
        while (true) {
            if (index == text.length) throw fail("the text ends inside a string")
            val here = text[index]
            when {
                here == '"' -> {
                    index += 1
                    return out?.append(text, run, index - 1)?.toString() ?: text.substring(start, index - 1)
                }
                here == '\\' -> {
                    out = (out ?: StringBuilder()).append(text, run, index)
                    index += 1
                    escape(out)
                    run = index
                }
                here < ' ' -> throw fail("a control character inside a string")
                else -> index += 1
            }
        }
    }

    private fun escape(out: StringBuilder) {
        if (index == text.length) throw fail("the text ends inside an escape")
        val here = text[index]
        index += 1
        when (here) {
            '"', '\\', '/' -> out.append(here)
            'b' -> out.append('\b')
            'f' -> out.append('\u000C')
            'n' -> out.append('\n')
            'r' -> out.append('\r')
            't' -> out.append('\t')
            'u' -> out.append(unit())
            else -> throw fail("an unknown escape")
        }
    }

    /** What a `\u` escape names: one character, or a pair when the other half follows as its own escape. */
    private fun unit(): String {
        val unit = hex4()
        if (!unit.isSurrogate()) return unit.toString()
        if (unit.isHighSurrogate() && text.startsWith("\\u", index)) {
            val mark = index
            index += 2
            val low = hex4()
            if (low.isLowSurrogate()) return "$unit$low"
            index = mark
        }
        return "\uFFFD"
    }

    private fun hex4(): Char {
        if (index + 4 > text.length) throw fail("the text ends inside an escape")
        var value = 0
        repeat(4) {
            val digit = when (val here = text[index]) {
                in '0'..'9' -> here - '0'
                in 'a'..'f' -> here - 'a' + 10
                in 'A'..'F' -> here - 'A' + 10
                else -> throw fail("an escape needs four hex digits")
            }
            value = value shl 4 or digit
            index += 1
        }
        return value.toChar()
    }
}
