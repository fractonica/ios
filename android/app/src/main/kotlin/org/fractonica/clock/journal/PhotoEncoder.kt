package org.fractonica.clock.journal

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Build
import androidx.annotation.RequiresApi
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import org.fractonica.link.attempt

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
    fun encode(data: ByteArray): Photo? {
        val picture = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) picture(ImageDecoder.createSource(ByteBuffer.wrap(data)), LONG_SIDE)
        else olderPicture(LONG_SIDE) { ByteArrayInputStream(data) }
        return picture?.let(::encode)
    }

    /** A picture made here (a story's still) as the journal keeps it: its pixels as they are. */
    fun encode(image: Bitmap): Photo? {
        val output = ByteArrayOutputStream()
        if (!image.compress(Bitmap.CompressFormat.JPEG, 80, output) || output.size() == 0) return null
        return Photo(output.toByteArray(), "image/jpeg", image.width, image.height)
    }

    /** The picture in a file, upright and no larger than asked. */
    fun picture(at: File, longSide: Int): Bitmap? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) picture(ImageDecoder.createSource(at), longSide)
        else olderPicture(longSide) { at.inputStream() }

    @RequiresApi(Build.VERSION_CODES.P)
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

    /** The same before Android 9, whose decoder neither scales to a size nor turns a picture upright. */
    private fun olderPicture(longSide: Int, open: () -> InputStream): Bitmap? = try {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, options) }
        val long = max(options.outWidth, options.outHeight)
        // Read at a half, a quarter, ... of its size, never below what is asked: the whole would not fit in the memory of an old phone.
        options.inSampleSize = 1
        while (long / (options.inSampleSize * 2) >= longSide) options.inSampleSize *= 2
        options.inJustDecodeBounds = false
        val read = if (long > 0) open().use { BitmapFactory.decodeStream(it, null, options) } else null
        read?.let {
            val scale = min(longSide.toFloat() / max(it.width, it.height), 1f)
            val upright = open().use(::turn).apply { postScale(scale, scale) }
            if (upright.isIdentity) it else Bitmap.createBitmap(it, 0, 0, it.width, it.height, upright, true)
        }
    } catch (_: IOException) {
        null
    }

    /** How a picture is turned upright, as its camera noted it. */
    private fun turn(input: InputStream): Matrix = Matrix().apply {
        // What is no JPEG has no such note.
        when (attempt { ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { postRotate(90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { postRotate(-90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
        }
    }
}
