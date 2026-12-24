package org.fractonica.clock

import androidx.compose.ui.geometry.Offset
import org.fractonica.clock.VectorA.a
import org.fractonica.clock.VectorA.clock
import org.fractonica.clock.VectorA.outside
import org.fractonica.clock.VectorA.utc
import org.fractonica.clock.drawing.NestRenderer
import org.fractonica.clock.drawing.WaveArcs
import org.fractonica.clock.drawing.offset
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.DisplayMode
import org.fractonica.clock.model.EarthField
import org.fractonica.clock.model.StampField
import org.fractonica.clock.model.WaveSnap
import org.fractonica.clock.model.WaveTrack
import org.fractonica.clock.model.activeStampField
import org.fractonica.clock.model.readings.InstrumentReading
import org.fractonica.clock.model.readings.WaveEarth
import org.fractonica.clock.model.readings.WaveReading
import org.fractonica.clock.model.scrubAlongWave
import org.fractonica.clock.model.selectStampField
import org.fractonica.clock.model.settleOnWave
import org.fractonica.clock.model.step
import org.fractonica.clock.model.stepStamp
import org.fractonica.clock.model.stepThreshold
import org.fractonica.clock.screens.wave.WaveLayout
import org.fractonica.clock.screens.wave.WaveRenderer
import org.fractonica.clock.screens.wave.WaveSpeech
import org.fractonica.kit.Cycle
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.kit.Quarter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import org.fractonica.kit.Unit as ClockUnit

/** WAVE: where the timeline puts things, how a released drag comes to rest, what is said, and that time travel is global. */
class WaveScreenTests {
    private fun reading(focus: Level = Level.helion, at: Instant = a) = WaveReading.read(clock, at = at, focus = focus, reach = 1, depth = 2)

    // The wave as a line

    @Test
    fun snappingToThresholdsAndToThePresent() {
        val end = clock.points(Level.helion, clock.cycle(Level.helion, at = a).index).end!!
        fun moved(from: Instant, points: Double) = WaveTrack.instant(clock, Level.helion, from, movedBy = points / 208)
        fun target(at: Instant) = WaveSnap.target(clock, Level.helion, at = at, now = a, cycleWidth = 208f, within = 6f)
        // Three points short of the Helion's End: it snaps there. Ten short: it stays.
        assertEquals(WaveSnap.Target.Threshold(end), target(moved(end, -3.0)))
        assertNull(target(moved(end, -10.0)))
        // Within reach of the present, the present wins.
        assertEquals(WaveSnap.Target.Present, target(moved(a, 2.0)))
        // Already on a threshold: nothing to do.
        assertNull(target(end))
    }

    /**
     * The point of now, found by descending the core's running cycles, lies under the hairline that the core's phase places: the two
     * agree for every focus level.
     */
    @Test
    fun theLitWaveMeetsTheHairline() {
        val layout = WaveLayout.phone
        for (index in AppModel.focusRange) {
            val focus = level(index)
            val live = reading(focus).live!!
            val start = layout.hairlineX - live.cycle.phase.value.toFloat() * layout.cycleWidth
            val half = if (live.cycle.isInSecondHalf) 1 else 0
            // As the renderer has it: built at the axis's origin, then carried along.
            val carrier = WaveArcs.half(half, layout.halfRadius, Offset.Zero)
            val nest = NestRenderer.buildHalf(
                carrier, focus, secondHalf = half == 1, WaveRenderer.stage(half, offset = 0, live.cycle), running = live.nested, depth = 2)
            val point = nest.nowPoint!!
            // A child arc swings to either side of its place on the axis by at most its own diameter.
            val swing = carrier.child(m = focus.factor, local = 0, odd = half == 1).radius * 2 + 1
            assertAtMost(swing, abs(start + point.x - layout.hairlineX), "focus $index")
            // Half 0 of the wave runs above the axis, half 1 below it.
            assertEquals("focus $index", half == 0, carrier.offset(0.5f).y < 0)
        }
    }

    /** Elapsed up to the hairline and engraved after it, whichever half of the cycle runs; nothing runs outside the catalogue. */
    @Test
    fun whatIsLit() {
        val second = reading().live!!.cycle
        val first = reading(at = second.start).live!!.cycle
        assertTrue(second.isInSecondHalf && !first.isInSecondHalf)
        val elapsed = NestRenderer.Stage.Elapsed
        val current = NestRenderer.Stage.Current
        val toCome = NestRenderer.Stage.ToCome
        fun stages(running: Cycle?) = (-1..1).flatMap { lap -> (0..1).map { WaveRenderer.stage(it, lap, running) } }
        assertEquals(listOf(elapsed, elapsed, elapsed, current, toCome, toCome), stages(second))
        assertEquals(listOf(elapsed, elapsed, current, toCome, toCome, toCome), stages(first))
        assertEquals(List(6) { toCome }, stages(null))
        assertEquals(listOf(0.25f, 0.5f, 0.75f, 1f), Quarter.entries.map(WaveRenderer::place))
    }

    /** A label carried along by time is never cut by the window's edge: it is gone before it gets there. */
    @Test
    fun labelsLeaveBeforeTheEdge() {
        for (layout in listOf(WaveLayout.phone, WaveLayout.desktop)) {
            assertEquals(1f, WaveRenderer.edgeFade(layout.hairlineX - 20, layout.hairlineX + 20, layout))
            assertEquals(0f, WaveRenderer.edgeFade(layout.waveLeft + 3, layout.waveLeft + 40, layout))
            assertEquals(0f, WaveRenderer.edgeFade(layout.waveRight - 40, layout.waveRight - 3, layout))
            assertClose(0.5f, WaveRenderer.edgeFade(layout.waveLeft + 9, layout.waveLeft + 40, layout))
        }
    }

    // Where things are

    @Test
    fun phoneLayoutIsTheDesigns() {
        // DESIGN.md §7, "Timeline".
        val layout = WaveLayout.phone
        assertEquals(listOf(136f, 232f, 380f, 522f), listOf(layout.stampY, layout.sunY, layout.waveY, layout.limb.y))
        assertEquals(52f, layout.halfRadius)
        assertEquals(208f, layout.cycleWidth)
        assertEquals(468f, layout.waveY + 88 * layout.waveScale)
        assertEquals(583f, layout.rowBaseline(0, earth = 0f))
        assertClose(22.4f, layout.rowBaseline(1, earth = 0f) - layout.rowBaseline(0, earth = 0f))
        // Earth mode keeps the list clear of the sigils (y 772).
        assertLess(760f, layout.rowBaseline(7, earth = 1f))
        assertEquals(8, WaveLayout.desktop.maxRows)
    }

    /** A finger's place names the tumbler it is over; beyond the row's ends the one at the end. */
    @Test
    fun theTumblerUnderTheFinger() {
        for (layout in listOf(WaveLayout.phone, WaveLayout.desktop)) {
            ClockUnit.entries.forEachIndexed { index, unit -> assertEquals(unit, layout.unit(atX = layout.columnX(index))) }
            for (field in EarthField.entries) assertEquals(field, layout.earthField(atX = layout.columnX(layout.earthColumn(field))))
            assertEquals(ClockUnit.Alpha to ClockUnit.Blink, layout.unit(atX = -50f) to layout.unit(atX = 5000f))
            assertEquals(EarthField.Day to EarthField.Second, layout.earthField(atX = -50f) to layout.earthField(atX = 5000f))
            // No two drags fight for a finger, in either mode.
            assertFalse(layout.stampRowFrame.overlaps(layout.earthRowFrame))
            for (earth in listOf(0f, 1f)) assertFalse(layout.sunFrame(earth).overlaps(layout.waveFrame(earth)))
            assertFalse("${layout.layout}", layout.earthRowFrame.overlaps(layout.sunFrame(earth = 1f)))
        }
    }

    // Speech

    @Test
    fun speech() {
        val wave = reading()
        val upcoming = wave.live!!.upcoming
        assertEquals("ε#7 34η, End in 6ι 16λ", WaveSpeech.wave(wave, earth = null))
        assertEquals("Preon Node", WaveSpeech.rowLabel(upcoming[0]))
        assertEquals("Sun Node", WaveSpeech.rowLabel(upcoming[4]))
        assertEquals("4λ 24ν", WaveSpeech.rowValue(upcoming[0], earthLine = null))
        assertTrue(WaveSpeech.sun(wave, earth = null), WaveSpeech.sun(wave, earth = null).startsWith("Solar sync 4\u202F820, drift −"))
        // And Earth mode says when, by the word: the sign is for the eye.
        val earth = WaveEarth.read(wave, clock, at = a, zone = utc)
        assertEquals("ε#7 34η, End in 6ι 16λ, Earth 12:56:12", WaveSpeech.wave(wave, earth))
        assertTrue("Node in 2η 24ι, Earth 9 OCT 01:34" in WaveSpeech.sun(wave, earth))
        assertTrue("Earth THU 8 OCT 2026 · 12:00:00 UTC" in WaveSpeech.moment(wave, earth))
        assertEquals("4λ 24ν, Earth 12:01:28", WaveSpeech.rowValue(upcoming[0], earth.upcoming[0]))
        // Outside the catalogue every element says that.
        val far = reading(at = outside)
        val says = listOf(WaveSpeech.wave(far, null), WaveSpeech.sun(far, null), WaveSpeech.moment(far, null))
        assertEquals(List(3) { "OUT OF CATALOGUE · α#1 – α#18" }, says)
    }

    @Test
    fun pureWaveSaysNoEarthText() {
        val texts = AppModel.focusRange.flatMap { index ->
            val wave = WaveReading.read(clock, at = a, focus = level(index), reach = 3, depth = 3)
            listOf(WaveSpeech.wave(wave, null), WaveSpeech.sun(wave, null), WaveSpeech.moment(wave, null)) +
                wave.live!!.upcoming.flatMap { listOf(WaveSpeech.rowLabel(it), WaveSpeech.rowValue(it, earthLine = null)) }
        }
        assertTrue("${texts.size}", texts.size > 200)
        PureText.assertPure(texts)
    }

    // The model

    @Test
    fun timeTravelIsGlobalAndClamps() {
        val model = launched("--t", VECTOR_A, "--screen", "wave", "--mode", "pure")
        fun stamp() = model.clock.date(at = model.instant).stamp
        assertTrue(model.isAtNow)
        // The default tumbler is the unit just finer than the focus.
        assertEquals(StampField.Unit(ClockUnit.Preon), model.activeStampField)
        model.selectStampField(1)
        assertEquals(StampField.Unit(ClockUnit.Flavon), model.activeStampField)
        model.selectStampField(40)
        assertEquals(StampField.Unit(ClockUnit.Blink), model.activeStampField)

        // Stepping a tumbler moves the cursor every screen reads.
        model.step(StampField.Unit(ClockUnit.Helion), 1)
        assertFalse(model.isAtNow)
        assertEquals("α#6 β#4 γ#4 δ#2 ε#7 35η 29ι 8λ 8ν", stamp())
        assertEquals("35η", InstrumentReading.read(model.clock, model.instant, model.focus).live?.cycle?.shortName)
        model.stepStamp(-1)
        assertEquals(7, model.clock.date(at = model.instant).nu)
        // An Earth field is not stepped in pure mode.
        val before = model.instant
        model.step(StampField.Earth(EarthField.Day), 1)
        assertEquals(before, model.instant)
        model.stampField = StampField.Earth(EarthField.Day)
        assertEquals(StampField.Unit(ClockUnit.Preon), model.activeStampField)
        model.setMode(DisplayMode.Earth)
        assertEquals(StampField.Earth(EarthField.Day), model.activeStampField)
        model.stepStamp(1)
        assertEquals(86_400_000_000, model.instant.microseconds(since = before))

        // Thresholds, one after another, and back.
        model.returnToNow()
        assertTrue(model.isAtNow)
        val points = model.clock.points(Level.helion, model.clock.cycle(Level.helion, at = a).index)
        model.stepThreshold(1)
        assertEquals(points.end, model.cursor)
        model.stepThreshold(-1)
        assertEquals(points.valley, model.cursor)

        // Dragging the wave, then letting go next to the present.
        model.scrubAlongWave(Level.helion, from = a, cycles = 2.0 / 208)
        assertFalse(model.isAtNow)
        model.settleOnWave(cycleWidth = 208f)
        assertTrue(model.isAtNow)
        model.scrubAlongWave(Level.helion, from = a, cycles = 1e9)
        assertEquals(model.clock.last, model.cursor)

        // A cursor can be pinned at launch.
        val pinned = launched("--t", VECTOR_A, "--cursor", "1791521430")
        assertEquals(Instant.ofUnixSeconds(1_791_521_430), pinned.cursor)
        val away = pinned.clock.span(from = pinned.now, to = pinned.instant)
        assertEquals("3η 12ι" to "+3η 12ι", away.text() to away.signedText())
    }
}
