package org.fractonica.clock

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.fractonica.clock.journal.EntryDraft
import org.fractonica.clock.journal.JournalModel
import org.fractonica.clock.journal.JournalSource
import org.fractonica.clock.journal.RecordTime
import org.fractonica.clock.model.DisplayMode
import org.fractonica.clock.model.readings.EntryReading
import org.fractonica.clock.model.readings.JournalReading
import org.fractonica.clock.stories.shown
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.link.client.SyncEngine
import org.fractonica.link.records.BlobRef
import org.fractonica.link.records.BlobType
import org.fractonica.link.records.JSONObject
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.JournalEntry
import org.fractonica.link.records.Record
import org.fractonica.link.records.SHA256Text
import org.fractonica.link.records.jsonObjectOf
import org.fractonica.testhub.eventually
import org.fractonica.testhub.temporaryFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.ZoneId
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.measureTime

/**
 * The old journal (`fractonica/clock`) as it comes from the hub it was imported into: made-up records of its shape and in its
 * numbers, on a private hub. Nothing here reads the person's own.
 */
class OldJournalTests : PairedAppTest() {
    private val clock = Catalogue.saros141
    private val a = vectorA
    private val utc = ZoneId.of("UTC")
    private val home = temporaryFolder("fx-old")
    private lateinit var journal: JournalModel

    @Test
    fun theOldJournalComesWholeAndIsKeptAsItWas() = onMain {
        teardown.add { home.deleteRecursively() }
        val hub = startHub()
        journal = JournalModel(JournalSource.Live(home), a, null, scope)
        journal.activate()
        teardown.add { withContext(Dispatchers.IO) { journal.engine.stop() } }
        val old = OldJournal(clock, before = a, folder = home.resolve("made"))
        val api = hub.otherClient("Old journal").api
        for ((blob, file) in old.files) api.uploadBlob(blob.hash, blob.type, file)
        for (part in old.records.chunked(100)) {
            assertEquals(emptyList<String>(), api.batch(part).mapNotNull { answer -> answer.error?.let { "${answer.id}: $it" } })
        }
        assertEquals(657, old.records.size)

        // An entry of the phone's own is here already.
        assertTrue(journal.save(EntryDraft(title = "Mine"), a, utc))

        // The first pull.
        journal.pairing = journal.pairing.copy(address = hub.address.description, code = hub.code("Phone", listOf("read", "write", "search")))
        journal.pair()
        assertNull(journal.pairing.problem)
        eventually("the old entries are here", within = 60.0) {
            journal.count == 622 && journal.status.state == SyncEngine.State.Idle && journal.status.pending == 0
        }
        assertEquals("what was deleted stays so; the two dates are shown", 652 - 33 + 2 + 1, journal.count)
        assertEquals(622, journal.entries.size)
        assertTrue(journal.status.parked.isEmpty())
        // Nothing was fetched but the records: no film, no voice, no photo.
        assertEquals(emptyList<String>(), fetched())

        // The list, as JOURNAL reads it at every change.
        var reading = JournalReading.read(journal.entries, clock, DisplayMode.Earth, utc)
        val took = measureTime { repeat(10) { reading = JournalReading.read(journal.entries, clock, DisplayMode.Earth, utc) } } / 10
        println("Reading 622 entries takes $took")
        val rows = reading.sections.flatMap { it.rows }
        assertEquals(622, rows.size)
        assertTrue("$took", took < 120.milliseconds)
        assertFalse(rows.any { it.id.startsWith("dispatch.") || it.id.startsWith("worker.") })
        assertEquals(reading, journal.reading(clock, DisplayMode.Earth, utc))
        assertNotEquals("Earth's words are in one of them only", reading, journal.reading(clock, DisplayMode.Pure, utc))
        // Every row has something to say or to show.
        assertTrue(rows.all { it.emoji != null || it.title != null || it.text.isNotEmpty() || it.blobs.isNotEmpty() })

        // A film is fetched when it is opened.
        val film = entry(old.film).blobs.shown.single()
        assertTrue(film.isVideo)
        assertNotNull(film.poster)
        assertNull(journal.files.localURL(film.blob))
        assertEquals("mov", journal.file(film.blob)?.extension)
        assertNotNull(journal.files.localURL(film.blob))

        // A voice, with what was said in it.
        val voice = entry(old.voice)
        assertEquals(listOf(true), voice.blobs.shown.map { it.isVoice })
        assertEquals(listOf(null), voice.blobs.shown.map { it.caption })
        assertEquals("What was said.", voice.transcript)

        // A time-lapse: a film from each camera, told apart by name.
        val lapse = entry(old.lapse).blobs.shown
        assertEquals(listOf(true, true), lapse.map { it.isVideo })
        assertEquals(listOf("cam-one", "cam-two"), lapse.map { it.caption })
        assertTrue(lapse.all { it.poster != null })

        // The oldest captures: photos named by camera and Flavon.
        assertEquals(listOf("front", "back", "front", "back"), entry(old.photos).blobs.shown.map { it.caption })

        // Corrected here, each keeps all this app knows nothing of, and the hub hears the rest.
        for (id in listOf(old.film, old.voice, old.lapse, old.photos)) {
            val before = journal.entry(id)!!.record
            val read = entry(id)
            assertTrue(journal.save(EntryDraft(id, read.emoji.orEmpty(), "Corrected", "Corrected here.", read.blobs), Instant.now, utc))
            eventually("the hub has it") { api.record(id).record.data["title"]?.string == "Corrected" }
            val after = api.record(id).record
            for (member in listOf("capture", "timelapse", "transcript", "emoji")) assertEquals("$id $member", before.data[member], after.data[member])
            assertEquals(before.blobs, after.blobs)
            assertEquals(listOf(before.time, before.end, before.created), listOf(after.time, after.end, after.created))
            assertEquals(before.tags, after.tags)
            assertEquals(before.zone, after.zone)
        }

        // What is no entry is as it was, on both sides.
        for (record in old.records.filter { it.kind != JournalEntry.kind }) {
            val there = api.record(record.id).record
            assertEquals(record.kind, record.data, there.data)
            assertEquals(record.updated, there.updated, 0.0)
        }
        // And the nodes the old entries tell of are known: none is written as missed again.
        assertEquals(522 - 33, journal.captured(since = Instant(0)).size)
    }

    private fun entry(id: String): EntryReading = EntryReading.read(journal.entry(id)!!, clock, DisplayMode.Pure, utc)

    /** What is kept of the hub's files. */
    private fun fetched(): List<String> = home.resolve("cache").walk().filter(File::isFile).map { it.name }.toList()
}

/**
 * A made-up journal in the old one's shape (`fractonica/clock`, hub/API.md) and in its numbers: 652 entries, of them 33 deleted,
 * 27 with no title, 522 at a node, 12 time-lapses, 51 with a voice; two dates; and the three kinds this app does not show.
 */
private class OldJournal(clock: Catalogue, before: Instant, private val folder: File) {
    val records = ArrayList<Record>()
    val files = ArrayList<Pair<BlobRef, File>>()

    /** One of each sort. */
    var film = ""
    var voice = ""
    var lapse = ""
    var photos = ""

    init {
        folder.mkdirs()
        // The hub reads the pictures alone: a film and a voice are bytes to it.
        val reel = add("reel.mov", "video/quicktime", 360, 640, 1.0)
        val one = add("one.mp4", "video/mp4", 640, 360, 0.5)
        val two = add("two.mp4", "video/mp4", 640, 360, 0.7)
        val reelStill = add("reel.jpg", "image/jpeg", 360, 640)
        val lapseStill = add("lapse.jpg", "image/jpeg", 640, 360)
        val front = add("front.jpg", "image/jpeg", 960, 1280)
        val back = add("back.jpg", "image/jpeg", 1280, 960)
        val said = add("voice.m4a", "audio/mp4", duration = 1.0)

        // The nodes before, latest first: each entry stands at one.
        val latest = clock.cycle(Level.helion, before).index
        val nodes = generateSequence(latest - 1) { it - 1 }.flatMap { helion ->
            val points = clock.points(Level.helion, helion)
            listOf(points.node!! to "node", points.start!! to "start")
        }.take(652).toList()

        nodes.forEachIndexed { index, (node, kind) ->
            val time = RecordTime.seconds(node)
            val made = time + 90
            val id = "00000000-0000-4000-8000-" + "$index".padStart(12, '0')
            fun entry(id: String, blobs: List<BlobRef>, data: JSONObject, end: Double? = null, tags: List<String> = emptyList()) =
                Record(id, JournalEntry.kind, time, end, "Europe/Paris", data, tags = tags, blobs = blobs, created = made, updated = made)
            val record = when {
                index < 522 -> {
                    val outcome = if (index % 9 == 8) "missed" else if (index % 9 == 7) "declined" else "answered"
                    var capture =
                        jsonObjectOf("at" to time, "level" to "helion", "boundary" to kind, "rarity" to if (outcome == "missed") "common" else "rare")
                    // The oldest have no outcome, and photos in place of a film.
                    if (index < 480) capture = capture.with("outcome", JSONValue.String(outcome))
                    val blobs = when {
                        index >= 480 -> listOf(front.copy(name = "front@-1"), back.copy(name = "back@-1"), front.copy(name = "front@0"),
                            back.copy(name = "back@0"))
                        outcome == "answered" -> filmed(reel, reelStill, "reel")
                        outcome == "declined" -> listOf(front.copy(name = "front"), back.copy(name = "back"))
                        else -> emptyList()
                    }
                    if (index >= 480) photos = id
                    if (index < 100 && outcome == "answered") film = id
                    val data = jsonObjectOf("markdown" to "", "emoji" to if (outcome == "missed") "🔴" else "🦑", "capture" to capture)
                        .with("title", if (index < 504) JSONValue.String(outcome.replaceFirstChar(Char::uppercase)) else null)
                    entry(id, blobs, data, tags = if (index % 40 == 0) listOf("sky:full-moon") else emptyList())
                }
                index < 534 -> {
                    lapse = "timelapse.c_MADEUP.${1_678_000_000 + index}"
                    val cameras = listOf(
                        jsonObjectOf("camera" to "cam-one", "frames" to 12, "missed" to 0),
                        jsonObjectOf("camera" to "cam-two", "frames" to 18, "missed" to 2))
                    val timelapse = jsonObjectOf("every" to 2340, "start" to time, "end" to time + 18_190, "fps" to 30, "cameras" to cameras)
                    entry(
                        lapse, filmed(one, lapseStill, "cam-one") + filmed(two, lapseStill, "cam-two"),
                        jsonObjectOf("emoji" to "🎞️", "title" to "Timelapse", "markdown" to "Frames from two cameras.", "timelapse" to timelapse),
                        end = time + 18_190, tags = listOf("timelapse"))
                }
                index < 585 -> {
                    voice = id
                    entry(id, listOf(said), jsonObjectOf("markdown" to "", "title" to "A voice", "transcript" to "What was said."))
                }
                else -> {
                    val data = jsonObjectOf("markdown" to "Words **written** down, $index.", "emoji" to "📝")
                    entry(id, emptyList(), if (index < 642) data.with("title", JSONValue.String("A note")) else data)
                }
            }
            // 33 were deleted: a tombstone says when, and nothing of what it was.
            records += if (index < 522 && index % 16 == 15) deleted(record) else record
        }
        // Those are 32; the last of the 33 is one that was missed.
        val last = records.indexOfFirst { !it.deleted && it.data["capture"] != null && it.blobs.isEmpty() }
        records[last] = deleted(records[last])

        val start = RecordTime.seconds(nodes.last().first)
        fun other(id: String, kind: String, data: JSONObject) = Record(id, kind, start, data = data, created = start, updated = start)
        records += listOf(
            other("date-one", "journal.date", jsonObjectOf("title" to "A day", "emoji" to "🎂", "every" to "year")),
            other("date-two", "journal.date", jsonObjectOf("title" to "Another")),
            other("dispatch.calls", "dispatch.calls", jsonObjectOf("devices" to jsonObjectOf("one" to jsonObjectOf("token" to "made up")))),
            other("dispatch.status", "dispatch.status", jsonObjectOf("apns" to "ready", "seen" to start)),
            other("worker.status.c_MADEUP", "worker.status", jsonObjectOf("name" to "Timelapse", "worker" to "timelapse", "frames" to 211)))
    }

    private fun add(name: String, type: String, width: Int? = null, height: Int? = null, duration: Double? = null): BlobRef {
        val isPicture = type == "image/jpeg"
        val data = if (isPicture) MadeFiles.jpeg(width!!, height!!, name.length / 12f) else ByteArray(40_000) { (it * name.hashCode()).toByte() }
        val file = folder.resolve(name).apply { writeBytes(data) }
        return BlobRef(SHA256Text.hex(of = data), type, data.size.toLong(), BlobType.role(type), width = width, height = height, duration = duration)
            .also { files += it to file }
    }

    private fun filmed(film: BlobRef, still: BlobRef, name: String) =
        listOf(film.copy(name = name, poster = still.hash), still.copy(name = name, role = "poster"))

    private fun deleted(record: Record) =
        Record(record.id, record.kind, record.time, zone = record.zone, created = record.created, updated = record.updated + 5, deleted = true)
}
