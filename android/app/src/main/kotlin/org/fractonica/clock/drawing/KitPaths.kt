package org.fractonica.clock.drawing

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import org.fractonica.kit.Arc
import org.fractonica.kit.Glyph
import org.fractonica.kit.GlyphPathElement
import org.fractonica.kit.GlyphPoint

// The kit's glyphs as Compose paths. Its arcs are in ArcPath.kt.

/** A glyph ready to draw, in points. */
class GlyphOutline(
    /** The stem and the strokes: **stroke** it with [lineWidth], round caps and round joins (SPEC §9.1). */
    val strokes: Path,
    /** The dot, if the glyph has one: **fill** it. Empty otherwise. */
    val dots: Path,
    /** The ink thickness, 0.3 design units, in points. */
    val lineWidth: Float,
    /**
     * The ink bounds of any glyph with this stroke count, in points: lay glyphs out by this box so that a row does not jump as
     * values change.
     */
    val bounds: Rect,
)

/**
 * The outline in points, exactly the core's coordinates in another scale.
 * @param unit points per design unit; the stem is 3 units per stroke.
 * @param origin where the top of the stem goes. The dot sits above it, the stem runs down from it.
 */
fun Glyph.outline(unit: Float, origin: Offset = Offset.Zero): GlyphOutline {
    val scale = unit / Glyph.unitsPerDesignUnit
    fun x(point: GlyphPoint) = origin.x + point.x * scale
    fun y(point: GlyphPoint) = origin.y + point.y * scale
    val strokes = Path()
    val dots = Path()
    for (element in path) {
        when (element) {
            is GlyphPathElement.Move -> strokes.moveTo(x(element.to), y(element.to))
            is GlyphPathElement.Line -> strokes.lineTo(x(element.to), y(element.to))
            is GlyphPathElement.Cubic -> strokes.cubicTo(
                x(element.control1), y(element.control1), x(element.control2), y(element.control2), x(element.to), y(element.to),
            )
            is GlyphPathElement.Dot -> dots.addOval(Rect(Offset(x(element.center), y(element.center)), element.radius * scale))
        }
    }
    return GlyphOutline(strokes, dots, Glyph.inkThickness * scale, Glyph.inkBounds(this.strokes, unit).translate(origin))
}

/** Appends the part of [arc] between two fractions, as a subpath of its own ([Arc.addPath]). */
fun Path.addArc(arc: Arc, from: Float = 0f, to: Float = 1f) = arc.addPath(this, from, to)
