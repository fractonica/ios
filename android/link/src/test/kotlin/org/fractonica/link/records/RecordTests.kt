package org.fractonica.link.records

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A record's checks and what a client makes of one (a tombstone, an edit, a hub's answer, searchable text, a journal entry). What a
 * record keeps of a body, its canonical JSON, its hash and the last-writer rule are held to the vectors every implementation shares:
 * [SharedVectorTests]. The refusals follow the hub's own cases (`devices/packages/hub/test/records-store.test.ts`): the shared vectors
 * hold none.
 */
class RecordTests {
    /** A record body as the hub's tests make one: a journal entry at vector A. */
    private fun body(vararg over: Pair<String, Any>, time: Double = 1791460800.0): JSONValue = JSONValue.Object(
        jsonObjectOf(
            "kind" to "journal.entry", "time" to time, "created" to time, "updated" to time,
            "data" to jsonOf("emoji" to "🌙", "title" to "Night walk", "markdown" to "Saw the moon rise"),
        ) + jsonObjectOf(*over),
    )

    private fun refused(json: JSONValue, id: String? = "x", code: RecordError.Code = RecordError.Code.BadRequest) {
        val error = assertThrows(json.text.take(200), RecordError::class.java) { Record.parse(json, id) }
        assertEquals(json.text.take(200), code, error.code)
    }

    @Test
    fun whatIsRefused() {
        // "validation" of the hub's PUT test, and the limits of spec 12 §12.2.
        Record.parse(body(), id = "0b6c1d0e")
        for (id in listOf("bad id", "", "a".repeat(129), "é")) refused(body(), id = id)
        refused(body(), id = null) // no id anywhere
        refused(body("id" to "other")) // the body's id differs from the path's
        for (kind in listOf("Journal", "journal", "journal..entry", "journal.Entry")) refused(body("kind" to kind))
        refused(body("time" to "now"))
        refused(body("time" to Double.POSITIVE_INFINITY))
        refused(body("created" to JSONValue.Null))
        refused(body("updated" to true))
        refused(body("end" to "later"))
        refused(body("zone" to "z".repeat(65)))
        refused(body("data" to listOf(1, 2)))
        refused(body("data" to JSONValue.Null))
        refused(body("text" to 5))
        refused(body("tags" to listOf("ok", 5)))
        refused(body("tags" to List(257) { "t" }))
        refused(body("tags" to listOf("t".repeat(129))))
        refused(body("blobs" to "none"))
        fun blob(vararg fields: Pair<String, Any>) = body("blobs" to listOf(mapOf("hash" to "a".repeat(64), "type" to "image/jpeg", "size" to 1) + fields))
        refused(blob("hash" to "abc", "role" to "photo"))
        refused(blob("type" to "", "role" to "photo"))
        refused(blob("size" to 1.5, "role" to "photo"))
        refused(blob("size" to -1, "role" to "photo"))
        refused(blob())
        refused(body("data" to mapOf("s" to "x".repeat(1024 * 1024 + 1))), code = RecordError.Code.TooLarge)
        refused(JSONValue.of(emptyList<Any>()))
        // What is allowed: the id from the body, a kind of three parts, every optional field as null.
        assertEquals("from.body:1", Record.parse(body("id" to "from.body:1")).id)
        val nulls = listOf("end", "zone", "text", "tags", "blobs").map { it to JSONValue.Null }.toTypedArray()
        Record.parse(body("kind" to "sensor.air_quality.pm2-5", *nulls), id = "x")
        assertEquals(Record.parse(body(), "x").canonicalJSON, Record.parse(body("source" to "c_fake", "rev" to 5, "unknown" to 1), "x").canonicalJSON)
    }

    @Test
    fun tombstonesAndEdits() {
        val record = Record.parse(body("tags" to listOf("x"), "updated" to 2000), id = "d1")
        val dead = record.tombstone(at = 1000.0) // a clock that is behind
        assertTrue(dead.deleted)
        assertEquals(2000.001, dead.updated, 1e-9) // still wins
        assertEquals(LastWriter.Decision.Replace, LastWriter.decide(stored = record, incoming = dead))
        assertEquals(dead, dead.normalized())
        assertEquals(3000.0, record.tombstone(at = 3000.0).updated, 0.0)
        assertEquals(2000.001, record.nextUpdated(at = 1.0), 1e-9)
        assertEquals(2500.0, record.nextUpdated(at = 2500.0), 0.0)
        val withPoster = BlobRef(hash = "c".repeat(64), type = "video/mp4", size = 9, role = "video", poster = "d".repeat(64))
        assertEquals(2, Record(id = "v", kind = "journal.entry", time = 1.0, blobs = listOf(withPoster), created = 1.0, updated = 1.0).blobHashes.size)
    }

    @Test
    fun aStoredRecordReadsTheHubsFields() {
        // What a hub answered for an entry at vector A (spec 12 §12.2).
        val text = """
            {"id":"try-1","kind":"journal.entry","time":1791460800.25,"end":null,"zone":null,"data":{"emoji":"🌙","title":"Night walk",
            "markdown":"Saw the **moon** rise"},"text":null,"tags":[],"blobs":[],"created":1791460800.25,"updated":1791460800.25,"deleted":false,
            "source":"c_01K8","editor":"c_01K9","rev":1042,"fx":{"stamp":"α#6 β#4 γ#4 δ#2 ε#7 34η 29ι","clock":"34η 29ι 8λ",
            "pentad":{"index":1,"name":"Pentad II","short":"⬠II","helion":2},"helion":{"number":34,"name":"Jesse"},"later":"ignored"}}
        """
        val stored = StoredRecord.parse(JSONValue.parse(text))
        assertEquals("try-1", stored.id)
        assertEquals("journal.entry", stored.kind)
        assertEquals(1791460800.25, stored.time, 0.0)
        assertEquals("c_01K8", stored.source)
        assertEquals("c_01K9", stored.editor)
        assertEquals(1042L, stored.rev)
        val fx = Fx("α#6 β#4 γ#4 δ#2 ε#7 34η 29ι", "34η 29ι 8λ", Fx.Pentad(index = 1, name = "Pentad II", short = "⬠II", helion = 2), Fx.Helion(34, "Jesse"))
        assertEquals(fx, stored.fx)
        // Written back and read again it is the same record.
        assertEquals(stored, StoredRecord.parse(JSONValue.Object(stored.json)))
        // Outside the catalogue a hub answers nulls.
        val nulls = listOf("stamp", "clock", "pentad", "helion").associateWith { JSONValue.Null }
        assertEquals(Fx(), StoredRecord.parse(body("id" to "x", "fx" to nulls)).fx)
        assertNull(StoredRecord.parse(body("id" to "x")).fx)
    }

    @Test
    fun searchableTextByKind() {
        // "searchable text and what the worker embeds, by kind"
        fun searchable(kind: String, text: String?, vararg data: Pair<String, Any>) = SearchText.searchable(kind, jsonObjectOf(*data), text)
        val walk = searchable("journal.entry", "ignored", "emoji" to "🌙", "title" to "Walk", "markdown" to "body", "transcript" to "said")
        assertEquals(SearchText.Searchable("🌙 Walk", "body\n\nsaid"), walk)
        assertEquals(SearchText.Searchable("T", "from data"), searchable("sensor.note", null, "title" to "T", "text" to "from data", "summary" to "s"))
        assertEquals(SearchText.Searchable("", "own text"), searchable("sensor.note", "own text", "summary" to "s"))
        assertEquals(SearchText.Searchable("", "s"), searchable("sensor.note", " ", "summary" to "s", "title" to "  "))

        // "list: … keyword q": `cafe creme` finds `Crème brûlée at the CAFÉ`.
        val folded = SearchText.fold("Crème brûlée at the CAFÉ")
        assertEquals("creme brulee at the cafe", folded)
        assertEquals(listOf("cafe", "creme"), SearchText.terms("cafe  Crème, cafe!"))
        assertTrue(SearchText.matches(folded, SearchText.terms("cafe creme")))
        assertFalse(SearchText.matches(folded, SearchText.terms("cafe moon")))
        assertTrue(SearchText.matches(folded, emptyList()))
        assertEquals(listOf("fin", "xii", "ete", "2026"), SearchText.terms("ﬁn Ⅻ été-2026"))
        assertEquals(32, SearchText.terms((1..40).joinToString(" ")).size)
    }

    @Test
    fun aJournalEntryKeepsWhatItDoesNotKnow() {
        val old = jsonObjectOf("markdown" to "old", "emoji" to "🌙", "title" to "T", "capture" to mapOf("at" to 5), "later" to true)
        val data = JournalEntry(emoji = "", title = "New", markdown = "text").write(into = old)
        assertEquals("""{"capture":{"at":5},"later":true,"markdown":"text","title":"New"}""", data.text)
        val entry = JournalEntry(data)
        assertEquals(JournalEntry(title = "New", markdown = "text"), entry)
        assertFalse(entry.isEmpty)
        assertTrue(JournalEntry(emoji = " ", markdown = "\n").isEmpty)
        val record = JournalEntry(emoji = "🌙", markdown = "x").record(time = 5.0, zone = "UTC", now = 6.0)
        assertEquals("journal.entry", record.kind)
        assertEquals(record.id.lowercase(), record.id)
        assertEquals(record, record.normalized())
        assertNull(JournalEntry.of(Record(id = "s", kind = "sensor.t", time = 1.0, created = 1.0, updated = 1.0)))
        assertEquals("heic", BlobType.fileExtension("image/HEIC; q=1"))
        assertEquals("bin", BlobType.fileExtension("application/x-unknown"))
        assertEquals("image/jpeg", BlobType.type(forExtension = "JPEG"))
        assertEquals("audio", BlobType.role("audio/mp4"))
    }
}
