package org.fractonica.kit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SPEC.md §12, typed in literally: vectors A, B, C and the anchor, read through the kit. If one of these fails the kit passes
 * the wrong argument somewhere (the core itself holds the same numbers in its own tests).
 */
class SpecClockVectorTests {
    // A: 2026-10-08T12:00:00Z

    @Test
    fun vectorA_depth7() {
        val level = Level.of(6)!!
        assertEquals(Level.helion, level)

        // index / value / derivative: 13 / −3 / +1
        val glyph = clock.glyph(level, at = Vector.a, strokes = 2)
        assertEquals(13, glyph.index)
        assertEquals(-3, glyph.value)
        assertEquals(1, glyph.derivative)
        assertFalse(glyph.isDotted)

        // odometer digits (2 × 2-stroke): [13, 0]
        val odometer = clock.odometer(level, at = Vector.a, strokes = 2, digits = 2)
        assertEquals(listOf(13, 0), odometer.digits)
        assertEquals(2, odometer.strokes)
        assertEquals(16, odometer.stateCount)
        assertEquals(listOf(13, 0), odometer.glyphs.map { it.index })

        // cycle / local / siblings: 717211 / 0 / 11
        val cycle = clock.cycle(level, at = Vector.a)
        assertEquals(717_211, cycle.index)
        assertEquals(0, cycle.local)
        assertEquals(11, cycle.siblings)
        assertEquals(level, cycle.level)

        // next threshold: end at 1791464172.428
        val next = clock.nextThreshold(level, after = Vector.a)
        assertEquals(Quarter.End, next.quarter)
        assertInstant(1_791_464_172_428, next.instant)
        assertEquals("2026-10-08T12:56:12.428Z", next.instant?.let(::isoUTC))
        assertEquals(Quarter.End, cycle.quarter)

        // 3-stroke index / value: 42 / −10
        val three = clock.glyph(level, at = Vector.a, strokes = 3)
        assertEquals(42, three.index)
        assertEquals(-10, three.value)
    }

    @Test
    fun vectorA_depth8() {
        val level = Level.of(7)!!

        // index / value / derivative: 5 / 3 / −1 (dotted)
        val glyph = clock.glyph(level, at = Vector.a)
        assertEquals(5, glyph.index)
        assertEquals(3, glyph.value)
        assertEquals(-1, glyph.derivative)
        assertTrue(glyph.isDotted)

        assertEquals(listOf(5, 4), clock.odometer(level, at = Vector.a).digits)

        // cycle / local / siblings: 6454906 / 7 / 9
        val cycle = clock.cycle(level, at = Vector.a)
        assertEquals(6_454_906, cycle.index)
        assertEquals(7, cycle.local)
        assertEquals(9, cycle.siblings)

        // next threshold: node at 1791461140.937
        val next = clock.nextThreshold(level, after = Vector.a)
        assertEquals(Quarter.Node, next.quarter)
        assertInstant(1_791_461_140_937, next.instant)
    }

    @Test
    fun vectorA_solarSync() {
        val sync = clock.sync(at = Vector.a)
        assertEquals(4820, sync.number)
        assertInstant(1_791_336_849_826, sync.start)
        assertEquals("2026-10-07T01:34:09.826Z", isoUTC(sync.start))
        assertEquals("2026-10-11T01:33:59.745Z", isoUTC(sync.end))
        assertEquals(0.358662585, sync.phase.value, 1e-9)
        // drift −48469.9899 s
        assertEquals(-48469.9899, sync.driftMicroseconds.toDouble() / 1_000_000, 0.00006)
        assertEquals(sync.driftMicroseconds, sync.start.microseconds(since = sync.nominal))

        // digits (3 × 2-stroke): [5, 11, 13]; (2 × 3-stroke): [18, 33]
        assertEquals(listOf(5, 11, 13), clock.syncOdometer(at = Vector.a).digits)
        assertEquals(listOf(18, 33), clock.syncOdometer(at = Vector.a, strokes = 3, digits = 2).digits)

        // next threshold: node at 1791509644.786
        assertEquals(Quarter.Node, sync.next.quarter)
        assertInstant(1_791_509_644_786, sync.next.instant)
        assertEquals("2026-10-09T01:34:04.786Z", sync.next.instant?.let(::isoUTC))
        assertEquals(Quarter.Node, sync.quarter)

        // The same sync asked for by number has no running phase or next.
        val byNumber = clock.sync(number = 4820)
        assertEquals(sync.start, byNumber.start)
        assertEquals(sync.end, byNumber.end)
        assertEquals(Fraction.zero, byNumber.phase)
        assertNull(byNumber.next.instant)
    }

    // B: 2000-01-01T00:00:00Z

    @Test
    fun vectorB() {
        // depth 7: index 5 (3, dotted); digits [5, 6]; local 9 of 11; next node at 946687783.046
        val glyph7 = clock.glyph(Level.helion, at = Vector.b)
        assertEquals(5, glyph7.index)
        assertEquals(3, glyph7.value)
        assertTrue(glyph7.isDotted)
        assertEquals(listOf(5, 6), clock.odometer(Level.helion, at = Vector.b).digits)
        val cycle7 = clock.cycle(Level.helion, at = Vector.b)
        assertEquals(9, cycle7.local)
        assertEquals(11, cycle7.siblings)
        val next7 = clock.nextThreshold(Level.helion, after = Vector.b)
        assertEquals(Quarter.Node, next7.quarter)
        assertInstant(946_687_783_046, next7.instant)

        // depth 8: index 0; digits [0, 6]; local 3 of 9; next peak at 946685256.803
        val level8 = Level.of(7)!!
        assertEquals(0, clock.glyph(level8, at = Vector.b).index)
        assertEquals(listOf(0, 6), clock.odometer(level8, at = Vector.b).digits)
        val cycle8 = clock.cycle(level8, at = Vector.b)
        assertEquals(3, cycle8.local)
        assertEquals(9, cycle8.siblings)
        val next8 = clock.nextThreshold(level8, after = Vector.b)
        assertEquals(Quarter.Peak, next8.quarter)
        assertInstant(946_685_256_803, next8.instant)

        // solar: sync 2375; start 946369476.520; phase 0.912420883; drift −23843.2957 s;
        // digits [14, 9, 9]; next end at 946715066.462
        val sync = clock.sync(at = Vector.b)
        assertEquals(2375, sync.number)
        assertInstant(946_369_476_520, sync.start)
        assertEquals("1999-12-28T08:24:36.520Z", isoUTC(sync.start))
        assertEquals(0.912420883, sync.phase.value, 1e-9)
        assertEquals(-23843.2957, sync.driftMicroseconds.toDouble() / 1_000_000, 0.00006)
        assertEquals(listOf(14, 9, 9), clock.syncOdometer(at = Vector.b).digits)
        assertEquals(Quarter.End, sync.next.quarter)
        assertInstant(946_715_066_462, sync.next.instant)
    }

    // C: 2061-06-15T18:30:00Z

    @Test
    fun vectorC() {
        // depth 7: index 10 (−2, dotted); digits [10, 3]; local 0 of 11; next valley at 2886087806.395
        val glyph7 = clock.glyph(Level.helion, at = Vector.c)
        assertEquals(10, glyph7.index)
        assertEquals(-2, glyph7.value)
        assertTrue(glyph7.isDotted)
        assertEquals(listOf(10, 3), clock.odometer(Level.helion, at = Vector.c).digits)
        val cycle7 = clock.cycle(Level.helion, at = Vector.c)
        assertEquals(0, cycle7.local)
        assertEquals(11, cycle7.siblings)
        val next7 = clock.nextThreshold(Level.helion, after = Vector.c)
        assertEquals(Quarter.Valley, next7.quarter)
        assertInstant(2_886_087_806_395, next7.instant)

        // depth 8: index 12 (−4, valley); digits [12, 1]; local 5 of 9; next end at 2886086290.651
        val level8 = Level.of(7)!!
        val glyph8 = clock.glyph(level8, at = Vector.c)
        assertEquals(12, glyph8.index)
        assertEquals(-4, glyph8.value)
        assertEquals(0, glyph8.derivative)
        assertEquals(listOf(12, 1), clock.odometer(level8, at = Vector.c).digits)
        val cycle8 = clock.cycle(level8, at = Vector.c)
        assertEquals(5, cycle8.local)
        assertEquals(9, cycle8.siblings)
        val next8 = clock.nextThreshold(level8, after = Vector.c)
        assertEquals(Quarter.End, next8.quarter)
        assertInstant(2_886_086_290_651, next8.instant)

        // solar: sync 7987; start 2061-06-12T16:31:59.691Z; phase 0.770510076;
        // drift −81000.1249 s; digits [12, 5, 4]; next end at 2886165109.343
        val sync = clock.sync(at = Vector.c)
        assertEquals(7987, sync.number)
        assertEquals("2061-06-12T16:31:59.691Z", isoUTC(sync.start))
        assertEquals(0.770510076, sync.phase.value, 1e-9)
        assertEquals(-81000.1249, sync.driftMicroseconds.toDouble() / 1_000_000, 0.00006)
        assertEquals(listOf(12, 5, 4), clock.syncOdometer(at = Vector.c).digits)
        assertEquals(Quarter.End, sync.next.quarter)
        assertInstant(2_886_165_109_343, sync.next.instant)
    }

    // Anchor

    @Test
    fun anchorPlusOneSecond() {
        // "Unix 125593320.816 (one second after the anchor eclipse) gives
        //  sync 0, drift 0 and digits [0, 0, 0]."
        val sync = clock.sync(at = Vector.anchorPlusOneSecond)
        assertEquals(0, sync.number)
        assertEquals(0, sync.driftMicroseconds)
        assertEquals(listOf(0, 0, 0), clock.syncOdometer(at = Vector.anchorPlusOneSecond).digits)

        assertEquals(20, clock.anchorOrdinal)
        val anchor = clock.eclipse(clock.anchorOrdinal)!!
        assertEquals(1_000_000, Vector.anchorPlusOneSecond.microseconds(since = anchor))
        assertEquals(anchor, sync.start)
        assertEquals(anchor, sync.nominal)
    }

    // Pentads (SPEC §7.5; DESIGN.md: "Pentad II Helion 2" at A)

    @Test
    fun pentadAtA() {
        val pentad = clock.pentad(at = Vector.a)
        assertEquals(4820, pentad.sync)
        assertEquals(1, pentad.index)
        assertEquals(2, pentad.helion)
        assertEquals(5, pentad.helions)
        assertFalse(pentad.isHypopentad)
        assertEquals("Pentad II", pentad.name)
        assertEquals("⬠II", pentad.mark)
        assertEquals("Pentad II, 2nd Helion", pentad.text(PentadForm.Full, withHelion = true))
        assertEquals("⬠II·2", pentad.text(PentadForm.Short, withHelion = true))
        assertEquals("P2.2", pentad.text(PentadForm.Ascii, withHelion = true))
        assertTrue(pentad.start <= Vector.a && Vector.a < pentad.end)

        // The four Pentads of the sync tile it; the last is the Hypopentad.
        val sync = clock.sync(number = 4820)
        val parts = (0 until Pentad.perSync).map { clock.pentad(sync = 4820, index = it) }
        assertEquals(listOf("Pentad I", "Pentad II", "Pentad III", "Hypopentad"), parts.map { it.name })
        assertEquals(listOf(5, 5, 5, 4), parts.map { it.helions })
        assertEquals(Sync.helions, parts.sumOf { it.helions })
        assertEquals(listOf(false, false, false, true), parts.map { it.isHypopentad })
        assertEquals(sync.start, parts.first().start)
        assertEquals(sync.end, parts.last().end)
        for ((earlier, later) in parts.zipWithNext()) {
            assertEquals(later.start, earlier.end)
        }
        assertEquals("◻", parts[3].mark)
        assertEquals("H", parts[3].text(PentadForm.Ascii))
        // A Pentad asked for by number has no running Helion to name.
        assertEquals(0, parts[1].helion)
        assertNull(parts[1].text(PentadForm.Full, withHelion = true))
        assertRefused<FractonicaException.InvalidArgument> { clock.pentad(sync = 4820, index = 4) }
    }

    // The constants the vectors are given under

    @Test
    fun referenceConfiguration() {
        assertEquals(141, clock.series)
        assertEquals(70, clock.eclipseCount)
        assertEquals(Level.helion, Sync.level)
        assertEquals(19, Sync.helions)
        assertEquals(4, Sync.nominalDays)
        assertEquals("3.1.0", Fractonica.specVersion)
        assertFalse(Fractonica.coreVersion.isEmpty())
    }
}
