package org.fractonica.instruments

import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.util.Collections
import java.util.Random
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
import org.fractonica.instruments.Picture.Size
import org.fractonica.node.CameraWish
import org.fractonica.node.NodeFeed
import org.fractonica.testhub.eventually
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What becomes of a camera's picture on its way to the hub. */
class PictureTests {
    private val hd = CameraWish(longSide = 1280, shortSide = 720, quality = 80)

    /** Everything the encoder makes of [count] pictures for each wish, a thirtieth of a second apart. */
    private fun encode(wishes: List<CameraWish>, count: Int, picture: () -> Picture): List<ByteArray> = runBlocking {
        val made = Collections.synchronizedList(ArrayList<ByteArray>())
        val encoder = PictureEncoder(machineJpeg) { bytes, length, _ -> made += bytes.copyOf(length) }
        var time = 100.0
        for (wish in wishes) {
            encoder.set(wish)
            repeat(count) {
                if (encoder.offer(picture(), at = time, age = 0.0)) eventually("it is done with") { encoder.isFree }
                time += 1.0 / 30
            }
        }
        encoder.set(null)
        assertFalse("nobody wishes for any", encoder.offer(picture(), at = time, age = 0.0))
        made.toList()
    }

    @Test
    fun thePictureHasTheWishsShapeAndIsNeverMadeLarger() {
        fun size(width: Int, height: Int, long: Int, short: Int) =
            PictureEncoder.size(of = Size(width, height), CameraWish(longSide = long, shortSide = short, quality = 80)).let { it.width to it.height }
        assertEquals("held upright", 720 to 1280, size(720, 1280, 1280, 720))
        assertEquals("on its side", 1280 to 720, size(1280, 720, 1280, 720))
        assertEquals(360 to 640, size(720, 1280, 640, 360))
        assertEquals(480 to 640, size(720, 1280, 640, 480))
        assertEquals(720 to 1280, size(1080, 1920, 1280, 720))
        assertEquals("no larger than the camera's", 720 to 1280, size(720, 1280, 1920, 1080))
        assertEquals("another shape: cut, not stretched", 720 to 960, size(720, 1280, 1600, 1200))
    }

    @Test
    fun itMakesWholePicturesAndFollowsTheWish() {
        val made = encode(listOf(hd, CameraWish(longSide = 640, shortSide = 360, quality = 40)), count = 3) { MadeDevices.picture(at = 0.0) }
        assertEquals(6, made.size)
        made.forEachIndexed { index, data ->
            assertArrayEquals(byteArrayOf(-1, 0xD8.toByte()), data.copyOf(2))
            assertArrayEquals("the hub refuses a picture without its end", byteArrayOf(-1, 0xD9.toByte()), data.copyOfRange(data.size - 2, data.size))
            val image = ImageIO.read(ByteArrayInputStream(data))
            assertEquals(if (index < 3) 720 to 1280 else 360 to 640, image.width to image.height)
            // The disc is where it was, and as green as it was made: 51, 204, 128.
            val colour = image.getRGB(image.width * 580 / 720, image.height / 2)
            for ((shift, was) in listOf(16 to 51.0, 8 to 204.0, 0 to 128.0)) assertEquals(was, (colour shr shift and 0xFF).toDouble(), 14.0)
        }
    }

    @Test
    fun itKeepsThePaceItIsGiven() {
        val slow = CameraWish(longSide = 640, shortSide = 360, quality = 50, mostPerSecond = 10)
        assertEquals("ten of a second's thirty", 10, encode(listOf(slow), count = 30) { MadeDevices.picture(isBlue = true, at = 0.0) }.size)
    }

    @Test
    fun aPictureTooLargeIsMadeCoarser() {
        // Grain, two pixels wide and in every colour: worse than any camera's.
        val random = Random(7)
        val light = grain(1080, 1920, 2, random)
        val blue = grain(540, 960, 1, random)
        val red = grain(540, 960, 1, random)
        val made = encode(listOf(CameraWish(longSide = 1920, shortSide = 1080, quality = 100)), count = 12) {
            Picture(light, blue, red, width = 1080, height = 1920, turn = 0)
        }
        assertFalse("after a few it fits", made.isEmpty())
        assertTrue("the first ones did not", made.size < 12)
        assertTrue(made.all { it.size <= NodeFeed.largestPicture })
    }

    private fun grain(width: Int, height: Int, size: Int, random: Random): Picture.Plane {
        val bytes = ByteBuffer.allocateDirect(width * height)
        val line = ByteArray(width)
        repeat(height / size) {
            for (x in 0 until width) line[x] = if (x % size == 0) random.nextInt().toByte() else line[x - 1]
            repeat(size) { bytes.put(line) }
        }
        return Picture.Plane(bytes, step = 1, stride = width)
    }

    /** Each plane of a camera's memory: with room at the end of a line, blue and red by turns. */
    private class Memory(val width: Int, val height: Int, seed: Long) {
        private val random = Random(seed)
        private val stride = width + 24
        val light = ByteBuffer.allocateDirect(stride * (height - 1) + width).apply { fill(this) }
        val colours = ByteBuffer.allocateDirect(stride * (height / 2 - 1) + width).apply { fill(this) }
        private fun fill(bytes: ByteBuffer) = ByteArray(bytes.capacity()).let { random.nextBytes(it); bytes.duplicate().put(it) }

        /** Blue comes first here; red is the same memory from its second byte on. */
        fun picture(turn: Int) = Picture(
            Picture.Plane(light, 1, stride), Picture.Plane(colours, 2, stride),
            Picture.Plane(colours.duplicate().apply { position(1) }.slice(), 2, stride), width, height, turn,
        )

        fun light(x: Int, y: Int) = light.get(y * stride + x)
        fun blue(x: Int, y: Int) = colours.get(y * stride + 2 * x)
        fun red(x: Int, y: Int) = colours.get(y * stride + 2 * x + 1)
    }

    /** Where a pixel of the upright picture lies in the one that is turned clockwise by [turn] to stand so. */
    private fun source(x: Int, y: Int, turn: Int, width: Int, height: Int): Pair<Int, Int> = when (turn) {
        90 -> y to height - 1 - x
        180 -> width - 1 - x to height - 1 - y
        270 -> width - 1 - y to x
        else -> x to y
    }

    @Test
    fun aPictureIsTurnedUpright() {
        val memory = Memory(128, 72, seed = 1)
        for (turn in listOf(0, 90, 180, 270)) {
            val picture = memory.picture(turn)
            val size = picture.size
            assertEquals(if (turn % 180 == 0) Size(128, 72) else Size(72, 128), size)
            val got = ByteArray(size.width * size.height * 3 / 2)
            assertTrue(picture.fill(got, size))
            for (y in 0 until size.height) for (x in 0 until size.width) {
                val (sx, sy) = source(x, y, turn, 128, 72)
                assertEquals("$turn: $x, $y", memory.light(sx, sy), got[y * size.width + x])
            }
            for (y in 0 until size.height / 2) for (x in 0 until size.width / 2) {
                val (sx, sy) = source(x, y, turn, 64, 36)
                val at = size.width * size.height + y * size.width + 2 * x
                assertEquals("red, $turn: $x, $y", memory.red(sx, sy), got[at])
                assertEquals("blue, $turn: $x, $y", memory.blue(sx, sy), got[at + 1])
            }
        }
    }

    /** Smaller by any amount, and of another shape: each pixel is what lay there, its middle in the middle. */
    @Test
    fun aPictureIsScaledAroundItsMiddle() {
        // Light that rises evenly to the right and, slower, downwards: whatever is averaged keeps it.
        val width = 480
        val height = 270
        val bytes = ByteBuffer.allocateDirect(width * height)
        for (y in 0 until height) for (x in 0 until width) bytes.put((x * 0.35 + y * 0.3).roundToInt().toByte())
        val gray = Picture.Plane(ByteBuffer.allocateDirect(240 * 135).apply { while (hasRemaining()) put(128.toByte()) }, 1, 240)
        for (turn in listOf(0, 90, 180, 270)) {
            val picture = Picture(Picture.Plane(bytes, 1, width), gray, gray, width, height, turn)
            val whole = picture.size
            for (share in listOf(1.0, 0.9, 2.0 / 3, 0.5, 0.4, 0.25, 0.13)) for (shape in listOf(1.0, 0.75)) {
                fun even(side: Double) = (side / 2).roundToInt() * 2
                val size = Size(even(whole.width * share * shape), even(whole.height * share))
                val scale = minOf(whole.width / size.width.toDouble(), whole.height / size.height.toDouble())
                val got = ByteArray(size.width * size.height * 3 / 2)
                assertTrue(picture.fill(got, size))
                for (y in 2 until size.height - 2 step 3) for (x in 2 until size.width - 2 step 3) {
                    val ux = (whole.width - size.width * scale) / 2 + (x + 0.5) * scale - 0.5
                    val uy = (whole.height - size.height * scale) / 2 + (y + 0.5) * scale - 0.5
                    val (sx, sy) = when (turn) {
                        90 -> uy to height - 1 - ux
                        180 -> width - 1 - ux to height - 1 - uy
                        270 -> width - 1 - uy to ux
                        else -> ux to uy
                    }
                    val is1 = got[y * size.width + x].toInt() and 0xFF
                    assertTrue("$turn, $size: $x, $y is $is1, not ${sx * 0.35 + sy * 0.3}", abs(is1 - (sx * 0.35 + sy * 0.3)) <= 1.3)
                }
                assertTrue("gray stays gray", got.drop(size.width * size.height).all { it == 128.toByte() })
            }
        }
    }

    @Test
    fun whatDoesNotFitIsNotTouched() {
        val memory = Memory(128, 72, seed = 2)
        val picture = memory.picture(90)
        assertFalse("too little room", picture.fill(ByteArray(72 * 128), Size(72, 128)))
        assertFalse("odd", picture.fill(ByteArray(100_000), Size(71, 128)))
        val short = Picture.Plane(ByteBuffer.allocateDirect(100), 1, 128)
        assertFalse("a buffer that ends too soon", Picture(short, short, short, 128, 72, 0).fill(ByteArray(100_000), Size(128, 72)))
        val none = Picture.Plane(ByteBuffer.allocate(128 * 72), 1, 128)
        assertFalse("not the camera's own memory", Picture(none, none, none, 128, 72, 0).fill(ByteArray(100_000), Size(128, 72)))
    }

    /** The first picture waits for the light, a second at the most. */
    @Test
    fun theFirstOneWaitsForTheLight() {
        fun first(light: FirstLight, adjustsUntil: Double) = (0..100).map { it / 30.0 }.first { at -> light.isGood(at) { at < adjustsUntil } }
        assertEquals("not the very first ones", 4 / 30.0, first(FirstLight(), 0.0), 1e-9)
        assertEquals(0.5, first(FirstLight(), 0.5), 0.034)
        assertEquals("no longer than this", 1.0, first(FirstLight(), 5.0), 0.034)
        assertEquals("one that does not tell", 0.5, first(FirstLight(least = 0.5), 0.0), 0.034)
    }

    /** What the camera calls lying is upright on the glass: a back camera's sensor lies a quarter turn to the right, a front one's to the left. */
    @Test
    fun howFarAPictureIsTurned() {
        assertEquals(listOf(90, 180, 270, 0), Hold.entries.map { it.picture(sensor = 90, isFront = false) })
        assertEquals(listOf(270, 180, 90, 0), Hold.entries.map { it.picture(sensor = 270, isFront = true) })
    }

    @Test
    fun whichSizeAndPaceACameraIsAsked() {
        val phone = listOf(4000 to 3000, 1920 to 1080, 1440 to 1080, 1280 to 960, 1280 to 720, 720 to 480, 640 to 480)
        assertEquals(1280 to 720, PhoneCamera.pick(phone, 720))
        assertEquals(1920 to 1080, PhoneCamera.pick(phone, 1080))
        assertEquals("the next one that is enough", 1920 to 1080, PhoneCamera.pick(phone - (1280 to 720), 720))
        assertEquals("16 lines more are still 16 : 9", 1920 to 1088, PhoneCamera.pick(listOf(1920 to 1088, 1600 to 1200), 1080))
        assertEquals(960 to 720, PhoneCamera.pick(listOf(1600 to 1200, 960 to 720, 640 to 480), 720))
        assertEquals("a poor one gives what it has", 640 to 480, PhoneCamera.pick(listOf(640 to 480, 320 to 240), 720))
        assertEquals(null, PhoneCamera.pick(emptyList(), 720))
        assertEquals(30 to 30, PhoneCamera.pace(listOf(15 to 15, 7 to 30, 30 to 30, 15 to 60, 60 to 60)))
        assertEquals(15 to 30, PhoneCamera.pace(listOf(7 to 30, 15 to 30, 24 to 24)))
    }
}
