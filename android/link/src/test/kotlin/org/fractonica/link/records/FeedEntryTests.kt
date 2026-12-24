package org.fractonica.link.records

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What boards sent to the Feed, read as the hub writes it (spec 12 §12.14). */
class FeedEntryTests {
    private fun entry(kind: String, vararg data: Pair<String, Any>, text: String? = null): FeedEntry? =
        FeedEntry.of(Record(id = "e", kind = kind, time = 1000.0, end = 2000.0, data = jsonObjectOf(*data), text = text, created = 1.0, updated = 1.0))

    @Test
    fun aPhotoOfABoard() {
        val entry = entry(
            "feed.photo", "medium" to "photo", "emoji" to "🚺", "title" to "Photo at 7η", "device" to "0a0b0c0d0e0f", "alias" to "cam",
            "board" to "some-board", "instance" to "cam", "cap" to "fr.camera", "width" to 800, "height" to 600, text = "The *yard*",
        )!!
        assertEquals("photo", entry.type)
        assertEquals(FeedEntry.Medium.Photo, entry.medium)
        assertEquals("🚺", entry.emoji)
        assertEquals("Photo at 7η", entry.title)
        assertEquals("The *yard*", entry.text)
        assertEquals("cam", entry.alias)
        assertEquals("fr.camera", entry.capability)
        assertNull(entry.value)
        assertEquals(emptyList<FeedEntry.Point?>(), entry.points)
    }

    @Test
    fun aTypeOfItsOwnersIsReadByItsMedium() {
        val sky = entry("feed.sky", "medium" to "timelapse", "frames" to 36)!!
        assertEquals("sky", sky.type)
        assertEquals(FeedEntry.Medium.Timelapse, sky.medium)
        assertEquals(36, sky.frames)
        // A medium from a later hub, or none, is a note.
        assertEquals(FeedEntry.Medium.Note, entry("feed.sky", "medium" to "hologram")?.medium)
        assertEquals("Said", entry("feed.sky", "text" to "Said")?.text)
    }

    @Test
    fun aValueAndACurve() {
        val value = entry("feed.value", "medium" to "value", "member" to "mv", "unit" to "mV", "measures" to "battery voltage", "value" to 3990)!!
        assertEquals(3990.0, value.value)
        assertEquals("battery voltage", value.measures)
        val points = listOf(listOf(1, 2, 3, 9), JSONValue.Null, listOf("x", 2, 3), listOf(4, 4, 4, 1))
        val curve = entry("feed.curve", "medium" to "curve", "points" to points)!!
        assertEquals(listOf(FeedEntry.Point(1.0, 2.0, 3.0), null, null, FeedEntry.Point(4.0, 4.0, 4.0)), curve.points)
        assertEquals(listOf(0, 40, 100), entry("feed.audio", "levels" to listOf(-3, 40.9, "x", 250))!!.levels)
    }

    @Test
    fun nothingElseIsOne() {
        for (kind in listOf("journal.entry", "feed", "feed.", "feeding.time")) assertNull(kind, entry(kind, "medium" to "photo"))
    }
}
