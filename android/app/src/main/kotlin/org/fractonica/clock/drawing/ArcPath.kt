package org.fractonica.clock.drawing

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposePath
import org.fractonica.kit.Arc
import org.fractonica.kit.Glyph
import kotlin.math.abs

internal const val PI_F = kotlin.math.PI.toFloat()

/** A full-circle carrier round a design point. */
fun Arc.Companion.fullCircle(center: Offset, radius: Float): Arc = fullCircle(center.x, center.y, radius)

val Arc.center: Offset get() = Offset(cx, cy)

/** The point at fraction `t` along the arc, from the core. */
fun Arc.offset(at: Float): Offset = point(at).let { Offset(it.x, it.y) }

/**
 * Appends the part of the arc between two fractions to `path`, as a subpath of its own, so that many arcs of one style
 * are stroked in one call. Fraction `t` is the angle `start + sweep * t`, as the core's `frc_arc_point` has it.
 */
fun Arc.addPath(path: Path, from: Float = 0f, to: Float = 1f) {
    if (isEmpty || to == from) return
    val oval = Rect(center, radius)
    val start = degrees(start + sweep * from)
    val turn = degrees(sweep * (to - from))
    // A path's arc is taken modulo a whole turn, so a long one is laid in two.
    if (abs(turn) <= 180f) {
        path.arcTo(oval, start, turn, forceMoveTo = true)
    } else {
        path.arcTo(oval, start, turn / 2, forceMoveTo = true)
        path.arcTo(oval, start + turn / 2, turn / 2, forceMoveTo = false)
    }
}

/** The same part as a path: `path(0f, p)` is the elapsed part, `path(p, 1f)` what is still to come. */
fun Arc.path(from: Float = 0f, to: Float = 1f): Path = Path().also { addPath(it, from, to) }

private fun degrees(radians: Float): Float = Math.toDegrees(radians.toDouble()).toFloat()

/** The path made `scale` times larger about its origin, which then lies at `at`. */
fun Path.placed(at: Offset, scale: Float): Path {
    val matrix = android.graphics.Matrix()
    matrix.setScale(scale, scale)
    matrix.postTranslate(at.x, at.y)
    return android.graphics.Path().also { asAndroidPath().transform(matrix, it) }.asComposePath()
}

/** The ink bounds of any glyph of `strokes` strokes whose stem begins at the origin, `unit` points to a design unit. */
fun Glyph.Companion.inkBounds(strokes: Int, unit: Float): Rect {
    val scale = unit / unitsPerDesignUnit
    val box = bounds(strokes)
    return Rect(Offset(box.minX * scale, box.minY * scale), Size((box.maxX - box.minX) * scale, (box.maxY - box.minY) * scale))
}

/** A path of straight lines through `points`. */
fun polyline(points: List<Offset>, closed: Boolean = false): Path = Path().apply {
    points.forEachIndexed { index, point -> if (index == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y) }
    if (closed && points.isNotEmpty()) close()
}
