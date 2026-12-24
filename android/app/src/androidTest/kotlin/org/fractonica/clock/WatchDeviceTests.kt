package org.fractonica.clock

import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.fractonica.clock.watch.BitmapReader
import org.fractonica.clock.watch.SoundOutput
import org.fractonica.clock.watch.SoundReserve
import org.fractonica.link.client.PictureBlock
import org.fractonica.link.client.SoundBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

/** What of watching only the system can do: a real JPEG, and the way to the loudspeaker, with silence in it. */
class WatchDeviceTests {
    private fun block(index: Int, width: Int, height: Int, colour: Int): PictureBlock {
        val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(colour) }
        val jpeg = ByteArrayOutputStream().also { image.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return PictureBlock(index, width, height, jpeg.toByteArray())
    }

    @Test
    fun picturesAreReadIntoTheSameThreeBitmapsByTurns() {
        val reader = BitmapReader()
        val first = List(3) { reader.read(block(it, 320, 240, Color.RED))!!.bitmap!! }
        assertEquals("the one on screen is not written into", 3, first.distinctBy(System::identityHashCode).size)
        val fourth = reader.read(block(3, 320, 240, Color.BLUE))!!
        assertSame("the oldest is used again", first[0], fourth.bitmap)
        assertTrue(Color.blue(fourth.bitmap!!.getPixel(100, 100)) > 200)
        assertTrue("and the others are as they were", Color.red(first[2].getPixel(100, 100)) > 200)
    }

    @Test
    fun aCameraMayChangeItsSizeAndSendRubbish() {
        val reader = BitmapReader()
        val small = List(3) { reader.read(block(it, 160, 120, Color.RED))!!.bitmap!! }
        val large = reader.read(block(3, 640, 480, Color.GREEN))!!
        assertEquals(640 to 480, large.width to large.height)
        assertNotSame(small[0], large.bitmap)
        assertNull(reader.read(PictureBlock(4, 640, 480, ByteArray(200) { 7 })))
        val after = reader.read(block(5, 160, 120, Color.BLUE))!!
        assertEquals(160 to 120, after.width to after.height)
    }

    /** The sound takes what a board's microphone sends, at each rate one has, and another after it. */
    @Test
    fun theLoudspeakerTakesFromTheReserve() = runBlocking {
        val output = SoundOutput()
        for (rate in listOf(16_000, 48_000, 8_000)) {
            val reserve = SoundReserve()
            output.play(reserve, rate)
            // It begins with an empty reserve: what comes after that is what it takes.
            delay(500)
            reserve.put(SoundBlock(0, rate, ShortArray(rate)))
            assertTrue(reserve.seconds > 0.8)
            val from = SystemClock.elapsedRealtime()
            while (reserve.seconds > 0.4 && SystemClock.elapsedRealtime() - from < 5000) delay(5)
            // In its own time: neither faster nor slower than it was heard.
            assertEquals("$rate", 0.6, (SystemClock.elapsedRealtime() - from) / 1000.0, 0.35)
        }
        output.play(null, rate = 0)
        delay(300)
        val left = SoundReserve()
        left.put(SoundBlock(0, 16_000, ShortArray(16_000)))
        delay(300)
        assertEquals("nothing is played any more", 1.0, left.seconds, 0.001)
    }
}
