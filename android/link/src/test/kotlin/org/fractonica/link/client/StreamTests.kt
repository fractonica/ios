package org.fractonica.link.client

import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.jsonOf
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A stream's blocks and a capture's job, as the hub writes them. The way itself is tested against a private hub with a device on it
 * (`:node`).
 */
class StreamTests {
    /** Numbers, each of so many bytes, the lowest first. */
    private fun little(vararg numbers: Pair<Int, Int>): ByteArray =
        numbers.flatMap { (value, bytes) -> List(bytes) { (value shr (8 * it)).toByte() } }.toByteArray()

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    @Test
    fun aPicture() {
        val jpeg = bytes(0xFF, 0xD8, 1, 2, 3, 0xFF, 0xD9)
        // seq, index, t_us, width, height, quality, frame_size, flags, len
        val head = arrayOf(7 to 4, 9 to 4, 1_000_000 to 4, 800 to 2, 600 to 2, 80 to 1, 2 to 1, 0 to 2)
        val block = little(*head, jpeg.size to 4) + jpeg
        val picture = PictureBlock.of(block)!!
        assertEquals(listOf(9, 800, 600), listOf(picture.index, picture.width, picture.height))
        assertArrayEquals(jpeg, picture.jpeg)
        assertEquals(PictureBlock(9, 800, 600, jpeg), picture)
        assertNull("shifted", PictureBlock.of(bytes(0) + block))
        assertNull("cut", PictureBlock.of(block.dropLast(1).toByteArray()))
        assertNull("no JPEG", PictureBlock.of(little(*head, 3 to 4) + bytes(1, 2, 3)))
        assertNull(PictureBlock.of(ByteArray(24)))
        assertNull(PictureBlock.of(ByteArray(0)))
    }

    @Test
    fun aSound() {
        val block = little(3 to 4, 4800 to 4, 48_000 to 4, 0 to 4, -2 to 2, 32_767 to 2, 0 to 2)
        assertEquals(SoundBlock(first = 4800, rate = 48_000, samples = shortArrayOf(-2, 32_767, 0)), SoundBlock.of(block))
        assertNull("half a sample", SoundBlock.of(block.dropLast(1).toByteArray()))
        assertNull("no rate", SoundBlock.of(little(3 to 4, 0 to 4, 0 to 4, 0 to 4, 1 to 2)))
        assertNull(SoundBlock.of(ByteArray(16)))
    }

    @Test
    fun aJob() {
        val json = """
            {"job_id":"j_1","kind":"capture","status":"completed","stage":"video","targets":["a"],"created_at":"2026-12-23T12:00:00.250Z",
             "started_at":"2026-12-23T12:00:01Z","result":{"entry":"feed:j_1","type":"video","medium":"video","device":"cam"}}
        """
        val job = HubJob.of(JSONValue.parse(json))!!
        assertEquals("feed:j_1", job.entry)
        assertTrue(job.state.isOver)
        assertEquals(1798027200.25, job.created!!, 0.001)
        assertEquals(0.75, job.started!! - job.created, 0.001)
        val failed = HubJob.of(jsonOf("job_id" to "j", "status" to "failed", "error" to mapOf("code" to "DEVICE_BUSY", "message" to "in use")))!!
        assertEquals(listOf("DEVICE_BUSY", "in use"), listOf(failed.code, failed.message))
        assertNull(failed.entry)
        assertEquals("a word from a later hub", HubJob.State.Working, HubJob.of(jsonOf("job_id" to "j", "status" to "resting"))?.state)
        assertNull(HubJob.of(jsonOf("ok" to true)))
    }

    @Test
    fun aNamedCapture() {
        val json = """
            {"capture":"cam/door","name":"door","take":"photo","spec":{"take":"photo","from":"cam"},"words":"a photo","entries":3,"flows":[]}
        """
        assertEquals(NamedCapture(name = "door", take = "photo", from = "cam"), NamedCapture.of(JSONValue.parse(json)))
    }
}
