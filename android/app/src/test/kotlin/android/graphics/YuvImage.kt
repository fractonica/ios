package android.graphics

import java.awt.image.BufferedImage
import java.io.OutputStream
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlin.math.roundToInt

/**
 * This machine's JPEG encoder under the name of Android's, which does nothing in a unit test: what a made camera sends to a private
 * hub is then a real picture, as on a phone. Only NV21, and always the whole of it.
 */
@Suppress("unused", "UNUSED_PARAMETER")
class YuvImage(private val yuv: ByteArray, format: Int, private val width: Int, private val height: Int, strides: IntArray?) {
    fun compressToJpeg(rectangle: Rect?, quality: Int, stream: OutputStream): Boolean {
        val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
        ImageIO.createImageOutputStream(stream).use { output ->
            writer.output = output
            val how = writer.defaultWriteParam.apply {
                compressionMode = ImageWriteParam.MODE_EXPLICIT
                compressionQuality = quality / 100f
            }
            writer.write(null, IIOImage(image(), null, null), how)
        }
        writer.dispose()
        return true
    }

    private fun image() = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB).also { image ->
        for (y in 0..<height) for (x in 0..<width) {
            val light = yuv[y * width + x].toInt() and 0xFF
            val at = width * height + y / 2 * width + x / 2 * 2
            val red = (yuv[at].toInt() and 0xFF) - 128
            val blue = (yuv[at + 1].toInt() and 0xFF) - 128
            fun part(value: Double) = value.roundToInt().coerceIn(0, 255)
            image.setRGB(x, y, part(light + 1.402 * red) shl 16 or (part(light - 0.344 * blue - 0.714 * red) shl 8) or part(light + 1.772 * blue))
        }
    }
}
