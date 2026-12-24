package org.fractonica.link.records

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.fractonica.testhub.Teardown
import org.fractonica.testhub.entry
import org.fractonica.testhub.temporaryFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.IOException

/**
 * The store on this device: the last-writer rule on every way in, tombstones, search, and the book it keeps of what the linked hub has
 * not heard.
 */
class StoreTests {
    @get:Rule
    val teardown = Teardown()

    private fun store(file: File? = null) = teardown.closing(SQLiteRecordStore(file))
    private fun folder(name: String) = temporaryFolder(name).also { teardown.add { it.deleteRecursively() } }

    private suspend fun RecordStore.markdown(id: String) = record(id)?.let { JournalEntry.of(it.record) }?.markdown
    private suspend fun RecordStore.toSend() = pending(limit = 10).map { it.id }
    private suspend fun RecordStore.ids(query: RecordQuery = RecordQuery()) = records(query).map { it.id }

    @Test
    fun writesFollowTheLastWriterRule() = runBlocking {
        val store = store()
        val first = store.write(entry("r", "one", updated = 100.0))
        assertEquals(LastWriter.Decision.Create, first.outcome)
        assertTrue(first.changed)
        assertEquals(1L, first.record.rev)
        val again = store.write(entry("r", "one", updated = 100.0))
        assertEquals(LastWriter.Decision.Same, again.outcome)
        assertFalse(again.changed)
        assertEquals(1L, again.record.rev)
        val older = store.write(entry("r", "old", updated = 99.0))
        assertEquals(LastWriter.Decision.Keep, older.outcome)
        assertEquals("one", JournalEntry.of(older.record.record)?.markdown)
        val newer = store.write(entry("r", "new", updated = 101.0))
        assertEquals(LastWriter.Decision.Replace, newer.outcome)
        assertEquals(2L, newer.record.rev)
        assertEquals(2L, store.revision())

        // A tie goes to the greater hash, whichever comes first.
        val (low, high) = listOf(entry("tie", "version A", updated = 500.0), entry("tie", "version B", updated = 500.0)).sortedBy { it.contentHash }
        store.write(low)
        assertEquals(LastWriter.Decision.Replace, store.write(high).outcome)
        assertEquals(LastWriter.Decision.Keep, store.write(low).outcome)
        assertEquals(high, store.record("tie")?.record)

        // What is not a record is refused, and nothing is kept of it.
        val error = assertThrows(RecordError::class.java) {
            runBlocking { store.write(Record(id = "bad id", kind = "journal.entry", time = 1.0, created = 1.0, updated = 1.0)) }
        }
        assertEquals(RecordError.Code.BadRequest, error.code)
        assertEquals(2, store.count())
    }

    @Test
    fun deletingLeavesATombstone() = runBlocking {
        val store = store()
        store.write(entry("d", "to go", updated = 2000.0))
        val dead = store.delete("d", at = 1000.0)!! // this clock is behind the record's
        assertTrue(dead.deleted)
        assertEquals(2000.001, dead.updated, 1e-9)
        assertEquals(emptyList<String>(), store.ids())
        val all = store.records(RecordQuery(includeDeleted = true))
        assertEquals(listOf("d"), all.map { it.id })
        assertTrue(all[0].data.isEmpty)
        assertEquals(dead.rev, store.delete("d", at = 5000.0)?.rev)
        assertNull(store.delete("never", at = 1.0))
        // An older write does not bring it back.
        assertEquals(LastWriter.Decision.Keep, store.write(entry("d", "again", updated = 1500.0)).outcome)
    }

    @Test
    fun listsNewestFirstAndFindsWords() = runBlocking {
        val store = store()
        store.write(entry("a", "Crème brûlée at the CAFÉ", time = 10.0, title = "Dessert"))
        store.write(entry("b", "Night walk, saw the moon", time = 30.0))
        store.write(entry("c", "Coffee at the cafe", time = 20.0))
        store.write(entry("c2", "Same moment", time = 20.0))
        store.write(Record("s", "sensor.temperature", 40.0, data = jsonObjectOf("c" to 21.5), text = "cafe sensor", created = 40.0, updated = 40.0))
        assertEquals(listOf("s", "b", "c2", "c", "a"), store.ids())
        assertEquals(listOf("b", "c2", "c", "a"), store.ids(RecordQuery(kind = "journal.entry")))
        assertEquals(listOf("c", "a"), store.ids(RecordQuery(kind = "journal.entry", search = "cafe")))
        assertEquals(listOf("a"), store.ids(RecordQuery(search = "CAFÉ creme")))
        assertEquals(listOf("a"), store.ids(RecordQuery(search = "dessert")))
        assertEquals(emptyList<String>(), store.ids(RecordQuery(search = "cafe mars")))
        assertEquals(listOf("b", "c2"), store.ids(RecordQuery(limit = 2, offset = 1)))
        assertEquals(2, store.count(RecordQuery(kind = "journal.entry", search = "cafe")))
        // A deleted record is found no more.
        store.delete("c", at = 100.0)
        assertEquals(listOf("s", "a"), store.ids(RecordQuery(search = "cafe", includeDeleted = true)))
    }

    @Test
    fun asksForKindsAndFamiliesOfThem() = runBlocking {
        val store = store()
        store.write(entry("a", "written", time = 10.0))
        val others = listOf("p" to "feed.photo", "sky" to "feed.sky", "s" to "sensor.temperature", "odd" to "feeding.time")
        for ((other, time) in others.zip(listOf(30.0, 20.0, 40.0, 50.0))) {
            store.write(Record(other.first, other.second, time, data = jsonObjectOf("title" to "written"), created = time, updated = time))
        }
        assertEquals(listOf("p", "sky"), store.ids(RecordQuery(kinds = listOf("feed.*"))))
        val both = listOf(JournalEntry.kind, FeedEntry.kinds)
        assertEquals(listOf("p", "sky", "a"), store.ids(RecordQuery(kinds = both, search = "written")))
        assertEquals(listOf("sky"), store.ids(RecordQuery(kinds = listOf("feed.sky"))))
        assertEquals(5, store.count(RecordQuery(kinds = emptyList())))
        assertEquals(3, store.count(RecordQuery(kinds = both)))
    }

    @Test
    fun theBookOfWhatTheHubHasNotHeard() = runBlocking {
        val store = store()
        // With no hub yet, what is written waits all the same.
        store.write(entry("one", "first", updated = 10.0))
        store.write(entry("two", "second", updated = 10.0))
        assertEquals(listOf("one", "two"), store.toSend())
        assertNull(store.link())

        store.setLink(hub = "h_1", name = "lab", address = "http://127.0.0.1:1", client = "c_1")
        assertEquals(RemoteLink(hub = "h_1", name = "lab", address = "http://127.0.0.1:1", client = "c_1"), store.link())

        // The hub took "one": it answers the same version with its own fields.
        val one = store.record("one")!!
        val hash = one.record.contentHash
        var answered = one.copy(source = "c_1", editor = "c_1", rev = 77, fx = Fx(stamp = "α#6", clock = "34η", helion = Fx.Helion(34, "Jesse")))
        store.settle("one", hash, answered)
        assertEquals(listOf("two"), store.toSend())
        val settled = store.record("one")!!
        assertEquals("c_1", settled.source)
        assertEquals("Jesse", settled.fx?.helion?.name)
        assertEquals(one.rev, settled.rev) // this store's number, not the hub's
        // The hub's answer does not make it safe: it waits until the feed tells of it, and is not sent again meanwhile.
        assertEquals(2, store.pendingCount())
        // The feed's cursor passing the hub's number for it (77) is not the feed telling of it: in a store that was put back, another record
        // has that number.
        store.merge(listOf(StoredRecord(entry("else", "another client's", updated = 10.0), source = "c_2", rev = 77)))
        store.setCursor(77, epoch = "e_1")
        assertEquals(2, store.pendingCount())
        // The feed was read to its end without it: the hub lost it, so it is to send again.
        store.resendUnconfirmed()
        assertEquals(listOf("one", "two"), store.toSend())
        answered = answered.copy(rev = 78)
        store.settle("one", hash, answered)
        store.merge(listOf(answered)) // now the feed tells of it
        assertEquals(1, store.pendingCount())
        assertEquals(listOf("two"), store.toSend())
        // The hub's answer coming after the feed has told of it (the feed is read while a pass sends) does not make it wait again.
        store.settle("one", hash, answered)
        assertEquals(1, store.pendingCount())
        // A hub that answers no change number cannot be held to the rule: settled at once.
        store.write(entry("three", "third", updated = 10.0))
        val three = store.record("three")!!
        store.settle("three", three.record.contentHash, three.copy(rev = 0))
        assertEquals(1, store.pendingCount())

        // The hub kept its own "two" (409): it is taken, even though it is older than ours.
        val two = store.record("two")!!
        store.settle("two", two.record.contentHash, StoredRecord(entry("two", "the hub's", updated = 5.0), source = "c_other", rev = 79))
        assertEquals("the hub's", store.markdown("two"))
        assertEquals("c_other", store.record("two")?.source)
        assertEquals(0, store.pendingCount())

        // An answer for a version that has changed here since settles nothing.
        store.write(entry("one", "edited", updated = 20.0))
        store.settle("one", hash, answered)
        assertEquals(1, store.pendingCount())
        val edited = store.record("one")!!
        assertEquals("edited", store.markdown("one"))
        assertEquals("c_1", edited.source) // who made it stays known
        assertNull(edited.editor)

        // A refused record is set aside, and comes back when it changes or is asked for.
        store.park("one", edited.record.contentHash, code = "forbidden", message = "kind not allowed")
        assertEquals(0, store.pendingCount())
        assertEquals(listOf(ParkedRecord("one", edited.record.contentHash, "forbidden", "kind not allowed")), store.parked())
        store.retryParked()
        assertEquals(1, store.pendingCount())
        store.park("one", edited.record.contentHash, code = "forbidden", message = "kind not allowed")
        store.write(entry("one", "edited again", updated = 30.0))
        assertEquals(emptyList<ParkedRecord>(), store.parked())
        assertEquals(1, store.pendingCount())
    }

    @Test
    fun mergingWhatTheHubSends() = runBlocking {
        val store = store()
        store.setLink(hub = "h_1", name = "lab", address = "http://127.0.0.1:1", client = "c_1")
        store.write(entry("mine", "newer here", updated = 50.0))
        store.write(entry("old", "older here", updated = 10.0))
        for (id in listOf("mine", "old")) store.record(id)!!.let { store.settle(id, it.record.contentHash, it) }

        val changed = store.merge(
            listOf(
                StoredRecord(entry("new", "from the hub", updated = 5.0), source = "c_2", rev = 1, fx = Fx(stamp = "α#1")),
                StoredRecord(entry("old", "newer there", updated = 20.0), source = "c_2", editor = "c_2", rev = 2),
                StoredRecord(entry("mine", "older there", updated = 40.0), source = "c_2", rev = 3),
                StoredRecord(entry("gone", "x", updated = 1.0).tombstone(at = 9.0), source = "c_2", rev = 4),
            ),
        )
        assertEquals(3, changed)
        assertEquals("α#1", store.record("new")?.fx?.stamp)
        assertEquals("newer there", store.markdown("old"))
        assertEquals("newer here", store.markdown("mine"))
        // Ours won over the hub's, so the hub must hear of it again; the rest is settled.
        assertEquals(listOf("mine"), store.toSend())
        assertEquals(setOf("new", "old", "mine"), store.ids().toSet())
        // The same feed again changes nothing.
        val same = StoredRecord(entry("new", "from the hub", updated = 5.0), source = "c_2", rev = 1, fx = Fx(stamp = "α#1"))
        assertEquals(0, store.merge(listOf(same)))
    }

    @Test
    fun anotherHubStartsFromNothingAndTheSameHubGoesOn() = runBlocking {
        val store = store()
        store.setLink(hub = "h_1", name = "lab", address = "http://a", client = "c_1")
        store.write(entry("r", "text", updated = 10.0))
        val record = store.record("r")!!
        store.settle("r", record.record.contentHash, record)
        store.merge(listOf(record)) // the feed tells of it
        store.setCursor(41, epoch = "e_a")
        store.setSynced(1000.0)
        // The epoch is kept beside the cursor, as the hub said it.
        assertEquals(RemoteLink("h_1", "lab", "http://a", "c_1", cursor = 41, epoch = "e_a", synced = 1000.0), store.link())

        // The same hub and client at another address: where it was.
        store.setLink(hub = "h_1", name = "lab 2", address = "http://b", client = "c_1")
        assertEquals(RemoteLink("h_1", "lab 2", "http://b", "c_1", cursor = 41, epoch = "e_a", synced = 1000.0), store.link())
        assertEquals(0, store.pendingCount())
        // The same hub as a new client: it reads again, and sends nothing again.
        store.setLink(hub = "h_1", name = "lab 2", address = "http://b", client = "c_9")
        assertEquals(RemoteLink("h_1", "lab 2", "http://b", "c_9", cursor = 0, epoch = null, synced = 1000.0), store.link())
        assertEquals(0, store.pendingCount())
        // A hub whose store went back: the cursor and its epoch are forgotten, and everything is to send.
        store.setCursor(41, epoch = "e_b")
        store.restartLink()
        assertEquals(0L, store.link()?.cursor)
        assertNull(store.link()?.epoch)
        assertEquals(1, store.pendingCount())
        assertEquals(listOf("r"), store.toSend())
        store.settle("r", record.record.contentHash, record)
        // Another hub: from 0, and everything is sent.
        store.setLink(hub = "h_2", name = "other", address = "http://c", client = "c_1")
        assertEquals(RemoteLink("h_2", "other", "http://c", "c_1"), store.link())
        assertEquals(1, store.pendingCount())
    }

    @Test
    fun aStoreOfTheFirstSchemaIsTakenOver() = runBlocking {
        val file = folder("fx-store").resolve("records.sqlite")
        file.parentFile.mkdirs()
        // Schema 1, as the first build made it: no `sent` column, `pending` cleared on the hub's answer.
        val record = entry("old", "from the first schema", updated = 10.0)
        SQLiteDatabase(file).use { old ->
            old.execute(
                """
                CREATE TABLE records (
                  id TEXT PRIMARY KEY, kind TEXT NOT NULL, time REAL NOT NULL, updated REAL NOT NULL,
                  deleted INTEGER NOT NULL, chash TEXT NOT NULL, rev INTEGER NOT NULL, json TEXT NOT NULL,
                  search TEXT NOT NULL, source TEXT, editor TEXT, fx TEXT, pending INTEGER NOT NULL
                ) WITHOUT ROWID
                """,
                "CREATE TABLE parked (id TEXT PRIMARY KEY, chash TEXT NOT NULL, code TEXT NOT NULL, message TEXT NOT NULL) WITHOUT ROWID",
                "CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL) WITHOUT ROWID",
                "PRAGMA user_version = 1",
            )
            old.run(
                "INSERT INTO records VALUES (?, ?, ?, ?, 0, ?, 1, ?, ?, 'c_1', NULL, NULL, 0)",
                record.id, record.kind, record.time, record.updated, record.contentHash, record.canonicalJSON, SearchText.folded(record),
            )
            val link = """{"hub":"h_1","name":"lab","address":"http://a","client":"c_1","cursor":7,"synced":null}"""
            old.run("INSERT INTO meta VALUES ('link', ?)", link)
        }
        val store = store(file)
        assertEquals(RemoteLink("h_1", "lab", "http://a", "c_1", cursor = 7), store.link())
        assertEquals(0, store.pendingCount()) // what was settled stays settled
        // And the new rule works on it.
        store.write(entry("new", "after the change", updated = 20.0))
        val answered = store.record("new")!!.copy(rev = 8)
        store.settle("new", answered.record.contentHash, answered)
        assertEquals(1, store.pendingCount())
        store.merge(listOf(answered))
        store.setCursor(8, epoch = "e_1")
        assertEquals(0, store.pendingCount())
        assertEquals(setOf("new", "old"), store.ids().toSet())
    }

    @Test
    fun aStoreInAFileIsThereAgainAndTellsOfChanges() = runBlocking {
        val file = folder("fx-store").resolve("deep/records.sqlite")
        val record = entry("kept", "🌙 stays — «here»", time = 1791460800.25, updated = 1791460912.8)
        SQLiteRecordStore(file).use { store ->
            val updates = store.updates()
            store.write(record)
            store.setLink(hub = "h_1", name = "lab", address = "http://a", client = "c_1")
            assertEquals(1L, updates.first())
        }
        val store = store(file)
        assertEquals(record, store.record("kept")?.record)
        assertEquals(1L, store.record("kept")?.rev)
        assertEquals("h_1", store.link()?.hub)
        assertEquals(2L, store.write(entry("more", "x")).record.rev)
    }

    @Test
    fun aStoreOfALaterVersionIsLeftAlone() {
        val file = folder("fx-store").resolve("records.sqlite")
        file.parentFile.mkdirs()
        SQLiteDatabase(file).use { it.execute("PRAGMA user_version = 3") }
        val error = assertThrows(SQLiteError::class.java) { SQLiteRecordStore(file) }
        assertEquals("the store was written by a later version of the app (schema 3)", error.message)
    }

    @Test
    fun blobFilesAreNamedByTheirBytes() {
        val folder = folder("fx-blobs")
        folder.mkdirs()
        val files = BlobFiles(root = folder.resolve("blobs"), cache = folder.resolve("cache"))
        val hello = "hello".encodeToByteArray()
        val blob = files.add(hello, type = "image/jpeg", width = 4, height = 3)
        assertEquals("2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824", blob.hash)
        assertEquals("photo", blob.role)
        assertEquals(5L, blob.size)
        assertEquals(blob.hash + ".jpg", files.localURL(blob)?.name)
        assertEquals(BlobRef(hash = blob.hash, type = "image/jpeg", size = 5, role = "photo"), files.add(hello, type = "image/jpeg"))
        assertEquals(blob.hash, SHA256Text.hex(ofFileAt = files.localURL(blob)!!))

        // A file made here is moved to its place and named by its bytes, as bytes in memory are.
        val made = folder.resolve("story.mp4")
        val again = folder.resolve("story-again.mp4")
        val bytes = ByteArray(3_000_000) { (it * 31).toByte() }
        made.writeBytes(bytes)
        again.writeBytes(bytes)
        fun add(file: File) = files.add(fileAt = file, type = "video/mp4", width = 1080, height = 1920, duration = 2.5, poster = blob.hash)
        val video = add(made)
        assertEquals(BlobRef(SHA256Text.hex(of = bytes), "video/mp4", 3_000_000, "video", null, 1080, 1920, 2.5, blob.hash), video)
        assertEquals(files.ownURL(video.hash, "video/mp4"), files.localURL(video))
        assertEquals(video.hash + ".mp4", files.localURL(video)?.name)
        assertFalse("the file was moved, not copied", made.exists())
        assertEquals(video, add(again))
        assertFalse("the same bytes are kept once", again.exists())
        assertThrows("there is no such file any more", IOException::class.java) { files.add(fileAt = made, type = "video/mp4") }
        // One that no record came to name can be dropped again; the others stay.
        files.removeOwn(video)
        assertNull(files.localURL(video))
        assertNotNull(files.localURL(blob))
        files.removeOwn(video)

        // A download is kept only when its bytes are the ones asked for.
        val good = folder.resolve("download-1").apply { writeText("fetched") }
        val bad = folder.resolve("download-2").apply { writeText("something else") }
        val hash = SHA256Text.hex(of = "fetched".encodeToByteArray())
        assertNull(files.localURL(hash, "image/heic"))
        assertThrows(IOException::class.java) { files.keepFetched(bad, hash, "image/heic") }
        assertFalse(bad.exists())
        val kept = files.keepFetched(good, hash, "image/heic")
        assertEquals(kept, files.localURL(hash, "image/heic"))
        assertTrue("/cache/originals/" in kept.path)
        assertNull(files.localThumbnail(hash, size = 512))
        val thumb = folder.resolve("download-3").apply { writeText("thumb") }
        assertEquals(files.keepThumbnail(thumb, hash, size = 512), files.localThumbnail(hash, size = 512))
        // Nothing half made is left beside them.
        assertEquals(emptyList<File>(), folder.walk().filter { it.name.startsWith(".") }.toList())
    }
}
