package org.fractonica.clock

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.ShimCoreGaps
import org.fractonica.clock.model.StampField
import org.fractonica.clock.model.readings.LadderReading
import org.fractonica.clock.model.readings.LensReading
import org.fractonica.clock.model.readings.NuclideReading
import org.fractonica.clock.model.readings.NuclideSky
import org.fractonica.clock.model.readings.SequenceReading
import org.fractonica.clock.model.readings.StampGhosts
import org.fractonica.clock.model.readings.WaveEarth
import org.fractonica.clock.model.readings.WaveReading
import org.fractonica.clock.screens.ladder.LadderGeometry
import org.fractonica.clock.screens.ladder.LadderRenderer
import org.fractonica.clock.screens.ladder.LadderRungs
import org.fractonica.clock.screens.lens.LensLayout
import org.fractonica.clock.screens.lens.LensRenderer
import org.fractonica.clock.screens.nuclide.NuclideFlower
import org.fractonica.clock.screens.nuclide.NuclideGeometry
import org.fractonica.clock.screens.nuclide.NuclideRenderer
import org.fractonica.clock.screens.sequence.SequenceGeometry
import org.fractonica.clock.screens.sequence.SequenceRenderer
import org.fractonica.clock.screens.standby.SaverRenderer
import org.fractonica.clock.screens.wave.WaveLayout
import org.fractonica.clock.screens.wave.WaveListRenderer
import org.fractonica.clock.screens.wave.WaveRenderer
import org.fractonica.clock.screens.wave.WaveStampRenderer
import org.fractonica.clock.screens.wave.WaveSunRenderer
import org.fractonica.clock.standby.SaverVariant
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.look.Ink
import org.fractonica.look.LayoutClass
import org.fractonica.look.Theme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.max
import org.fractonica.kit.Unit as ClockUnit

/** What needs the system's own graphics: the outlines of the glyphs and of the flower, and that every one of CLOCK's five screens draws. */
class ClockDrawingTests {
    private val clock = Catalogue.saros141
    private val a = Instant.ofUnixSeconds(1_791_460_800L)!!
    private val outside = Instant.ofUnixSeconds(40_000_000_000L)!!
    private val utc = ZoneId.of("UTC")

    // Outlines

    /** The points of a path's outline, a thousandth of a unit true. */
    private fun outline(path: Path): List<Offset> =
        path.asAndroidPath().approximate(0.001f).toList().chunked(3) { (_, x, y) -> Offset(x, y) }

    /** The box round what is drawn (a path's own bounds are those of its control points). */
    private fun box(path: Path): Rect = outline(path).let { points ->
        Rect(points.minOf { it.x }, points.minOf { it.y }, points.maxOf { it.x }, points.maxOf { it.y })
    }

    private fun strokes(value: Int) = ShimCoreGaps.quinaryOutline(value, dotted = false, strokes = 2).strokes

    private fun assertBox(left: Float, top: Float, width: Float, height: Float, value: Int) {
        val box = box(strokes(value))
        val off = listOf(box.left - left, box.top - top, box.width - width, box.height - height).maxOf(::abs)
        assertTrue("$value: $box", off < 0.01f)
    }

    @Test
    fun quinaryOutlines() {
        val measure = ShimCoreGaps.QuinaryMeasure
        // 0: the stem with a bar across it 0.75 in from each end.
        assertBox(-1f, 0f, 2f, 5f, value = 0)
        // 12 = 2 2: both arcs on the left (plus), each bulging into the glyph.
        assertBox(-2f, 0f, 2f, 5f, value = 12)
        assertBox(0f, 0f, 2f, 5f, value = -12)
        // 1 = 1 0: the top arc bulges out, so its end is drawn in by its radius and its crown is level with the top.
        assertBox(-2f, 0f, 3f, 5f, value = 1)
        // 5 = 0 1: the bottom arc bulges out, down to the bottom.
        assertBox(-2f, 0f, 3f, 5f, value = 5)
        // Every two-stroke state fits the box, and no two values look alike.
        val outlines = (-12..12).map { outline(strokes(it)) }
        val bounds = measure.bounds2.inflate(0.01f)
        for (value in -12..12) {
            val inked = box(strokes(value)).inflate(measure.ink / 2)
            assertTrue("$value: $inked", bounds.contains(inked.topLeft) && inked.right <= bounds.right && inked.bottom <= bounds.bottom)
        }
        assertEquals(25, outlines.distinct().size)
        // The falling half's dot, above the stem.
        val dot = box(ShimCoreGaps.quinaryOutline(3, dotted = true, strokes = 2).dot)
        assertEquals(measure.dotY, dot.center.y, 0.01f)
        assertEquals(2 * measure.dotRadius, dot.width, 0.01f)
        assertTrue(ShimCoreGaps.quinaryOutline(3, dotted = false, strokes = 2).dot.isEmpty)
        assertEquals(measure.dotY - measure.dotRadius, measure.bounds2.top, 0.0001f)
        assertEquals(measure.stem + measure.ink / 2, measure.bounds2.bottom, 0.0001f)
    }

    /** The flower as a path: its petals reach the circle its radius says, and a bin's shape is as large as its arcs say. */
    @Test
    fun theFlowersPaths() {
        val flower = NuclideRenderer.flower
        val center = Offset(100f, 200f)
        val petals = NuclideFlower.path((1..11).mapNotNull { NuclideFlower.petal(13, it) }, closed = false, at = center, scale = 50f)
        val reach = outline(petals).maxOf { (it - center).getDistance() }
        assertEquals(flower.radius * 50, reach.toDouble(), 0.05)
        for (cell in listOf(1, 6, 11)) for ((from, to) in listOf(0 to 36, 0 to 7, 20 to 21, 35 to 36)) {
            val arcs = flower.part(cell, from, to)
            val points = outline(NuclideFlower.path(arcs, closed = true, at = Offset.Zero, scale = 100f))
            val area = abs(points.indices.sumOf { i ->
                val next = points[(i + 1) % points.size]
                (points[i].x.toDouble() * next.y - next.x.toDouble() * points[i].y) / 2
            })
            val said = NuclideFlower.area(arcs) * 10_000
            assertEquals("cell $cell bins $from..<$to", said, area, max(said * 0.01, 0.5))
        }
    }

    // Every screen draws

    /** A picture of the design at one pixel a point, and how many of its pixels were touched. */
    private fun inked(layout: LayoutClass, draw: (Ink) -> Unit): Int {
        val width = layout.designSize.width.toInt()
        val height = layout.designSize.height.toInt()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        draw(Ink(Canvas(bitmap), Theme.astrolabe, layout, pixelsPerPoint = 1f, pixelOrigin = Offset.Zero))
        val pixels = IntArray(width * height).also { bitmap.getPixels(it, 0, width, 0, 0, width, height) }
        bitmap.recycle()
        return pixels.count { it != 0 }
    }

    private fun forEach(body: (LayoutClass, Instant, Float) -> Unit) {
        for (layout in LayoutClass.entries) for (instant in listOf(a, clock.first, clock.last, outside)) for (earth in listOf(0f, 0.5f, 1f)) {
            body(layout, instant, earth)
        }
    }

    @Test
    fun everyRungOfTheLadderAndTheLensIsDrawn() = forEach { layout, instant, earth ->
        val rungs = LadderRungs(LadderReading.interval(clock, at = instant))
        // Every rung at A; elsewhere the ends, the Helion, the first rungs without a ring and visible light.
        for (level in if (instant == a) Level.all else listOf(0, 6, 12, 13, 14, 29, 62).map { Level.of(it)!! }) {
            val ladder = inked(layout) { LadderRenderer.draw(rungs, LadderGeometry.standard(layout), level.index + 0.3, earth, ink = it) }
            assertTrue("$layout $level $earth", ladder > 1000)
            val reading = LensReading.read(clock, at = instant, level = level, zone = if (earth > 0) utc else null)
            assertTrue("$layout $level $earth", inked(layout) { LensRenderer.draw(reading, LensLayout.standard(layout), null, earth, ink = it) } > 1000)
        }
    }

    /** Each face of the screen saver, in both shapes: something is drawn, and all of it within the box that places it. */
    @Test
    fun theFacesOfTheScreenSaverStayInTheirBoxes() {
        val side = 1_600
        for (variant in SaverVariant.entries) for (wide in listOf(false, true)) for (instant in listOf(a, outside)) {
            val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            val layout = SaverRenderer.layout(wide)
            val canvas = Canvas(bitmap).apply { translate(side / 2f, side / 2f) }
            val ink = Ink(canvas, Theme.astrolabe, layout, pixelsPerPoint = 1f, pixelOrigin = Offset(side / 2f, side / 2f))
            SaverRenderer.draw(variant, clock, instant, utc, wide, globe = null, second = null, ink = ink)
            val pixels = IntArray(side * side).also { bitmap.getPixels(it, 0, side, 0, 0, side, side) }
            bitmap.recycle()
            val touched = pixels.indices.filter { pixels[it] ushr 24 > 40 }
            // The mirrored Earth is a picture handed in; outside the catalogue nothing stands between its discs.
            if (variant != SaverVariant.Earths || instant != outside) assertTrue("$variant $wide", touched.size > 60)
            if (touched.isEmpty()) continue
            val size = SaverRenderer.size(variant, wide)
            val across = touched.maxOf { abs(it % side - side / 2) }
            val down = touched.maxOf { abs(it / side - side / 2) }
            assertTrue("$variant $wide: $across, $down of $size", across <= size.width / 2 + 3 && down <= size.height / 2 + 3)
        }
    }

    @Test
    fun theSequenceAndTheNuclideAreDrawn() = forEach { layout, instant, earth ->
        val names = SequenceReading.read(clock, at = instant)
        for (place in listOf(-1.0, 0.4, 33.0, 76.0)) {
            assertTrue(inked(layout) { SequenceRenderer.draw(names, SequenceGeometry.standard(layout), place, earth, utc, ink = it) } > 1000)
        }
        val reading = NuclideReading.read(clock, at = instant)
        val sky = NuclideSky.read(clock, at = instant)
        for (period in 0 until NuclideReading.periodCount) {
            val drawn = inked(layout) { NuclideRenderer.draw(reading, period, NuclideGeometry.standard(layout), figure = earth, sky, earth = null, ink = it) }
            assertTrue("$layout $period", drawn > 1000)
        }
    }

    @Test
    fun theWaveIsDrawnForEveryFocus() = forEach { layout, instant, earth ->
        val places = WaveLayout.standard(layout)
        val field = StampField.Unit(ClockUnit.Preon)
        for (index in AppModel.focusRange) {
            val reading = WaveReading.read(clock, at = instant, focus = Level.of(index)!!, reach = places.reach, depth = places.depth)
            val lines = if (earth > 0) WaveEarth.read(reading, clock, at = instant, zone = utc) else null
            val ghosts = StampGhosts.read(clock, at = instant, field = field, zone = null)
            val drawn = inked(layout) { ink ->
                WaveStampRenderer.draw(reading, places, field, ghosts, WaveStampRenderer.Pull(field, 9f), lines?.fields, earth, ink)
                WaveSunRenderer.draw(reading.live?.sun, places, places.sunY + places.shift(earth), 3.0..4.5, lines?.sunQuarters, earth, ink)
                WaveRenderer.draw(reading, places, places.waveY + places.shift(earth), lines?.waveQuarters, earth, present = 0.4, ink = ink)
                WaveListRenderer.draw(reading.live?.upcoming.orEmpty(), places, lines?.upcoming, earth, ink)
            }
            assertTrue("$layout focus $index", drawn > 1000)
        }
    }

    /** Nothing of the wave is drawn outside the window it is seen through: the desktop's rail stays clear. */
    @Test
    fun theWaveStaysInItsWindow() {
        val places = WaveLayout.desktop
        val size = places.layout.designSize
        val bitmap = Bitmap.createBitmap(size.width.toInt(), size.height.toInt(), Bitmap.Config.ARGB_8888)
        val reading = WaveReading.read(clock, at = a, focus = Level.helion, reach = places.reach, depth = places.depth)
        // As in a window wider than the design, where the edge fades.
        val ink = Ink(Canvas(bitmap), Theme.astrolabe, places.layout, pixelsPerPoint = 1f, pixelOrigin = Offset(40f, 0f))
        WaveRenderer.draw(reading, places, places.waveY, quarterTimes = null, earth = 0f, present = null, ink = ink)
        for (y in 0 until bitmap.height) assertFalse("$y", (0 until places.waveLeft.toInt()).any { bitmap.getPixel(it, y) != 0 })
        assertTrue(bitmap.getPixel(places.waveLeft.toInt() + 1, places.waveY.toInt()) != 0)
        fun alpha(x: Int) = bitmap.getPixel(x, places.waveY.toInt()) ushr 24
        assertTrue("dying away at the right: ${alpha(bitmap.width - 1)}", alpha(bitmap.width - 1) * 10 < alpha(bitmap.width - 30))
    }
}
