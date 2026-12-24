package org.fractonica.kit

import kotlin.math.abs
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SPEC.md §18.4 (the Octant) and §19.3 (the Earth from the Moon), typed in literally and read through the kit, and the kit's
 * raster wrappers.
 */
class SpecOctantMoonVectorTests {
    /** A value of fifteen octal digits as SPEC prints it. */
    private fun octal(text: String): Long = text.toLong(radix = 8)

    // §18 Octant

    @Test
    fun octantAtVectorA() {
        val octant = clock.octant(at = Vector.a)
        assertEquals(413, octant.index)
        assertEquals(octal("144520400136437"), octant.value)
        assertEquals(octal("142020545373020"), octant.slip)
        assertEquals(6_736_749_917_712, octant.slip)
        assertEquals(1_785_253_922_605_733, octant.start.microseconds)
        assertEquals(1_816_825_636_949_049L, octant.end!!.microseconds)
        // Digit 1 counts eighths of the Octant, digit 15 the υ cycles.
        assertEquals(listOf(1, 4, 4, 5, 2, 0, 4, 0, 0, 1, 3, 6, 4, 3, 7), (1..15).map(octant::digit))
        assertEquals(0, octant.digit(0))
        assertEquals(0, octant.digit(16))
        assertEquals(1, Octant.digit(1, of = octant.slip))
    }

    @Test
    fun octantAtVectorBAndTheEdges() {
        val b = clock.octant(at = Vector.b)
        assertEquals(386, b.index)
        assertEquals(octal("340705012465125"), b.value)
        assertEquals(6_295_521_295_900, b.slip)
        assertEquals(932_817_613_829_541, b.start.microseconds)

        val first = clock.octant(at = clock.first)
        assertEquals(0, first.index)
        assertEquals(0, first.value)
        assertEquals(0, first.slip)
        assertEquals(-11_222_224_035_096_129, first.end!!.microseconds)

        // The catalogue ends inside the 1244th Octant: it has no end.
        val last = clock.octant(at = clock.last)
        assertEquals(1243, last.index)
        assertEquals(octal("373123315521142"), last.value)
        assertNull(last.end)

        val byIndex = clock.octant(index = 413)
        assertEquals(0, byIndex.value)
        assertEquals(1_785_253_922_605_733, byIndex.start.microseconds)
        assertRefused<FractonicaException> { clock.octant(index = 1244) }
        assertRefused<FractonicaException> { clock.octant(at = clock.first.advanced(byMicroseconds = -1)) }

        assertEquals(19, Octant.level.index)
        assertEquals(15, Octant.digitCount)
        assertEquals(45, Octant.bits)
        assertEquals(31_556_925_216_000, Octant.yearMicroseconds)
    }

    /** SPEC §18.2: fifteen digits in fives of three, U+202F between them. */
    @Test
    fun octalText() {
        val value = octal("302421515004700")
        assertEquals("302\u202F421\u202F515\u202F004\u202F700", Fractonica.octal(value, digits = 15))
        assertEquals("302421515004700", Fractonica.octal(value, digits = 15, grouped = false))
        assertEquals("144\u202F520", Fractonica.octal(octal("144520"), digits = 6))
        assertEquals("005", Fractonica.octal(5, digits = 3))
        assertEquals("\u221210", Fractonica.octal(-8, digits = 1, grouped = false))
        assertRefused<FractonicaException> { Fractonica.octal(1, digits = 0) }
        assertRefused<FractonicaException> { Fractonica.octal(1, digits = 23) }
    }

    // §19 The Earth from the Moon

    @Test
    fun librationVectors() {
        class Case(val instant: Instant, val l: Float, val b: Float, val cell: String)

        val cases = listOf(
            Case(clock.first, -4.0329f, -1.8020f, "45"),
            Case(Vector.b, 5.5654f, -6.7730f, "71"),
            Case(Vector.a, 4.7408f, 2.2964f, "21"),
            Case(Vector.c, -2.3293f, -4.2179f, "65"),
        )
        for (case in cases) {
            val instant = case.instant
            val view = MoonView(at = instant)
            assertEquals("$instant", case.l, view.libration.l, 0.01f)
            assertEquals("$instant", case.b, view.libration.b, 0.01f)
            assertEquals("$instant", case.cell.toInt(radix = 8), view.cell)
            assertEquals(8 * view.row + view.column, view.cell)
            assertEquals(instant, view.instant)
        }
    }

    @Test
    fun viewRange() {
        // After 3000-01-01 the model has no Delta T (SPEC §19.2): 3000-01-02.
        assertRefused<FractonicaException> { MoonView(at = Instant.ofUnixSeconds(32_503_766_400)!!) }
        assertRefused<FractonicaException> { MoonView(at = Vector.a, siteLatitude = 91f) }
    }

    /**
     * A picture is inks: the disc in the middle, space in the corners, the limb between; a band is exactly those rows of the
     * whole picture.
     */
    @Test
    fun earthRaster() {
        val view = MoonView(at = Vector.a)
        val side = 112
        val style = EarthStyle(draw = EarthDraw.land + EarthDraw.night + EarthDraw.shadow + EarthDraw.limb, radius = side.toFloat() / 2.24f, line = 2)
        val whole = view.rasterEarth(width = side, height = side, style = style)
        assertEquals(side * side, whole.size)
        assertEquals(EarthInk.space, whole[0].toInt())
        assertNotEquals(0, whole[(side / 2) * side + side / 2].toInt() and EarthInk.earth)
        assertTrue(EarthInk.limb.toByte() in whole)
        assertTrue(whole.all { it.toInt() < EarthInk.count })

        val band = view.rasterEarth(width = side, height = side, rows = 40 until 60, style = style)
        assertArrayEquals(whole.copyOfRange(40 * side, 60 * side), band)

        assertRefused<FractonicaException> { view.rasterEarth(width = side, height = side, rows = 100 until 120, style = style) }
        assertRefused<FractonicaException> { view.rasterEarth(width = 0, height = side, style = style) }
    }

    /**
     * The mirror pair: each disc fills one square half of a picture twice as tall as it is wide when its radius is the width
     * over 2.24; each disc is symmetric about the middle line.
     */
    @Test
    fun mirrorRaster() {
        val view = MoonView(at = Vector.a)
        val side = 112
        val style = EarthStyle(draw = EarthDraw.land + EarthDraw.night + EarthDraw.limb, radius = side.toFloat() / 2.24f)
        val pair = view.rasterMirror(width = side, height = 2 * side, style = style)
        val upper = view.rasterMirror(width = side, height = 2 * side, rows = 0 until side, style = style)
        val lower = view.rasterMirror(width = side, height = 2 * side, rows = side until 2 * side, style = style)
        assertArrayEquals(pair, upper + lower)
        for (half in listOf(upper, lower)) {
            assertNotEquals(0, half[(side / 2) * side + side / 2].toInt() and EarthInk.earth)
            assertEquals(EarthInk.space, half[0].toInt())
            for (row in 0 until side step 7) {
                for (column in 0 until side / 2) {
                    assertEquals(half[row * side + side - 1 - column], half[row * side + column])
                }
            }
        }
        // The middle line comes only with the axis (fractonica.h, frc_raster_mirror).
        assertFalse(EarthInk.mirror.toByte() in pair)
        val axis = style.copy(draw = style.draw + EarthDraw.axis)
        assertTrue(EarthInk.mirror.toByte() in view.rasterMirror(width = side, height = 2 * side, style = axis))
    }

    /** SPEC §19.1: the frame's measures, and the cell of a libration is the view's. */
    @Test
    fun frameAndCells() {
        assertEquals(8, MoonFrame.cells)
        assertEquals(8.25f, MoonFrame.half)
        assertEquals(2.0625f, MoonFrame.cellDegrees)
        for (instant in listOf(clock.first, Vector.a, Vector.b, Vector.c)) {
            val view = MoonView(at = instant)
            val cell = view.point.cell
            assertEquals("$instant", MoonCell(column = view.column, row = view.row, index = view.cell), cell)
        }
        // Outside the frame: the nearest edge cell (row 0 north, column 0 east).
        assertEquals(MoonCell(column = 0, row = 0, index = 0), Libration(l = 20f, b = 20f).cell)
        assertEquals(MoonCell(column = 7, row = 7, index = 63), Libration(l = -20f, b = -20f).cell)
    }

    /** A Nuclide's path (`frc_moon_path`): 309 points, 4 a Helion, from the view at its start to the view at its end. */
    @Test
    fun nuclidePath() {
        val nuclide = clock.cycle(Level.nuclide, at = Vector.a)
        val path = MoonView.path(from = nuclide.start, to = nuclide.end, steps = 308)
        assertEquals(309, path.size)
        for ((point, instant) in listOf(path[0] to nuclide.start, path[308] to nuclide.end)) {
            val view = MoonView(at = instant)
            assertEquals(view.libration.l, point.l, 1e-4f)
            assertEquals(view.libration.b, point.b, 1e-4f)
        }
        assertTrue(path.all { abs(it.l) <= MoonFrame.half && abs(it.b) <= MoonFrame.half })
        assertRefused<FractonicaException> { MoonView.path(from = nuclide.start, to = nuclide.end, steps = 0) }
        assertRefused<FractonicaException> { MoonView.path(from = nuclide.start, to = nuclide.end, steps = 70_000) }
        assertRefused<FractonicaException> { MoonView.path(from = nuclide.end, to = nuclide.start, steps = 8) }
    }
}
