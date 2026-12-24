package org.fractonica.kit

// The outline of a phase glyph (SPEC §9.1), exactly as the core emits it: integer coordinates in HUNDREDTHS of a design unit,
// x right, y down, the stem starting at the origin and running down 3 units per stroke. `Glyph.outline(unit, origin)` in the app
// makes a Compose path of it.

/** A point of a glyph outline, in hundredths of a design unit (y down). */
data class GlyphPoint(val x: Int, val y: Int)

/** One command of a glyph outline (`frc_path_op_t`). */
sealed interface GlyphPathElement {
    /** Start a new stroked line here. */
    data class Move(val to: GlyphPoint) : GlyphPathElement

    /** A straight line from the current point. */
    data class Line(val to: GlyphPoint) : GlyphPathElement

    /** A cubic Bézier from the current point. */
    data class Cubic(val control1: GlyphPoint, val control2: GlyphPoint, val to: GlyphPoint) : GlyphPathElement

    /** A **filled** circle (the dot of the falling branch). Not part of the stroked line. */
    data class Dot(val center: GlyphPoint, val radius: Int) : GlyphPathElement

    companion object {
        /** The commands of [Native.glyphPath]. */
        internal fun list(raw: IntArray): List<GlyphPathElement> = buildList {
            var at = 0
            fun next() = raw[at++]
            fun point() = GlyphPoint(next(), next())
            while (at < raw.size) {
                add(
                    when (val operation = next()) {
                        0 -> Move(point())
                        1 -> Line(point())
                        2 -> Cubic(point(), point(), point())
                        3 -> Dot(point(), next())
                        else -> error("The core drew with a command this kit does not know: $operation")
                    },
                )
            }
        }
    }
}

/**
 * The ink bounds of a glyph, in hundredths of a design unit. They depend on the stroke count only, never on the value, so a row
 * of glyphs does not jump.
 */
data class GlyphBounds(val minX: Int, val minY: Int, val maxX: Int, val maxY: Int)

/** One straight piece of a flattened glyph, in hundredths of a design unit. */
data class GlyphSegment(val from: GlyphPoint, val to: GlyphPoint)
