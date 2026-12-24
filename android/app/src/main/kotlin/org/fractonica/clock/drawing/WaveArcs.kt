package org.fractonica.clock.drawing

import androidx.compose.ui.geometry.Offset
import org.fractonica.kit.Arc
import kotlin.math.max

/**
 * The wave laid along a line: the core's unit semicircles ([Arc.waveRoot]: half-cycle `h` is a semicircle of radius 1
 * centred at `(2h + 1, 0)`, alternately above and below the axis) brought to a place and a size on screen. Only a scale and
 * a translation happen here; the shape, the side each half bulges to and the direction it runs in are the core's.
 */
object WaveArcs {
    /** Half-cycle `half` of a wave whose half-cycles have `radius` points and whose half 0 starts at `origin` on the axis. */
    fun half(half: Int, radius: Float, origin: Offset): Arc {
        val unit = Arc.waveRoot(max(half, 0))
        return Arc(origin.x + radius * unit.cx, origin.y + radius * unit.cy, radius * unit.radius, unit.start, unit.sweep)
    }
}
