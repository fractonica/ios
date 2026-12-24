package org.fractonica.instruments

import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/**
 * A picture as it lies in a camera's memory (`YUV_420_888`): the light, and blue and red of half its width and height.
 *
 * @property width as it lies, before it is turned.
 * @property turn how far it is turned clockwise to stand upright: 0, 90, 180 or 270.
 */
internal class Picture(
    private val y: Plane, private val u: Plane, private val v: Plane, private val width: Int, private val height: Int, private val turn: Int,
    private val done: () -> Unit = {},
) : AutoCloseable {
    /** A direct buffer, with the bytes from a pixel to the next and from a line to the next. Blue's and red's are alike. */
    class Plane(val bytes: ByteBuffer, val step: Int, val stride: Int)

    /** Its sides when it stands upright. */
    val size: Size get() = if (turn % 180 == 0) Size(width, height) else Size(height, width)

    data class Size(val width: Int, val height: Int)

    /** Writes its middle into [nv21], upright, scaled to these even sides, which are no larger than its own. */
    fun fill(nv21: ByteArray, size: Size): Boolean =
        Upright.fill(y.bytes, y.step, y.stride, u.bytes, v.bytes, u.step, u.stride, width, height, turn, nv21, size.width, size.height)

    /** The camera has its memory again. */
    override fun close() = done()
}

/**
 * Turns, cuts and scales in C (native/src/main/cpp/node/picture_jni.cpp), in one pass that touches only what the JPEG will hold.
 *
 * Why so: a phone's camera sensor lies on its side, so nearly every picture has to be turned, and neither Camera2 nor
 * `YuvImage` does that. The way over the GPU (a surface, a shader, `glReadPixels`) turns for nothing, but reading back stalls,
 * and gives RGB that the JPEG encoder turns into YUV again. A 720p picture takes a few milliseconds here and 10 to 15 in the
 * system's libjpeg-turbo on a middling phone's core, of the 40 there are at 25 a second. The colours need nothing: a camera's
 * YUV is the JPEG's own (BT.601, full range).
 */
internal object Upright {
    init { System.loadLibrary("frnode") }

    external fun fill(
        y: ByteBuffer, yStep: Int, yStride: Int, u: ByteBuffer, v: ByteBuffer, uvStep: Int, uvStride: Int, width: Int, height: Int, turn: Int,
        into: ByteArray, toWidth: Int, toHeight: Int,
    ): Boolean
}

/** Writes a JPEG of an NV21 picture at a quality of 1 to 100. `false` when it cannot. */
internal fun interface JpegWriter {
    fun write(nv21: ByteArray, size: Picture.Size, quality: Int, into: Jpeg): Boolean
}

/** A JPEG in memory that is used again for the next one. */
internal class Jpeg : ByteArrayOutputStream(256 * 1024) {
    /** Its bytes are the first `size()` of these; good until the next [reset]. */
    val bytes: ByteArray get() = buf
}

/** The system's own. */
internal val systemJpeg = JpegWriter { nv21, size, quality, into ->
    YuvImage(nv21, ImageFormat.NV21, size.width, size.height, null).compressToJpeg(Rect(0, 0, size.width, size.height), quality, into)
}
