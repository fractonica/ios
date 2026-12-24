package org.fractonica.clock.screens.nuclide

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import org.fractonica.clock.drawing.GlobeRenderer
import org.fractonica.clock.drawing.Marks
import org.fractonica.clock.drawing.polyline
import org.fractonica.clock.model.readings.NuclideSky
import org.fractonica.kit.Fractonica
import org.fractonica.kit.MoonCell
import org.fractonica.kit.MoonFrame
import org.fractonica.kit.attempt
import org.fractonica.look.Ink
import org.fractonica.look.LayoutClass
import org.fractonica.look.TextAnchor
import org.fractonica.look.text
import org.fractonica.look.value
import kotlin.math.hypot
import kotlin.math.max

/**
 * Draws the NUCLIDE screen's other figure (the owner, 2026-12-15): the Earth's path through the Moon's frame over the running Nuclide
 * ([NuclideSky], SPEC §19.1), as the web DIARY's Nuclide sheet draws it (web/public/app/screens/diary/diary-earth.js): the 8 × 8 cells
 * with the row digits at the right and the column digits under them, a tick at each Helion and a longer one at each ζ, an arrow half
 * way through each ζ, a dot where the path starts, and the Earth itself (the core's picture, at its size in the frame). Here light
 * means elapsed, as everywhere in the app: the path the Earth has run is lit, the rest engraved, and the cell it is in is lit, its row
 * and column digits too.
 *
 * Fractonica only, in either mode: the cell is written as the core writes octal (`frc_format_octal`), the sky's angles are the core's.
 */
object NuclideSkyRenderer {
    fun draw(sky: NuclideSky?, earth: Bitmap?, geometry: NuclideGeometry, ink: Ink) {
        drawFrame(sky?.cell, geometry, ink)
        if (sky == null || sky.path.size <= 1) return
        drawPath(sky, geometry, ink)
        drawEarth(sky, earth, geometry, ink)
    }

    /** The Earth's radius in the frame, design points: its true size. */
    fun earthRadius(sky: NuclideSky, geometry: NuclideGeometry): Float = geometry.skyLength(degrees = sky.angularRadius)

    /** `The Earth from the Moon · cell 45`: the subtitle while the path is shown. */
    fun subtitle(sky: NuclideSky?): String = if (sky == null) TITLE else "$TITLE · cell ${cellText(sky.cell)}"

    const val TITLE = "The Earth from the Moon"

    /** The cell as its two octal digits, row first (`45`). */
    fun cellText(cell: MoonCell): String = attempt { Fractonica.octal(cell.index.toLong(), digits = 2, grouped = false) } ?: ""

    /** `0` ... `7`: the digits of the rows and the columns. */
    private val digits: List<String> by lazy {
        List(MoonFrame.cells) { attempt { Fractonica.octal(it.toLong(), digits = 1, grouped = false) } ?: "" }
    }

    // The frame

    private fun drawFrame(cell: MoonCell?, g: NuclideGeometry, ink: Ink) {
        val palette = ink.palette
        val theme = ink.theme
        val frame = g.skyFrame
        val side = g.skyCell
        if (cell != null) {
            val square = Path().apply { addRect(g.skyCellRect(cell.column, cell.row)) }
            ink.fill(square, palette.lumenDim, opacity = 0.55f)
            ink.stroke(square, palette.lumenMid, 1.2f * g.unit)
        }
        val grid = Path()
        for (k in 1 until MoonFrame.cells) {
            val x = frame.left + k * side
            val y = frame.top + k * side
            grid.moveTo(x, frame.top)
            grid.lineTo(x, frame.bottom)
            grid.moveTo(frame.left, y)
            grid.lineTo(frame.right, y)
        }
        ink.stroke(grid, palette.etch2, theme.line.hairline)
        ink.stroke(Path().apply { addRect(frame) }, palette.etch3, theme.line.engraving)

        // The digits: columns under the frame, rows at its right.
        val size = if (g.layout == LayoutClass.Desktop) 11f else 9f
        digits.forEachIndexed { k, digit ->
            val along = (k + 0.5f) * side
            ink.text(
                digit, Offset(frame.left + along, g.columnDigitsY), theme.value(size, digits = if (k == cell?.column) palette.bone else palette.etch3),
                TextAnchor.Middle)
            ink.text(
                digit, Offset(g.rowDigitsX, frame.top + along + size * 0.36f),
                theme.value(size, digits = if (k == cell?.row) palette.bone else palette.etch3))
        }
    }

    // The path

    private fun drawPath(sky: NuclideSky, g: NuclideGeometry, ink: Ink) {
        val palette = ink.palette
        val points = sky.path.map(g::skyPoint)
        val last = points.size - 1
        val passed = sky.lastPassed
        val now = g.skyPoint(sky.now)

        // The path: what the Earth has run lit and ending at the Earth, the rest engraved and starting there.
        ink.stroke(polyline(listOf(now) + points.drop(passed + 1)), palette.etch3, max(1.1f * g.unit, 0.9f))
        ink.stroke(polyline(points.take(passed + 1) + now), palette.lumenMid, max(1.8f * g.unit, 1.3f), glow = ink.theme.glow.now * 0.5f)

        // A tick at each Helion, a longer one at each ζ, across the path.
        val short = Path()
        val long = Path()
        val shortRun = Path()
        val longRun = Path()
        val step = max(sky.pointsPerHelion, 1)
        val zeta = max(sky.pointsPerStep, step)
        for (k in step until last step step) {
            val isLong = k % zeta == 0
            val across = direction(points, at = k).across * ((if (isLong) 6 else 3) * g.unit)
            val path = if (k <= passed) (if (isLong) longRun else shortRun) else if (isLong) long else short
            path.moveTo(points[k].x - across.x, points[k].y - across.y)
            path.lineTo(points[k].x + across.x, points[k].y + across.y)
        }
        ink.stroke(short, palette.etch3, max(0.9f * g.unit, 0.7f))
        ink.stroke(long, palette.etch3, max(1.3f * g.unit, 1f))
        ink.stroke(shortRun, palette.lumenDim, max(0.9f * g.unit, 0.7f))
        ink.stroke(longRun, palette.lumenMid, max(1.3f * g.unit, 1f))

        // An arrow half way through each ζ, the way the Earth goes.
        for (k in zeta / 2 until last step zeta) {
            val along = direction(points, at = k)
            val back = points[k] - along * (5 * g.unit)
            val wide = along.across * (4 * g.unit)
            ink.stroke(
                polyline(listOf(back - wide, points[k] + along * (3 * g.unit), back + wide)), if (k <= passed) palette.lumenMid else palette.etch3,
                max(1.2f * g.unit, 0.9f))
        }

        // Where the path starts.
        ink.circle(points[0], 2.6f * g.unit, fill = palette.bone)
    }

    /** The unit vector along the path at point `at` (from its neighbours). */
    private fun direction(points: List<Offset>, at: Int): Offset {
        val along = points[minOf(at + 1, points.size - 1)] - points[max(at - 1, 0)]
        return along / max(hypot(along.x, along.y), 0.0001f)
    }

    /** The vector turned a quarter: across the path. */
    private val Offset.across: Offset get() = Offset(-y, x)

    // The Earth

    /**
     * The Earth where it is now, at its size in the frame: the core's picture ([GlobeRenderer]), or the point of now where there is none.
     */
    private fun drawEarth(sky: NuclideSky, image: Bitmap?, g: NuclideGeometry, ink: Ink) {
        val at = g.skyPoint(sky.now)
        if (image != null) GlobeRenderer.draw(image, center = at, radius = earthRadius(sky, g), ink = ink)
        else Marks.nowPoint(at, 3 * g.unit, ink = ink)
    }
}
