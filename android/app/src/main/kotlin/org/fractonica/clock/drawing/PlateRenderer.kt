package org.fractonica.clock.drawing

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import org.fractonica.look.DesignCanvas
import org.fractonica.look.Ink
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * The ground every screen stands on (DESIGN.md §2): the void, a radial vignette centred on the instrument, and the
 * machining marks of a plate that was turned on the same centre.
 */
object PlateRenderer {
    /**
     * @param center the centre the plate was "turned" on: the instrument's on NOW, each screen's own elsewhere.
     * @param firstRadius the radius of the first machining mark (the marks start outside the instrument).
     */
    fun draw(center: Offset, firstRadius: Float, ink: Ink) {
        val palette = ink.palette
        val size = ink.layout.designSize
        ink.vignette(
            center, max(size.width, size.height) * 0.7f,
            listOf(0f to palette.plate, 0.45f to palette.plate.copy(alpha = 0.55f), 1f to palette.void.copy(alpha = 0f)))
        // Concentric marks, spaced 19 / 26 / 33 and fading outwards.
        val limit = hypot(size.width, size.height)
        var radius = firstRadius
        var index = 0
        while (radius < limit) {
            ink.circle(center, radius, stroke = palette.etch1, width = ink.theme.line.hairline, opacity = 0.9f - min(0.6f, index * 0.03f))
            radius += 19 + index % 3 * 7
            index += 1
        }
    }
}

/** The plate as the first layer of every screen. */
@Composable
fun PlateView(center: Offset, firstRadius: Float) = DesignCanvas { PlateRenderer.draw(center, firstRadius, ink = this) }
