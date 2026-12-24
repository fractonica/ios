package org.fractonica.link.records

import androidx.sqlite.SQLiteStatement
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.fractonica.link.attempt
import java.io.File
import kotlin.math.max

/**
 * The record store of an app: one SQLite file (or none, in memory), written by one at a time.
 *
 * Every record is kept as its canonical JSON with the columns the queries need beside it. `rev` is this store's own change
 * number. `pending` marks a version that waits: the linked hub's feed has not passed it. `sent` is the change number the hub
 * answered when it took that version, and is empty while the version is still to send. A record is never removed: a deletion is
 * a tombstone, as on a hub.
 *
 * Opens the store in the file at [url], making it and its folder when they are not there; with no [url] the store lives in
 * memory and ends with [close]. Opening reads the disk and throws [SQLiteError] or an `IOException`.
 */
class SQLiteRecordStore(url: File? = null) : RecordStore, AutoCloseable {
    private val database: SQLiteDatabase
    private var lastRevision: Long

    /** The database is touched on this dispatcher alone, once the store is open. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val one: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)

    /** How many times something was told, and the newest change number. */
    private data class Change(val count: Long, val revision: Long)

    private val changes = MutableStateFlow(Change(0, 0))

    init {
        url?.makeFolder()
        database = SQLiteDatabase(url)
        try {
            if (url != null) database.execute("PRAGMA journal_mode = WAL", "PRAGMA synchronous = NORMAL")
            val version = database.first("PRAGMA user_version") { it.getLong(0) } ?: 0
            if (version > SCHEMA_VERSION) throw SQLiteError("the store was written by a later version of the app (schema $version)")
            database.execute(*SCHEMA)
            // A store of schema 1 cleared `pending` on the hub's answer: what it holds as settled stays so, and from here on a sent
            // record waits for the feed.
            if (version == 1L) database.execute("ALTER TABLE records ADD COLUMN sent INTEGER")
            database.execute("PRAGMA user_version = $SCHEMA_VERSION")
            lastRevision = database.first("SELECT COALESCE(MAX(rev), 0) FROM records") { it.getLong(0) } ?: 0
        } catch (error: Throwable) {
            database.close()
            throw error
        }
    }

    /** Closes the file. The store is of no use afterwards. */
    override fun close() = database.close()

    /** Runs [body] alone with the database, and to its end, whatever becomes of the caller. */
    private suspend fun <T> alone(body: () -> T): T = withContext(NonCancellable + one) { body() }

    // MARK: Rows

    private class Row(val stored: StoredRecord, val hash: String, val pending: Boolean) {
        val version get() = LastWriter.Version(stored.updated, hash)
    }

    private fun read(row: SQLiteStatement): Row {
        val stored = StoredRecord(
            Record.parse(JSONValue.parse(row.getText(0))), source = row.optionalText(1), editor = row.optionalText(2), rev = row.getLong(4),
            fx = row.optionalText(3)?.let { Fx.of(JSONValue.parse(it)) },
        )
        return Row(stored, hash = row.getText(5), pending = row.getLong(6) != 0L)
    }

    private fun row(id: String): Row? = database.first("SELECT $COLUMNS FROM records WHERE id = ?", id, read = ::read)

    /** Keeps [stored] as the record's one version, under the next change number. */
    private fun save(stored: StoredRecord, hash: String, pending: Boolean): StoredRecord {
        lastRevision += 1
        val record = stored.record
        database.run(
            """
            INSERT INTO records (id, kind, time, updated, deleted, chash, rev, json, search, source, editor, fx, pending)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (id) DO UPDATE SET kind = excluded.kind, time = excluded.time, updated = excluded.updated,
              deleted = excluded.deleted, chash = excluded.chash, rev = excluded.rev, json = excluded.json,
              search = excluded.search, source = excluded.source, editor = excluded.editor, fx = excluded.fx,
              pending = excluded.pending, sent = NULL
            """,
            record.id, record.kind, record.time, record.updated, record.deleted, hash, lastRevision, record.canonicalJSON,
            SearchText.folded(record), stored.source, stored.editor, stored.fx?.json?.text, pending,
        )
        return stored.copy(rev = lastRevision)
    }

    /**
     * What the hub alone says of a record: who made it, who wrote it last, its reading. With [sentAt], the hub's change number for
     * it, the record goes on waiting until the feed tells of it; without, the feed has carried this very version.
     */
    private fun setHubFields(of: String, from: StoredRecord, sentAt: Long? = null) {
        database.run(
            "UPDATE records SET source = ?, editor = ?, fx = ?, pending = ?, sent = ? WHERE id = ?",
            from.source, from.editor, from.fx?.json?.text, sentAt != null, sentAt, of,
        )
    }

    private fun unpark(id: String) = database.run("DELETE FROM parked WHERE id = ?", id)

    /** Called after the transaction, so that whoever hears of a change finds it. */
    private fun told() = changes.update { Change(it.count + 1, lastRevision) }

    // MARK: Records

    override suspend fun write(record: Record): WriteResult = alone { writing(record) }

    private fun writing(given: Record): WriteResult {
        val record = given.normalized()
        val hash = record.contentHash
        val result = database.transaction {
            val current = row(record.id)
            val outcome = LastWriter.decide(current?.version, LastWriter.Version(record.updated, hash))
            if (current != null && (outcome == LastWriter.Decision.Same || outcome == LastWriter.Decision.Keep)) {
                return@transaction WriteResult(current.stored, outcome)
            }
            // The hub's reading belongs to the time it was made for.
            val fx = current?.stored?.takeIf { it.time == record.time }?.fx
            val stored = save(StoredRecord(record, source = current?.stored?.source, fx = fx), hash, pending = true)
            unpark(record.id)
            WriteResult(stored, outcome)
        }
        if (result.changed) told()
        return result
    }

    override suspend fun delete(id: String, at: Double): StoredRecord? = alone {
        val current = row(id)?.stored
        if (current == null || current.deleted) current else writing(current.record.tombstone(at)).record
    }

    override suspend fun record(id: String): StoredRecord? = alone { row(id)?.stored }

    private fun filter(query: RecordQuery): Pair<String, List<Any?>> {
        val parts = mutableListOf<String>()
        val values = mutableListOf<Any?>()
        if (!query.includeDeleted) parts += "deleted = 0"
        if (query.kinds.isNotEmpty()) {
            parts += query.kinds.joinToString(" OR ", "(", ")") { kind ->
                if (!kind.endsWith(".*")) {
                    values += kind
                    "kind = ?"
                } else {
                    // `feed.*`: whatever begins with `feed.` and goes on.
                    val family = kind.dropLast(1)
                    values.addAll(listOf(family, family, family))
                    "(substr(kind, 1, length(?)) = ? AND length(kind) > length(?))"
                }
            }
        }
        for (term in SearchText.terms(query.search)) {
            parts += "instr(search, ?) > 0"
            values += term
        }
        return (if (parts.isEmpty()) "" else " WHERE " + parts.joinToString(" AND ")) to values
    }

    override suspend fun records(query: RecordQuery): List<StoredRecord> = alone {
        val (filter, values) = filter(query)
        val sql = "SELECT $COLUMNS FROM records$filter ORDER BY time DESC, id DESC LIMIT ? OFFSET ?"
        // Below zero is no limit.
        database.query(sql, *values.toTypedArray(), (query.limit ?: -1).toLong(), max(0, query.offset).toLong()) { read(it).stored }
    }

    override suspend fun count(query: RecordQuery): Int = alone {
        val (filter, values) = filter(query)
        database.first("SELECT COUNT(*) FROM records$filter", *values.toTypedArray()) { it.getLong(0).toInt() } ?: 0
    }

    override suspend fun revision(): Long = alone { lastRevision }

    override fun updates(): Flow<Long> {
        val before = changes.value.count
        return changes.filter { it.count > before }.map { it.revision }
    }

    // MARK: The linked hub

    private fun linked(): RemoteLink? {
        val json = database.first("SELECT value FROM meta WHERE key = 'link'") { it.getText(0) }?.let { attempt { JSONValue.parse(it) } }
        return RemoteLink(
            hub = json["hub"]?.string ?: return null, name = json["name"]?.string.orEmpty(), address = json["address"]?.string ?: return null,
            client = json["client"]?.string.orEmpty(), cursor = json["cursor"]?.integer ?: 0, epoch = json["epoch"]?.string,
            synced = json["synced"]?.number,
        )
    }

    private fun keep(link: RemoteLink) {
        val json = jsonOf(
            "hub" to link.hub, "name" to link.name, "address" to link.address, "client" to link.client, "cursor" to link.cursor,
            "epoch" to orNull(link.epoch), "synced" to orNull(link.synced),
        )
        database.run("INSERT INTO meta (key, value) VALUES ('link', ?) ON CONFLICT (key) DO UPDATE SET value = excluded.value", json.text)
    }

    override suspend fun link(): RemoteLink? = alone { linked() }

    override suspend fun setLink(hub: String, name: String, address: String, client: String) = alone {
        database.transaction {
            var link = RemoteLink(hub, name, address, client)
            val old = linked()
            if (old?.hub == hub) {
                // The same hub. As the same client it goes on where it was; a new client may see other kinds, so it reads the feed again,
                // and sends nothing twice.
                if (old.client == client) link = link.copy(cursor = old.cursor, epoch = old.epoch)
                link = link.copy(synced = old.synced)
                // What the old token sent and the feed never passed is sent once more.
                database.run("UPDATE records SET sent = NULL WHERE pending = 1")
            } else {
                database.run("UPDATE records SET pending = 1, sent = NULL")
                database.run("DELETE FROM parked")
            }
            keep(link)
        }
        told()
    }

    override suspend fun restartLink() = alone {
        database.transaction {
            val link = linked() ?: return@transaction
            keep(link.copy(cursor = 0, epoch = null))
            database.run("UPDATE records SET pending = 1, sent = NULL WHERE id NOT IN (SELECT id FROM parked)")
        }
        told()
    }

    override suspend fun setCursor(cursor: Long, epoch: String?) = alone {
        // The cursor passing a sent record's number settles nothing: `merge` does, when the feed tells of the record itself.
        val link = linked()
        if (link != null && (link.cursor != cursor || link.epoch != epoch)) keep(link.copy(cursor = cursor, epoch = epoch))
    }

    override suspend fun setSynced(time: Double) = alone {
        linked()?.let {
            keep(it.copy(synced = time))
            told()
        } ?: Unit
    }

    override suspend fun merge(records: List<StoredRecord>): Int = alone {
        var changed = 0
        var touched = false
        database.transaction {
            for (incoming in records) {
                val record = incoming.record.normalized()
                val hash = record.contentHash
                val current = row(record.id)
                when (LastWriter.decide(current?.version, LastWriter.Version(record.updated, hash))) {
                    LastWriter.Decision.Create, LastWriter.Decision.Replace -> {
                        save(incoming.copy(record = record), hash, pending = false)
                        unpark(record.id)
                        changed += 1
                    }
                    // The hub holds this very version: what it alone says of it is news.
                    LastWriter.Decision.Same -> if (current != null && (current.pending || !current.stored.saysTheSameAs(incoming))) {
                        setHubFields(of = record.id, from = incoming)
                        unpark(record.id)
                        touched = true
                    }
                    // Ours wins, so the hub must hear of it (unless it already refused it): also when it was sent before, for the feed carries
                    // an older version.
                    LastWriter.Decision.Keep ->
                        database.run("UPDATE records SET pending = 1, sent = NULL WHERE id = ? AND id NOT IN (SELECT id FROM parked)", record.id)
                }
            }
        }
        if (changed > 0 || touched) told()
        changed
    }

    private fun StoredRecord.saysTheSameAs(other: StoredRecord) = source == other.source && editor == other.editor && fx == other.fx

    override suspend fun pending(limit: Int): List<StoredRecord> = alone {
        database.query("SELECT $COLUMNS FROM records WHERE pending = 1 AND sent IS NULL ORDER BY rev LIMIT ?", limit.toLong()) { read(it).stored }
    }

    override suspend fun pendingCount(): Int = alone {
        database.first("SELECT COUNT(*) FROM records WHERE pending = 1") { it.getLong(0).toInt() } ?: 0
    }

    override suspend fun settle(id: String, sentHash: String, hubRecord: StoredRecord) = alone {
        val done = database.transaction {
            val current = row(id)?.takeIf { it.hash == sentHash } ?: return@transaction false
            val record = hubRecord.record.normalized()
            if (record.id != id) return@transaction false
            val hash = record.contentHash
            if (hash == current.hash) {
                // The hub took ours. It is safe once the feed has told of it, which it may have done already (the feed is also read while a
                // pass sends). A hub that answers no change number is not one of spec 12, and is taken at its word.
                setHubFields(of = id, from = hubRecord, sentAt = hubRecord.rev.takeIf { current.pending && it > 0 })
            } else {
                // The hub kept its own version (409). It is taken as it is, also where this store's own rule would have kept ours: the two
                // must end up the same.
                save(hubRecord.copy(record = record), hash, pending = false)
            }
            unpark(id)
            true
        }
        if (done) told()
    }

    override suspend fun resendUnconfirmed() = alone { database.run("UPDATE records SET sent = NULL WHERE pending = 1 AND sent IS NOT NULL") }

    override suspend fun park(id: String, sentHash: String, code: String, message: String) = alone {
        val done = database.transaction {
            if (row(id)?.hash != sentHash) return@transaction false
            database.run("UPDATE records SET pending = 0, sent = NULL WHERE id = ?", id)
            database.run(
                """
                INSERT INTO parked (id, chash, code, message) VALUES (?, ?, ?, ?)
                ON CONFLICT (id) DO UPDATE SET chash = excluded.chash, code = excluded.code, message = excluded.message
                """,
                id, sentHash, code, message,
            )
            true
        }
        if (done) told()
    }

    override suspend fun parked(): List<ParkedRecord> = alone {
        database.query("SELECT id, chash, code, message FROM parked ORDER BY id") {
            ParkedRecord(id = it.getText(0), hash = it.getText(1), code = it.getText(2), message = it.getText(3))
        }
    }

    override suspend fun retryParked() = alone {
        database.transaction {
            database.run("UPDATE records SET pending = 1, sent = NULL WHERE id IN (SELECT id FROM parked)")
            database.run("DELETE FROM parked")
        }
        told()
    }

    private companion object {
        /** 2 added `records.sent`. The iPhone app's store has the same schema. */
        const val SCHEMA_VERSION = 2L
        const val COLUMNS = "json, source, editor, fx, rev, chash, pending"

        val SCHEMA = arrayOf(
            """
            CREATE TABLE IF NOT EXISTS records (
              id TEXT PRIMARY KEY, kind TEXT NOT NULL, time REAL NOT NULL, updated REAL NOT NULL,
              deleted INTEGER NOT NULL, chash TEXT NOT NULL, rev INTEGER NOT NULL, json TEXT NOT NULL,
              search TEXT NOT NULL, source TEXT, editor TEXT, fx TEXT, pending INTEGER NOT NULL, sent INTEGER
            ) WITHOUT ROWID
            """,
            "CREATE UNIQUE INDEX IF NOT EXISTS records_rev ON records (rev)",
            "CREATE INDEX IF NOT EXISTS records_time ON records (deleted, time DESC, id DESC)",
            "CREATE INDEX IF NOT EXISTS records_pending ON records (rev) WHERE pending = 1",
            "CREATE TABLE IF NOT EXISTS parked (id TEXT PRIMARY KEY, chash TEXT NOT NULL, code TEXT NOT NULL, message TEXT NOT NULL) WITHOUT ROWID",
            "CREATE TABLE IF NOT EXISTS meta (key TEXT PRIMARY KEY, value TEXT NOT NULL) WITHOUT ROWID",
        )
    }
}
