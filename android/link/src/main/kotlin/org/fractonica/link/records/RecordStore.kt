package org.fractonica.link.records

import kotlinx.coroutines.flow.Flow

/** What a write did to a store. */
data class WriteResult(
    /** The record as the store now holds it: the one written, or the one that stayed. */
    val record: StoredRecord,
    /** `Create` and `Replace` changed the store; `Same` and `Keep` left it as it was. */
    val outcome: LastWriter.Decision,
) {
    val changed: Boolean get() = outcome == LastWriter.Decision.Create || outcome == LastWriter.Decision.Replace
}

/** Which records to read. */
data class RecordQuery(
    /** Only records of these kinds: a kind (`journal.entry`) or a family of them (`feed.*`). Empty reads every kind. */
    val kinds: List<String> = emptyList(),
    /** Words that must all be found ([SearchText]); empty finds everything. */
    val search: String = "",
    /** Tombstones too. */
    val includeDeleted: Boolean = false,
    val limit: Int? = null,
    val offset: Int = 0,
) {
    constructor(kind: String, search: String = "", includeDeleted: Boolean = false, limit: Int? = null, offset: Int = 0) :
        this(listOf(kind), search, includeDeleted, limit, offset)
}

/** The hub a store is linked to, and how far the two have got. */
data class RemoteLink(
    /** The hub's record store id (`hub.id` of `GET /v1`). */
    val hub: String,
    /** The hub's name, as it said it. */
    val name: String,
    /** The base address the hub was reached at. */
    val address: String,
    /** This app's client id at that hub. */
    val client: String,
    /** The hub's change number this store has read up to. */
    val cursor: Long = 0,
    /**
     * The epoch the hub answered with that cursor (spec 12 §12.6): kept beside it and handed back with it, never compared here.
     * `null` from a hub that names none.
     */
    val epoch: String? = null,
    /** When the two last agreed, in Unix seconds; `null` before the first time. */
    val synced: Double? = null,
)

/** A record the hub refused for a reason that sending it again will not change. */
data class ParkedRecord(
    val id: String,
    /** The content hash of the version that was refused. */
    val hash: String,
    /** The API's error code: `bad_request`, `forbidden`, `too_large`, `unprocessable`. */
    val code: String,
    /** The hub's own sentence. */
    val message: String,
)

/**
 * A place records are kept on this device: every version by the last-writer rule of spec 12 §12.4, deletions as tombstones, and
 * for one linked hub what still has to be sent.
 *
 * A record **waits** from the moment it is written here until the hub's change feed has told of it (spec 12 §12.6): the hub's
 * answer to the write is not enough, because a hub whose store is put back from a copy right after it answered no longer has
 * the record. So a waiting record is in one of two states: *to send*, or *sent*, until [merge] meets the record in the feed.
 * The feed's cursor passing the change number the hub answered is not taken as proof: in a store that was put back, another
 * record can have that number.
 *
 * What a function begins it ends, also when its caller is cancelled meanwhile. [SQLiteRecordStore] is the one this module has.
 */
interface RecordStore {
    // Records, as an app writes and reads them

    /**
     * Keeps a record made or edited here, unless the store holds a version that wins over it. A kept record waits to be sent to
     * the linked hub. Throws [RecordError] for what is not a record.
     */
    suspend fun write(record: Record): WriteResult

    /** Replaces a record by its tombstone; `null` when there is none to delete. */
    suspend fun delete(id: String, at: Double): StoredRecord?

    suspend fun record(id: String): StoredRecord?

    /** Newest `time` first; records of one time by id, last first. */
    suspend fun records(query: RecordQuery = RecordQuery()): List<StoredRecord>

    suspend fun count(query: RecordQuery = RecordQuery()): Int

    /** The store's own change number: it grows with every change. */
    suspend fun revision(): Long

    /**
     * Tells of every change to the store after this call, with the change number after it. One that comes while the reader is
     * busy with another is not queued behind others: the reader gets the newest.
     */
    fun updates(): Flow<Long>

    // The linked hub

    suspend fun link(): RemoteLink?

    /**
     * Links the store to a hub. Another hub than before starts from nothing: cursor 0, and every record waits to be sent. The
     * same hub goes on where it was.
     */
    suspend fun setLink(hub: String, name: String, address: String, client: String)

    /**
     * Forgets the link's cursor and epoch and marks every record as to send: for a hub whose store is not the one the cursor came
     * from (`410 gone`), or that lost its data.
     */
    suspend fun restartLink()

    /** Keeps how far the hub's feed was read, with the epoch the hub answered beside it. */
    suspend fun setCursor(cursor: Long, epoch: String?)

    suspend fun setSynced(time: Double)

    /**
     * Takes in records a hub answered from its change feed, each by the last-writer rule. A record that waits and is met here in
     * the very version this store holds no longer waits: the hub holds it. Answers how many changed the store.
     */
    suspend fun merge(records: List<StoredRecord>): Int

    /** Records to send now, oldest change first: those that wait and were not sent since they last changed. */
    suspend fun pending(limit: Int): List<StoredRecord>

    /** How many records wait: to send, or sent and not yet told of by the hub's feed. */
    suspend fun pendingCount(): Int

    /**
     * Settles a record the hub answered for: [hubRecord] is what the hub now holds. Where it took ours (`200`, `201`) the record is
     * marked as sent and goes on waiting until the feed tells of it; it does not wait when the feed already has, or when the hub
     * answers no `rev` (a hub outside the spec, which cannot be held to this). Where it kept its own (`409`'s `details.current`)
     * that version becomes ours and nothing waits. Nothing happens when the record changed here since [sentHash] was sent: it is
     * still to send.
     */
    suspend fun settle(id: String, sentHash: String, hubRecord: StoredRecord)

    /**
     * Lets every record that was sent, and that the feed has not told of, be sent again. Called once the feed was read to its end:
     * such a record is one the hub answered for and no longer holds. Sending a version the hub does hold changes nothing there.
     */
    suspend fun resendUnconfirmed()

    /** Sets aside a record the hub refused, until it changes here or [retryParked]. */
    suspend fun park(id: String, sentHash: String, code: String, message: String)

    suspend fun parked(): List<ParkedRecord>

    /** Lets every parked record wait to be sent again. */
    suspend fun retryParked()
}
