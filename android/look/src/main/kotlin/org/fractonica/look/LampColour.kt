package org.fractonica.look

import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The colours a board's own light shows. They are values of that board, not tokens of the theme: the light on the desk is
 * the colour it is in either theme.
 *
 * @property hue 0..1 round the circle of hues.
 * @property depth 0 white, 1 full.
 */
data class LampColour(val hue: Double, val depth: Double) {
    /** `0xRRGGBB` at its brightest. */
    val rgb: Long
        get() {
            fun channel(offset: Double): Long {
                val place = (offset + hue * 6) % 6
                return (255 * (1 - depth * max(0.0, min(min(place, 4 - place), 1.0)))).roundToInt().toLong()
            }
            return channel(5.0) shl 16 or (channel(3.0) shl 8) or channel(1.0)
        }

    val color: Color get() = color(rgb)

    companion object {
        /** From `0xRRGGBB`, whatever its brightness: a lamp's brightness is a value of its own. */
        fun of(rgb: Long): LampColour {
            val red = (rgb shr 16 and 0xFF).toDouble()
            val green = (rgb shr 8 and 0xFF).toDouble()
            val blue = (rgb and 0xFF).toDouble()
            val most = max(max(red, green), blue)
            val spread = most - min(min(red, green), blue)
            if (most <= 0 || spread <= 0) return LampColour(0.0, 0.0)
            val sector = when (most) {
                red -> (green - blue) / spread + if (green < blue) 6 else 0
                green -> (blue - red) / spread + 2
                else -> (red - green) / spread + 4
            }
            return LampColour(sector / 6, spread / most)
        }

        /** The colour a board reports. */
        fun color(rgb: Long): Color = Color((rgb shr 16 and 0xFF).toInt(), (rgb shr 8 and 0xFF).toInt(), (rgb and 0xFF).toInt())

        /** The circle of hues laid along a line. */
        val hues: List<Color> = (0..12).map { LampColour(it / 12.0, 1.0).color }
    }
}
