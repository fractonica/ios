package org.fractonica.link.records

import java.util.Locale
import java.util.UUID

/**
 * The `journal.entry` kind (spec 12 §12.3): a post with an emoji, a title and Markdown text. Its media are the record's blobs
 * (roles `photo`, `video` with a `poster`, `audio`).
 *
 * This reads and writes the four fields of `data` a composer edits. A record's other fields (`capture` of an entry made at a
 * clock moment, `timelapse` of a camera logger's, anything a newer client adds) are left as they are by [write].
 */
data class JournalEntry(
    val emoji: String? = null,
    val title: String? = null,
    val markdown: String = "",
    /** What was said in the entry's voice note, when a client transcribed it. */
    val transcript: String? = null,
) {
    /** Reads an entry out of a record's `data`. */
    constructor(data: JSONObject) : this(
        emoji = data["emoji"]?.string, title = data["title"]?.string, markdown = data["markdown"]?.string.orEmpty(),
        transcript = data["transcript"]?.string,
    )

    /**
     * A record's `data` with the entry written into it: `markdown` always, the others when they are not empty (else removed), and
     * every other member untouched.
     */
    fun write(into: JSONObject): JSONObject {
        fun written(text: String?) = text?.ifEmpty { null }?.let(JSONValue::String)
        return into.with("markdown", JSONValue.String(markdown)).with("emoji", written(emoji)).with("title", written(title))
            .with("transcript", written(transcript))
    }

    /** The `data` of a new entry. */
    val data: JSONObject get() = write(JSONObject())

    /** A new entry's record: a lowercase UUID for its id, made and updated `now`. */
    fun record(
        id: String = UUID.randomUUID().toString(), time: Double, zone: String? = null, blobs: List<BlobRef> = emptyList(), now: Double,
    ): Record = Record(id = id, kind = kind, time = time, zone = zone, data = data, blobs = blobs, created = now, updated = now)

    /** Whether there is nothing in it: no emoji, no title, no text. */
    val isEmpty: Boolean get() = emoji.isNullOrBlank() && title.isNullOrBlank() && markdown.isBlank()

    companion object {
        const val kind: String = "journal.entry"

        /** The entry of a record, if it is a journal entry. */
        fun of(record: Record): JournalEntry? = if (record.kind == kind) JournalEntry(record.data) else null
    }
}

/** The MIME types of a record's files and the file extensions that go with them. */
object BlobType {
    private val table = listOf(
        "image/heic" to "heic", "image/heif" to "heif", "image/jpeg" to "jpg", "image/png" to "png",
        "image/gif" to "gif", "image/webp" to "webp", "image/tiff" to "tiff",
        "video/quicktime" to "mov", "video/mp4" to "mp4", "video/x-m4v" to "m4v",
        "audio/mp4" to "m4a", "audio/x-m4a" to "m4a", "audio/m4a" to "m4a", "audio/aac" to "aac",
        "audio/mpeg" to "mp3", "audio/wav" to "wav", "audio/x-wav" to "wav", "audio/aiff" to "aiff",
        "audio/x-aiff" to "aiff", "audio/x-caf" to "caf", "audio/flac" to "flac",
        "application/pdf" to "pdf", "text/plain" to "txt", "application/json" to "json",
    )

    /** `heic` for `image/heic`; `bin` for a type this table does not know. */
    fun fileExtension(type: String): String {
        val bare = type.lowercase(Locale.ROOT).substringBefore(';').trim()
        return table.firstOrNull { it.first == bare }?.second ?: "bin"
    }

    /** `image/heic` for `heic`; `null` for an extension this table does not know. */
    fun type(forExtension: String): String? {
        val extension = forExtension.lowercase(Locale.ROOT)
        if (extension == "jpeg") return "image/jpeg"
        return table.firstOrNull { it.second == extension }?.first
    }

    /** The role a file of this type has in a record: `photo`, `video`, `audio`, else `file`. */
    fun role(type: String): String = when {
        type.startsWith("image/") -> "photo"
        type.startsWith("video/") -> "video"
        type.startsWith("audio/") -> "audio"
        else -> "file"
    }
}
