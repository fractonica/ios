package org.fractonica.clock

import org.fractonica.clock.VectorA.a
import org.fractonica.clock.VectorA.clock
import org.fractonica.clock.VectorA.outside
import org.fractonica.clock.model.ShimCoreGaps
import org.fractonica.clock.model.readings.SequenceReading
import org.fractonica.kit.Fractonica
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.fractonica.kit.Unit as ClockUnit

/**
 * SEQUENCE: the names of a Nuclide's Helions (SPEC §15.7) as the core gives them, gathered in its ζ cycles, going round without end; and
 * that pure mode says nothing Earthly.
 */
class SequenceTests {
    /** Vector A is in `… ε#7 34η …`, Jesse. */
    @Test
    fun theSequenceAtVectorA() {
        val reading = SequenceReading.read(clock, at = a)
        assertEquals((1..77).toList(), reading.entries.map { it.number })
        assertEquals("ζ", reading.groupLetter)
        // Every name is the core's, in order: Adam first, Jesus last; every one has its meaning (the closing entry the meaning of the name
        // it is shown by).
        for (entry in reading.entries) {
            assertEquals(Fractonica.helionName(entry.number), entry.name)
            assertEquals("${entry.number}η", entry.term)
            assertEquals(if (entry.isClosing) ShimCoreGaps.closingMeaning else ShimCoreGaps.helionMeaning(entry.number), entry.meaning)
        }
        assertEquals("man, of the ground", reading.entries[0].meaning)
        assertEquals("gift", reading.entries[33].meaning)
        assertEquals("Adam", reading.entries.first().name)
        assertEquals("Jesus", reading.entries.last().name)

        // The running Helion is 34η, Jesse: the first of the fourth ζ.
        val jesse = reading.entries[reading.running!!]
        assertEquals("Jesse", jesse.name)
        assertEquals("1 of 11", jesse.place)
        assertEquals("4 of 7", jesse.groupPlace)
        assertTrue(jesse.opensGroup)
        assertTrue(jesse.start <= a && a < jesse.end)

        // Seven ζ of eleven, each opened by its first Helion.
        assertEquals((0 until 7).toSet(), reading.entries.map { it.group }.toSet())
        for (group in 0 until 7) {
            val members = reading.entries.filter { it.group == group }
            assertEquals((0 until 11).toList(), members.map { it.local })
            assertTrue(members.all { it.siblings == 11 && it.groupPlace == "${group + 1} of 7" })
            assertEquals(1, members.count { it.opensGroup })
        }

        // One entry closes the circle: the 77th, Jesus, shown as YHWH.
        assertEquals(1, reading.entries.count { it.isClosing })
        val last = reading.entries.last()
        assertEquals("YHWH", last.closing)
        assertEquals("he who is", last.meaning)
        assertEquals("11 of 11", last.place)
        assertEquals("7 of 7", last.groupPlace)
    }

    /**
     * Round the circle from the running Helion, each name runs right after the one before it: the names before the running one, in the
     * next Nuclide.
     */
    @Test
    fun theTimesGoForwardRoundTheCircle() {
        // 34η, then 77η and the next Nuclide's 1η.
        for ((steps, name) in listOf(null to "Jesse", 43 to "Jesus", 44 to "Adam")) {
            val instant = if (steps == null) a else clock.instant(byStepping = ClockUnit.Helion, by = steps, from = a)
            val reading = SequenceReading.read(clock, at = instant)
            assertEquals(name, 77, reading.entries.size)
            val running = reading.running!!
            val shown = reading.entries[running]
            assertEquals(name, shown.name)
            assertTrue(name, shown.start <= instant && instant < shown.end)
            for (step in 1 until 77) {
                val previous = reading.entries[(running + step - 1) % 77]
                val entry = reading.entries[(running + step) % 77]
                assertEquals("$name: ${previous.name} → ${entry.name}", previous.end, entry.start)
            }
        }
    }

    @Test
    fun theCircleHasNoEnds() {
        val reading = SequenceReading.read(clock, at = a)
        for ((place, index) in listOf(0 to 0, 76 to 76, 77 to 0, 155 to 1, -1 to 76, -6 to 71, -77 to 0, -78 to 76)) {
            assertEquals("$place", index, reading.entryIndex(at = place))
        }
        assertNull(SequenceReading.empty.entryIndex(at = 0))
    }

    @Test
    fun outsideTheCatalogueTheNamesStayAndNoneRuns() {
        assertFalse(outside in clock)
        val reading = SequenceReading.read(clock, at = outside)
        assertEquals(77, reading.entries.size)
        assertNull(reading.running)
        assertEquals("YHWH", reading.entries.last().closing)
    }

    /** The shim's meanings: one for each of the 77 names, none outside them. */
    @Test
    fun everyNameHasAMeaning() {
        assertEquals(77, ShimCoreGaps.helionMeanings.size)
        for (number in 1..77) {
            val meaning = ShimCoreGaps.helionMeaning(number)!!
            assertTrue("$number", meaning.isNotEmpty())
            assertEquals("$number", meaning.trim(), meaning)
        }
        for (number in listOf(0, 78, -1, 255)) assertNull("$number", ShimCoreGaps.helionMeaning(number))
        assertEquals("father of many", ShimCoreGaps.helionMeaning(21)) // Abraham
        assertEquals("YHWH saves", ShimCoreGaps.helionMeaning(77)) // Jesus
        // Only the last of the core's names closes the circle; it is shown as YHWH, and its meaning is that name's.
        assertEquals(listOf(77), (-1..80).filter(ShimCoreGaps::isClosing))
        assertEquals("he who is", ShimCoreGaps.shownMeaning(77))
        assertEquals("gift", ShimCoreGaps.shownMeaning(34))
        assertNull(ShimCoreGaps.shownMeaning(78))
    }

    @Test
    fun pureSequenceCarriesNoEarthText() {
        val texts = listOf(a, outside).map { SequenceReading.read(clock, at = it) }.flatMap { reading ->
            reading.entries.flatMap { listOf(it.term, it.name, it.closing.orEmpty(), it.meaning, it.place, it.groupPlace) } + reading.groupLetter
        }
        assertTrue(texts.size > 900)
        PureText.assertPure(texts)
    }
}
