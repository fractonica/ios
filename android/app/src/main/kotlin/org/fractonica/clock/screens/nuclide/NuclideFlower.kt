package org.fractonica.clock.screens.nuclide

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * The shape of the NUCLIDE flower, said at radius 1 round its centre, the anchor at the top: a rim through `petals` points,
 * a rib from the anchor to each other point (square to the rim at both ends), and a petal outside the rim over each cell
 * between two ribs that does not touch the anchor. Every line is an arc of a circle.
 *
 * A cell fills by fronts: inside the rim the circles that touch the rim at the anchor, then in the petal the circles through
 * the cell's two rim points. A front is named by its "way", 0..1 inside the rim, then on to [fullWay] at the petal's tip. A
 * cell's `bins` bins are equal in area; their ways are found once, by halving, when the flower is made.
 *
 * Drawing geometry only: which cell, bin and stop are lit is the reading's.
 */
class NuclideFlower(
    /** The points of the rim (the stops round it): 13. */
    val petals: Int,
    /** The bins of a cell: 36. */
    val bins: Int,
) {
    /** The bins' bounding ways, `bins + 1` for each cell 1 ... petals − 2 (index 0 unused). */
    private val ways: List<List<Double>> =
        listOf(emptyList<Double>()) + if (petals >= 3 && bins >= 1) (1..petals - 2).map { binWays(petals, it, bins) } else emptyList()

    /**
     * One arc: centre, radius, start angle and signed sweep, in the flower's units with y down (a positive sweep turns
     * clockwise on the screen).
     */
    data class Arc(val x: Double, val y: Double, val r: Double, val start: Double, val sweep: Double) {
        val reversed: Arc get() = Arc(x, y, r, start + sweep, -sweep)
        val startPoint: Point get() = Point(x + r * cos(start), y + r * sin(start))
    }

    /** A place in the flower's units: the geometry is done in doubles. */
    data class Point(val x: Double, val y: Double)

    /** How far a petal's tip is from the centre: the flower fits a circle of this radius. */
    val radius: Double get() = petalReach(petals) + tan(PI / petals)

    /** The cell of region `j` (0 ... petals − 3) of the fan: the regions are taken counter-clockwise from the anchor, so the cells run down. */
    fun cell(ofRegion: Int): Int = petals - 2 - ofRegion

    /** The bins `from ..< to` of `cell` together, as a shape. */
    fun part(cell: Int, from: Int, to: Int): List<Arc> {
        if (cell <= 0 || cell >= ways.size) return emptyList()
        return band(petals, cell, ways[cell][from.coerceIn(0, bins)], ways[cell][to.coerceIn(0, bins)])
    }

    /** The way bin `bin` of `cell` begins at (`bin` = bins: the petal's tip). */
    fun way(cell: Int, bin: Int): Double = if (cell <= 0 || cell >= ways.size) 0.0 else ways[cell][bin.coerceIn(0, bins)]

    companion object {
        // Sizes

        /** How far the centre of a petal's own circle is from the flower's. */
        fun petalReach(n: Int): Double = 1 / cos(PI / n)

        /** The whole way of the light through a cell. */
        fun fullWay(n: Int): Double = 1 + petalReach(n)

        // Lines

        /** Point `i` of the rim; 0 (and n) is the anchor, at the top. */
        fun rimPoint(n: Int, i: Double): Point {
            val angle = 2 * PI * i / n
            return Point(sin(angle), -cos(angle))
        }

        /**
         * Seen from the anchor through an inversion the flower is plain: the rim is the line q = 1/2, rib i the line
         * p = cot(πi/n)/2, the front of radius s the line q = 1/(2s). This takes (p, q) back.
         */
        private fun fromAnchor(p: Double, q: Double): Point {
            val d = p * p + q * q
            return Point(p / d, q / d - 1)
        }

        private fun ribLine(n: Int, i: Int): Double = 1 / (2 * tan(PI * i / n))

        /** Where rib `i` meets the front of radius `s` (0..1). */
        private fun crossing(n: Int, i: Int, s: Double): Point =
            if (i <= 0 || i >= n || s <= 0) Point(0.0, -1.0) else fromAnchor(ribLine(n, i), 1 / (2 * s))

        /** The arc of a circle from one of its points to another, the way that passes a third; `null` when the two ends are one point. */
        private fun arc(x: Double, y: Double, r: Double, from: Point, to: Point, via: Point): Arc? {
            if (hypot(to.x - from.x, to.y - from.y) < 1e-12) return null
            fun angle(point: Point) = atan2(point.y - y, point.x - x)
            fun turn(a: Double) = (a % (2 * PI) + 2 * PI) % (2 * PI)
            val start = angle(from)
            val rising = turn(angle(to) - start)
            return Arc(x, y, r, start, if (turn(angle(via) - start) <= rising) rising else rising - 2 * PI)
        }

        /** Rib `i` between the fronts of radius `from` and `to` (0..1), outward. */
        fun rib(n: Int, i: Int, from: Double = 0.0, to: Double = 1.0): Arc? {
            if (i <= 0 || i >= n) return null
            val reach = tan(PI * i / n)
            return arc(reach, -1.0, abs(reach), crossing(n, i, from), crossing(n, i, to), crossing(n, i, (from + to) / 2))
        }

        /** The rim from its point `i` to its point `j` (i < j), by the points between. */
        fun rim(n: Int, i: Double, j: Double): Arc? = arc(0.0, 0.0, 1.0, rimPoint(n, i), rimPoint(n, j), rimPoint(n, (i + j) / 2))

        /** A front inside the rim, radius `s`, across `cell` from rib `cell` to rib `cell + 1`. */
        private fun tide(n: Int, cell: Int, s: Double): Arc? =
            arc(0.0, s - 1, s, crossing(n, cell, s), crossing(n, cell + 1, s), fromAnchor((ribLine(n, cell) + ribLine(n, cell + 1)) / 2, 1 / (2 * s)))

        /** A front in the petal of `cell`, its centre `t` out (0 ... petalReach). */
        private fun swell(n: Int, cell: Int, t: Double): Arc? {
            val middle = 2 * PI * (cell + 0.5) / n
            val r = sqrt(1 + t * t - 2 * t * cos(PI / n))
            val tip = rimPoint(n, cell + 0.5)
            return arc(
                t * sin(middle), -t * cos(middle), r, rimPoint(n, cell.toDouble()), rimPoint(n, cell + 1.0), Point(tip.x * (t + r), tip.y * (t + r)))
        }

        /** The outline of the petal of `cell`. */
        fun petal(n: Int, cell: Int): Arc? = swell(n, cell, petalReach(n))

        // Shapes

        /**
         * The part of `cell` between the fronts at ways `from` and `to`, as a closed chain of arcs: up rib `cell`, along the
         * outer front, down rib `cell + 1`, back along the inner front.
         */
        fun band(n: Int, cell: Int, from: Double, to: Double): List<Arc> {
            val low = max(0.0, from)
            val high = min(fullWay(n), to)
            if (high <= low) return emptyList()
            if (low >= 1) return listOfNotNull(swell(n, cell, high - 1), swell(n, cell, low - 1)?.reversed)
            val top = min(high, 1.0)
            return listOfNotNull(
                rib(n, cell, low, top), if (high <= 1) tide(n, cell, high) else swell(n, cell, high - 1), rib(n, cell + 1, low, top)?.reversed,
                if (low > 0) tide(n, cell, low)?.reversed else null)
        }

        /** The cells `first` ... `last` whole, as one shape. */
        fun whole(n: Int, first: Int, last: Int): List<Arc> =
            listOfNotNull(rib(n, first)) + (first..last).mapNotNull { petal(n, it) } + listOfNotNull(rib(n, last + 1)?.reversed)

        /** The area of a closed chain of arcs (Green's theorem, arc by arc). */
        fun area(arcs: List<Arc>): Double = abs(arcs.sumOf { a ->
            val end = a.start + a.sweep
            a.r * a.r * a.sweep + a.r * (a.x * (sin(end) - sin(a.start)) - a.y * (cos(end) - cos(a.start)))
        }) / 2

        /** The `bins + 1` fronts that cut `cell` into equal bins, as ways. */
        private fun binWays(n: Int, cell: Int, bins: Int): List<Double> {
            val full = fullWay(n)
            val whole = area(band(n, cell, 0.0, full))
            return (0..bins).map { bin ->
                when (bin) {
                    0 -> 0.0
                    bins -> full
                    else -> {
                        val target = whole * bin / bins
                        var low = 0.0
                        var high = full
                        repeat(60) {
                            val middle = (low + high) / 2
                            if (area(band(n, cell, 0.0, middle)) < target) low = middle else high = middle
                        }
                        (low + high) / 2
                    }
                }
            }
        }

        // Paths

        /** Arcs as a path in design coordinates, the flower's centre at `at` and its radius `scale`: a closed shape, or so many separate lines. */
        fun path(arcs: List<Arc>, closed: Boolean, at: Offset, scale: Float): Path {
            val path = Path()
            arcs.forEachIndexed { index, a ->
                path.arcTo(
                    Rect(Offset(at.x + a.x.toFloat() * scale, at.y + a.y.toFloat() * scale), a.r.toFloat() * scale),
                    Math.toDegrees(a.start).toFloat(), Math.toDegrees(a.sweep).toFloat(), forceMoveTo = !closed || index == 0)
            }
            if (closed) path.close()
            return path
        }
    }
}
