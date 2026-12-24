package org.fractonica.link.records

import kotlinx.coroutines.runBlocking
import org.fractonica.testhub.TestHub
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The module held to the vectors every implementation of a record shares: `devices/schema/vectors/records.json` (spec 12 §12.4),
 * written by `fr gen` from a reference of its own. The hub checks itself against the same file, so a pass here means this module and
 * the hub agree on the canonical JSON of a record, its hash, and who wins.
 *
 * Without the `devices` checkout every test here is skipped and says so.
 */
class SharedVectorTests {
    private fun section(name: String): List<JSONValue> {
        val file = TestHub.devicesCheckout()?.resolve("schema/vectors/records.json")
        assumeTrue("no devices checkout with schema/vectors/records.json: the shared record vectors were not checked", file?.exists() == true)
        val vectors = JSONValue.parse(file!!.readBytes())
        assertEquals("fractonica/record-vectors@1", vectors["schema"]?.string)
        val cases = vectors[name]?.array.orEmpty()
        assertTrue("section $name has ${cases.size}", cases.size >= least.getValue(name))
        return cases
    }

    @Test
    fun theCanonicalTextOfJSONValues() {
        for (item in section("json")) {
            val name = item["name"]!!.string
            val text = item["text"]!!.string!!
            assertEquals(name, text, item["value"]!!.text)
            // Read back, the text is the same value: written again it is the same text.
            assertEquals("$name, read back", text, JSONValue.parse(text).text)
        }
    }

    @Test
    fun numbersByTheirBits() {
        for (item in section("numbers")) {
            val bits = item["bits"]!!.string!!
            val text = item["text"]!!.string!!
            val value = Double.fromBits(bits.toULong(16).toLong())
            assertEquals(bits, text, JSONValue.ecmaScriptText(of = value))
            assertEquals(bits, text, JSONValue.Number(value).text)
            // The text reads as the number it came from (−0 reads as 0, and equals it).
            assertEquals(bits, JSONValue.Number(value), JSONValue.parse(text))
        }
    }

    private class Case(val name: String, val item: JSONValue, val record: Record)

    /** The records of the file by name, read as a client's body. */
    private fun records() = section("records").map { Case(it["name"]!!.string!!, it, Record.parse(it["record"]!!)) }

    @Test
    fun recordsNormalisedWrittenAndHashed() {
        val all = records()
        for (case in all) {
            val name = case.name
            val record = case.record
            val canonical = case.item["canonical"]!!.string
            // What is kept of the body: the normalised written fields.
            assertEquals("$name, fields", case.item["fields"]!!.text, record.json.text)
            assertEquals("$name, canonical", canonical, record.canonicalJSON)
            assertEquals(name, case.item["hash"]!!.string, record.contentHash)
            // Normalising is done once: again it changes nothing, and so does a trip through the text.
            assertEquals(name, record, record.normalized())
            assertEquals("$name, read back", canonical, Record.parse(JSONValue.parse(record.canonicalJSON)).canonicalJSON)
            // As a hub's answer it is the same record: the hub's own fields are not part of it.
            assertEquals(name, record, StoredRecord.parse(case.item["record"]!!).record)
        }
        val hashes = all.associate { it.name to it.record.contentHash }
        for (case in all) {
            val other = case.item["equals"]?.string ?: continue
            assertEquals("${case.name} has the content of $other", hashes[other], case.record.contentHash)
        }
    }

    @Test
    fun whoWinsWhicheverArrivesFirst() = runBlocking {
        val byName = records().associate { it.name to it.record }
        for (item in section("order")) {
            val name = item["name"]!!.string
            val a = byName.getValue(item["a"]!!.string!!)
            val b = byName.getValue(item["b"]!!.string!!)
            assertEquals(name, a.id, b.id)
            val (whenBArrives, whenAArrives, kept) = when (val winner = item["winner"]?.string) {
                "a" -> Triple(LastWriter.Decision.Keep, LastWriter.Decision.Replace, a.contentHash)
                "b" -> Triple(LastWriter.Decision.Replace, LastWriter.Decision.Keep, b.contentHash)
                "same" -> Triple(LastWriter.Decision.Same, LastWriter.Decision.Same, a.contentHash)
                else -> throw AssertionError("$name: winner $winner")
            }
            assertEquals("$name: b arrives where a is", whenBArrives, LastWriter.decide(stored = a, incoming = b))
            assertEquals("$name: a arrives where b is", whenAArrives, LastWriter.decide(stored = b, incoming = a))
            assertEquals(name, LastWriter.Decision.Create, LastWriter.decide(stored = null, incoming = a))
            if (whenBArrives == LastWriter.Decision.Same) assertEquals(name, a.contentHash, b.contentHash)

            // And through the store, on each way in: written here, or told by a hub.
            for (order in listOf(listOf(a, b), listOf(b, a))) {
                SQLiteRecordStore().use { written ->
                    order.forEach { written.write(it) }
                    assertEquals("$name, written", kept, written.record(a.id)?.record?.contentHash)
                }
                SQLiteRecordStore().use { merged ->
                    order.forEach { merged.merge(listOf(StoredRecord(it))) }
                    assertEquals("$name, merged", kept, merged.record(a.id)?.record?.contentHash)
                }
            }
        }
    }

    private companion object {
        /** How many cases each section had when this was written. The file may grow; a section that shrank was cut by mistake. */
        val least = mapOf("json" to 23, "numbers" to 298, "records" to 57, "order" to 23)
    }
}
