package org.fractonica.clock

import org.fractonica.clock.VectorA.a
import org.fractonica.clock.VectorA.clock
import org.fractonica.clock.model.CentreEarth
import org.fractonica.clock.model.ClockSchedule
import org.fractonica.clock.model.ShimCoreGaps
import org.fractonica.clock.model.readings.NowReading
import org.fractonica.kit.Level
import org.fractonica.kit.Octant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** NOW's foot since 2026-12-15: the Octant (SPEC §18) where the Sun's block was. */
class OctantAndGlobeTests {
    /** SPEC vector A: Octant 413 (the 414th), value 144 520 400 136 437, slip 142 020 545 373 020 (SPEC §18.4). */
    @Test
    fun octantFiguresAtVectorA() {
        val octant = NowReading.read(clock, at = a, focus = Level.helion).live!!.octant!!
        assertEquals(413, octant.octant.index)
        assertEquals("414", octant.ordinal)
        assertEquals("144\u202F520", octant.phase)
        assertEquals("142\u202F020", octant.slip)
        // Digits 1 4 4 5 as one-stroke glyphs: SPEC §18.2's 0 1 2 1• 0• −1• −2 −1.
        assertEquals(listOf(1, 4, 4, 5), octant.glyphs.map { it.index })
        assertEquals(listOf(1, 0, 0, -1), octant.glyphs.map { it.value })
        assertEquals(listOf(false, true, true, true), octant.glyphs.map { it.dotted })
    }

    /** The states of an octal digit drawn as a one-stroke glyph (SPEC §18.2). */
    @Test
    fun octalGlyphStates() {
        val states = (0 until 8).map(ShimCoreGaps::octalGlyph)
        assertEquals(listOf(0, 1, 2, 1, 0, -1, -2, -1), states.map { it.value })
        assertEquals(listOf(false, false, false, true, true, true, false, false), states.map { it.dotted })
        assertEquals(states[0], ShimCoreGaps.octalGlyph(8))
    }

    @Test
    fun octalLeadingDigits() {
        val value = "144520400136437".toLong(radix = 8)
        assertEquals("144\u202F520", ShimCoreGaps.octalLeading(value, digits = 6))
        assertEquals("1", ShimCoreGaps.octalLeading(value, digits = 1))
        assertEquals("144\u202F520\u202F400\u202F136\u202F437", ShimCoreGaps.octalLeading(value, digits = 15))
        assertEquals("000\u202F000", ShimCoreGaps.octalLeading(0, digits = 6))
        assertEquals("\u2212144", ShimCoreGaps.octalLeading(-value, digits = 3))
    }

    /**
     * The next change of the first six digits is the core's instant of the next state: the reading there shows the next six digits, a
     * microsecond before it the same six.
     */
    @Test
    fun octantNextChange() {
        val six = ShimCoreGaps.octantDigitsWritten
        val next = ShimCoreGaps.octantNextChange(clock, at = a, digits = six)!!
        assertTrue(next > a)
        val before = clock.octant(at = next.advanced(byMicroseconds = -1))
        val after = clock.octant(at = next)
        val shift = 3 * (Octant.digitCount - six)
        assertEquals(clock.octant(at = a).value shr shift, before.value shr shift)
        assertEquals((before.value shr shift) + 1, after.value shr shift)
        // A state of the sixth digit lasts about 2.007 minutes (SPEC §18.2).
        assertTrue(next.microseconds(since = a) <= 121_000_000)
        // The schedule wakes for it.
        assertTrue(ClockSchedule.nextChange(clock, after = a, focus = Level.helion, nestDepth = 2)!! <= next)
        // At the last instant nothing comes later.
        assertNull(ShimCoreGaps.octantNextChange(clock, at = clock.last, digits = six))
    }

    /** The slip as a length of time: slip × Y / 2⁴⁵ (SPEC §18.3), exact in 128 bits: 69.93 days at vector A. */
    @Test
    fun slipAsALengthOfTime() {
        assertEquals(6_042_202_851_180, ShimCoreGaps.octantSlipMicroseconds(6_736_749_917_712))
        assertEquals(-6_042_202_851_180, ShimCoreGaps.octantSlipMicroseconds(-6_736_749_917_712))
        assertEquals(Octant.yearMicroseconds, ShimCoreGaps.octantSlipMicroseconds(1L shl 45))
        assertEquals(0, ShimCoreGaps.octantSlipMicroseconds(0))
    }

    @Test
    fun theThreeViewsTurnRound() {
        assertEquals(CentreEarth.LeftHalf, CentreEarth.Whole.next)
        assertEquals(CentreEarth.RightHalf, CentreEarth.LeftHalf.next)
        assertEquals(CentreEarth.Whole, CentreEarth.RightHalf.next)
    }
}
