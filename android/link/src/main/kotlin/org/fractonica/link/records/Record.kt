package org.fractonica.link.records

import kotlin.math.max

/**
 * A record as its producer writes it (spec 12 §12.2): something that happened, with a time, a kind, the kind's own JSON
 * object, optional text and tags, and optional files.
 *
 * These twelve fields are what the **canonical form** covers ([canonicalJSON], [contentHash]), and so what the last-writer
 * rule compares. Times are Unix seconds, as everywhere in API version 1.
 *
 * A value made by [Record.parse] is checked and normalised exactly as a hub does it. One built in code is checked by
 * [normalized], which a store calls before it keeps it.
 */
data class Record(
    /** Chosen by the producer, unique in a store: `[A-Za-z0-9._:-]{1,128}`. */
    val id: String,
    /** Dotted lowercase: `journal.entry`, `sensor.temperature`. */
    val kind: String,
    /** When the thing happened. */
    val time: Double,
    /** The end of a span, if it is one. */
    val end: Double? = null,
    /** The IANA zone of the producer at [time]. */
    val zone: String? = null,
    /** The kind's own fields. */
    val data: JSONObject = JSONObject(),
    /** Searchable text, for a kind a hub does not know how to read. */
    val text: String? = null,
    val tags: List<String> = emptyList(),
    /** The record's files, in display order. */
    val blobs: List<BlobRef> = emptyList(),
    /** The producer's clock when it was made. */
    val created: Double,
    /** The producer's clock at this version: the record's **version**. */
    val updated: Double,
    /** A tombstone: the record was deleted, and carries no data, text, tags or blobs. */
    val deleted: Boolean = false,
) {
    /**
     * This record deleted (spec 12 §12.4): a tombstone that wins over the version it replaces, `at` now or just after that
     * version when its clock was ahead.
     */
    fun tombstone(at: Double): Record = copy(
        deleted = true, data = JSONObject(), text = null, tags = emptyList(), blobs = emptyList(), updated = nextUpdated(at),
    )

    /** The `updated` of an edit made `at` now: strictly newer than this version, whatever clock wrote it. */
    fun nextUpdated(at: Double): Double = max(at, updated + 0.001)

    /** Every file the record names: its blobs and their posters. */
    val blobHashes: Set<String> get() = blobs.flatMapTo(mutableSetOf()) { listOfNotNull(it.hash, it.poster) }

    /** This record checked and normalised, as [Record.parse] does for one read from JSON: what a store keeps and what a hub would store. */
    fun normalized(): Record = parse(JSONValue.Object(json), id)

    /** The written fields as a JSON object: the body of a `PUT`, and what the canonical form is made of. */
    val json: JSONObject get() = writtenFields(this)

    /** The canonical JSON of the written fields (spec 12 §12.4): what [contentHash] hashes. Meaningful for a normalised record. */
    val canonicalJSON: String get() = json.text

    /** SHA-256 of the canonical form, lowercase hex: equal content, equal hash; a tie of `updated` goes to the greater one, compared as text. */
    val contentHash: String get() = SHA256Text.hex(of = canonicalJSON.encodeToByteArray())

    companion object {
        /** `data` as JSON text, at most (1 MB). */
        const val maxDataBytes: Int = 1024 * 1024

        /**
         * Reads the written fields of a record from JSON, checked and normalised (spec 12 §12.4): an absent optional field becomes
         * `null`, `[]` or `false`, an unknown field is dropped, and a tombstone carries no data, text, tags or blobs.
         *
         * [id] is the id the caller already has (a path's); `null` takes the body's. A body whose `id` differs from it is refused.
         * Throws [RecordError].
         */
        fun parse(json: JSONValue, id: String? = null): Record = readRecord(json, id)

        /** `[A-Za-z0-9._:-]{1,128}`. */
        fun isValidID(id: String): Boolean = idShape.matches(id)

        /** `[a-z0-9]+(\.[a-z0-9_-]+)+`: dotted lowercase, at least two parts. */
        fun isValidKind(kind: String): Boolean = kindShape.matches(kind)

        /** 64 lowercase hex digits: a SHA-256. */
        fun isValidHash(hash: String): Boolean = hashShape.matches(hash)

        private val idShape = Regex("[A-Za-z0-9._:-]{1,128}")
        private val kindShape = Regex("""[a-z0-9]+(\.[a-z0-9_-]+)+""")
        private val hashShape = Regex("[0-9a-f]{64}")
    }
}

/** A file of a record: its bytes are a blob named by [hash] (spec 12 §12.5). */
data class BlobRef(
    /** Lowercase hex SHA-256 of the bytes. */
    val hash: String,
    /** MIME type. */
    val type: String,
    /** Bytes. */
    val size: Long,
    /** `photo`, `video`, `audio`, `poster`, `file`, or one of the kind's own. */
    val role: String,
    val name: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    /** Seconds. */
    val duration: Double? = null,
    /** For a video: the hash of its still, itself listed with role `poster`. */
    val poster: String? = null,
) {
    val json: JSONObject get() = blobFields(this)
}

/**
 * A record as a store answers it: the written fields and what the store sets.
 *
 * Its written fields read through: `stored.kind`, `stored.data`.
 */
data class StoredRecord(
    val record: Record,
    /** The client that made it, as the hub names it; `null` until a hub has said. */
    val source: String? = null,
    /** The client that wrote it last. */
    val editor: String? = null,
    /** The change number of its latest change, in the store that answered it. */
    val rev: Long = 0,
    /** The Fractonica reading of `time` a hub's temporal core made; `null` until a hub has said. */
    val fx: Fx? = null,
) {
    val id: String get() = record.id
    val kind: String get() = record.kind
    val time: Double get() = record.time
    val end: Double? get() = record.end
    val zone: String? get() = record.zone
    val data: JSONObject get() = record.data
    val text: String? get() = record.text
    val tags: List<String> get() = record.tags
    val blobs: List<BlobRef> get() = record.blobs
    val created: Double get() = record.created
    val updated: Double get() = record.updated
    val deleted: Boolean get() = record.deleted

    /** The record as a store answers it: the written fields and the store's. */
    val json: JSONObject get() = storedFields(this)

    companion object {
        /**
         * Reads a record as a hub answers it: the written fields (normalised) and the hub's own `source`, `editor`, `rev` and `fx`.
         * Throws [RecordError].
         */
        fun parse(json: JSONValue): StoredRecord = StoredRecord(
            Record.parse(json), source = json["source"]?.string, editor = json["editor"]?.string, rev = json["rev"]?.integer ?: 0,
            fx = json["fx"]?.let(Fx::of),
        )
    }
}

/**
 * The Fractonica reading of a record's `time` (spec 12 §12.2), in a hub's own words. Every field is `null` outside the
 * eclipse catalogue. It is for display: an app shows these texts as they are, or asks the temporal core itself, and never
 * builds one.
 */
data class Fx(
    /** The letter address down to the Preon: `α#6 β#4 γ#4 δ#2 ε#7 34η 29ι`. */
    val stamp: String? = null,
    /** The minor clock: `34η 29ι 8λ`. */
    val clock: String? = null,
    val pentad: Pentad? = null,
    val helion: Helion? = null,
) {
    /** The Pentad of the solar sync. */
    data class Pentad(
        /** 0 to 3; 3 is the Hypopentad. */
        val index: Int,
        /** `Pentad II`. */
        val name: String,
        /** `⬠II`, for plain text. */
        val short: String,
        /** The Helion's place in it. */
        val helion: Int,
    )

    /** The Helion's number in its Nuclide and its name. */
    data class Helion(val number: Int, val name: String)

    val json: JSONObject get() = readingFields(this)

    companion object {
        /** Reads a hub's `fx`; `null` when it is not an object. A field a newer hub adds is ignored. */
        fun of(json: JSONValue): Fx? = readReading(json)
    }
}

/** Why a record is refused, in the API's own two words for it (spec 13 §13.1). */
class RecordError(val code: Code, override val message: String) : Exception(message) {
    enum class Code(val rawValue: String) {
        /** A malformed record: HTTP 400. */
        BadRequest("bad_request"),

        /** `data` over its limit: HTTP 413. */
        TooLarge("too_large"),
    }

    companion object {
        internal fun bad(message: String) = RecordError(Code.BadRequest, message)
    }
}
