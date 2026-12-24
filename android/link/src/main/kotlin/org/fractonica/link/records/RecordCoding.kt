package org.fractonica.link.records

import java.io.File
import java.security.MessageDigest
import java.util.Locale

// A record to and from JSON, checked and normalised as a hub does it (spec 12 §12.2, §12.4; the devices hub's
// `records/record.ts`, function for function), and the canonical form whose hash breaks a tie of `updated`.

internal fun readRecord(json: JSONValue, givenID: String?): Record {
    val body = json.`object` ?: throw RecordError.bad("the record must be a JSON object")
    val id = (givenID ?: body["id"]?.string)?.takeIf(Record::isValidID) ?: throw RecordError.bad("id must match [A-Za-z0-9._:-]{1,128}")
    if (body["id"].let { it != null && it.string != id }) throw RecordError.bad("the id in the body differs from the id in the path")
    val kind = body["kind"]?.string?.takeIf(Record::isValidKind) ?: throw RecordError.bad("kind must be dotted lowercase, like journal.entry")
    val time = body["time"]?.finite ?: throw RecordError.bad("time must be Unix seconds")
    val created = body["created"]?.finite ?: throw RecordError.bad("created must be Unix seconds")
    val updated = body["updated"]?.finite ?: throw RecordError.bad("updated must be Unix seconds")
    val bare = Record(
        id = id, kind = kind, time = time,
        end = body.given("end")?.let { it.finite ?: throw RecordError.bad("end must be Unix seconds or null") },
        zone = body.given("zone")?.let { it.short(64) ?: throw RecordError.bad("zone must be an IANA zone name") },
        created = created, updated = updated, deleted = body["deleted"]?.bool == true,
    )
    if (bare.deleted) return bare

    val data = body["data"]?.`object` ?: throw RecordError.bad("data must be a JSON object")
    if (data.text.encodeToByteArray().size > Record.maxDataBytes) throw RecordError(RecordError.Code.TooLarge, "data is larger than 1 MB")
    return bare.copy(
        data = data,
        text = body.given("text")?.let { it.string ?: throw RecordError.bad("text must be a string") },
        tags = body.given("tags")?.let { tags ->
            tags.array?.takeIf { it.size <= 256 }?.map { it.short(128) ?: throw RecordError.bad("tags must be short strings") }
                ?: throw RecordError.bad("tags must be short strings")
        }.orEmpty(),
        blobs = body.given("blobs")?.let { blobs ->
            blobs.array?.takeIf { it.size <= 1000 }?.mapIndexed { index, blob -> readBlob(blob, index) } ?: throw RecordError.bad("blobs must be a list")
        }.orEmpty(),
    )
}

/** An optional field: `null` for an absent one and for JSON's null. */
private fun JSONObject.given(key: String): JSONValue? = this[key]?.takeUnless { it.isNull }

private fun JSONValue.short(longest: Int): String? = string?.takeIf { it.length <= longest }

/** A number that is finite (what a hub's `Number.isFinite` accepts). */
internal val JSONValue.finite: Double? get() = number?.takeIf { it.isFinite() }

/**
 * One entry of a record's `blobs`, normalised: the hash in lowercase, only the fields the API names, an optional field kept
 * only when it has its type.
 */
private fun readBlob(json: JSONValue, index: Int): BlobRef {
    fun bad(what: String) = RecordError.bad("blobs[$index]$what")
    val body = json.`object` ?: throw bad(" must be an object")
    fun whole(key: String): Int? = body[key]?.integer?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
    return BlobRef(
        hash = body["hash"]?.string?.lowercase(Locale.ROOT)?.takeIf(Record::isValidHash) ?: throw bad(".hash must be a lowercase hex SHA-256"),
        type = body["type"]?.string?.ifEmpty { null } ?: throw bad(".type is required"),
        size = body["size"]?.integer?.takeIf { it >= 0 } ?: throw bad(".size must be a byte count"),
        role = body["role"]?.string?.ifEmpty { null } ?: throw bad(".role is required"),
        name = body["name"]?.string, width = whole("width"), height = whole("height"), duration = body["duration"]?.finite,
        poster = body["poster"]?.string?.lowercase(Locale.ROOT)?.takeIf(Record::isValidHash),
    )
}

internal fun writtenFields(record: Record): JSONObject = jsonObjectOf(
    "id" to record.id,
    "kind" to record.kind,
    "time" to record.time,
    "end" to orNull(record.end),
    "zone" to orNull(record.zone),
    "data" to record.data,
    "text" to orNull(record.text),
    "tags" to record.tags,
    "blobs" to record.blobs.map { it.json },
    "created" to record.created,
    "updated" to record.updated,
    "deleted" to record.deleted,
)

internal fun blobFields(blob: BlobRef): JSONObject = JSONObject(
    listOfNotNull(
        "hash" to blob.hash, "type" to blob.type, "size" to blob.size, "role" to blob.role,
        blob.name?.let { "name" to it }, blob.width?.let { "width" to it }, blob.height?.let { "height" to it },
        blob.duration?.let { "duration" to it }, blob.poster?.let { "poster" to it },
    ).map { (key, value) -> key to JSONValue.of(value) },
)

internal fun storedFields(stored: StoredRecord): JSONObject = stored.record.json
    .with("source", stored.source?.let(JSONValue::String))
    .with("editor", stored.editor?.let(JSONValue::String))
    .with("rev", JSONValue.of(stored.rev))
    .with("fx", stored.fx?.let { JSONValue.Object(it.json) } ?: JSONValue.Null)

internal fun readReading(json: JSONValue): Fx? {
    val body = json.`object` ?: return null
    val pentad = body["pentad"]
    val helion = body["helion"]
    return Fx(
        stamp = body["stamp"]?.string,
        clock = body["clock"]?.string,
        pentad = pentad["index"]?.integer?.let {
            Fx.Pentad(it.toInt(), pentad["name"]?.string.orEmpty(), pentad["short"]?.string.orEmpty(), pentad["helion"]?.integer?.toInt() ?: 0)
        },
        helion = helion["number"]?.integer?.let { Fx.Helion(it.toInt(), helion["name"]?.string.orEmpty()) },
    )
}

internal fun readingFields(fx: Fx): JSONObject = jsonObjectOf(
    "stamp" to orNull(fx.stamp),
    "clock" to orNull(fx.clock),
    "pentad" to orNull(fx.pentad?.let { jsonOf("index" to it.index, "name" to it.name, "short" to it.short, "helion" to it.helion) }),
    "helion" to orNull(fx.helion?.let { jsonOf("number" to it.number, "name" to it.name) }),
)

/** A field that is always written, as JSON's null when there is no value. */
internal fun orNull(value: Any?): Any = value ?: JSONValue.Null

/** SHA-256 as lowercase hex: how API version 1 names a file and compares two versions. */
object SHA256Text {
    fun hex(of: ByteArray): String = hex(MessageDigest.getInstance("SHA-256").apply { update(of) })

    /** The hash of a file, read in pieces: a photo or a video never sits whole in memory. */
    fun hex(ofFileAt: File): String {
        val hasher = MessageDigest.getInstance("SHA-256")
        ofFileAt.inputStream().use { input ->
            val piece = ByteArray(1 shl 16)
            while (true) {
                val count = input.read(piece)
                if (count < 0) break
                hasher.update(piece, 0, count)
            }
        }
        return hex(hasher)
    }

    private fun hex(hasher: MessageDigest): String = buildString(64) {
        for (byte in hasher.digest()) {
            append(Character.forDigit(byte.toInt() shr 4 and 15, 16))
            append(Character.forDigit(byte.toInt() and 15, 16))
        }
    }
}
