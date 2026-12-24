package org.fractonica.clock

import org.fractonica.clock.VectorA.a
import org.fractonica.clock.VectorA.clock
import org.fractonica.clock.VectorA.outside
import org.fractonica.clock.VectorA.utc
import org.fractonica.clock.model.EarthText
import org.fractonica.clock.model.Screen
import org.fractonica.clock.model.readings.SequenceReading
import org.fractonica.clock.screens.ladder.LadderGeometry
import org.fractonica.clock.screens.sequence.SequenceGeometry
import org.fractonica.clock.screens.sequence.SequenceRenderer
import org.fractonica.clock.screens.sequence.SequenceSpeech
import org.fractonica.kit.Level
import org.fractonica.look.LayoutClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

/** SEQUENCE: where the wheel and the dial put the names of a Nuclide's Helions, and what is said of them. */
class SequenceScreenTests {
    private val reading = SequenceReading.read(clock, at = a)

    @Test
    fun theTitleAndTheNamesShown() {
        assertEquals("Adam to YHWH · Luke 3.23–38", SequenceRenderer.subtitle(reading))
        assertEquals("YHWH", SequenceRenderer.displayName(reading.entries[76]))
        assertEquals("Jesse", SequenceRenderer.displayName(reading.entries[33]))
        assertEquals("", SequenceRenderer.subtitle(SequenceReading.empty))
    }

    @Test
    fun speech() {
        val running = reading.running!!
        assertEquals("Helion", SequenceSpeech.label)
        assertEquals("34η, Jesse, gift, 1 of 11, ζ 4 of 7, Now", SequenceSpeech.value(reading, at = running, zone = null))
        // The closing entry, reached either way round.
        assertEquals("77η, YHWH, he who is, 11 of 11, ζ 7 of 7", SequenceSpeech.value(reading, at = -1, zone = null))
        assertEquals(SequenceSpeech.value(reading, at = -1, zone = null), SequenceSpeech.value(reading, at = 76 + 77, zone = null))
        assertEquals("1η, Adam, man, of the ground, 1 of 11, ζ 1 of 7", SequenceSpeech.value(reading, at = 77, zone = null))
        // Earth mode adds when the Helion runs.
        val day = EarthText.dayClock(reading.entries[running].start, zone = utc, seconds = false)
        assertEquals("34η, Jesse, gift, 1 of 11, ζ 4 of 7, Now, Earth $day", SequenceSpeech.value(reading, at = running, zone = utc))
        assertTrue(day, "OCT" in day)
        assertEquals("", SequenceSpeech.value(SequenceReading.empty, at = 0, zone = utc))
    }

    @Test
    fun pureSequenceSaysNoEarthText() {
        val texts = listOf(a, outside).flatMap { instant ->
            val reading = SequenceReading.read(clock, at = instant)
            listOf(SequenceRenderer.subtitle(reading)) + reading.entries.flatMapIndexed { index, entry ->
                listOf(SequenceRenderer.displayName(entry), SequenceSpeech.value(reading, at = index, zone = null))
            }
        }
        assertEquals(2 * (1 + 2 * 77), texts.size)
        PureText.assertPure(texts)
    }

    @Test
    fun theWheelTurnsLikeTheLadders() {
        for (geometry in listOf(SequenceGeometry.phone, SequenceGeometry.desktop)) {
            val isDesktop = geometry.wheel.layout == LayoutClass.Desktop
            assertEquals(if (isDesktop) LadderGeometry.desktop else LadderGeometry.phone, geometry.wheel)
            // The middle row is the place the wheel is turned to, on any lap.
            for (position in listOf(0, 33, 76, -1, 160)) {
                val rows = geometry.rows(at = position.toDouble())
                assertEquals("$position", 2 * geometry.wheel.span + 1, rows.size)
                assertEquals(position, geometry.place(atY = geometry.wheel.focusY, position = position.toDouble()))
                assertTrue(rows.any { it.place == position && it.offset == 0f })
            }
            // The rows' hit frame stops short of the dial; the dial's own is clear of the rows.
            geometry.dial?.let { assertAtMost(it.hitFrame.left + 1, geometry.wheelHitFrame.right) }
        }
    }

    @Test
    fun theDialAndTheSpineFindTheirEntries() {
        val dial = SequenceGeometry.desktop.dial!!
        val phone = SequenceGeometry.phone
        assertNull(phone.dial)
        // The seam between the last entry and the first is at the top.
        assertClose(-PI.toFloat() / 2, dial.angle(-0.5, count = 77), 1e-5f)
        assertClose(3 * PI.toFloat() / 2, dial.angle(76.5, count = 77), 1e-5f)
        for (index in 0 until 77) {
            val point = dial.point(dial.angle(index.toDouble(), count = 77), radius = dial.radius)
            // Round the circle: a hair before the first entry is a hair before the 78th.
            val off = (dial.index(toward = point, count = 77) - index).mod(77.0)
            assertTrue("$index: $off", minOf(off, 77 - off) < 1e-3)
            assertEquals(index.toDouble(), phone.spineIndex(atY = phone.spineY(index.toDouble(), count = 77), count = 77), 1e-3)
        }
        // Past the spine's ends, the end entries.
        assertEquals(0.0, phone.spineIndex(atY = -1000f, count = 77), 0.0)
        assertEquals(76.0, phone.spineIndex(atY = 5000f, count = 77), 0.0)
    }

    @Test
    fun turningTheSequence() {
        val model = launched("--t", VECTOR_A, "--screen", "sequence", "--layout", "phone")
        assertEquals(Screen.Sequence, model.screen)
        // Nothing to turn until the screen has placed the wheel.
        model.step(1)
        assertNull(model.sequenceEntry)
        model.sequenceEntry = 33
        model.step(1)
        assertEquals(34, model.sequenceEntry)
        // It goes on past either end; the reading takes it round.
        model.step(-40)
        assertEquals(-6, model.sequenceEntry)
        assertEquals(71, SequenceReading.read(model.clock, at = model.instant).entryIndex(-6))
        // The focus and the rung of interest stay where they were.
        assertEquals(Level.helion, model.focus)
        assertEquals(Level.helion, model.lensLevel)
    }
}
