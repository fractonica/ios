package org.fractonica.look

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path

/** The mark of the device: a phone on its foot, with the eye of its camera. */
object PhoneMark {
    fun draw(center: Offset, radius: Float, color: Color, ink: Ink) {
        val half = radius * 0.55f
        val body = Rect(center.x - half, center.y - radius, center.x + half, center.y + radius)
        ink.stroke(Path().apply { addRoundRect(RoundRect(body, CornerRadius(radius * 0.28f))) }, color, width = ink.theme.line.sigil)
        ink.circle(Offset(center.x, center.y - radius * 0.55f), radius = radius * 0.2f, fill = color)
    }
}
