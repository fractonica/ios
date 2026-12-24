package org.fractonica.instruments

import android.graphics.BitmapFactory
import android.graphics.Color
import android.hardware.SensorManager
import android.util.Log
import java.nio.ByteBuffer
import java.util.concurrent.CopyOnWriteArrayList
import org.fractonica.node.CameraWish
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the tests on the JVM have to take on trust of Android. No camera, no microphone and no sensor is opened. */
class SystemTests {
    /** Our native code and the system's encoder: whole, upright, and in the right colours. */
    @Test
    fun aMadePictureIsAJpeg() {
        val made = CopyOnWriteArrayList<ByteArray>()
        val encoder = PictureEncoder { bytes, length, _ -> made += bytes.copyOf(length) }
        encoder.set(CameraWish(longSide = 1280, shortSide = 720, quality = 80))
        val picture = MadeDevices.picture(at = 0.0)
        val began = System.nanoTime()
        repeat(count) {
            assertTrue(encoder.offer(picture, at = it / 10.0, age = 0.0))
            while (!encoder.isFree) Thread.sleep(1)
        }
        Log.i("SystemTests", "720p: ${(System.nanoTime() - began) / count / 1_000_000.0} ms a picture")
        assertEquals(count, made.size)
        for (data in made) assertArrayEquals(byteArrayOf(-1, 0xD9.toByte()), data.copyOfRange(data.size - 2, data.size))
        val image = BitmapFactory.decodeByteArray(made.last(), 0, made.last().size)
        assertEquals(720 to 1280, image.width to image.height)
        val colour = image.getPixel(580, 640)
        assertEquals(51.0, Color.red(colour).toDouble(), 14.0)
        assertEquals(204.0, Color.green(colour).toDouble(), 14.0)
        assertEquals(128.0, Color.blue(colour).toDouble(), 14.0)
    }

    /** A light at the right edge goes to the bottom, to the left and to the top, as the picture is turned clockwise. */
    @Test
    fun aPictureIsTurned() {
        fun plane(width: Int, height: Int, value: (Int) -> Int) = Picture.Plane(
            ByteBuffer.allocateDirect(width * height).apply { repeat(width * height) { put(value(it % width).toByte()) } }, step = 1, stride = width,
        )
        val light = plane(128, 72) { x -> if (x >= 112) 255 else 0 }
        val gray = plane(64, 36) { 128 }
        for ((turn, spot) in listOf(0 to (120 to 36), 90 to (36 to 120), 180 to (8 to 36), 270 to (36 to 8))) {
            val picture = Picture(light, gray, gray, width = 128, height = 72, turn = turn)
            val size = picture.size
            val nv21 = ByteArray(size.width * size.height * 3 / 2)
            assertTrue(picture.fill(nv21, size))
            assertEquals("$turn", 255, nv21[spot.second * size.width + spot.first].toInt() and 0xFF)
            assertEquals("$turn: only there", 16 * 72, nv21.take(size.width * size.height).count { it.toInt() != 0 })
        }
    }

    /**
     * The rotation matrix is, row by row, how far the phone's axes point to the east, to the north and up: what `HeldTests` builds
     * its positions from. Told here by the system itself, from gravity and the field.
     */
    @Test
    fun theMatrixIsReadAsTheSystemMakesIt() {
        fun matrix(up: FloatArray, field: FloatArray) = FloatArray(9).also { assertTrue(SensorManager.getRotationMatrix(it, null, up, field)) }
        val north = matrix(floatArrayOf(0f, 0f, 9.81f), floatArrayOf(0f, 20f, -44f))
        assertArrayEquals(floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f), north, 1e-4f)
        assertEquals(0.0, Held.heading(north), 1e-3)
        // Its top to the east: north is to its left.
        val east = matrix(floatArrayOf(0f, 0f, 9.81f), floatArrayOf(-20f, 0f, -44f))
        assertEquals(90.0, Held.heading(east), 1e-3)
        // On its right side, the top to the north: up is to its left.
        val right = matrix(floatArrayOf(-9.81f, 0f, 0f), floatArrayOf(44f, 20f, 0f))
        assertEquals(90.0, Math.toDegrees(Held.angles(right, fromNorth = true).roll), 1e-3)
        assertEquals("and it falls to its right", 1.0, Held.fallen(-9.80665f, 0f, 0f).x, 1e-6)
    }

    private companion object {
        const val count = 20
    }
}
