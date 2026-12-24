package org.fractonica.instruments

import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A microphone's sound on its way to the hub, where the phone does not turn it to the rate itself. */
class SoundTests {
    private fun turned(from: Int, to: Int, frequency: Int, length: Int = from / 50, seconds: Int = 5): List<Short> {
        val turner = SoundTurner(from, to)
        val heard = CopyOnWriteArrayList<List<Short>>()
        for (block in 0 until from * seconds / length) {
            val sound = ShortArray(length) { (16384 * sin(2 * PI * frequency * (block * length + it) / from)).toInt().toShort() }
            turner.turn(sound) { samples, count -> heard += samples.take(count) }
        }
        return heard.flatten()
    }

    @Test
    fun anySoundBecomesTheRateThatWasAskedFor() {
        for ((from, to) in listOf(44_100 to 48_000, 48_000 to 16_000, 24_000 to 48_000, 48_000 to 44_100, 48_000 to 8_000)) {
            val heard = turned(from, to, 440)
            // Less than a block is held back at the beginning, and nothing after it.
            assertEquals("five seconds: $from to $to", 5.0 * to, heard.size.toDouble(), to * 0.025)
            val middle = heard.subList(heard.size / 4, heard.size * 3 / 4)
            assertEquals("as loud as it was", 16_384.0, middle.max().toDouble(), 500.0)
            val crossings = middle.zipWithNext().count { (one, next) -> one < 0 && next >= 0 }
            assertEquals("no gap from block to block", 440.0, crossings.toDouble() / middle.size * to, 1.0)
            assertTrue("no click either", middle.zipWithNext().all { (one, next) -> Math.abs(next - one) <= 16_384 * 2 * PI * 440 / to + 20 })
        }
    }

    /** What the lower rate cannot carry would come back as another tone. */
    @Test
    fun whatIsTooHighIsLeftOut() {
        val heard = turned(48_000, 8_000, 5_000)
        assertTrue("${heard.drop(200).max()}", heard.drop(200).all { Math.abs(it.toInt()) < 60 })
        assertTrue("and what it can carry is there", turned(48_000, 8_000, 3_000).drop(200).max() > 15_500)
    }

    @Test
    fun blocksOfAnyLengthAreTheSameSound() {
        val even = turned(44_100, 48_000, 1000)
        val odd = turned(44_100, 48_000, 1000, length = 441 / 7)
        val apart = even.zip(odd) { one, other -> Math.abs(one - other) }
        assertTrue("${apart.size}", apart.size > 4.9 * 48_000)
        assertTrue("rounded otherwise at the most: ${apart.max()}", apart.max() <= 1)
    }
}
