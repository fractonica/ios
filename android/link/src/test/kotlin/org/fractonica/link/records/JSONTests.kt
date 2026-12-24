package org.fractonica.link.records

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.IOException
import kotlin.concurrent.thread
import kotlin.random.Random

/**
 * The module's own JSON: read as `JSON.parse` reads, written as the canonical form of spec 12 §12.4 wants (`JSON.stringify`'s strings
 * and numbers, keys in UTF-16 order).
 */
class JSONTests {
    @Test
    fun readsEveryKindOfValue() {
        val value = JSONValue.parse(""" { "a" : [1, 2.5, -0, 1e3, true, false, null], "b": {"c": "d"}, "e": "" } """)
        assertEquals(7, value["a"]?.array?.size)
        assertEquals(2.5, value["a"]?.get(1)?.number)
        assertEquals(1000.0, value["a"]?.get(3)?.number)
        assertEquals(true, value["a"]?.get(4)?.bool)
        assertEquals(true, value["a"]?.get(6)?.isNull)
        assertEquals("d", value["b"]["c"]?.string)
        assertEquals("", value["e"]?.string)
        assertEquals("""{"a":[1,2.5,0,1000,true,false,null],"b":{"c":"d"},"e":""}""", value.text)
    }

    @Test
    fun stringsAndEscapes() {
        val value = JSONValue.parse("""["\"\\\/\b\f\n\r\t", "\u00e9\u0416", "\ud83c\udf19", "🌙 as it is", "\ud83c", "\udf19x"]""")
        assertEquals("\"\\/\b\u000C\n\r\t", value[0]?.string)
        assertEquals("éЖ", value[1]?.string)
        assertEquals("🌙", value[2]?.string)
        assertEquals("🌙 as it is", value[3]?.string)
        // Half a pair cannot be held: it becomes U+FFFD.
        assertEquals("\uFFFD", value[4]?.string)
        assertEquals("\uFFFDx", value[5]?.string)
        // Written back as JSON.stringify writes: the slash and non-ASCII as they are.
        assertEquals(
            "\"\\\"\\\\/\\b\\f\\n\\r\\t\\u0001\\u001f\u007Fé🌙\u2028\"",
            JSONValue.String("\"\\/\b\u000C\n\r\t\u0001\u001F\u007Fé🌙\u2028").text,
        )
        // A Kotlin text can hold half a pair, UTF-8 cannot: it is written as it would be read.
        assertEquals("\"\uFFFDa\uFFFD🌙\"", JSONValue.String("\uD83Ca\uDF19🌙").text)
        // And so are bytes that are no UTF-8.
        assertEquals("\"a\uFFFD\"", JSONValue.parse("\"a".encodeToByteArray() + 0xFF.toByte() + '"'.code.toByte()).text)
    }

    @Test
    fun refusesWhatIsNotJSON() {
        val bad = listOf(
            "", "{", "[1,]", "{\"a\":1,}", "{a:1}", "01", "1.", ".5", "1e", "+1", "nul", "\"a", "\"\\x\"", "[1] 2", "\"tab\there\"", "NaN",
            "Infinity", "'a'", "{\"a\" 1}",
        )
        for (text in bad) assertThrows(text, JSONError::class.java) { JSONValue.parse(text) }
        assertThrows(JSONError::class.java) { JSONValue.parse("[".repeat(300) + "]".repeat(300)) }
        JSONValue.parse("[".repeat(200) + "]".repeat(200))
    }

    @Test
    fun objectKeysAreToldApartAndOrderedByCodeUnits() {
        // U+00E9 and e + U+0301 are two keys to JavaScript.
        val value = JSONValue.parse("{\"\u00E9\":1,\"e\u0301\":2,\"Z\":3,\"a\":4,\"🌙\":5,\"\uFF5E\":6}")
        val json = value.`object`!!
        assertEquals(6, json.count)
        assertEquals(1.0, json["\u00E9"]?.number)
        assertEquals(2.0, json["e\u0301"]?.number)
        // UTF-16 order: Z, a, e+accent, é, then the moon's surrogates (D83C…) before U+FF5E.
        assertEquals(listOf("Z", "a", "e\u0301", "\u00E9", "🌙", "\uFF5E"), json.keys)
        // A key given twice keeps its last value.
        assertEquals("""{"a":3,"b":2}""", JSONValue.parse("""{"a":1,"b":2,"a":3}""").text)
        // Equality is JavaScript's too.
        assertNotEquals(JSONValue.String("\u00E9"), JSONValue.String("e\u0301"))
        assertEquals(JSONValue.Number(0.0), JSONValue.Number(-0.0))
        assertEquals(JSONValue.Number(0.0).hashCode(), JSONValue.Number(-0.0).hashCode())
    }

    @Test
    fun objectMembersCanBeSetAndRemoved() {
        val json = jsonObjectOf("b" to 2, "a" to 1).with("c", JSONValue.String("three")).with("a", null).with("b", JSONValue.Bool(true)).with("x", null)
        assertEquals("""{"b":true,"c":"three"}""", json.text)
        assertNull(json["a"])
        assertFalse(json.isEmpty)
        assertEquals("""{"b":1,"c":"three","d":null}""", (json + jsonObjectOf("d" to JSONValue.Null, "b" to 1)).text)
        assertEquals("""{"list":[1,"a",{"deep":[]}]}""", jsonOf("list" to listOf(1, "a", mapOf("deep" to emptyList<Any>()))).text)
    }

    /** The numbers ECMA-262 itself gives as examples of each form, and the edges between them. */
    @Test
    fun numbersAsECMAScriptWritesThem() {
        val cases = listOf(
            0.0 to "0", -0.0 to "0", 1.0 to "1", -1.0 to "-1", 1.5 to "1.5", 0.1 to "0.1", 100.0 to "100", 1e21 to "1e+21",
            1e20 to "100000000000000000000", 1.2345678901234568e20 to "123456789012345680000", 1.2e21 to "1.2e+21",
            1e-6 to "0.000001", 1e-7 to "1e-7", 1.5e-7 to "1.5e-7", 0.000123 to "0.000123", 123.456 to "123.456",
            1791460800.25 to "1791460800.25", 1791460912.8 to "1791460912.8", 4.9e-324 to "5e-324",
            1.7976931348623157e308 to "1.7976931348623157e+308", 9007199254740992.0 to "9007199254740992",
            0.30000000000000004 to "0.30000000000000004", 1e16 to "10000000000000000", -2.5e-10 to "-2.5e-10",
            4.35 to "4.35", 1234567.875 to "1234567.875", 0.001 to "0.001", 1e300 to "1e+300",
            // Where Java 17's own text has a digit too many.
            2.0e-3 to "0.002", 2.0e23 to "2e+23", 2.2e-322 to "2.2e-322", 1.0e23 to "1e+23", 8.41e21 to "8.41e+21",
        )
        for ((value, text) in cases) assertEquals(text, JSONValue.ecmaScriptText(of = value))
        assertEquals("null", JSONValue.ecmaScriptText(of = Double.POSITIVE_INFINITY))
        assertEquals("null", JSONValue.ecmaScriptText(of = Double.NaN))
        assertEquals("[null,null]", JSONValue.of(listOf(Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)).text)
        // A number too large for a double reads as infinity, as JSON.parse reads it, and is written as null.
        assertEquals("[null]", JSONValue.parse("[1e400]").text)
    }

    /**
     * Doubles of every size, and every power of two, written here and by Node's `JSON.stringify`: every one the same text. Skipped where
     * Node is not installed.
     */
    @Test
    fun numbersAgreeWithNode() {
        val random = Random(0x5EEDF00D)
        val values = List(40_000) { index ->
            when (index % 5) {
                0 -> Double.fromBits(random.nextLong()) // any bit pattern
                1 -> (random.nextLong() shr 20) / 1000.0 // times with a fraction
                2 -> random.nextLong(2_000_000_000) + random.nextInt(1000) / 1000.0
                3 -> Double.fromBits(random.nextLong() and 0x800FFFFFFFFFFFFFuL.toLong() ushr random.nextInt(52)) // the smallest there are
                else -> (random.nextLong() shr random.nextInt(60)).toDouble()
            }
        }.filter { it.isFinite() } + (1L..2046).flatMap { listOf(it shl 52, (it shl 52) - 1, (it shl 52) + 1).map(Double::fromBits) } +
            (0..51).map { Double.fromBits(1L shl it) }
        val script = """
            const lines = require('fs').readFileSync(0, 'utf8').trim().split('\n');
            const view = new DataView(new ArrayBuffer(8));
            process.stdout.write(lines.map((hex) => { view.setBigUint64(0, BigInt('0x' + hex)); return JSON.stringify(view.getFloat64(0)); }).join('\n'));
        """.trimIndent()
        val output = node(script, input = values.joinToString("\n") { it.toRawBits().toULong().toString(16) })
        assumeTrue("Node is not installed: the comparison with JSON.stringify was not run", output != null)
        val theirs = output!!.split("\n")
        assertEquals(values.size, theirs.size)
        for ((value, text) in values.zip(theirs)) assertEquals("bits ${value.toRawBits()}", text, JSONValue.ecmaScriptText(of = value))
        // And read back: every text is the double it came from.
        for (value in values.take(2000)) assertEquals(value, JSONValue.parse(JSONValue.ecmaScriptText(of = value)).number!!, 0.0)
    }

    /** What a script writes; `null` when there is no `node` to run it. */
    private fun node(script: String, input: String): String? {
        val process = try {
            ProcessBuilder("node", "-e", script).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        } catch (_: IOException) {
            return null
        }
        // Written from another thread: a pipe holds little, and Node answers as it reads.
        thread { process.outputStream.use { it.write(input.encodeToByteArray()) } }
        val output = process.inputStream.readBytes().decodeToString()
        return output.takeIf { process.waitFor() == 0 }
    }
}
