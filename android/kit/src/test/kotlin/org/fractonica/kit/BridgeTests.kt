package org.fractonica.kit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CancellationException

/** What only the Kotlin kit has to hold: its own words for the core's, the texts and errors that cross JNI, and `attempt`. */
class BridgeTests {
    /** `Unit.name` and `Quarter.name` are Kotlin's own (an enum's `name` cannot be overridden): they must be the core's words. */
    @Test
    fun enumNamesAreTheCoresWords() {
        for (unit in Unit.entries) assertEquals(unit.name(plural = false), unit.name)
        for (quarter in Quarter.entries) assertEquals(quarter.name(lowercase = false), quarter.name)
    }

    /** One, two and three bytes of UTF-8 a character come across, both ways. */
    @Test
    fun textCrossesWhole() {
        assertEquals("ε#7 34η 29ι", clock.date(at = Vector.a).text(DateForm.Letters, finest = Unit.Preon).takeLast(11))
        assertEquals("⬠II", clock.pentad(at = Vector.a).mark)
        assertEquals("4\u202F820", Fractonica.count(4820))
        assertEquals("a - b", Fractonica.ascii("a − b"))
        assertRefused<FractonicaException.Unparsable> { FractonicaDate.parse("🌒 α#6") }
    }

    /** SPEC's functions keep no state: many threads read one clock. */
    @Test
    fun manyThreadsReadOneClock() {
        val expected = (0..500).map { clock.date(at = Vector.a.advanced(byMicroseconds = it * 1_000_000L)).stamp }
        val threads = List(8) {
            object : Thread() {
                var read = emptyList<String>()
                override fun run() {
                    read = (0..500).map { clock.date(at = Vector.a.advanced(byMicroseconds = it * 1_000_000L)).stamp }
                }
            }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join() }
        for (thread in threads) assertEquals(expected, thread.read)
    }

    @Test
    fun attemptSwallowsARefusalAndNeverACancellation() {
        assertNull(attempt { clock.date(at = clock.last.advanced(byMicroseconds = 1)) })
        assertEquals(Level.helion, attempt { Level.helion })
        assertThrows(CancellationException::class.java) { attempt { throw CancellationException() } }
        assertTrue(assertThrows(FractonicaException::class.java) { Glyph(index = 0, strokes = 6) }.message!!.isNotEmpty())
    }
}
