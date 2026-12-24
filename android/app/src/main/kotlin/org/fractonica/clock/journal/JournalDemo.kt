package org.fractonica.clock.journal

import org.fractonica.kit.Instant
import org.fractonica.link.records.BlobRef
import org.fractonica.link.records.JSONObject
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.JournalEntry
import org.fractonica.link.records.Record
import org.fractonica.link.records.SHA256Text
import org.fractonica.link.records.jsonObjectOf

/**
 * The made-up journal of a pinned launch (`--journal demo`): a few entries in the Helions before the moment shown, so tests and
 * snapshots have something to draw without ever reading the person's own journal. Some entries among them are such as boards send
 * to a hub's Feed.
 *
 * The offsets are plain seconds before that moment: bookkeeping of the demo, never shown. What is shown of each entry's time is
 * the core's.
 */
object JournalDemo {
    private class Entry(
        val id: String, val before: Double, val emoji: String? = null, val title: String? = null, val text: String, val photos: Int = 0,
    )

    private val entries = listOf(
        Entry("demo-8", 240.0, "🌙", "Night walk", "Saw the **moon** rise over the hill. Cold, clear, very quiet.", photos = 2),
        Entry("demo-7", 2_900.0, text = "The speaker hums when it is turned up. Try the other amplifier board."),
        Entry("demo-6", 9_400.0, "☕", "Slow start", "First coffee, then the long list."),
        Entry("demo-5", 21_000.0, title = "Workshop", text = "Soldered the new board. *Both* clocks agree now.", photos = 5),
        Entry("demo-4", 23_500.0, "📖", text = "Finished the chapter on tides."),
        Entry("demo-3", 61_000.0, title = "Call with Mira", text = "She will print the case and bring it along."),
        Entry("demo-2", 96_000.0, "🌊", "By the sea", "Wind from the west. The tide was far out, and the sand held every step.", photos = 1),
        Entry("demo-1", 190_000.0, text = "Sketched the flower again, with the anchor at the top."),
    )

    fun records(around: Instant): List<Record> = written(around) + sent(around)

    private fun blob(name: String, type: String, role: String, width: Int? = null, height: Int? = null) =
        BlobRef(SHA256Text.hex(of = name.encodeToByteArray()), type, size = 1, role, width = width, height = height)

    /** As a hub writes them (devices, spec 12 §12.14): a photo, a film, a recording, a value, a curve with a silence in it. */
    private fun sent(around: Instant): List<Record> {
        val now = RecordTime.seconds(around)
        fun record(id: String, type: String, before: Double, data: JSONObject, lasts: Double? = null, blobs: List<BlobRef> = emptyList()) = Record(
            id, kind = "feed.$type", time = now - before, end = lasts?.let { now - before + it }, data = data, blobs = blobs, created = now - before,
            updated = now - before)
        val points = (0 until 36).map { index ->
            val mean = 3_950 - 6.0 * index + if (index % 5 == 0) 14 else 0
            if (index in 20 until 24) JSONValue.Null else JSONValue.of(listOf(mean - 9, mean, mean + 11, 4))
        }
        val levels = (0 until 96).map { 30 + (it * 7) % 23 + (it * it) % 31 }
        return listOf(
            record(
                "demo-photo", "photo", before = 6_000.0,
                jsonObjectOf("medium" to "photo", "emoji" to "🌿", "title" to "The garden", "alias" to "garden-cam", "instance" to "cam",
                    "cap" to "fr.camera"),
                blobs = listOf(blob("demo-photo", "image/jpeg", "photo", 4, 3))),
            record(
                "demo-film", "video", before = 7_000.0, lasts = 48.0,
                data = jsonObjectOf(
                    "medium" to "video", "emoji" to "🐦", "title" to "At the feeder", "alias" to "garden-cam", "instance" to "cam",
                    "cap" to "fr.camera",
                    "frames" to 410),
                blobs = listOf(blob("demo-film", "video/mp4", "video", 4, 3))),
            record(
                "demo-recording", "audio", before = 8_000.0, lasts = 62.0,
                data = jsonObjectOf(
                    "medium" to "audio", "emoji" to "🌧️", "title" to "Rain", "alias" to "porch-mic", "instance" to "mic", "cap" to "fr.audio_in",
                    "duration" to 62, "levels" to levels),
                blobs = listOf(blob("demo-recording", "audio/mp4", "audio"))),
            record(
                "demo-value", "value", before = 12_000.0,
                jsonObjectOf(
                    "medium" to "value", "title" to "Flour", "alias" to "kitchen-scale", "instance" to "scale", "cap" to "fr.scale",
                    "member" to "weight_mg",
                    "unit" to "mg", "measures" to "weight", "value" to 412_500)),
            record(
                "demo-curve", "curve", before = 40_000.0, lasts = 14_000.0,
                data = jsonObjectOf(
                    "medium" to "curve", "alias" to "garden-cam", "instance" to "cell", "cap" to "fr.battery", "member" to "mv", "unit" to "mV",
                    "measures" to "battery voltage", "points" to points)),
        )
    }

    private fun written(around: Instant): List<Record> {
        val now = RecordTime.seconds(around)
        return entries.map { entry ->
            val time = now - entry.before
            // The photos are named and not there: a tile shows its empty frame.
            val blobs = (0 until entry.photos).map { blob("${entry.id}-$it", "image/heic", "photo", 4, 3) }
            JournalEntry(entry.emoji, entry.title, entry.text).record(entry.id, time, "UTC", blobs, now = time)
        }
    }
}
