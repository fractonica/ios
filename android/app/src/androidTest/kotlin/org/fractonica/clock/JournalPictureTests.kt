package org.fractonica.clock

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.ExifInterface
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.fractonica.clock.journal.JournalModel
import org.fractonica.clock.journal.JournalSource
import org.fractonica.clock.journal.PhotoEncoder
import org.fractonica.clock.screens.journal.lastSign
import org.fractonica.kit.Instant
import org.fractonica.link.records.SHA256Text
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max

/** Photos on their way into the journal and out of it, which only the system's own decoders can do. */
class JournalPictureTests {
    private val a = Instant.ofUnixSeconds(1_791_460_800L)!!

    /** A photo as a camera leaves it: lying on its side, and saying where and with what it was taken. Its upper half is red once it stands. */
    private fun photo(width: Int, height: Int): ByteArray {
        val image = plate(width, height, Color.rgb(40, 60, 190))
        // Turned by a quarter to the right, the left half of what is stored is the upper one.
        for (x in 0 until width / 2) for (y in 0 until height) image.setPixel(x, y, Color.rgb(190, 40, 40))
        val file = temporary("photo.jpg")
        file.outputStream().use { image.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        ExifInterface(file.path).run {
            setAttribute(ExifInterface.TAG_ORIENTATION, "${ExifInterface.ORIENTATION_ROTATE_90}")
            setAttribute(ExifInterface.TAG_MODEL, "Test Camera")
            setAttribute(ExifInterface.TAG_GPS_LATITUDE, "10/1,0/1,0/1")
            setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
            setAttribute(ExifInterface.TAG_GPS_LONGITUDE, "20/1,0/1,0/1")
            setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, "E")
            saveAttributes()
        }
        return file.readBytes().also { file.delete() }
    }

    @Test
    fun aPhotoIsKeptSmallerUprightAndWithoutItsData() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val journal = withContext(Dispatchers.Main) { JournalModel(JournalSource.Empty, a, appContext, scope) }
        val taken = photo(width = 3000, height = 1500)
        assertTrue("the test's photo has a place", String(taken, Charsets.ISO_8859_1).contains("Test Camera"))
        val blob = journal.addPhoto(taken)!!
        assertEquals("photo", blob.role)
        assertEquals("image/jpeg", blob.type)
        assertEquals("upright", PhotoEncoder.LONG_SIDE / 2 to PhotoEncoder.LONG_SIDE, blob.width to blob.height)
        val file = journal.files.localURL(blob)!!
        assertEquals(blob.hash, SHA256Text.hex(ofFileAt = file))
        // Only pixels were kept: no place and no camera in the file.
        val said = ExifInterface(file.path)
        val tags = listOf(ExifInterface.TAG_MODEL, ExifInterface.TAG_MAKE, ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_DATETIME)
        for (tag in tags) assertNull(tag, said.getAttribute(tag))
        assertTrue("Exif" !in String(file.readBytes(), Charsets.ISO_8859_1).take(400))
        val kept = BitmapFactory.decodeFile(file.path)
        assertTrue("red above", Color.red(kept.getPixel(512, 400)) > 150)
        assertTrue("blue below", Color.blue(kept.getPixel(512, 1600)) > 150)

        // A tile is decoded small, a large one no larger than it is shown, and larger when it is asked for larger.
        assertNull(journal.picture(blob, large = false))
        val small = journal.loadPicture(blob, large = false)!!
        assertEquals(512, max(small.width, small.height))
        assertEquals(small, journal.picture(blob, large = false))
        assertEquals(1200, journal.loadPicture(blob, large = true, side = 1200)!!.height)
        assertEquals(1200, journal.loadPicture(blob, large = true, side = 800)!!.height)
        assertEquals(2048, journal.loadPicture(blob, large = true)!!.height)

        assertNull("what is no picture is none", journal.addPhoto("not a picture".toByteArray()))
        // A small one is not made larger.
        val little = PhotoEncoder.encode(photo(width = 80, height = 60))!!
        assertEquals(60 to 80, little.width to little.height)
        assertNotNull(PhotoEncoder.encode(plate(10, 10, Color.WHITE)))
    }

    /** The composer keeps one sign of what is typed in the emoji's field, however many characters it is made of. */
    @Test
    fun theLastSignIsWhole() {
        for (sign in listOf("🌙", "👨‍👩‍👧", "🇫🇷", "👍🏽", "❤️", "a")) {
            assertEquals(sign, lastSign(sign))
            assertEquals(sign, lastSign("🔭$sign"))
        }
        assertEquals("", lastSign(""))
    }
}
