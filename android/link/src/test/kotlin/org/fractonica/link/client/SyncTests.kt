package org.fractonica.link.client

import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.fractonica.link.Tick
import org.fractonica.link.attempt
import org.fractonica.link.records.BlobRef
import org.fractonica.link.records.Fx
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.JournalEntry
import org.fractonica.link.records.LastWriter
import org.fractonica.link.records.ParkedRecord
import org.fractonica.link.records.Record
import org.fractonica.link.records.RecordQuery
import org.fractonica.link.records.SHA256Text
import org.fractonica.link.records.get
import org.fractonica.link.records.jsonObjectOf
import org.fractonica.link.records.jsonOf
import org.fractonica.testhub.Device
import org.fractonica.testhub.Teardown
import org.fractonica.testhub.TestHub
import org.fractonica.testhub.entry
import org.fractonica.testhub.eventually
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.max
import kotlin.random.Random

/**
 * Sync against a real hub: a private one, started for each test ([TestHub]). Never the lab hub. Every test is skipped, and says so,
 * where the `devices` checkout or Node is missing.
 */
class SyncTests {
    @get:Rule
    val teardown = Teardown()

    private fun hub(home: File? = null, port: Int = 0) = teardown.closing(TestHub(home, port))
    private fun device() = teardown.closing(Device())

    /** One pass that must end well. */
    private suspend fun Device.syncs(): SyncEngine.Status = engine.sync().also { assertEquals(it.problem, SyncEngine.State.Idle, it.state) }

    private suspend fun Device.markdown(id: String) = store.record(id)?.let { JournalEntry.of(it.record) }?.markdown
    private suspend fun HubAPI.markdown(id: String) = JournalEntry.of(record(id).record)?.markdown
    private suspend fun HubAPI.ids(limit: Int = 500) = changes(after = 0, limit = limit).changes.map { it.id }.toSet()

    /** What the hub refuses a call with. */
    private suspend fun refusal(call: suspend () -> Unit): HubError = try {
        call()
        throw AssertionError("the hub took it")
    } catch (error: HubError) {
        error
    }

    /** A real JPEG, so the hub can make a thumbnail of it. */
    private fun jpeg(width: Int, height: Int, red: Double): ByteArray {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        image.createGraphics().apply {
            color = Color(red.toFloat(), 0.4f, 0.6f)
            fillRect(0, 0, width, height)
            dispose()
        }
        return ByteArrayOutputStream().also { ImageIO.write(image, "jpg", it) }.toByteArray()
    }

    @Test
    fun pairingThenTheFirstPullAndPush() = runBlocking {
        val hub = hub()
        val device = device()
        val other = hub.otherClient()
        // What the hub holds before this device comes: two entries, and one already deleted.
        other.api.put(entry("hub-1", "Saw the **moon** rise", time = 1791460800.25, emoji = "🌙"))
        other.api.put(entry("hub-2", "Second", time = 1791460900.0))
        other.api.put(entry("hub-gone", "x", time = 1791460950.0).tombstone(at = 1791460960.0))
        // What this device wrote before it had a hub.
        device.store.write(entry("mine-1", "Written offline", time = 1791461000.0))
        device.store.write(entry("mine-2", "Also offline", time = 1791461100.0))
        assertEquals(SyncEngine.State.Unpaired, device.engine.sync().state)

        // The address answers without a token, and says who it is.
        val info = HubAPI(hub.address).info()
        assertEquals(1, info.api)
        assertTrue(info.id.startsWith("h_"))
        assertEquals("where the cameras of an app that is a device send their pictures", hub.nodePorts.streams, info.streamPort)

        device.pair(hub)
        var status = device.syncs()
        assertEquals(0, status.pending)
        assertEquals(emptyList<ParkedRecord>(), status.parked)
        assertEquals(info.id, status.link?.hub)
        assertNotNull(status.link?.synced)
        val cursor = status.link!!.cursor
        assertTrue(cursor > 0)

        // The hub's records are here, with what the hub alone says of them.
        assertEquals(listOf("mine-2", "mine-1", "hub-2", "hub-1"), device.store.records().map { it.id })
        val moon = device.store.record("hub-1")!!
        assertEquals(other.id, moon.source)
        assertEquals(Fx.Helion(number = 34, name = "Jesse"), moon.fx?.helion) // vector A, in the hub's own words
        assertEquals("34η 29ι 8λ", moon.fx?.clock)
        assertEquals("🌙", JournalEntry.of(moon.record)?.emoji)
        assertEquals(true, device.store.record("hub-gone")?.deleted)
        // This device's records are on the hub, as its own, and came back with their reading.
        val there = other.api.record("mine-1")
        assertEquals(status.link.client, there.source)
        assertEquals("Written offline", JournalEntry.of(there.record)?.markdown)
        val mine = device.store.record("mine-1")!!
        assertEquals(status.link.client, mine.source)
        assertNotNull(mine.fx?.stamp)
        assertEquals(there.record.contentHash, mine.record.contentHash)

        // A second pass has nothing to do, and a deletion here reaches the hub.
        device.syncs()
        device.store.delete("mine-2", at = 1791461200.0)
        status = device.syncs()
        assertEquals(0, status.pending)
        assertTrue(status.link!!.cursor > cursor)
        assertTrue(other.api.record("mine-2").deleted)

        // Unpairing forgets the token and keeps the records.
        assertTrue(device.engine.unpair())
        assertEquals(SyncEngine.State.Unpaired, device.engine.sync().state)
        assertEquals(3, device.store.count())
    }

    /** A video story: the video and its still as two files of one entry, the video kept and sent from disk, and fetched whole on another device. */
    @Test
    fun aStoryGoesToTheHubAndToAnotherDevice() = runBlocking {
        val hub = hub()
        val phone = device()
        val tablet = device()
        phone.pair(hub, name = "Phone")
        tablet.pair(hub, name = "Tablet")

        // A few megabytes that say they are an MP4 (the hub keeps bytes; it plays nothing).
        val bytes = byteArrayOf(0, 0, 0, 24) + "ftypmp42".encodeToByteArray() + byteArrayOf(0, 0, 0, 1) + "isommp41mp42".encodeToByteArray() +
            Random(7).nextBytes(2_600_000)
        phone.folder.mkdirs()
        val made = phone.folder.resolve("story.mp4").apply { writeBytes(bytes) }
        val still = phone.files.add(jpeg(540, 960, red = 0.4), type = "image/jpeg", role = "poster", width = 540, height = 960)
        val video = phone.files.add(fileAt = made, type = "video/mp4", width = 1080, height = 1920, duration = 12.5, poster = still.hash)
        assertEquals("video", video.role)
        assertEquals(bytes.size.toLong(), video.size)
        phone.store.write(entry("a-story", "", blobs = listOf(video, still)))

        assertEquals(0, phone.syncs().pending)
        val other = hub.otherClient()
        assertEquals(emptyList<String>(), other.api.missingBlobs(listOf(video.hash, still.hash)))
        // The reference as written: role, size, duration, poster.
        assertEquals(listOf(video, still), other.api.record("a-story").blobs)

        // The other device has the entry with the feed, and the files when it asks.
        tablet.syncs()
        assertEquals(listOf(video, still), tablet.store.record("a-story")?.blobs)
        assertNull(tablet.files.localURL(video))
        val fetched = tablet.engine.file(video)
        assertEquals("mp4", fetched.extension)
        assertEquals(video.hash, SHA256Text.hex(ofFileAt = fetched))
        assertEquals(fetched, tablet.files.localURL(video))
        assertEquals(still.hash, SHA256Text.hex(ofFileAt = tablet.engine.file(still)))
    }

    @Test
    fun aFileGoesBothWays() = runBlocking {
        val hub = hub()
        val device = device()
        val other = hub.otherClient()
        device.pair(hub)

        // From here to the hub.
        val photo = jpeg(640, 480, red = 0.9)
        val blob = device.files.add(photo, type = "image/jpeg", width = 640, height = 480)
        device.store.write(entry("with-photo", "A photo", blobs = listOf(blob)))
        assertEquals(0, device.syncs().pending)
        assertEquals(emptyList<String>(), other.api.missingBlobs(listOf(blob.hash)))
        val downloaded = other.api.downloadBlob(blob.hash)
        assertArrayEquals(photo, downloaded.readBytes())
        downloaded.delete()
        assertEquals(listOf(blob), other.api.record("with-photo").blobs)

        // From the hub to here: the record comes with the feed, the file when it is asked for.
        val theirs = jpeg(1600, 1200, red = 0.1)
        val hash = SHA256Text.hex(of = theirs)
        device.folder.mkdirs()
        val file = device.folder.resolve("upload.jpg").apply { writeBytes(theirs) }
        other.api.uploadBlob(hash, "image/jpeg", file)
        val theirBlob = BlobRef(hash = hash, type = "image/jpeg", size = theirs.size.toLong(), role = "photo", width = 1600, height = 1200)
        other.api.put(entry("their-photo", "From the other device", blobs = listOf(theirBlob)))
        device.syncs()
        assertEquals(listOf(theirBlob), device.store.record("their-photo")?.blobs)
        assertNull("not fetched until asked for", device.files.localURL(theirBlob))

        val thumbnail = device.engine.file(theirBlob, thumbnail = 512)
        val image = ImageIO.read(thumbnail)
        if (device.files.localThumbnail(hash, 512) != null) {
            assertEquals("the hub made it", 512, max(image.width, image.height))
            assertNull(device.files.localURL(theirBlob))
        } else {
            assertEquals("the hub could not: the image itself", 1600, image.width)
        }
        assertEquals(thumbnail, device.engine.file(theirBlob, thumbnail = 512))
        val original = device.engine.file(theirBlob)
        assertArrayEquals(theirs, original.readBytes())
        assertEquals(original, device.files.localURL(theirBlob))
        // A file made here is answered from here, whatever is asked.
        assertEquals(device.files.localURL(blob), device.engine.file(blob, thumbnail = 512))
        // Asked for by many at once it is fetched once, and all have it.
        original.delete()
        val asked = List(8) { launch { assertArrayEquals(theirs, device.engine.file(theirBlob).readBytes()) } }
        asked.forEach { it.join() }

        // The hub refuses bytes that are not the hash they are sent under.
        assertEquals(422, refusal { other.api.uploadBlob("0".repeat(64), "image/jpeg", file) }.status)
        // And a file nobody has is a refusal in the hub's words, not a file.
        assertEquals(404, refusal { other.api.downloadBlob("0".repeat(64)) }.status)
    }

    @Test
    fun aNewerVersionWinsOnBothSides() = runBlocking {
        val hub = hub()
        val device = device()
        val other = hub.otherClient()
        device.pair(hub)
        device.store.write(entry("r", "first", updated = 100.0))
        device.syncs()

        // Edited there after it was edited here: theirs wins here too.
        device.store.write(entry("r", "mine, earlier", updated = 150.0))
        other.api.put(entry("r", "theirs, later", updated = 200.0))
        assertEquals(0, device.syncs().pending)
        assertEquals("theirs, later", device.markdown("r"))
        assertEquals(other.id, device.store.record("r")?.editor)

        // Edited here after it was edited there: ours wins there too.
        other.api.put(entry("r", "theirs again", updated = 300.0))
        device.store.write(entry("r", "mine, latest", updated = 400.0))
        val status = device.syncs()
        assertEquals("mine, latest", other.api.markdown("r"))
        assertEquals(status.link?.client, other.api.record("r").editor)

        // The hub's 409, met without having read the feed first: its version is taken.
        val theirs = other.api.put(entry("r", "theirs, unseen", updated = 600.0))
        device.store.setCursor(theirs.rev, epoch = null) // as if the feed had been read to here
        device.store.write(entry("r", "mine, but older", updated = 500.0))
        assertEquals(0, device.syncs().pending)
        val here = device.store.record("r")!!
        assertEquals("theirs, unseen", device.markdown("r"))
        assertEquals(here.record, other.api.record("r").record)

        // The API says the same when asked directly.
        val error = refusal { other.api.put(entry("r", "older still", updated = 1.0)) }
        assertEquals(409, error.status)
        assertEquals("conflict", error.code)
        assertEquals(here.record, error.current?.record)
        val answers = other.api.batch(listOf(entry("r", "older still", updated = 1.0), entry("fresh", "new", updated = 1.0)))
        assertEquals(listOf(409, 201), answers.map { it.status })
        assertEquals(here.record, answers[0].error?.current?.record)
        assertEquals("fresh", answers[1].record?.id)
    }

    /**
     * The heart of it: on a tie of `updated` the hub and this module must pick the same version, which they do only if both write the
     * same canonical JSON. Forty pairs of awkward records, each met from both sides.
     */
    @Test
    fun tiesEndTheSameOnBothSides() = runBlocking {
        val hub = hub()
        val device = device()
        val other = hub.otherClient()
        device.pair(hub)
        device.syncs()

        val random = Random(2026_12_21)
        val pairs = List(40) { index ->
            val updated = 1791460800 + index + listOf(0.0, 0.25, 0.001, 0.8)[index % 4]
            awkward("tie-$index", updated, random) to awkward("tie-$index", updated, random)
        }
        // Each side writes its own version of every record, unseen by the other.
        var last = 0L
        for ((mine, theirs) in pairs) {
            device.store.write(mine)
            last = other.api.put(theirs).rev
        }
        device.store.setCursor(last, epoch = null) // so the push meets the hub's versions
        val status = device.syncs()
        assertEquals(0, status.pending)
        assertEquals(emptyList<ParkedRecord>(), status.parked)

        var mineWon = 0
        for ((mine, theirs) in pairs) {
            val isMine = mine.contentHash > theirs.contentHash
            val winner = if (isMine) mine else theirs
            if (isMine) mineWon += 1
            assertEquals("the hub chose otherwise", winner.canonicalJSON, other.api.record(mine.id).record.canonicalJSON)
            assertEquals("this side chose otherwise", winner.canonicalJSON, device.store.record(mine.id)!!.record.canonicalJSON)
            // And the rule says so too, from either side.
            assertEquals(if (isMine) LastWriter.Decision.Replace else LastWriter.Decision.Keep, LastWriter.decide(stored = theirs, incoming = mine))
        }
        // Both outcomes were met, so both paths (taken, and refused with 409) were walked.
        assertTrue("$mineWon of 40", mineWon in 6..34)
    }

    /**
     * A record whose canonical form is easy to get wrong: keys that sort differently by code point and by UTF-16 unit, numbers of every
     * notation, nesting, text of many scripts.
     */
    private fun awkward(id: String, updated: Double, random: Random): Record {
        val numbers = listOf(
            0.0, -0.0, 1.0, 1.5, 1e21, 1e-7, 1.2345678901234568e20, 0.1 + 0.2, 4.9e-324, 1791460800.25, -2.5e-10, 9007199254740992.0, 1e300, 0.000001,
            2.0e-3, 1.0e23,
        )
        val texts = listOf(
            "plain", "Crème brûlée", "🌙 moon", "ё and é", "line\nbreak\ttab", "quote \" and \\ slash /", "👩\u200D🚀", "e\u0301", "\uFF5E", "\u007F\u0001",
        )
        val keys = listOf("a", "Z", "é", "e\u0301", "🌙", "\uFF5E", "aa", "_", "10", "9", "b.c")
        val inner = jsonObjectOf(*Array(2 + random.nextInt(5)) { keys.random(random) to numbers.random(random) })
        val lists = Array(1 + random.nextInt(4)) {
            keys.random(random) to listOf(texts.random(random), numbers.random(random), random.nextBoolean(), JSONValue.Null, inner)
        }
        val data = jsonObjectOf("markdown" to "${texts.random(random)} ${random.nextInt(1000)}", "inner" to inner, *lists)
        return Record(
            id = id, kind = "journal.entry", time = 1791460800.25, end = if (random.nextInt(3) == 0) 1791460900.5 else null,
            zone = if (random.nextBoolean()) "Europe/Lisbon" else null, data = if (random.nextBoolean()) data + jsonObjectOf("emoji" to "🌙") else data,
            text = if (random.nextInt(3) == 0) texts.random(random) else null, tags = if (random.nextBoolean()) listOf(texts.random(random), "tag") else emptyList(),
            created = updated, updated = updated,
        )
    }

    @Test
    fun whatTheHubRefusesIsSetAsideAndSaid() = runBlocking {
        val hub = hub()
        val device = device()
        val other = hub.otherClient()
        device.pair(hub, kinds = listOf("journal.*"))
        val bytes = "a photo that is nowhere yet".encodeToByteArray()
        val lost = BlobRef(hash = SHA256Text.hex(of = bytes), type = "image/jpeg", size = 27, role = "photo")
        val ahead = System.currentTimeMillis() / 1000.0 + 3 * 86400
        device.store.write(entry("good", "fine"))
        device.store.write(Record("sensor", "sensor.temperature", time = 1.0, data = jsonObjectOf("c" to 21.5), created = 1.0, updated = 1.0))
        device.store.write(entry("ahead", "from a clock three days fast", updated = ahead))
        device.store.write(entry("no-file", "its photo is nowhere", blobs = listOf(lost)))
        val status = device.syncs() // the pass ended; the refusals are no fault of the link
        assertEquals(0, status.pending)
        val codes = mapOf("sensor" to "forbidden", "ahead" to "bad_request", "no-file" to "unprocessable")
        assertEquals(codes, status.parked.associate { it.id to it.code })
        assertTrue(status.parked.all { it.message.isNotEmpty() })
        assertEquals("good", other.api.record("good").id)

        // Nothing is tried again by itself.
        assertEquals(3, device.syncs().parked.size)
        // A changed record is sent again; so is one whose file has turned up, when asked.
        device.store.write(entry("ahead", "the clock was put right", updated = ahead + 1).tombstone(at = 0.0))
        device.files.add(bytes, type = "image/jpeg")
        assertEquals(setOf("sensor", "ahead"), device.engine.retry().parked.map { it.id }.toSet())
        assertEquals(listOf(lost), other.api.record("no-file").blobs)
        assertEquals(emptyList<String>(), other.api.missingBlobs(listOf(lost.hash)))
    }

    @Test
    fun aLongFeedIsReadInPages() = runBlocking {
        val hub = hub()
        val device = device()
        val other = hub.otherClient()
        for (some in (0..<1200).chunked(400)) {
            assertTrue(other.api.batch(some.map { entry("n-$it", "entry $it", time = 1791460800.0 + it) }).all { it.status == 201 })
        }
        device.pair(hub)
        val status = device.syncs()
        assertEquals(1200, device.store.count())
        assertTrue(other.api.changes(after = 0, limit = 1).more)
        val end = other.api.changes(after = status.link!!.cursor)
        assertEquals(0, end.changes.size)
        assertEquals(status.link.cursor, end.cursor)
        assertEquals("n-1199", device.store.records(RecordQuery(limit = 1)).first().id)
    }

    @Test
    fun offlineAndBack() = runBlocking {
        val first = hub()
        val device = device()
        device.pair(first)
        device.store.write(entry("before", "while the hub was there"))
        device.syncs()

        first.stop()
        device.store.write(entry("during", "while it was away"))
        val status = device.engine.sync()
        assertEquals(SyncEngine.State.Offline, status.state)
        assertEquals("Could not connect to the server.", status.problem)
        assertEquals(1, status.pending)

        // The same hub again: its data, its port.
        val second = hub(home = first.home, port = first.clientPort)
        assertEquals(0, device.syncs().pending)
        assertEquals(setOf("before", "during"), second.otherClient().api.ids())
    }

    @Test
    fun aRevokedTokenIsSaidSo() = runBlocking {
        val hub = hub()
        val device = device()
        device.pair(hub)
        val client = device.syncs().link!!.client

        hub.op("client_revoke", jsonOf("id" to client))
        device.store.write(entry("after", "written after the revoke"))
        val status = device.engine.sync()
        assertEquals(SyncEngine.State.Revoked, status.state)
        assertEquals(1, status.pending)

        // Pairing again mends it, and what waited is sent.
        device.pair(hub)
        assertEquals(0, device.syncs().pending)
    }

    @Test
    fun anotherHubAtTheAddress() = runBlocking {
        val first = hub()
        val device = device()
        device.pair(first)
        device.store.write(entry("one", "for the first hub"))
        val firstID = device.syncs().link?.hub
        first.stop()

        // A hub with other data answers at the same port.
        val second = hub(port = first.clientPort)
        val status = device.engine.sync()
        assertEquals(SyncEngine.State.OtherHub, status.state)
        assertEquals(firstID, status.link?.hub)

        // Pairing with it starts from nothing: everything here is sent to it.
        device.pair(second)
        assertNotEquals(firstID, device.syncs().link?.hub)
        assertEquals("for the first hub", second.otherClient().api.markdown("one"))
    }

    /** A copy of a hub's data as it is now, to be put back later. The hub must not run, then or now. */
    private class Copy(private val hub: TestHub) {
        private val copy = hub.home.resolveSibling("copy").also { hub.home.copyRecursively(it) }

        fun putBack() {
            hub.home.deleteRecursively()
            copy.copyRecursively(hub.home)
        }
    }

    @Test
    fun aHubThatLostItsDataIsFilledAgain() = putBackFromACopy(epochKept = true)

    /**
     * What a device holds from a hub that names no epoch (the journal hub): a cursor alone. Then nothing is refused, and the first page,
     * asked from one change before the cursor, shows that the store went back.
     */
    @Test
    fun theSameWithNoEpochKept() = putBackFromACopy(epochKept = false)

    private fun putBackFromACopy(epochKept: Boolean) = runBlocking {
        val first = hub()
        val device = device()
        device.pair(first)
        device.store.write(entry("a", "before the copy"))
        device.syncs()
        first.stop()
        val copy = Copy(first)

        val second = hub(home = first.home, port = first.clientPort)
        device.store.write(entry("b", "after the copy"))
        device.store.write(entry("c", "after the copy too"))
        val cursor = device.syncs().link!!.cursor
        assertTrue("the cursor covers what this side sent", cursor >= 3)
        second.stop()

        // The hub is put back from the copy: it has forgotten b and c.
        copy.putBack()
        val third = hub(home = first.home, port = first.clientPort)
        if (!epochKept) device.store.setCursor(cursor, epoch = null)
        val status = device.syncs()
        assertEquals(0, status.pending)
        assertTrue(status.link!!.cursor <= cursor)
        assertEquals(setOf("a", "b", "c"), third.otherClient().api.ids())
    }

    /** The case no cursor can show (spec 12 §12.6): the hub is put back from an older copy, and then writes past the cursor this device holds. */
    @Test
    fun aStoreThatWentBackAndMovedOnIsToldAndFilledAgain() = runBlocking {
        val first = hub()
        val device = device()
        device.pair(first)
        device.store.write(entry("a", "before the copy"))
        assertEquals("kept beside the cursor", true, device.syncs().link?.epoch?.startsWith("e_"))
        first.stop()
        val copy = Copy(first)

        val second = hub(home = first.home, port = first.clientPort)
        device.store.write(entry("b", "after the copy"))
        device.store.write(entry("c", "after the copy too"))
        val link = device.syncs().link!!
        second.stop()

        // Put back from the copy: b and c are gone. Then another device writes four records, under the change numbers b and c had and past
        // them.
        copy.putBack()
        val other = hub(home = first.home, port = first.clientPort).otherClient()
        for (index in 0..<4) other.api.put(entry("other-$index", "written after the copy came back", time = 1791470000.0 + index))
        val whole = other.api.changes(after = 0)
        assertTrue(whole.cursor > link.cursor)
        // Asked by the number alone the hub looks healthy, and tells only a part.
        val blind = other.api.changes(after = link.cursor)
        assertEquals(whole.cursor - link.cursor, blind.changes.size.toLong())
        assertTrue(blind.changes.size < 4)
        // Asked with the epoch of that number it says the store is another.
        val error = refusal { other.api.changes(after = link.cursor, epoch = link.epoch) }
        assertTrue("$error", error.isGone)
        assertEquals("gone", error.code)

        val status = device.syncs()
        assertEquals(0, status.pending)
        assertEquals(emptyList<ParkedRecord>(), status.parked)
        // Both sides hold all seven: what the hub lost was sent again, what this device missed was read.
        val all = setOf("a", "b", "c", "other-0", "other-1", "other-2", "other-3")
        val there = other.api.changes(after = 0)
        assertEquals(all, there.changes.map { it.id }.toSet())
        assertEquals(all, device.store.records().map { it.id }.toSet())
        assertEquals(there.cursor, status.link?.cursor)
        assertNotEquals(link.epoch, status.link?.epoch)
        // And the next pass is an ordinary one.
        assertEquals(there.cursor, device.syncs().link?.cursor)
    }

    @Test
    fun whatTheHubAnsweredAndThenLostIsSentAgain() = answeredThenLost(writtenSince = 0)

    /**
     * The same, and before this device looks again another client writes: its records take the change numbers the lost one had, so the
     * feed's cursor passes that number without the record. Only the feed telling of the record itself makes it safe.
     */
    @Test
    fun aLostRecordIsSentAgainThoughAnotherTookItsNumber() = answeredThenLost(writtenSince = 3)

    /**
     * Spec 12 §12.6: a record is safe once the feed has told of it, not when its PUT was answered. Here the hub answers, and is then put
     * back from a copy made just before, in an epoch it still knows: no `410`, and nothing tells of the loss but the feed.
     */
    private fun answeredThenLost(writtenSince: Int) = runBlocking {
        val first = hub()
        val device = device()
        device.pair(first)
        device.store.write(entry("a", "before the copy"))
        val link = device.syncs().link!!
        assertNotNull(link.epoch)
        first.stop()
        val copy = Copy(first)

        // What a pass does up to the hub's answer and no further, as if the app ended there.
        val second = hub(home = first.home, port = first.clientPort)
        val written = device.store.write(entry("x", "answered, then lost")).record
        val answered = HubAPI(second.address, device.vault.token(link.hub)).put(written.record)
        assertTrue(answered.rev > link.cursor)
        device.store.settle("x", written.record.contentHash, answered)
        assertEquals("not sent twice in a row", 0, device.store.pending(limit = 10).size)
        assertEquals("but it still waits", 1, device.store.pendingCount())
        second.stop()

        copy.putBack()
        val other = hub(home = first.home, port = first.clientPort).otherClient()
        // The hub no longer has it, and takes this device's cursor as its own: no `410`.
        assertEquals("the copy was made before x", 404, refusal { other.api.record("x") }.status)
        for (index in 0..<writtenSince) other.api.put(entry("other-$index", "written after the copy came back", time = 1791470000.0 + index))
        val taken = other.api.changes(after = link.cursor, epoch = link.epoch)
        assertEquals(link.cursor + writtenSince, taken.cursor)
        if (writtenSince > 0) assertTrue("the number x had is passed", taken.cursor >= answered.rev)

        val status = device.syncs()
        assertEquals(0, status.pending)
        assertEquals("answered, then lost", other.api.markdown("x"))
        assertEquals(2 + writtenSince, device.store.count())
        // And it is not sent over and over: the next pass has nothing to do.
        val again = device.syncs()
        assertEquals(0, again.pending)
        assertEquals(status.link?.cursor, again.link?.cursor)
    }

    @Test
    fun aRevokeIsSeenAtOnceAndUnpairingAfterItStillWorks() = runBlocking {
        val hub = hub()
        val device = device()
        device.pair(hub)
        device.engine.start()
        teardown.add { device.engine.stop() }
        eventually("the first pass") { device.engine.status.let { it.state == SyncEngine.State.Idle && it.link?.synced != null } }
        val client = device.engine.status.link!!.client
        delay(600) // it now holds the feed open
        hub.op("client_revoke", jsonOf("id" to client))
        // The hub ends the held request with 401; before, this took until the wait ran out (25 s).
        eventually("the engine says revoked", within = 6.0) { device.engine.status.state == SyncEngine.State.Revoked }
        // Unpairing a client the hub has revoked: the hub knows already.
        assertTrue(device.engine.unpair())
        eventually("unpaired", within = 6.0) { device.engine.status.state == SyncEngine.State.Unpaired }
    }

    @Test
    fun unpairingTellsTheHub() = runBlocking {
        val hub = hub()
        val device = device()
        device.pair(hub)
        device.store.write(entry("kept", "stays on both sides"))
        val client = device.syncs().link!!.client

        /** The client as `fr records clients` lists it. */
        fun listed() = hub.op("client_list")["clients"]?.array?.first { it["id"]?.string == client }
        assertNotNull(listed())
        assertNull(listed()["revoked"]?.number)

        assertTrue(device.engine.unpair())
        assertEquals(SyncEngine.State.Unpaired, device.engine.status.state)
        assertNotNull("the hub still lists the client as good", listed()["revoked"]?.number)
        // The token is of no use any more, and the records stay on both sides.
        val other = hub.otherClient()
        assertEquals(client, other.api.record("kept").source)
        assertEquals(1, device.store.count())

        // Pairing again: the hub makes a new client (the old one stays listed, revoked), and nothing is lost or sent twice.
        device.pair(hub)
        val status = device.syncs()
        assertEquals(0, status.pending)
        val again = status.link!!.client
        assertNotEquals(client, again)
        device.store.write(entry("kept", "corrected after pairing again", updated = 1791470000.0))
        assertEquals("a journal entry may be corrected by another client", emptyList<ParkedRecord>(), device.syncs().parked)
        val corrected = other.api.record("kept")
        assertEquals(client, corrected.source)
        assertEquals(again, corrected.editor)

        // With the hub away, unpairing still unpairs here, soon, and says the hub was not told.
        hub.stop()
        val began = Tick.now
        assertFalse(device.engine.unpair())
        assertTrue(began.age < SyncEngine.unpairTimeout + 3)
        assertEquals(SyncEngine.State.Unpaired, device.engine.status.state)
    }

    /**
     * A JavaScript client can write half a surrogate pair into a text, and the hub keeps it. This module's reader takes the page and
     * reads that character as U+FFFD.
     */
    @Test
    fun aPageWithHalfASurrogatePairIsStillRead() = runBlocking {
        val hub = hub()
        val device = device()
        device.pair(hub)
        val other = hub.otherClient()
        val body = """{"id":"half","kind":"journal.entry","time":1791460800,"created":1791460800,"updated":1791460800,"data":{"note":"half \ud83c of a pair"}}"""
        val request = Request.Builder().url("http://127.0.0.1:${hub.clientPort}/v1/records/half").put(body.encodeToByteArray().toRequestBody())
            .header("Authorization", "Bearer ${other.api.token}").header("Content-Type", "application/json").build()
        val answer = OkHttpClient().newCall(request).execute().use { it.code }
        assumeTrue("the hub refuses half a surrogate pair on write ($answer): there is no such page to read", answer == 200 || answer == 201)
        other.api.put(entry("whole", "an ordinary neighbour on the same page"))
        val before = other.api.changes(after = 0).cursor

        assertEquals("it is not this device's to send back", 0, device.syncs().pending)
        assertEquals("half \uFFFD of a pair", device.store.record("half")?.data?.get("note")?.string)
        assertNotNull(device.store.record("whole"))
        // Also not when everything is offered again: read the same way twice, it is the same record.
        device.store.restartLink()
        val status = device.syncs()
        assertEquals(0, status.pending)
        assertEquals(emptyList<ParkedRecord>(), status.parked)
        assertEquals("the hub's copy was not touched", before, other.api.changes(after = 0).cursor)
    }

    @Test
    fun stayingTheSameWhileItRuns() = runBlocking {
        val hub = hub()
        val device = device()
        val other = hub.otherClient()
        device.pair(hub)
        device.engine.start()
        teardown.add { device.engine.stop() }
        eventually("the first pass") { device.engine.status.let { it.state == SyncEngine.State.Idle && it.link?.synced != null } }

        suspend fun isThere(id: String, api: HubAPI = other.api) = attempt { api.record(id) } != null
        fun isQuiet() = device.engine.status.let { it.pending == 0 && it.state == SyncEngine.State.Idle }
        // Written here: on the hub a moment later, without anyone asking.
        device.store.write(entry("here", "written while it runs"))
        eventually("the hub has what was written here") { isThere("here") }
        // Written there: here as soon as the hub tells.
        other.api.put(entry("there", "from the other device"))
        eventually("the store has what was written there") { device.store.record("there") != null }
        // And again, both at once.
        device.store.write(entry("here-2", "second"))
        other.api.put(entry("there-2", "second"))
        eventually("both seconds on both sides") { device.store.record("there-2") != null && isThere("here-2") }
        eventually("nothing waits") { isQuiet() }

        // Many at once from both sides, with passes asked for while the loop holds the feed open: the feed may tell of a record before its
        // own answer is settled. Everything arrives, and then nothing waits and nothing is sent over and over.
        for (index in 0..<40) {
            device.store.write(entry("burst-$index", "from here", time = 1791480000.0 + index))
            if (index % 4 == 0) other.api.put(entry("burst-there-$index", "from there", time = 1791490000.0 + index))
            if (index % 5 == 0) launch { device.engine.sync() }
        }
        eventually("the burst is on both sides", within = 20.0) { device.store.count() == 54 && other.api.ids(limit = 1000).size == 54 }
        eventually("nothing waits after the burst") { isQuiet() }
        delay(2000)
        assertTrue("${device.engine.status}", isQuiet())
        assertEquals(0, device.store.pending(limit = 10).size)

        // The hub goes away and comes back: the loop finds it again by itself.
        hub.stop()
        device.store.write(entry("while-away", "written while the hub was off"))
        eventually("the loop sees the hub is gone") { device.engine.status.state == SyncEngine.State.Offline }
        val again = hub(home = hub.home, port = hub.clientPort).otherClient()
        eventually("what waited was sent when the hub came back", within = 30.0) { isThere("while-away", again.api) }
    }
}
