package org.fractonica.clock

import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

/** Files for a journal's entries, made on this machine. */
object MadeFiles {
    /** A JPEG of one colour. */
    fun jpeg(width: Int, height: Int, grey: Float = 0.3f): ByteArray {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        image.createGraphics().run {
            color = Color(grey, grey * 0.9f, 1 - grey)
            fillRect(0, 0, width, height)
            dispose()
        }
        return ByteArrayOutputStream().also { ImageIO.write(image, "jpeg", it) }.toByteArray()
    }
}
