package org.fractonica.testhub

import kotlinx.coroutines.delay
import org.fractonica.link.Tick
import org.fractonica.link.client.MemoryVault
import org.fractonica.link.client.SyncEngine
import org.fractonica.link.records.BlobFiles
import org.fractonica.link.records.BlobRef
import org.fractonica.link.records.JournalEntry
import org.fractonica.link.records.Record
import org.fractonica.link.records.SQLiteRecordStore
import java.io.File
import java.util.UUID

/** A folder of a test's own, not there yet. Whoever fills it deletes it. */
fun temporaryFolder(name: String): File = File(System.getProperty("java.io.tmpdir"), "$name-${UUID.randomUUID().toString().take(8)}")

/** What one test needs of this side: a store in memory, a folder of files, a vault that forgets, and the engine over them. */
class Device(pushDelay: Double = 0.05) : AutoCloseable {
    val folder: File = temporaryFolder("fx-test-device")
    val store = SQLiteRecordStore()
    val files = BlobFiles(root = folder.resolve("blobs"), cache = folder.resolve("cache"))
    val vault = MemoryVault()
    val engine = SyncEngine(store, files, vault, pushDelay = pushDelay)

    suspend fun pair(with: TestHub, name: String = "Phone", scopes: List<String>? = null, kinds: List<String>? = null) {
        engine.pair(with.address, with.pairingCode(name, scopes, kinds), name, platform = "test")
    }

    /** The store stays open: what an engine began may still be running. */
    override fun close() {
        folder.deleteRecursively()
    }
}

fun entry(
    id: String, text: String, time: Double = 1791460800.0, updated: Double? = null, emoji: String? = null, title: String? = null,
    blobs: List<BlobRef> = emptyList(),
): Record = JournalEntry(emoji, title, text).record(id = id, time = time, blobs = blobs, now = updated ?: time)

/** Waits until [condition] holds, asking every 50 ms; fails the test when it does not within [within] seconds. */
suspend fun eventually(what: String, within: Double = 15.0, condition: suspend () -> Boolean) {
    val began = Tick.now
    while (began.age < within) {
        if (condition()) return
        delay(50)
    }
    throw AssertionError("never happened: $what")
}
