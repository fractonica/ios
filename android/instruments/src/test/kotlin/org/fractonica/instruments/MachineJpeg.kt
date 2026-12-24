package org.fractonica.instruments

import java.awt.image.BufferedImage
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlin.math.roundToInt

/** This machine's JPEG encoder in the place of Android's, which the tests on the JVM do not have. */
internal val machineJpeg = JpegWriter { nv21, size, quality, into ->
    val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
    ImageIO.createImageOutputStream(into).use { stream ->
        writer.output = stream
        val how = writer.defaultWriteParam.apply {
            compressionMode = ImageWriteParam.MODE_EXPLICIT
            compressionQuality = quality / 100f
        }
        writer.write(null, IIOImage(image(nv21, size), null, null), how)
    }
    writer.dispose()
    true
}

private fun image(nv21: ByteArray, size: Picture.Size) = BufferedImage(size.width, size.height, BufferedImage.TYPE_INT_RGB).also { image ->
    for (y in 0 until size.height) for (x in 0 until size.width) {
        val light = nv21[y * size.width + x].toInt() and 0xFF
        val at = size.width * size.height + y / 2 * size.width + x / 2 * 2
        val red = (nv21[at].toInt() and 0xFF) - 128
        val blue = (nv21[at + 1].toInt() and 0xFF) - 128
        fun part(value: Double) = value.roundToInt().coerceIn(0, 255)
        image.setRGB(x, y, part(light + 1.402 * red) shl 16 or (part(light - 0.344 * blue - 0.714 * red) shl 8) or part(light + 1.772 * blue))
    }
}
