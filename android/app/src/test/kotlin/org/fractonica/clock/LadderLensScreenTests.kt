package org.fractonica.clock

import androidx.compose.ui.geometry.Offset
import org.fractonica.clock.VectorA.a
import org.fractonica.clock.VectorA.clock
import org.fractonica.clock.VectorA.utc
import org.fractonica.clock.model.LaunchArguments
import org.fractonica.clock.model.Screen
import org.fractonica.clock.model.readings.LadderReading
import org.fractonica.clock.model.readings.LensReading
import org.fractonica.clock.model.readings.RungReading
import org.fractonica.clock.screens.ladder.Finger
import org.fractonica.clock.screens.ladder.LadderGeometry
import org.fractonica.clock.screens.ladder.LadderRenderer
import org.fractonica.clock.screens.ladder.LadderRungs
import org.fractonica.clock.screens.ladder.LadderSpeech
import org.fractonica.clock.screens.ladder.LadderSpine
import org.fractonica.clock.screens.lens.LensLayout
import org.fractonica.clock.screens.lens.LensRing
import org.fractonica.clock.screens.lens.LensSpeech
import org.fractonica.clock.screens.lens.isSwipeDown
import org.fractonica.kit.Level
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** LADDER and LENS: where the wheel puts things, what is said of them, and the rung of interest. */
class LadderLensScreenTests {
    /** The narrow no-break space the core groups digits with. */
    private val g = "\u202F"

    @Test
    fun wheelGeometry() {
        for (geometry in listOf(LadderGeometry.phone, LadderGeometry.desktop)) {
            assertEquals(geometry.focusY, geometry.rowY(offset = 0f))
            assertClose(geometry.rimX, geometry.rimX(atY = geometry.focusY))
            for (step in -24..24) {
                val offset = step / 4f
                assertClose(offset, geometry.offset(atY = geometry.rowY(offset)), 0.0001f)
            }
            // The window: the focused rung and `span` on each side, fewer at the ends.
            assertEquals(2 * geometry.span + 1, geometry.visibleLevels(at = 29.0).size)
            assertEquals(Level.alpha, geometry.visibleLevels(at = 0.0).first())
            assertEquals(geometry.span + 1, geometry.visibleLevels(at = 0.0).size)
            assertEquals(62, geometry.visibleLevels(at = 62.0).last().index)
            assertEquals(32, geometry.level(atY = geometry.rowY(offset = 3f), position = 29.0)?.index)
            assertNull(geometry.level(atY = geometry.rowY(offset = -3f), position = 1.0))
            // The spine maps the 63 rungs onto its length and back.
            assertEquals(geometry.spineTop, geometry.spineY(0.0))
            assertEquals(geometry.spineBottom, geometry.spineY(62.0))
            assertEquals(29.0, geometry.spinePosition(atY = geometry.spineY(29.0)), 0.0001)
            assertEquals(0.0, geometry.spinePosition(atY = -100f), 0.0)
            assertEquals(62.0, geometry.spinePosition(atY = 5000f), 0.0)
            assertEquals(1f, geometry.rowOpacity(offset = 0f))
            assertEquals(0f, geometry.rowOpacity(offset = geometry.span + 1f))
        }
        // DESIGN.md §7: rows at pitch 47, the focused row 2 × 92 tall at y 452.
        assertEquals(360f, LadderGeometry.phone.rowY(offset = -1f))
        assertEquals(452f + 92 + 4 * 47, LadderGeometry.phone.rowY(offset = 5f))
        assertClose(614f / 62, LadderGeometry.phone.spineY(1.0) - LadderGeometry.phone.spineY(0.0), 0.0001f)
    }

    /** The wheel, its spine and the title do not take each other's touches, and the wheel ends above the sigils. */
    @Test
    fun theWheelsHitAreas() {
        for (geometry in listOf(LadderGeometry.phone, LadderGeometry.desktop)) {
            assertFalse("${geometry.layout}", geometry.wheelHitFrame.overlaps(geometry.spineHitFrame))
            assertTrue(geometry.wheelHitFrame.contains(Offset(geometry.focusFrame.center.x, geometry.focusY)))
            assertTrue(geometry.spineHitFrame.contains(Offset(geometry.spineX, geometry.spineY(29.0))))
        }
        assertAtMost(760f, LadderGeometry.phone.wheelHitFrame.bottom)
    }

    @Test
    fun speech() {
        val rung = RungReading.read(level(29), LadderReading.interval(clock, at = a), earth = true)
        assertEquals("Rung 30 of 63", LadderSpeech.label(rung))
        assertEquals(
            "Zeta1, sub-Blink, visible, 7 in ε1, made of 11 η1, 142${g}033${g}641${g}750${g}000 pB, Earth 2.189 fs, 456.8 THz, 656.3 nm",
            LadderSpeech.value(rung))
        val lens = LensReading.read(clock, at = a, level = Level.helion, zone = utc)
        assertEquals("Eta, Helion, rung 7 of 63, depth 7 · level 6 · unit, the unit that locks to the Sun", LensSpeech.title(lens))
        assertTrue(LensSpeech.ring(lens.ring!!, outOfCatalogue = "").endsWith("next End +6ι 16λ, Earth 12:56:12"))
        assertEquals("1 per 58${g}500 Blinks, Earth 54.98 µHz", LensSpeech.row(lens.rows[3]))
    }

    /** Pure mode says nothing Earthly to assistive technology, on any rung. */
    @Test
    fun pureLadderAndLensSayNoEarthText() {
        val texts = LadderReading.read(clock, at = a, earth = false).rungs.flatMap { listOf(LadderSpeech.label(it), LadderSpeech.value(it)) } +
            Level.all.flatMap { level ->
                val lens = LensReading.read(clock, at = a, level = level, zone = null)
                listOf(LensSpeech.title(lens), LensSpeech.lineage(lens), LensSpeech.media(lens)) + lens.rows.map(LensSpeech::row) +
                    listOfNotNull(lens.ring?.let { LensSpeech.ring(it, outOfCatalogue = "") })
            }
        assertTrue("${texts.size}", texts.size > 550)
        PureText.assertPure(texts)
    }

    /** The rungs a drawing asks for are read once for an interval; the spine marks all 63. */
    @Test
    fun theRungsAreReadOnce() {
        val interval = LadderReading.interval(clock, at = a)
        val rungs = LadderRungs(interval)
        for (level in Level.all) {
            assertEquals(RungReading.read(level, interval, earth = false), rungs.read(level, earth = false))
            assertSame(rungs.read(level, earth = true), rungs.read(level, earth = true))
            assertNull(rungs.read(level, earth = false).earth)
        }
        val marks = LadderSpine.Mark.read(interval)
        assertEquals(63, marks.size)
        assertEquals(listOf(29), marks.indices.filter { marks[it].isVisibleLight })
        // The two ways a row is written hand over between them: never both at once at full light.
        assertEquals(0f, LadderRenderer.handOver(0f))
        assertEquals(1f, LadderRenderer.handOver(1f))
    }

    @Test
    fun rungOfInterest() {
        assertEquals(29, LaunchArguments.parse("--rung 29").rung?.index)
        assertNull(LaunchArguments.parse("--rung 63").rung)
        val model = launched("--t", VECTOR_A, "--rung", "29", "--screen", "ladder", "--layout", "phone")
        assertEquals(29, model.lensLevel.index)
        assertEquals(Level.helion, model.focus)

        // Turning the ladder moves the rung of interest, never the focus.
        model.step(1)
        assertEquals(30, model.lensLevel.index)
        model.step(100)
        assertEquals(62, model.lensLevel.index)
        model.inspect(Level.preon)
        assertEquals(Level.preon, model.lensLevel)
        assertEquals(Level.helion, model.focus)
        assertEquals(Level.helion, model.movingLevel)

        // The lens opens on it; its limb takes the focus along where it can.
        model.openLens(on = model.lensLevel)
        assertEquals(Screen.Lens, model.screen)
        assertEquals(Level.helion, model.focus)
        assertEquals(Level.preon, model.movingLevel)
        model.step(1)
        assertEquals(9 to 9, model.lensLevel.index to model.focus.index)
        model.setLensLevel(level(40))
        assertEquals(40 to 9, model.lensLevel.index to model.focus.index)
        assertEquals(9, model.movingLevel.index)

        // Closing the lens returns to where it was opened from.
        model.closeLens()
        assertEquals(Screen.Ladder, model.screen)
        model.closeLens()
        assertEquals(Screen.Ladder, model.screen)
        model.screen = Screen.Now
        model.openLens()
        assertEquals(9, model.lensLevel.index)
        model.closeLens()
        assertEquals(Screen.Now, model.screen)
        // On NOW the arrow keys still turn the instrument's limb.
        model.step(-1)
        assertEquals(8, model.focus.index)
    }

    /** The lens goes away under a finger drawn down: more than 70 points, and plainly down. */
    @Test
    fun theSwipeThatClosesTheLens() {
        fun swipe(x: Float, y: Float) = isSwipeDown(Finger(Offset(200f, 300f)).also { it.point = Offset(200f + x, 300f + y) })
        assertTrue(swipe(0f, 71f))
        assertTrue(swipe(-35f, 71f))
        assertFalse(swipe(0f, 70f))
        assertFalse(swipe(36f, 71f))
        assertFalse(swipe(0f, -200f))
    }

    @Test
    fun theLensStandsInItsLayout() {
        for (layout in listOf(LensLayout.phone, LensLayout.desktop)) {
            val size = layout.layout.designSize
            // The rows and the media end above the limb, and inside the margins.
            for (index in 0 until layout.maxRows) assertAtMost(size.width, layout.rowFrame(index).right, "${layout.layout}")
            assertLess(layout.mediaY, layout.rowFrame(layout.maxRows - 1).top, "${layout.layout}")
            assertAtLeast(layout.ringRadius, LensRing.tickRadius(layout), "${layout.layout}")
            // The ring is the instrument's, at the lens's own place and size.
            val ring = LensReading.read(clock, at = a, level = Level.helion, zone = null).ring!!
            assertEquals(layout.ringCenter, LensRing.geometry(ring, layout).metrics.center)
        }
        // An Earth text too wide for the ring's side stands on two lines, its day over its clock.
        assertEquals(listOf("12:56:12"), LensRing.onTwoLines("12:56:12"))
        assertEquals(listOf("9 OCT", "01:34"), LensRing.onTwoLines("9 OCT 01:34"))
    }
}
