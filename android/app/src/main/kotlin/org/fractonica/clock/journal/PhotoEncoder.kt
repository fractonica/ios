package org.fractonica.clock.journal

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.roundToInt

/** Pictures in and out of the journal's files. Never on the main thread. */
object PhotoEncoder {
    /** @property type `image/jpeg`: Android itself writes no HEIC picture. */
    class Photo(val data: ByteArray, val type: String, val width: Int, val height: Int)

    /** The long side of a kept photo, in pixels. */
    const val LONG_SIDE = 2048

    /**
     * A picked picture as the journal keeps it: upright, its long side at most [LONG_SIDE], JPEG at quality 0.8. Only the pixels
     * are kept: where and with what it was taken is left out. `null` for what is no picture.
     */
    fun encode(data: ByteArray): Photo? = picture(ImageDecoder.createSource(ByteBuffer.wrap(data)), LONG_SIDE)?.let(::encode)

    /** A picture made here (a story's still) as the journal keeps it: its pixels as they are. */
    fun encode(image: Bitmap): Photo? {
        val output = ByteArrayOutputStream()
        if (!image.compress(Bitmap.CompressFormat.JPEG, 80, output) || output.size() == 0) return null
        return Photo(output.toByteArray(), "image/jpeg", image.width, image.height)
    }

    /** The picture in a file, upright and no larger than asked. */
    fun picture(at: File, longSide: Int): Bitmap? = picture(ImageDecoder.createSource(at), longSide)

    private fun picture(source: ImageDecoder.Source, longSide: Int): Bitmap? = try {
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            // In the app's own memory: it is drawn, read and encoded.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val scale = longSide.toFloat() / max(info.size.width, info.size.height)
            if (scale < 1) decoder.setTargetSize(max((info.size.width * scale).roundToInt(), 1), max((info.size.height * scale).roundToInt(), 1))
        }
    } catch (_: IOException) {
        null
    }
}
