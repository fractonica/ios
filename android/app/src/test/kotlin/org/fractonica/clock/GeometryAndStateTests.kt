package org.fractonica.clock

import org.fractonica.clock.design.InstrumentMetrics
import org.fractonica.clock.drawing.NestRenderer
import org.fractonica.clock.drawing.fullCircle
import org.fractonica.clock.drawing.offset
import org.fractonica.clock.instrument.InstrumentGeometry
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.ClockSchedule
import org.fractonica.clock.model.DisplayMode
import org.fractonica.clock.model.LaunchArguments
import org.fractonica.clock.model.Screen
import org.fractonica.clock.model.readings.InstrumentReading
import org.fractonica.kit.Arc
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.look.LayoutClass
import org.fractonica.look.Theme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where the rings are, what a launch pins, and the rules of the model. */
class GeometryAndStateTests {
    private val clock = Catalogue.saros141

    /** How far from `metrics.center` anything of a nest's layers reaches, in every direction: its arcs, walked in small steps. */
    private fun reach(nest: NestRenderer.Nest, metrics: InstrumentMetrics): Float = nest.layers.maxOf { layer ->
        layer.toCome.parts.maxOf { part ->
            (0..24).maxOf { step -> part.arc.offset(part.from + (part.to - part.from) * step / 24).distance(metrics.center) }
        }
    }

    private fun nest(metrics: InstrumentMetrics, geometry: InstrumentGeometry, reading: InstrumentReading? = null) = NestRenderer.build(
        Arc.fullCircle(metrics.center, geometry.heroRadius), geometry.focus, reading?.live?.nested, metrics.nestDepth)

    /** The design's orrery (DESIGN.md §5), which NOW does not draw: the machinery stays, behind `showsOrrery` (`withOrrery`). */
    @Test
    fun phoneRingRadiiOfTheDesign() {
        // DESIGN.md §5: ζ 139.7, ☉ 149.2, ε 160.3, δ 166.8, γ 173.3, β 179.8, α 186.3.
        val geometry = InstrumentGeometry(InstrumentMetrics.phone.withOrrery, Level.helion)
        for ((level, radius) in mapOf(5 to 139.7f, 4 to 160.3f, 3 to 166.8f, 2 to 173.3f, 1 to 179.8f, 0 to 186.3f)) {
            assertClose(radius, geometry.ringRadii.getValue(level), 0.06f, "level $level")
        }
        assertClose(149.2f, geometry.sunRadius!!, 0.06f)
        assertClose(186.3f, geometry.outerRadius, 0.06f)
        assertEquals(4, geometry.ring(161f)?.index)
        assertNull(geometry.ring(80f))
    }

    @Test
    fun ringsAlwaysFit() {
        for (metrics in listOf(InstrumentMetrics.phone.withOrrery, InstrumentMetrics.desktop.withOrrery)) for (index in AppModel.focusRange) {
            val geometry = InstrumentGeometry(metrics, level(index))
            assertAtMost(metrics.maxOuterRadius + 0.01f, geometry.outerRadius, "focus $index")
            assertEquals(index, geometry.ringRadii.size)
            assertEquals(index >= 6, geometry.sunRadius != null)
        }
    }

    @Test
    fun nestIsBuiltForEveryFocus() {
        for (metrics in listOf(InstrumentMetrics.phone, InstrumentMetrics.desktop)) for (index in AppModel.focusRange) {
            val focus = level(index)
            val geometry = InstrumentGeometry(metrics, focus)
            val nest = nest(metrics, geometry, InstrumentReading.read(clock, vectorA, focus, metrics.nestDepth))
            assertTrue("focus $index", nest.layers.isNotEmpty())
            // The point of now is on the hero's arcs: between the bezel and the first counter ring.
            val distance = nest.nowPoint!!.distance(metrics.center)
            assertTrue("focus $index", distance > geometry.bezelRadius && distance < geometry.firstRingRadius)
            // Engraved: no point of now, nothing on the lit paths.
            val engraved = nest(metrics, geometry)
            assertNull(engraved.nowPoint)
            assertTrue(engraved.layers.all { it.elapsed.isEmpty && it.pathElapsed.isEmpty })
        }
    }

    /**
     * The hero's arcs, with everything nested on them, never reach the counter rings: a level of few children moves the first
     * ring out, and where there is no room for that the hero ring itself is smaller.
     */
    @Test
    fun heroStaysInsideTheCounterRings() {
        for (metrics in listOf(InstrumentMetrics.phone.withOrrery, InstrumentMetrics.desktop.withOrrery)) for (index in AppModel.focusRange) {
            val geometry = InstrumentGeometry(metrics, level(index))
            assertAtMost(metrics.radius, geometry.heroRadius, "focus $index")
            assertAtLeast(metrics.radius * 0.85f, geometry.heroRadius, "focus $index")
            assertLess(geometry.firstRingRadius, reach(nest(metrics, geometry), metrics), "focus $index")
            assertLess(geometry.heroRadius, geometry.bezelRadius, "focus $index")
        }
        // The Helion is as designed: R 102, the first ring at 1.37 R.
        val helion = InstrumentGeometry(InstrumentMetrics.phone.withOrrery, Level.helion)
        assertEquals(102f, helion.heroRadius)
        assertClose(139.74f, helion.firstRingRadius, 0.01f)
        assertClose(72.42f, helion.bezelRadius, 0.01f)
    }

    /**
     * NOW without the orrery: no rings, and the hero, with everything nested on it, as large as reaches the design's outermost
     * ring (less its margin) at every focus, its bezel inside it.
     */
    @Test
    fun nowsHeroFillsTheOrrerysRoom() {
        for (metrics in listOf(InstrumentMetrics.phone, InstrumentMetrics.desktop)) {
            assertFalse(metrics.showsOrrery)
            assertFalse(metrics.showsWords)
            for (index in AppModel.focusRange) {
                val geometry = InstrumentGeometry(metrics, level(index))
                assertTrue("focus $index", geometry.ringRadii.isEmpty())
                assertNull("focus $index", geometry.sunRadius)
                assertNull(geometry.ring(geometry.outerRadius - 1))
                // Larger than it was inside the rings at every focus.
                val ringed = InstrumentGeometry(metrics.withOrrery, level(index))
                assertLess(geometry.heroRadius, ringed.heroRadius, "focus $index")
                assertLess(geometry.earthRadius, ringed.earthRadius, "focus $index")
                assertClose(metrics.maxOuterRadius - metrics.radius * 0.03f, geometry.outerRadius, 0.01f)
                assertAtMost(metrics.maxOuterRadius, reach(nest(metrics, geometry), metrics), "focus $index")
                assertLess(geometry.heroRadius, geometry.bezelRadius, "focus $index")
            }
        }
        // The Helion on the phone: R about 149 (was 102), the bezel at 0.71 R.
        val helion = InstrumentGeometry(InstrumentMetrics.phone, Level.helion)
        assertAtLeast(140f, helion.heroRadius)
        assertClose(helion.heroRadius * 0.71f, helion.bezelRadius, 0.01f)
    }

    /** The Earth fills the bezel on NOW, clear of the threshold ticks; under the name (the design's instrument) it is inside it, under the name. */
    @Test
    fun theEarthFitsTheCentre() {
        for (layout in LayoutClass.entries) for (index in AppModel.focusRange) {
            val metrics = InstrumentMetrics.standard(layout)
            val geometry = InstrumentGeometry(metrics, level(index))
            assertEquals(metrics.center, geometry.centrePoint)
            assertLess(geometry.bezelRadius - metrics.thresholdTickLength, geometry.earthRadius, "$layout $index")
            assertAtLeast(geometry.bezelRadius * 0.8f - metrics.thresholdTickLength, geometry.earthRadius, "$layout $index")
            val named = InstrumentGeometry(metrics.withOrrery, level(index))
            val offset = named.centrePoint.y - metrics.center.y
            assertLess(named.bezelRadius, named.earthRadius + offset, "$layout $index")
            // The name's baseline (5.05 units above the centre) is above the disc.
            assertLess(named.glyphUnit * 5.05f, named.earthRadius - offset, "$layout $index")
        }
        // Larger than the 37 points of the glyph it replaced on the phone.
        assertAtLeast(80f, InstrumentGeometry(InstrumentMetrics.phone, Level.helion).earthRadius)
    }

    @Test
    fun launchArguments() {
        val arguments = LaunchArguments.parse(
            "--t 1791460800 --mode earth --screen lens --focus 9 --theme basalt --layout desktop --zone UTC --unknown yes --mode")
        assertEquals(vectorA, arguments.frozenInstant)
        assertEquals(DisplayMode.Earth, arguments.mode)
        assertEquals(Screen.Lens, arguments.screen)
        assertEquals(9, arguments.focus?.index)
        assertEquals("basalt", arguments.themeName)
        assertEquals(LayoutClass.Desktop, arguments.layout)
        assertEquals("UTC", arguments.timeZone?.id)
        assertTrue(arguments.pinsState)
        assertFalse(LaunchArguments.parse(null).pinsState)
        assertFalse(LaunchArguments.parse("  ").pinsState)
        // A focus beyond the focusable levels is brought back to them; a value that is not one of a name's is none.
        assertEquals(13, LaunchArguments.parse("--focus 40").focus?.index)
        assertNull(LaunchArguments.parse("--zone Nowhere/None").timeZone)
        assertEquals(LaunchArguments(boards = "demo"), LaunchArguments.parse("--boards DEMO --live yes --journal none"))
        assertEquals("basalt", Theme.named("basalt").name)
        assertEquals("astrolabe", Theme.named(null).name)
    }

    @Test
    fun modelRules() {
        val model = launched("--t", VECTOR_A)
        assertTrue(model.isTimeFrozen)
        assertTrue(model.isAtNow)
        assertEquals(Level.helion, model.focus)
        model.stepFocus(20)
        assertEquals(13, model.focus.index)
        model.stepFocus(-40)
        assertEquals(Level.alpha, model.focus)
        // Time travel clamps to the catalogue.
        model.scrub(to = Instant.ofUnixSeconds(40_000_000_000)!!)
        assertEquals(model.clock.last, model.cursor)
        assertFalse(model.isAtNow)
        model.returnToNow()
        assertEquals(vectorA, model.instant)
        model.openLens(on = level(29))
        assertEquals(Screen.Lens, model.screen)
        assertEquals(29, model.lensLevel.index)
        assertEquals(Level.alpha, model.focus)
    }

    /** What the keyboard, the limb and the lens step, each on its own screen; the instrument follows the lens where it can. */
    @Test
    fun eachScreenStepsItsOwn() {
        val model = launched("--t", VECTOR_A)
        model.step(1)
        assertEquals(7 to 7, model.focus.index to model.lensLevel.index)
        model.screen = Screen.Ladder
        model.step(9)
        assertEquals("the ladder turns the rung alone", 7 to 16, model.focus.index to model.lensLevel.index)
        assertFalse(model.canFocusOnRung)
        model.focusOnRung()
        assertEquals(7, model.focus.index)
        model.screen = Screen.Lens
        model.step(-4)
        assertEquals("the lens takes the instrument along", 12 to 12, model.focus.index to model.lensLevel.index)
        model.step(-99)
        assertEquals(Level.alpha, model.lensLevel)
        model.screen = Screen.Nuclide
        repeat(9) { model.step(1) }
        assertEquals(4, model.nuclidePeriod)
        model.screen = Screen.Sequence
        model.step(1)
        assertNull("there is nothing to turn from yet", model.sequenceEntry)
        model.sequenceEntry = 5
        model.step(-1)
        assertEquals(4, model.sequenceEntry)
    }

    /** A pinned launch, and a test, have nothing of the system's behind them. */
    @Test
    fun aPinnedLaunchReachesNothing() {
        for (model in listOf(launched("--t", VECTOR_A), launched())) {
            assertFalse(model.alarms.reachesSystem)
            assertNull(model.journal.home)
            assertNull(model.pinnedCall)
        }
    }

    @Test
    fun scheduleIsBounded() {
        val next = ClockSchedule.nextChange(clock, after = vectorA, focus = Level.helion, nestDepth = 2)
        assertNotNull(next)
        // A Blink is about a third of a second: something changes within one.
        assertTrue(next!! > vectorA && next.microseconds - vectorA.microseconds < 400_000)
        assertNull(ClockSchedule.nextChange(clock, after = Instant.ofUnixSeconds(40_000_000_000)!!, focus = Level.helion, nestDepth = 2))
    }
}
