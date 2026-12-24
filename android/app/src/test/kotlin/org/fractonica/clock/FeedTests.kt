package org.fractonica.clock

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.fractonica.clock.journal.EntryDraft
import org.fractonica.clock.journal.JournalModel
import org.fractonica.clock.journal.JournalSource
import org.fractonica.clock.journal.RecordTime
import org.fractonica.clock.model.DisplayMode
import org.fractonica.clock.model.ShimCoreGaps
import org.fractonica.clock.model.readings.EntryReading
import org.fractonica.clock.model.readings.EntryWords
import org.fractonica.clock.model.readings.JournalReading
import org.fractonica.clock.screens.journal.spoken
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Fractonica
import org.fractonica.kit.Instant
import org.fractonica.link.client.SyncEngine
import org.fractonica.link.records.FeedEntry
import org.fractonica.link.records.JSONObject
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.JournalEntry
import org.fractonica.link.records.Record
import org.fractonica.link.records.SHA256Text
import org.fractonica.link.records.StoredRecord
import org.fractonica.link.records.get
import org.fractonica.link.records.jsonObjectOf
import org.fractonica.testhub.eventually
import org.fractonica.testhub.temporaryFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/**
 * What boards send to the hub's Feed, in JOURNAL: read in both modes, shown among the journal's entries, chosen by the three
 * words, and the same as on a private hub that writes and deletes such entries.
 */
class FeedTests : PairedAppTest() {
    private val clock = Catalogue.saros141
    private val a = vectorA
    private val utc = ZoneId.of("UTC")

    private fun sent(type: String, data: JSONObject, lasts: Double? = null, text: String? = null): StoredRecord {
        val time = RecordTime.seconds(a)
        return StoredRecord(Record(type, "feed.$type", time, end = lasts?.let { time + it }, data = data, text = text, created = time,
            updated = time))
    }

    private fun sent(type: String, vararg data: Pair<String, Any>, lasts: Double? = null, text: String? = null) =
        sent(type, jsonObjectOf(*data), lasts, text)

    private fun words(record: StoredRecord, mode: DisplayMode) = EntryWords.read(record, clock, mode)

    // Read

    @Test
    fun aPhotoSaysWhoSentIt() {
        val photo = sent(
            "photo", "medium" to "photo", "emoji" to "🌿", "title" to "The garden", "alias" to "garden-cam", "instance" to "cam", "cap" to "fr.camera",
            text = "Said by its capture")
        val section = JournalReading.read(listOf(photo), clock, DisplayMode.Pure, utc).sections.first()
        val row = section.rows.first()
        assertEquals("34η", section.helion)
        assertEquals("garden-cam · photo", row.source)
        assertEquals(listOf("🌿", "The garden", "Said by its capture"), listOf(row.emoji, row.title, row.text))
        assertEquals("29ι 8λ, garden-cam · photo, 🌿, The garden, Said by its capture", row.spoken)
        val opened = EntryReading.read(photo, clock, DisplayMode.Pure, utc)
        assertEquals("garden-cam · cam · photo", opened.source)
        // The hub refuses a device that changes what it did not write.
        assertFalse(opened.canEdit)
        assertFalse(opened.canDelete)
        val own = EntryReading.read(StoredRecord(JournalEntry(markdown = "Mine").record(time = 0.0, now = 0.0)), clock, DisplayMode.Pure, utc)
        assertTrue(own.canEdit && own.canDelete)
        assertNull(own.source)
    }

    @Test
    fun aValueHasItsUnitInEarthModeOnly() {
        val value = sent(
            "value", "medium" to "value", "alias" to "scale", "instance" to "scale", "cap" to "fr.scale", "member" to "weight_mg", "unit" to "mg",
            "measures" to "weight", "value" to 412_500)
        val pure = words(value, DisplayMode.Pure).feed!!.measure!!
        val earth = words(value, DisplayMode.Earth).feed!!.measure!!
        assertEquals("weight", pure.name)
        assertEquals(Fractonica.count(412_500), pure.text)
        assertNull(pure.earth)
        assertEquals(pure.text, earth.text)
        assertEquals("⊕ ${Fractonica.count(412_500)} mg", earth.earth)
        // A share is light and no number; a length of time is the core's span.
        val share =
            words(sent("value", "medium" to "value", "cap" to "fr.battery", "member" to "percent", "unit" to "%", "value" to 40), DisplayMode.Pure)
        assertEquals(0.4, share.feed!!.measure!!.share!!, 1e-9)
        assertNull(share.feed.measure.text)
        val long = words(sent("value", "medium" to "value", "cap" to "fr.button", "member" to "held_ms", "unit" to "ms", "value" to 60_000),
            DisplayMode.Pure)
        assertEquals(ShimCoreGaps.span(ofMicroseconds = 60_000_000, clock, at = a)?.text(maxParts = 2), long.feed!!.measure!!.text)
        assertFalse("s" in long.feed.measure.text!!)
        // A value nobody told is no number.
        assertNull(words(sent("value", "medium" to "value", "value" to "high"), DisplayMode.Pure).feed!!.measure)
    }

    @Test
    fun aCurveIsLaidFromItsLeastToItsGreatest() {
        fun curve(vararg points: JSONValue) = jsonObjectOf(
            "medium" to "curve", "cap" to "fr.battery", "member" to "mv", "unit" to "mV", "measures" to "battery voltage",
            "points" to points.toList())
        fun part(vararg numbers: Int): JSONValue = JSONValue.of(numbers.toList())

        val sent = sent("curve", curve(part(3_700, 3_750, 3_800, 4), JSONValue.Null, part(3_800, 3_850, 3_900, 4)), lasts = 3_600.0)
        val pure = words(sent, DisplayMode.Pure).feed!!
        val measure = pure.measure!!
        assertEquals(listOf(FeedEntry.Point(0.0, 0.25, 0.5), null, FeedEntry.Point(0.5, 0.75, 1.0)), measure.curve)
        assertEquals("${Fractonica.count(3_700)} … ${Fractonica.count(3_900)}", measure.text)
        assertNull(measure.earth)
        assertEquals(clock.span(a, Instant(a.microseconds + 3_600_000_000)).text(maxParts = 2), pure.span)
        assertEquals("⊕ ${Fractonica.count(3_700)} mV … ${Fractonica.count(3_900)} mV", words(sent, DisplayMode.Earth).feed!!.measure!!.earth)
        // One that never moved is a level line in the middle, and says its value once.
        val level = words(sent("curve", curve(part(5, 5, 5, 1))), DisplayMode.Earth).feed!!.measure!!
        assertEquals(listOf(FeedEntry.Point(0.5, 0.5, 0.5)), level.curve)
        assertEquals("5", level.text)
        assertEquals("⊕ 5 mV", level.earth)
        // One with nothing heard has nothing to draw.
        assertNull(words(sent("curve", curve(JSONValue.Null, JSONValue.Null)), DisplayMode.Pure).feed!!.measure)
    }

    @Test
    fun aFilmAndADateOfThePersons() {
        val film = words(sent("sky_watch", "medium" to "timelapse", "alias" to "roof", "frames" to 1_200, lasts = 7_200.0), DisplayMode.Pure).feed!!
        assertEquals("roof · sky watch", film.source)
        assertEquals("${Fractonica.count(1_200)} pictures", film.pictures)
        assertNotNull(film.span)
        // The hub's Feed shows every kind of the journal's: a date the person keeps too.
        val data = jsonObjectOf("emoji" to "🎂", "title" to "Born", "text" to "At noon")
        val date = StoredRecord(Record("d", "journal.date", 0.0, data = data, created = 0.0, updated = 0.0))
        val opened = EntryReading.read(date, clock, DisplayMode.Pure, utc)
        assertEquals(listOf("date", "Born", "At noon"), listOf(opened.source, opened.title, opened.text))
        assertFalse("the composer writes journal entries", opened.canEdit)
        assertTrue(opened.canDelete)
    }

    // Chosen

    @Test
    fun theThreeWordsChooseWhoseEntriesAreShown() = onMain {
        val journal = JournalModel(JournalSource.Demo, a, null, scope)
        assertTrue(journal.hasSent)
        assertEquals(13, journal.entries.size)
        journal.activate()
        journal.showing = JournalModel.Showing.Boards
        eventually("the boards' alone") { journal.count == 5 }
        assertEquals(listOf("demo-photo", "demo-film", "demo-recording", "demo-value", "demo-curve"), journal.entries.map { it.id })
        journal.search = "garden"
        eventually("found among them") { journal.entries.map { it.id } == listOf("demo-photo") }
        assertEquals(5, journal.count)
        journal.search = ""
        journal.showing = JournalModel.Showing.Journal
        eventually("the journal's alone") { journal.entries.size == 8 && journal.count == 8 }
        // What is written while only the boards' are shown is seen.
        journal.showing = JournalModel.Showing.Boards
        eventually("the boards' again") { journal.count == 5 }
        assertTrue(journal.save(EntryDraft(text = "New"), a, utc))
        assertEquals(JournalModel.Showing.All, journal.showing)
        eventually("all") { journal.entries.size == 14 }
        // Without a board's entry there is nothing to choose.
        assertFalse(JournalModel(JournalSource.Empty, a, null, scope).offersChoice)
    }

    // The same as on the hub

    @Test
    fun theHubsFeedIsHere() = onMain {
        val hub = startHub()
        val home = temporaryFolder("fx-feed")
        teardown.add { home.deleteRecursively() }
        val journal = JournalModel(JournalSource.Live(home), a, null, scope)
        journal.activate()
        teardown.add { withContext(Dispatchers.IO) { journal.engine.stop() } }
        // A picture that a board took, sent before the phone was paired.
        val picture = MadeFiles.jpeg(80, 60)
        val file = home.resolve("picture.jpg").apply { writeBytes(picture) }
        val hash = SHA256Text.hex(of = picture)
        hub.otherClient("Uploads").api.uploadBlob(hash, "image/jpeg", file)
        suspend fun send(id: String, type: String, data: JSONObject, before: Double, blobs: List<Any> = emptyList()) {
            // The hub's own op: the record is `c_local`'s, as a capture's is.
            val answer =
                hub.ask("record_put", "id" to id, "kind" to "feed.$type", "time" to RecordTime.seconds(a) - before, "data" to data, "blobs" to blobs)
            assertEquals("c_local", answer["record"]["source"]?.string)
        }
        send(
            "photo", "photo", jsonObjectOf("medium" to "photo", "title" to "The garden", "alias" to "garden-cam", "instance" to "cam",
                "cap" to "fr.camera"),
            before = 60.0,
            blobs = listOf(
                jsonObjectOf("hash" to hash, "type" to "image/jpeg", "size" to picture.size, "role" to "photo", "width" to 80, "height" to 60)))

        journal.pairing = journal.pairing.copy(address = hub.address.description, code = hub.code("Phone"))
        journal.pair()
        assertNull(journal.pairing.problem)
        eventually("the photo is here") { journal.entries.map { it.id } == listOf("photo") }
        assertTrue(journal.hasSent)
        val blob = journal.entries.first().blobs.first()
        assertEquals(hash, SHA256Text.hex(ofFileAt = journal.file(blob)!!))

        // One that is sent while the app is in front comes by itself, in its place among the rest.
        assertTrue(journal.save(EntryDraft(title = "Mine"), a, utc))
        send(
            "value", "value",
            jsonObjectOf(
                "medium" to "value", "alias" to "scale", "cap" to "fr.scale", "member" to "weight_mg", "unit" to "mg", "value" to 5), before = 30.0)
        eventually("the value is here") { journal.entries.size == 3 && journal.entries[1].id == "value" }
        eventually("mine is there") { journal.status.pending == 0 && journal.status.state == SyncEngine.State.Idle }

        // The two lists are the same, in the same order.
        val feed = hub.ask("feed_list", "limit" to 50)
        assertEquals(feed["records"]?.array?.map { it["id"]?.string }, journal.entries.map { it.id })

        // What is deleted there is gone here, and with the last of them the choice.
        for (id in listOf("photo", "value")) hub.ask("record_delete", "id" to id)
        eventually("they are gone") { journal.entries.size == 1 && !journal.offersChoice }
        assertTrue(journal.status.parked.isEmpty())
    }
}
