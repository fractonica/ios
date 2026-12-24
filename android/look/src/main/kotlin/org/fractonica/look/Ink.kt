package org.fractonica.look

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.toArgb
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The pen every renderer draws with: a canvas already in design coordinates, plus the theme. It offers the few strokes
 * the design uses (a path, a line, a disc, a glow, a line of text) so that renderers read like the design's own
 * description and never touch a colour or font literal.
 *
 * You get one from `DesignCanvas { … }`, whose block has it as its receiver.
 */
class Ink(
    val canvas: Canvas,
    val theme: Theme,
    val layout: LayoutClass,
    /** Device pixels per design point; 0 when unknown. Used to snap glyph stems to the pixel grid (DESIGN.md §6). */
    val pixelsPerPoint: Float,
    /** The design origin in device pixels. */
    val pixelOrigin: Offset,
) {
    val palette: Palette get() = theme.palette

    /** Blur sigma of the glow for this arrangement. */
    val glowRadius: Float get() = if (layout == LayoutClass.Desktop) theme.glow.radiusDesktop else theme.glow.radiusPhone

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    /** `BlurMaskFilter` takes a radius and makes a sigma of 0.577 × radius + 0.5 of it. */
    private val halo by lazy { BlurMaskFilter(max((glowRadius - 0.5f) / 0.57735f, 0.1f), BlurMaskFilter.Blur.NORMAL) }

    private fun prepared(color: Color, opacity: Float, width: Float?, dash: List<Float> = emptyList()): Paint = paint.apply {
        shader = null
        maskFilter = null
        this.color = color.copy(alpha = color.alpha * opacity.coerceIn(0f, 1f)).toArgb()
        style = if (width == null) Paint.Style.FILL else Paint.Style.STROKE
        strokeWidth = width ?: 0f
        pathEffect = if (dash.isEmpty()) null else DashPathEffect((if (dash.size % 2 == 0) dash else dash + dash).toFloatArray(), 0f)
    }

    // Strokes and fills

    /** Strokes a path with round caps and joins. `glow` is the opacity of a blurred copy drawn under the crisp stroke (`null` or 0: none). */
    fun stroke(path: Path, color: Color, width: Float, opacity: Float = 1f, glow: Float? = null, dash: List<Float> = emptyList()) {
        if (path.isEmpty || opacity <= 0f) return
        val shape = path.asAndroidPath()
        if (glow != null && glow > 0f) canvas.drawPath(shape, prepared(color, glow * opacity, width, dash).also { it.maskFilter = halo })
        canvas.drawPath(shape, prepared(color, opacity, width, dash))
    }

    /** Strokes a path with a colour that fades in and out along a straight line (the limb's scale, the rules that die away at the margins). */
    fun stroke(path: Path, fading: List<Pair<Float, Color>>, from: Offset, to: Offset, width: Float) {
        val pen = prepared(Color.White, 1f, width)
        pen.shader = LinearGradient(
            from.x, from.y, to.x, to.y, fading.map { it.second.toArgb() }.toIntArray(), fading.map { it.first }.toFloatArray(), Shader.TileMode.CLAMP)
        canvas.drawPath(path.asAndroidPath(), pen)
    }

    /** Fills a path. */
    fun fill(path: Path, color: Color, opacity: Float = 1f, glow: Float? = null) {
        if (path.isEmpty || opacity <= 0f) return
        val shape = path.asAndroidPath()
        if (glow != null && glow > 0f) canvas.drawPath(shape, prepared(color, glow * opacity, null).also { it.maskFilter = halo })
        canvas.drawPath(shape, prepared(color, opacity, null))
    }

    /** Fills a disc with colours that change from its centre (0) to its edge (1): the vignette of the plate. */
    fun vignette(center: Offset, radius: Float, stops: List<Pair<Float, Color>>) {
        val pen = prepared(Color.White, 1f, null)
        pen.shader = RadialGradient(
            center.x, center.y, radius, stops.map { it.second.toArgb() }.toIntArray(), stops.map { it.first }.toFloatArray(), Shader.TileMode.CLAMP)
        canvas.drawCircle(center.x, center.y, radius, pen)
    }

    /** Draws a picture into `rect`, smoothed where it is scaled (the Earth's raster, made larger than the screen's pixels and drawn smaller). */
    fun image(image: Bitmap, rect: Rect, opacity: Float = 1f) {
        if (opacity <= 0f) return
        val pen = prepared(Color.White, opacity, null)
        pen.isFilterBitmap = true
        canvas.drawBitmap(image, null, RectF(rect.left, rect.top, rect.right, rect.bottom), pen)
    }

    /** A straight line. */
    fun line(from: Offset, to: Offset, color: Color, width: Float, opacity: Float = 1f, dash: List<Float> = emptyList()) {
        if (opacity <= 0f) return
        canvas.drawLine(from.x, from.y, to.x, to.y, prepared(color, opacity, width, dash))
    }

    /** A circle: filled, outlined, or both. */
    fun circle(
        center: Offset, radius: Float, fill: Color? = null, stroke: Color? = null, width: Float = 1f, opacity: Float = 1f, glow: Float? = null,
    ) {
        if (opacity <= 0f || radius <= 0f) return
        fun draw(color: Color, width: Float?, glow: Float?) {
            if (glow != null && glow > 0f) {
                canvas.drawCircle(center.x, center.y, radius, prepared(color, glow * opacity, width).also { it.maskFilter = halo })
            }
            canvas.drawCircle(center.x, center.y, radius, prepared(color, opacity, width))
        }
        if (fill != null) draw(fill, null, glow)
        if (stroke != null) draw(stroke, width, if (fill == null) glow else null)
    }

    // Layers

    /** Draws `body` as one layer with its own opacity, scaled about a point: the zoom between focus levels. */
    fun layer(opacity: Float, scale: Float = 1f, about: Offset = Offset.Zero, body: Ink.() -> Unit) {
        if (opacity <= 0.001f) return
        val saved = if (opacity >= 0.999f) canvas.save() else canvas.saveLayerAlpha(null, (opacity * 255).roundToInt().coerceIn(0, 255))
        if (scale != 1f) canvas.scale(scale, scale, about.x, about.y)
        // A scaled layer is in motion: no pixel snapping.
        Ink(canvas, theme, layout, if (scale == 1f) pixelsPerPoint else 0f, pixelOrigin).body()
        canvas.restoreToCount(saved)
    }

    /** Draws `body` with the canvas cut to `rect`. */
    fun clipped(rect: Rect, body: Ink.() -> Unit) {
        val saved = canvas.save()
        canvas.clipRect(rect.left, rect.top, rect.right, rect.bottom)
        body()
        canvas.restoreToCount(saved)
    }

    // Pixel grid

    /**
     * `x` moved to the nearest place where a vertical stroke `width` wide has crisp edges: a pixel centre for an odd width
     * in pixels, a pixel boundary for an even one. Unchanged when the pixel scale is unknown.
     */
    fun snappedStem(x: Float, width: Float): Float {
        if (pixelsPerPoint <= 0f) return x
        val pixels = (width * pixelsPerPoint).roundToInt()
        val position = x * pixelsPerPoint + pixelOrigin.x
        val snapped = if (pixels % 2 == 1) floor(position) + 0.5f else position.roundToInt().toFloat()
        return (snapped - pixelOrigin.x) / pixelsPerPoint
    }

    /** A stroke width rounded to whole device pixels (at least one). */
    fun snappedWidth(width: Float): Float =
        if (pixelsPerPoint <= 0f) width else max((width * pixelsPerPoint).roundToInt(), 1) / pixelsPerPoint

    companion object {
        /** The Earth sign that leads every translation sharing a block with Fractonica notation (DESIGN.md §9). */
        const val EARTH_SIGN = "⊕"

        /** A translation led by the Earth sign. */
        fun earth(text: String): String = "$EARTH_SIGN $text"
    }
}

/** The point at `radius` from this one in direction `angle` (radians, y down: 0 is 3 o'clock, positive is clockwise). */
fun Offset.polar(radius: Float, angle: Float): Offset = Offset(x + radius * cos(angle), y + radius * sin(angle))

/** Degrees to radians. */
val Float.radians: Float get() = (this * PI / 180).toFloat()
