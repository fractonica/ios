package org.fractonica.clock

import androidx.compose.ui.geometry.Offset
import org.fractonica.clock.VectorA.a
import org.fractonica.clock.VectorA.clock
import org.fractonica.clock.VectorA.outside
import org.fractonica.clock.model.NuclideFigure
import org.fractonica.clock.model.Screen
import org.fractonica.clock.model.ShimCoreGaps
import org.fractonica.clock.model.readings.NuclideReading
import org.fractonica.clock.model.readings.NuclideSky
import org.fractonica.clock.screens.chrome.ChromePlaces
import org.fractonica.clock.screens.nuclide.NuclideFlower
import org.fractonica.clock.screens.nuclide.NuclideGeometry
import org.fractonica.clock.screens.nuclide.NuclideRenderer
import org.fractonica.clock.screens.nuclide.NuclideSkyRenderer
import org.fractonica.clock.screens.nuclide.NuclideSpeech
import org.fractonica.kit.Level
import org.fractonica.kit.Libration
import org.fractonica.kit.MoonFrame
import org.fractonica.look.LayoutClass
import org.fractonica.look.polar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.tan

/** NUCLIDE: the shape of the flower, where the stops and the Moon's frame stand, what is said, and picking a period or a figure. */
class NuclideScreenTests {
    private val both = listOf(NuclideGeometry.phone, NuclideGeometry.desktop)

    // What is written and said

    @Test
    fun theWordsAtVectorA() {
        val reading = NuclideReading.read(clock, at = a)
        assertEquals("13 Nuclides of a Delta · 7 ζ · 11 η · 36 ι", NuclideRenderer.subtitle(reading))
        assertEquals("ε 7 of 13, ζ 4 of 7, η 1 of 11, θ 8 of 9, ι 2 of 4, Clearing", NuclideSpeech.figure(reading))
        val sky = NuclideSky.read(clock, at = a)!!
        assertEquals("21", NuclideSkyRenderer.cellText(sky.cell))
        assertEquals("The Earth from the Moon · cell 21", NuclideSkyRenderer.subtitle(sky))
        assertEquals("The Earth from the Moon, cell 21, its path over the Nuclide", NuclideSpeech.sky(sky))
        // The glyph says the state it draws, and which way it goes.
        for (period in 0 until NuclideReading.periodCount) {
            val line = reading.periods[period]
            val state = reading.glyphState(period, states = 48)
            assertEquals("${line.letter} ${line.count} · ${state + 1} of 48", NuclideRenderer.caption(reading, period))
            val derivative = ShimCoreGaps.quinaryState(state, strokes = 2).derivative
            val way = if (derivative > 0) "rising" else if (derivative < 0) "falling" else "turning"
            assertEquals("${line.letter} ${line.count}, ${state + 1} of 48, $way", NuclideSpeech.glyph(reading, period))
        }
    }

    /** Nothing Earthly in either mode; and with nothing to read, nothing is said. */
    @Test
    fun theEdges() {
        assertEquals("", NuclideRenderer.subtitle(NuclideReading.empty))
        assertEquals("", NuclideRenderer.caption(NuclideReading.empty, period = 0))
        assertEquals("", NuclideSpeech.figure(NuclideReading.empty))
        assertEquals("", NuclideSpeech.glyph(NuclideReading.empty, period = 0))
        assertEquals("The Earth from the Moon", NuclideSpeech.sky(null))
        // Beyond the catalogue the screen stands at its end.
        assertEquals(NuclideReading.read(clock, at = clock.last), NuclideReading.read(clock, at = outside))
    }

    // The flower

    @Test
    fun theFlowersBinsAreEqual() {
        val flower = NuclideRenderer.flower
        assertEquals(13 to 36, flower.petals to flower.bins)
        assertEquals(1 / cos(PI / 13) + tan(PI / 13), flower.radius, 1e-12)
        assertEquals((11 downTo 1).toList(), (0 until 11).map { flower.cell(ofRegion = it) })
        for (cell in listOf(1, 6, 11)) {
            val whole = NuclideFlower.area(flower.part(cell, from = 0, to = 36))
            assertEquals(NuclideFlower.area(NuclideFlower.band(13, cell, from = 0.0, to = NuclideFlower.fullWay(13))), whole, 1e-12)
            for (bin in 0 until 36) {
                assertEquals("cell $cell bin $bin", whole / 36, NuclideFlower.area(flower.part(cell, from = bin, to = bin + 1)), whole * 1e-9)
            }
            // The ways rise from the anchor to the petal's tip, crossing the rim on the way.
            val ways = (0..36).map { flower.way(cell, bin = it) }
            assertEquals(ways.sorted(), ways)
            assertEquals(NuclideFlower.fullWay(13), ways.last(), 1e-12)
            assertTrue(ways.any { it < 1 } && ways.any { it > 1 })
        }
        // The regions together: every cell's whole area.
        val all = NuclideFlower.area(NuclideFlower.whole(13, first = 1, last = 11))
        assertEquals((1..11).sumOf { NuclideFlower.area(flower.part(it, from = 0, to = 36)) }, all, 1e-9)
    }

    @Test
    fun theRingOfStops() {
        val g = NuclideGeometry.phone
        // Stop 0 at the top, then clockwise.
        assertClose(g.center.x, g.stop(0, of = 13).x)
        assertClose(g.center.y - g.ring, g.stop(0, of = 13).y)
        assertTrue(g.stop(1, of = 13).x > g.center.x)
        // The flower turned to its anchor: the anchor point lands on the anchor's stop, at the flower's scale.
        val scale = g.flowerScale(NuclideRenderer.flower.radius)
        for (anchor in 0 until 13) {
            // What the canvas does to the flower's top, (0, −1), said at the centre.
            val turned = Math.toRadians(g.flowerTurn(anchor, of = 13) - 90.0).toFloat()
            assertAtMost(0.001f, g.center.polar(scale, turned).distance(g.stop(anchor, of = 13, distance = scale - g.ring)), "$anchor")
        }
        // Everything stays inside the design; on the phone above the sigils.
        for (geometry in both) {
            val isPhone = geometry.layout == LayoutClass.Phone
            val size = geometry.layout.designSize
            val reach = geometry.ring + geometry.numeralDistance + 4 * geometry.numeralUnit
            assertLess(geometry.center.x - reach, if (isPhone) 0f else 88f)
            assertLess(size.width, geometry.center.x + reach)
            assertLess(geometry.center.y - reach, geometry.titleY + 14)
            assertLess(if (isPhone) 760f else size.height, geometry.rowFrame(NuclideReading.periodCount).bottom)
        }
    }

    // The other figure: the Earth's path in the Moon's frame

    /**
     * The frame as the Moon's sky is drawn (SPEC §19.1): lunar north up, the Moon's east on the left; a cell's square holds the points
     * of that cell, and the Earth at A is drawn inside its own.
     */
    @Test
    fun theFrameOnTheScreen() {
        val sky = NuclideSky.read(clock, at = a)!!
        for (g in both) {
            val frame = g.skyFrame
            assertEquals(g.center, g.skyPoint(Libration(l = 0f, b = 0f)))
            assertAtMost(0.001f, g.skyPoint(Libration(l = MoonFrame.half, b = MoonFrame.half)).distance(frame.topLeft))
            assertEquals(frame.topLeft, g.skyCellRect(column = 0, row = 0).topLeft)
            assertClose(frame.right, g.skyCellRect(column = 7, row = 7).right)
            assertTrue(g.skyCellRect(sky.cell.column, sky.cell.row).contains(g.skyPoint(sky.now)))
            // The Earth at its size is smaller than a cell; the frame and its digits stay inside the flower's frame.
            assertLess(g.skyCell, 2 * NuclideSkyRenderer.earthRadius(sky, g))
            assertTrue(g.flowerFrame.holds(frame))
            assertLess(g.flowerFrame.bottom, g.columnDigitsY)
            assertLess(g.flowerFrame.right, g.rowDigitsX + 10)
            // Clear of the reading's tappable lines and of the glyph.
            for (line in 0 until NuclideReading.periodCount) assertFalse("${g.layout} line $line", g.flowerFrame.overlaps(g.rowFrame(line)))
            assertFalse("${g.layout}", g.flowerFrame.overlaps(g.glyphFrame))
            assertTrue(g.glyphFrame.contains(Offset(g.glyphTop.x, g.captionY)))
        }
    }

    // The model

    @Test
    fun pickingThePeriod() {
        val model = launched("--t", VECTOR_A, "--screen", "nuclide", "--layout", "phone")
        assertEquals(Screen.Nuclide, model.screen)
        assertEquals(0, model.nuclidePeriod)
        model.step(1)
        assertEquals(1, model.nuclidePeriod)
        model.step(10)
        assertEquals(4, model.nuclidePeriod)
        model.step(-10)
        assertEquals(0, model.nuclidePeriod)
        // The focus and the rung of interest stay where they were.
        assertEquals(Level.helion, model.focus)
        assertEquals(Level.helion, model.lensLevel)
        // NUCLIDE is one of CLOCK's five: it has no sigil in the row, and lights CLOCK's.
        val places = ChromePlaces(LayoutClass.Phone)
        assertFalse(Screen.Nuclide in places.sigils)
        assertTrue(places.isLit(Screen.Clock, active = Screen.Nuclide))
    }

    /** A tap on the figure turns to the other one; a launch can pin it. */
    @Test
    fun turningTheFigure() {
        val model = launched("--t", VECTOR_A)
        assertEquals(NuclideFigure.Flower, model.nuclideFigure)
        model.toggleNuclideFigure()
        assertEquals(NuclideFigure.Earth, model.nuclideFigure)
        model.toggleNuclideFigure()
        assertEquals(NuclideFigure.Flower, model.nuclideFigure)
        assertEquals(NuclideFigure.Earth, launched("--t", VECTOR_A, "--figure", "earth").nuclideFigure)
        assertEquals("Shows the Earth's path seen from the Moon", NuclideSpeech.figureHint(NuclideFigure.Flower))
        assertEquals("Shows the flower", NuclideSpeech.figureHint(NuclideFigure.Earth))
    }
}
