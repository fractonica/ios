package org.fractonica.link.records

/**
 * An entry that was sent to the hub's Feed (spec 12 §12.14): a record of kind `feed.<type>`, written by the hub as a capture or
 * a flow made it: a board's photo, a film, a recording, a value, a curve.
 *
 * The type is its owner's word (`feed.sky`); [medium] says what the entry is made of, whatever its type, so a type nobody draws
 * yet is drawn as its medium. Its files are the record's blobs (roles `photo`, `video` with a `poster`, `audio`). An app reads
 * these entries and does not write them. Most are the hub's own, and only an `admin` may change another client's record outside
 * `journal.*` (§12.4); one that an app had taken (`capture_take`) has that app for its `source`, and is the app's to delete.
 */
data class FeedEntry(
    /** The owner's word for it, or its medium's: `photo`, `sky`. */
    val type: String,
    val medium: Medium,
    val emoji: String? = null,
    val title: String? = null,
    val text: String = "",
    /** The board by its name then (`cam-esp32-2`), which part of it, and what that is (`fr.camera`). */
    val alias: String? = null,
    val instance: String? = null,
    val capability: String? = null,
    /** What was measured: the property (`mv`), the catalog's unit of it, and in words ("battery voltage"). */
    val member: String? = null,
    val unit: String? = null,
    val measures: String? = null,
    val value: Double? = null,
    /** The curve's parts, from the record's `time` to its `end`; `null` where the board was away. */
    val points: List<Point?> = emptyList(),
    /** How many pictures a timelapse is made of. */
    val frames: Int? = null,
    /** How loud a recording is from its beginning to its end, each 0 (silent) to 100: for drawing it. */
    val levels: List<Int> = emptyList(),
) {
    enum class Medium(val rawValue: String) {
        Photo("photo"), Timelapse("timelapse"), Video("video"), Audio("audio"), Value("value"), Curve("curve"), Note("note");

        companion object {
            fun of(rawValue: String): Medium? = entries.firstOrNull { it.rawValue == rawValue }
        }
    }

    /** One part of a curve: the least, the mean and the greatest that was measured in it. */
    data class Point(val least: Double, val mean: Double, val greatest: Double)

    companion object {
        /** Every kind of the Feed's own, as a [RecordQuery] asks for them. */
        const val kinds: String = "feed.*"
        private const val PREFIX = "feed."

        /** The entry of a record, if it is one of the Feed's own. */
        fun of(record: Record): FeedEntry? {
            val type = record.kind.removePrefix(PREFIX)
            if (type.isEmpty() || type == record.kind) return null
            val data = record.data
            fun written(key: String) = data[key]?.string?.ifBlank { null }
            return FeedEntry(
                type = type,
                medium = data["medium"]?.string?.let(Medium::of) ?: Medium.Note,
                emoji = written("emoji"),
                title = written("title"),
                text = record.text?.ifBlank { null } ?: written("text") ?: written("summary") ?: "",
                alias = written("alias"),
                instance = written("instance"),
                capability = written("cap"),
                member = written("member"),
                unit = written("unit"),
                measures = written("measures"),
                value = data["value"]?.number,
                points = data["points"]?.array.orEmpty().map(::point),
                frames = data["frames"]?.integer?.toInt(),
                levels = data["levels"]?.array.orEmpty().mapNotNull { it.number?.coerceIn(0.0, 100.0)?.toInt() },
            )
        }

        private fun point(part: JSONValue): Point? {
            return Point(part[0]?.number ?: return null, part[1]?.number ?: return null, part[2]?.number ?: return null)
        }
    }
}
