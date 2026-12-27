package org.fractonica.clock

import android.view.KeyEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.fractonica.clock.design.InstrumentMetrics
import org.fractonica.clock.instrument.TwoFingerSteps
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.DisplayMode
import org.fractonica.clock.model.EarthField
import org.fractonica.clock.model.Screen
import org.fractonica.clock.model.StampField
import org.fractonica.clock.model.WaveSnap
import org.fractonica.clock.model.WaveTrack
import org.fractonica.clock.model.activeStampField
import org.fractonica.clock.model.glide
import org.fractonica.clock.model.selectStampField
import org.fractonica.clock.model.step
import org.fractonica.clock.model.stepThreshold
import org.fractonica.clock.screens.chrome.ChromePlaces
import org.fractonica.kit.Level
import org.fractonica.look.DesignSpace
import org.fractonica.look.LayoutClass
import org.fractonica.look.SafeArea
import org.fractonica.look.Theme
import org.fractonica.look.engraved
import org.fractonica.look.rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.min
import org.fractonica.kit.Unit as ClockUnit

/**
 * What the hands and the display do: the two-finger gesture, the keys, the tumblers at the catalogue's edges, the coasting
 * wave, and how the design fits a view.
 */
class InputAndFitTests {
    // Pinch or twist

    @Test
    fun aPinchIsNotChangedByAStrayTwist() {
        val steps = TwoFingerSteps()
        // A pinch that wobbles 4.1° (half a limb step, which used to count as one).
        steps.twist(4.1f, step = 8.2f)
        steps.pinch(1.37f * 1.05f, ratio = 1.37f)
        steps.twist(6f, step = 8.2f)
        assertEquals(TwoFingerSteps.Owner.Pinch, steps.owner)
        assertEquals(1, steps.steps)
        // Twisting further does not add to a pinch.
        steps.twist(30f, step = 8.2f)
        assertEquals(1, steps.steps)
    }

    @Test
    fun aTwistCountsOnlyPastItsThreshold() {
        val steps = TwoFingerSteps()
        steps.twist(12f, step = 8.2f)
        assertNull(steps.owner)
        assertEquals(0, steps.steps)
        steps.twist(15f, step = 8.2f)
        assertEquals(TwoFingerSteps.Owner.Twist, steps.owner)
        assertEquals(1, steps.steps)
        steps.twist(15 + 2 * 8.2f, step = 8.2f)
        assertEquals(3, steps.steps)
        // A pinch that comes after does nothing.
        steps.pinch(3f, ratio = 1.37f)
        assertEquals(3, steps.steps)
        // Counter-clockwise: coarser.
        assertEquals(-1, TwoFingerSteps().apply { twist(-16f, step = 8.2f) }.steps)
    }

    // Tumblers and the coast

    @Test
    fun aRefusedStepSaysSo() {
        val model = launched("--t", VECTOR_A)
        model.scrub(to = model.clock.last)
        assertFalse("beyond the closing instant", model.step(StampField.Unit(ClockUnit.Helion), 1))
        assertEquals(model.clock.last, model.instant)
        assertTrue(model.step(StampField.Unit(ClockUnit.Helion), -1))
        model.scrub(to = model.clock.first)
        assertFalse(model.step(StampField.Unit(ClockUnit.Preon), -1))
    }

    /** The tumbler the keys step is the wave's own grain until one is touched; an Earth field counts in Earth mode only. */
    @Test
    fun theActiveTumbler() {
        val model = launched("--t", VECTOR_A)
        assertEquals(StampField.Unit(ClockUnit.Preon), model.activeStampField)
        model.selectStampField(-1)
        assertEquals(StampField.Unit(ClockUnit.Helion), model.activeStampField)
        model.selectStampField(99)
        assertEquals("the nine terms", StampField.Unit(ClockUnit.Blink), model.activeStampField)
        model.setMode(DisplayMode.Earth)
        model.selectStampField(99)
        assertEquals("then the six of the Earth", StampField.Earth(EarthField.entries.last()), model.activeStampField)
        model.toggleMode()
        assertEquals(StampField.Unit(ClockUnit.Preon), model.activeStampField)
    }

    @Test
    fun returningToNowStopsACoast() = runBlocking {
        val model = launched("--t", VECTOR_A)
        model.scrub(to = vectorA.advanced(byMicroseconds = 3_600_000_000))
        model.glide(alongWaveOf = Level.helion, velocity = 1_000f, cycleWidth = 208f)
        assertNotNull(model.coastTask)
        delay(50)
        model.returnToNow()
        assertNull(model.coastTask)
        delay(300)
        assertTrue("a frame of the coast scrubbed away from now again", model.isAtNow)
        // A typed moment is not undone either.
        model.glide(alongWaveOf = Level.helion, velocity = -1_000f, cycleWidth = 208f)
        delay(50)
        val typed = vectorA.advanced(byMicroseconds = -86_400_000_000)
        model.scrub(to = typed)
        delay(300)
        assertEquals(typed, model.instant)
    }

    /** A released drag settles on the present, else on a threshold, within 6 points, and nowhere else. */
    @Test
    fun aReleasedDragSnaps() {
        val clock = launched("--t", VECTOR_A).clock
        val peak = clock.points(clock.cycle(Level.helion, vectorA)).peak!!
        fun target(points: Double) = WaveSnap.target(
            clock, Level.helion, at = WaveTrack.instant(clock, Level.helion, peak, movedBy = points / 208), now = vectorA, cycleWidth = 208f, within = 6f)
        assertEquals(WaveSnap.Target.Threshold(peak), target(5.0))
        assertEquals(WaveSnap.Target.Threshold(peak), target(-5.0))
        assertNull(target(20.0))
        assertEquals(WaveSnap.Target.Present, WaveSnap.target(clock, Level.helion, vectorA.advanced(byMicroseconds = 1_000), vectorA, 208f, 6f))
    }

    @Test
    fun thresholdsAreWalkedBothWays() {
        val model = launched("--t", VECTOR_A)
        val points = model.clock.points(model.clock.cycle(Level.helion, vectorA))
        model.stepThreshold(1)
        assertEquals("from the last quarter to the end", points.end, model.instant)
        model.stepThreshold(-1)
        assertEquals("the quarter boundary before it", points.valley, model.instant)
        model.stepThreshold(-1)
        assertEquals(points.node, model.instant)
    }

    // The keys

    private fun AppModel.press(key: Int, isCtrl: Boolean = false, isAlt: Boolean = false) = Keys.press(this, key, isCtrl, isAlt)

    @Test
    fun theKeysOfTheIPad() {
        val model = launched("--t", VECTOR_A)
        assertTrue(model.press(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertEquals(7, model.focus.index)
        assertTrue(model.press(KeyEvent.KEYCODE_DPAD_UP))
        assertEquals(6, model.focus.index)
        for (screen in Screen.entries) {
            val key = screen.key ?: continue
            val code = if (key == ',') KeyEvent.KEYCODE_COMMA else KeyEvent.KEYCODE_1 + (key - '1')
            assertEquals("$screen", screen != Screen.Boards, model.press(code, isCtrl = true))
            if (screen != Screen.Boards) assertEquals(screen, model.screen)
        }
        assertTrue(model.press(KeyEvent.KEYCODE_E, isCtrl = true))
        assertEquals(DisplayMode.Earth, model.mode)
        model.scrub(to = model.clock.first)
        assertTrue(model.press(KeyEvent.KEYCODE_0, isCtrl = true))
        assertTrue(model.isAtNow)
        // Return opens the lens on the ladder's rung, and is nobody's elsewhere.
        model.screen = Screen.Ladder
        model.inspect(level(9))
        assertTrue(model.press(KeyEvent.KEYCODE_ENTER, isCtrl = true))
        assertEquals(9, model.focus.index)
        model.inspect(level(29))
        assertFalse("finer than the instrument reads", model.press(KeyEvent.KEYCODE_ENTER, isCtrl = true))
        assertTrue(model.press(KeyEvent.KEYCODE_ENTER))
        assertEquals(Screen.Lens to 29, model.screen to model.lensLevel.index)
        assertFalse(model.press(KeyEvent.KEYCODE_ENTER))
        assertFalse(model.press(KeyEvent.KEYCODE_A))
    }

    @Test
    fun theFirstKeyEndsTheScreenSaverAndDoesNothingElse() {
        val model = launched("--t", VECTOR_A, "--saver", "on")
        assertFalse("the volume's", Keys.press(model, KeyEvent.KEYCODE_VOLUME_UP, isSystems = true))
        assertTrue(model.saver.isUp)
        assertTrue(model.press(KeyEvent.KEYCODE_5, isCtrl = true))
        assertFalse(model.saver.isUp)
        assertEquals(Screen.Now, model.screen)
    }

    @Test
    fun theKeysOnTheWaveAndInAText() {
        val model = launched("--t", VECTOR_A, "--screen", "wave")
        assertTrue(model.press(KeyEvent.KEYCODE_DPAD_LEFT, isAlt = true))
        assertEquals(StampField.Unit(ClockUnit.Helion), model.activeStampField)
        assertTrue(model.press(KeyEvent.KEYCODE_DPAD_UP))
        assertTrue("the value above is the one before", model.instant < vectorA)
        assertEquals(Level.helion, model.focus)
        // The arrows and Return belong to a text that is typed; the commands do not.
        model.isTyping = true
        for (key in listOf(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_ENTER)) assertFalse(model.press(key))
        assertTrue(model.press(KeyEvent.KEYCODE_1, isCtrl = true))
        assertEquals(Screen.Now, model.screen)
        // Under a cover nothing is turned; Escape is Back everywhere, and none of these.
        model.isTyping = false
        model.watch.isFull = true
        assertFalse(model.press(KeyEvent.KEYCODE_DPAD_LEFT))
        assertFalse(model.press(KeyEvent.KEYCODE_ESCAPE))
    }

    // Fitting the design

    @Test
    fun theDesignsOwnPhoneIsDrawnAsDesigned() {
        val space = DesignSpace.fitting(Size(393f, 852f), LayoutClass.Phone, SafeArea(59f, 34f))
        assertEquals(1f, space.scale)
        assertEquals(Offset.Zero, space.origin)
        assertEquals(0f, space.engravedFloor)
        // Without insets it is the same picture.
        assertEquals(Offset.Zero, DesignSpace.fitting(Size(393f, 852f), LayoutClass.Phone).origin)
    }

    /** A 375 × 667 phone has neither band: the design's are given back, and no engraved word falls under 6.2 dp. */
    @Test
    fun aSmallPhoneGetsItsBandsBack() {
        val space = DesignSpace.fitting(Size(375f, 667f), LayoutClass.Phone)
        assertAtLeast(0.85f, space.scale, "was 0.78 when the bands were scaled with the design")
        // The content band (59 ... 818) fills the view.
        assertClose(0f, space.origin.y + 59 * space.scale, 0.5f)
        assertClose(667f, space.origin.y + 818 * space.scale, 0.5f)
        assertClose(DesignSpace.PHONE_ENGRAVED_MINIMUM, space.engravedFloor * space.scale)
        val theme = Theme.astrolabe.copy(engravedFloor = space.engravedFloor)
        // A 5.8 point label of the design is set at the floor, 6.2 dp on screen.
        assertClose(space.engravedFloor * theme.type.engravedTracking, theme.engraved(5.8f, theme.palette.ash).tracking)
    }

    /**
     * The mode toggle is the word AND its ring: one hit frame holds both, 44 dp or more each way on every phone (on WAVE,
     * where it must end above the NOW mark, a small one without a status bar keeps 31.6 of them on screen), and clear of what
     * the screens beneath it take.
     */
    @Test
    fun theModeControlHoldsItsWordAndItsRing() {
        for (layout in LayoutClass.entries) for (screen in Screen.entries) {
            val places = ChromePlaces(layout)
            val frame = places.modeHitFrame(screen)
            assertTrue("$layout $screen: the ring and a margin", frame.holds(Rect(places.mode, 11.5f)))
            assertTrue("$layout $screen: the word's anchor", frame.contains(places.modeLabel))
            assertAtMost(layout.designSize.width, frame.right)
            assertAtLeast(0f, frame.top)
        }
        val phone = ChromePlaces(LayoutClass.Phone)
        // The word ends at its anchor and EARTH is about 30 points wide.
        val frame = phone.modeHitFrame(Screen.Now)
        assertAtMost(phone.modeLabel.x - 40, frame.left)
        // Clear of the instrument's touch disc on NOW (its reach is the outer radius + 8).
        val metrics = InstrumentMetrics.phone
        assertAtLeast(metrics.maxOuterRadius + 8, frame.bottomLeft.distance(metrics.center))

        val views = listOf(
            Size(375f, 667f) to SafeArea(20f), Size(375f, 667f) to SafeArea(), Size(393f, 852f) to SafeArea(59f, 34f),
            Size(375f, 812f) to SafeArea(50f, 34f), Size(360f, 640f) to SafeArea(24f), Size(412f, 915f) to SafeArea(32f),
        )
        for ((size, safeArea) in views) for (screen in Screen.entries) {
            val space = DesignSpace.fitting(size, LayoutClass.Phone, safeArea)
            // The part of the frame on the screen.
            val shown = space.viewRect(phone.modeHitFrame(screen)).intersect(Rect(Offset.Zero, size))
            assertAtLeast(44f, shown.width, "$size $screen")
            assertAtLeast(if (screen == Screen.Wave) 31f else 44f, shown.height, "$size $screen")
        }
        // The desktop arrangement on an upright tablet.
        val desktop = ChromePlaces(LayoutClass.Desktop)
        for (size in listOf(Size(744f, 1133f), Size(820f, 1180f), Size(1024f, 1366f), Size(960f, 600f))) {
            val shown = DesignSpace.fitting(size, LayoutClass.Desktop).viewRect(desktop.modeHitFrame(Screen.Now))
            assertAtLeast(44f, min(shown.width, shown.height), "$size")
        }
        assertLess(desktop.hitFrame(Screen.Now).top, desktop.modeHitFrame(Screen.Now).bottom)
    }

    @Test
    fun arrangementsForPhonesAndTablets() {
        assertEquals(LayoutClass.Desktop, LayoutClass.fitting(Size(1024f, 1366f)))
        assertEquals(LayoutClass.Desktop, LayoutClass.fitting(Size(800f, 1280f)))
        assertEquals(LayoutClass.Phone, LayoutClass.fitting(Size(393f, 852f)))
        assertEquals(LayoutClass.Phone, LayoutClass.fitting(Size(320f, 1024f)))
        assertEquals(rect(0f, 0f, 2f, 3f), Rect(Offset.Zero, Size(2f, 3f)))
    }
}
