package org.fractonica.kit

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The edges of the clock's domain: outside the catalogue nothing is read and nothing is extrapolated (SPEC §2.2;
 * design/README.md, ruling 7), and at the closing instant nothing comes "next".
 */
class CatalogueEdgeTests {
    private val before: Instant get() = clock.first.advanced(byMicroseconds = -1)
    private val after: Instant get() = clock.last.advanced(byMicroseconds = 1)

    @Test
    fun domain() {
        // "Solar Saros 141: 70 eclipses, 1613-05-19 .. 2857-06-13"
        assertEquals(1613, CivilTime(clock.first).year)
        assertEquals(5, CivilTime(clock.first).month)
        assertEquals(19, CivilTime(clock.first).day)
        assertEquals(2857, CivilTime(clock.last).year)
        assertEquals(6, CivilTime(clock.last).month)
        assertEquals(13, CivilTime(clock.last).day)
        assertEquals(clock.first, clock.eclipse(0))
        assertEquals(clock.last, clock.eclipse(clock.eclipseCount - 1))
        assertNull(clock.eclipse(clock.eclipseCount))
        assertNull(clock.eclipse(-1))
        assertEquals(clock.first..clock.last, clock.range)

        assertTrue(clock.first in clock)
        assertTrue(clock.last in clock)
        assertTrue(Vector.a in clock)
        assertFalse(before in clock)
        assertFalse(after in clock)

        // "time travel clamps to the catalogue"
        assertEquals(clock.first, clock.clamped(before))
        assertEquals(clock.last, clock.clamped(after))
        assertEquals(Vector.a, clock.clamped(Vector.a))
        assertEquals(clock.first, clock.clamped(Instant(Long.MIN_VALUE + 1)))
        assertEquals(clock.last, clock.clamped(Instant(Long.MAX_VALUE)))
    }

    @Test
    fun everyReadingIsRefusedOutside() {
        for (instant in listOf(before, after, Instant(-40_000_000_000_000_000))) {
            assertRefused<FractonicaException.OutOfRange> { clock.position(at = instant) }
            assertRefused<FractonicaException.OutOfRange> { clock.cycle(Level.helion, at = instant) }
            assertRefused<FractonicaException.OutOfRange> { clock.nextThreshold(Level.helion, after = instant) }
            assertRefused<FractonicaException.OutOfRange> { clock.glyph(Level.helion, at = instant) }
            assertRefused<FractonicaException.OutOfRange> { clock.odometer(Level.helion, at = instant) }
            assertRefused<FractonicaException.OutOfRange> { clock.sync(at = instant) }
            assertRefused<FractonicaException.OutOfRange> { clock.syncOdometer(at = instant) }
            assertRefused<FractonicaException.OutOfRange> { clock.pentad(at = instant) }
            assertRefused<FractonicaException.OutOfRange> { clock.date(at = instant) }
            assertRefused<FractonicaException.OutOfRange> { clock.interval(at = instant) }
            assertRefused<FractonicaException.OutOfRange> { clock.span(from = instant, to = Vector.a) }
            assertRefused<FractonicaException.OutOfRange> { clock.span(from = Vector.a, to = instant) }
            assertRefused<FractonicaException.OutOfRange> { clock.instant(byStepping = Unit.Helion, by = 1, from = instant) }
        }
    }

    @Test
    fun argumentErrorsWinOverRangeErrors() {
        // A level the clock does not read, asked outside the catalogue: the argument is reported.
        val deep = Level.of(22)!!
        assertFalse(deep.isClockLevel)
        assertRefused<FractonicaException.InvalidArgument> { clock.cycle(deep, at = before) }
        assertRefused<FractonicaException.InvalidArgument> { clock.cycle(deep, at = Vector.a) }
        assertRefused<FractonicaException.InvalidArgument> { clock.odometer(Level.helion, at = before, strokes = 6) }
        assertRefused<FractonicaException.InvalidArgument> { clock.odometer(Level.helion, at = Vector.a, digits = 5) }
        assertRefused<FractonicaException.InvalidArgument> { clock.odometer(Level.helion, at = Vector.a, strokes = 0) }
        assertRefused<FractonicaException.InvalidArgument> { clock.glyph(Level.helion, at = Vector.a, strokes = 300) }
        assertEquals(0, clock.cycleCount(deep))
    }

    @Test
    fun theOpeningInstant() {
        val date = clock.date(at = clock.first)
        assertEquals("α#1 β#1 γ#1 δ#1 ε#1 1η 0ι 0λ 0ν", date.stamp)
        for (level in Level.clockLevels) {
            val cycle = clock.cycle(level, at = clock.first)
            assertEquals("$level", 0, cycle.index)
            assertEquals("$level", clock.first, cycle.start)
            assertEquals("$level", Fraction.zero, cycle.phase)
            assertEquals("$level", Quarter.Peak, cycle.quarter)
            assertEquals("$level", listOf(0, 0), clock.odometer(level, at = clock.first).digits)
        }
        // The first sync is partial: no sync reading, but its Pentad answers.
        assertRefused<FractonicaException.OutOfRange> { clock.sync(at = clock.first) }
        clock.pentad(at = clock.first)
        assertEquals(0, clock.position(at = clock.first).ordinal)
        assertEquals(0, clock.position(at = clock.first).numerator)
        assertEquals(clock.first, clock.instant(atPosition = 0, over = 1))
    }

    @Test
    fun theClosingInstant() {
        val last = clock.last
        // It belongs to the last cycle, which is clipped there: instant == end.
        for (level in Level.clockLevels.filter { it.index <= 18 }) {
            val cycle = clock.cycle(level, at = last)
            assertEquals("$level", last, cycle.end)
            assertEquals("$level", clock.cycleCount(level) - 1, cycle.index)
            // Nothing comes later: no next threshold, no next odometer change.
            val next = clock.nextThreshold(level, after = last)
            assertNull("$level", next.instant)
            assertNull("$level", clock.odometer(level, at = last).nextChange)
        }
        assertTrue(clock.cycle(Level.alpha, at = last).isClipped)
        assertEquals("Alpha Octadecafracton", clock.cycle(Level.alpha, at = last).name)
        clock.date(at = last)
        clock.pentad(at = last)
        // One microsecond earlier there is a next: the closing instant itself.
        val justBefore = last.advanced(byMicroseconds = -1)
        assertEquals(last, clock.nextThreshold(Level.helion, after = justBefore).instant)
        assertEquals(last, clock.odometer(Level.helion, at = justBefore).nextChange)
        // Position count − 1 is the closing instant; beyond it there is none.
        assertEquals(last, clock.instant(atPosition = clock.eclipseCount - 1L, over = 1))
        assertNull(clock.instant(atPosition = clock.eclipseCount.toLong(), over = 1))
        assertNull(clock.instant(atPosition = 1, over = 0))
        assertEquals(clock.eclipseCount - 2, clock.position(at = last).ordinal)
        // The points of the last Alpha beyond the catalogue are missing.
        val points = clock.points(Level.alpha, index = clock.cycleCount(Level.alpha) - 1)
        assertNotNull(points.start)
        assertNull(points.end)
        assertRefused<FractonicaException.OutOfRange> { clock.cycle(Level.alpha, index = clock.cycleCount(Level.alpha)) }
        assertRefused<FractonicaException.OutOfRange> { clock.sync(number = 1_000_000) }
    }

    @Test
    fun nextInstantsShowTheNewState() {
        // "Sleep until next_change, then redraw": the reading at the returned
        // instant is the new state, one microsecond earlier the old one.
        var instant = Vector.a
        var digits = clock.odometer(Level.helion, at = instant).digits
        repeat(20) {
            val odometer = clock.odometer(Level.helion, at = instant)
            val next = odometer.nextChange!!
            assertTrue(next > instant)
            assertEquals(digits, clock.odometer(Level.helion, at = next.advanced(byMicroseconds = -1)).digits)
            val changed = clock.odometer(Level.helion, at = next).digits
            assertNotEquals(digits, changed)
            digits = changed
            instant = next
        }
        // The same for thresholds, and they come in order Peak, Node, Valley, End.
        val threshold = clock.nextThreshold(Level.preon, after = Vector.a)
        val at = threshold.instant!!
        val cycleBefore = clock.cycle(Level.preon, at = at.advanced(byMicroseconds = -1))
        val cycleAt = clock.cycle(Level.preon, at = at)
        assertEquals(threshold.quarter, cycleBefore.quarter)
        assertNotEquals(cycleBefore.quarter, cycleAt.quarter)
    }

    @Test
    fun cyclesTileAndNest() {
        val helion = clock.cycle(Level.helion, at = Vector.a)
        assertTrue(helion.start <= Vector.a && Vector.a < helion.end)
        assertEquals(helion.start, clock.cycle(Level.helion, index = helion.index).start)
        assertEquals(helion.end, clock.cycle(Level.helion, index = helion.index + 1).start)

        // The five points: start, three thresholds, end.
        val points = clock.points(of = helion)
        assertEquals(helion.start, points.start)
        assertEquals(helion.end, points.end)
        assertEquals(helion.end, points[Quarter.End])
        val ordered = listOf(points.start, points.peak, points.node, points.valley, points.end).map { it!! }
        assertEquals(ordered.sorted(), ordered)
        assertEquals(points[Quarter.End], clock.nextThreshold(Level.helion, after = Vector.a).instant)

        // Parent and children, by the header's recipes.
        val parent = clock.parent(of = helion)!!
        assertEquals(5, parent.level.index)
        assertEquals(clock.cycle(Level.of(5)!!, at = Vector.a).index, parent.index)
        assertTrue(parent.start <= helion.start && helion.end <= parent.end)
        assertNull(clock.parent(of = clock.cycle(Level.alpha, at = Vector.a)))

        val children = clock.children(of = helion)
        assertEquals(Level.helion.factor, children.size)
        assertEquals(9, children.size)
        assertEquals(helion.start, children.first().start)
        assertEquals(helion.end, children.last().end)
        assertEquals((0 until 9).toList(), children.map { it.local })
        for ((earlier, later) in children.zipWithNext()) {
            assertEquals(later.start, earlier.end)
        }
        assertEquals(clock.cycle(Level.of(7)!!, at = Vector.a).index, children[7].index)
        // Further down and up, by the same recipes: the Preons complete in
        // the running Helion are the reading's 29ι.
        val preon = clock.cycle(Level.preon, at = Vector.a)
        val firstPreon = helion.firstDescendantIndex(at = Level.preon)!!
        assertEquals(29, preon.index - firstPreon)
        assertEquals(helion.start, clock.cycle(Level.preon, index = firstPreon).start)
        assertEquals(helion.index, preon.ancestorIndex(at = Level.helion))
        assertEquals(5L, preon.ancestorIndex(at = Level.alpha)) // α#6
        assertEquals(helion.index, helion.firstDescendantIndex(at = Level.helion))
        assertEquals(helion.firstChildIndex, helion.firstDescendantIndex(at = Level.of(7)!!))
        assertEquals(helion.parentIndex, helion.ancestorIndex(at = Level.of(5)!!))
        assertNull(helion.firstDescendantIndex(at = Level.alpha))
        assertNull(helion.ancestorIndex(at = Level.preon))

        // The last Alpha is clipped: it has fewer children than its factor.
        val lastAlpha = clock.cycle(Level.alpha, at = clock.last)
        assertTrue(clock.children(of = lastAlpha).size < Level.alpha.factor)
        assertTrue(clock.children(of = clock.cycle(Level.clockMax, at = Vector.a)).isEmpty())
    }

    @Test
    fun anotherSeries() {
        // The type does not preclude other series: a catalogue from a table
        // of our own (Saros 141's first eclipses, shifted) reads like any other.
        val table = (0 until 30).map { clock.eclipse(it)!!.microseconds / 1000 + 86_400_000 }.toLongArray()
        val other = Catalogue(series = 145, eclipseUnixMilliseconds = table)
        assertEquals(145, other.series)
        assertEquals(30, other.eclipseCount)
        assertEquals(Instant.ofUnixMilliseconds(table[0]), other.first)
        assertEquals(Instant.ofUnixMilliseconds(table[29]), other.last)
        assertEquals("α#1 β#1 γ#1 δ#1 ε#1 1η 0ι 0λ 0ν", other.date(at = other.first).stamp)
        assertEquals(0, other.anchorOrdinal % 4)
        assertNotEquals(clock, other)
        assertEquals(Catalogue.saros141, clock)
        assertEquals(0, other.cycle(Level.helion, at = other.first).index)

        assertRefused<FractonicaException.InvalidArgument> { Catalogue(series = 1, eclipseUnixMilliseconds = longArrayOf(0)) }
        assertRefused<FractonicaException.InvalidArgument> { Catalogue(series = 1, eclipseUnixMilliseconds = longArrayOf(5, 5)) }
        assertRefused<FractonicaException.InvalidArgument> { Catalogue(series = 1, eclipseUnixMilliseconds = longArrayOf()) }
        assertRefused<FractonicaException.InvalidArgument> { Catalogue(series = 70000, eclipseUnixMilliseconds = longArrayOf(0, 1)) }
    }

    @Test
    fun instantConversions() {
        assertEquals(1_791_460_800_000_000, Instant.ofUnixSeconds(1_791_460_800)?.microseconds)
        assertEquals(125_593_320_816_000, Instant.ofUnixMilliseconds(125_593_320_816)?.microseconds)
        assertNull(Instant.ofUnixSeconds(Long.MAX_VALUE))
        assertNull(Instant.ofUnixMilliseconds(Long.MIN_VALUE))
        assertEquals(Vector.a, Instant.ofUnixSeconds(1_791_460_800.0))
        assertEquals(1_791_460_800.0, Vector.a.unixSeconds, 0.0)
        assertEquals(500_000, Instant.ofUnixSeconds(0.5).microseconds)
        assertTrue(Vector.b < Vector.a)
        assertEquals(5, Vector.a.advanced(byMicroseconds = 5).microseconds(since = Vector.a))
        assertTrue("the device clock is inside Saros 141 until 2857", Instant.now in clock)
    }

    @Test
    fun instantOfSecondsIsRoundedAndNeverOverflows() {
        // To the nearest microsecond, not cut: 1.6 µs is 2 µs, -1.6 µs is -2 µs.
        assertEquals(2, Instant.ofUnixSeconds(0.000_001_6).microseconds)
        assertEquals(-2, Instant.ofUnixSeconds(-0.000_001_6).microseconds)
        // Near the catalogue's opening (1613) the step of a Double of seconds is about 2 µs, so not every instant survives the trip;
        // rounding keeps every one within a microsecond (cutting lost up to two).
        for (offset in 0L until 2_000L) {
            val instant = clock.first.advanced(byMicroseconds = offset * 7)
            assertTrue("$instant", abs(Instant.ofUnixSeconds(instant.unixSeconds).microseconds(since = instant)) <= 1)
        }
        // In this century the trip is exact.
        for (offset in 0L until 2_000L) {
            val instant = Vector.a.advanced(byMicroseconds = offset * 7 + 3)
            assertEquals(instant, Instant.ofUnixSeconds(instant.unixSeconds))
        }
        // Seconds beyond what microseconds count are clamped.
        assertEquals(Long.MAX_VALUE, Instant.ofUnixSeconds(1e16).microseconds)
        assertEquals(Long.MIN_VALUE, Instant.ofUnixSeconds(-1e16).microseconds)
    }

    @Test
    fun errorsMirrorTheStatusCodes() {
        assertEquals(-1, FractonicaException.OutOfRange().statusCode)
        assertEquals(-2, FractonicaException.InvalidArgument().statusCode)
        assertEquals(-3, FractonicaException.Overflow().statusCode)
        assertEquals(-4, FractonicaException.BufferTooSmall().statusCode)
        assertEquals(-5, FractonicaException.Unparsable().statusCode)
        assertEquals(-6, FractonicaException.Refused().statusCode)
        assertEquals(-99, FractonicaException.Unknown(-99).statusCode)
        for (code in -7..-1) assertEquals(code, FractonicaException.of(code).statusCode)
    }
}
