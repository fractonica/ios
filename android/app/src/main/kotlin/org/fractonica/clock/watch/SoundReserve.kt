package org.fractonica.clock.watch

import org.fractonica.link.client.SoundBlock
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The sound that has come and is not played yet. Playing begins when a little of it is there, so that a block that comes late is not
 * heard as a hole; when too much piles up, what is played jumps to now, so that one hears what happens and not what happened.
 */
class SoundReserve {
    // Between `played` and `end` lies what waits.
    private var samples = FloatArray(0)
    private var played = 0
    private var end = 0
    private var isFilling = true

    /** The rate of the sound that comes; 0 before any did. */
    @get:Synchronized
    var rate = 0
        private set

    private val count: Int get() = end - played

    /** How much waits, in seconds. */
    val seconds: Double @Synchronized get() = if (rate > 0) count.toDouble() / rate else 0.0

    @Synchronized
    fun put(sound: SoundBlock) {
        if (rate != sound.rate) {
            rate = sound.rate
            empty()
        }
        val room = if (count + sound.samples.size > samples.size) FloatArray(2 * (count + sound.samples.size)) else samples
        samples.copyInto(room, 0, played, end)
        end = count
        played = 0
        samples = room
        for (sample in sound.samples) samples[end++] = sample / 32_768f
        if (count > most * rate) played = end - (lead * rate).toInt()
    }

    /** Fills [into] with what comes next, and with silence where nothing is there. It takes no memory. */
    @Synchronized
    fun take(into: FloatArray) {
        if (isFilling && count > 0 && count >= (lead * rate).toInt()) isFilling = false
        val taken = if (isFilling) 0 else min(into.size, count)
        samples.copyInto(into, 0, played, played + taken)
        into.fill(0f, taken)
        played += taken
        // It ran dry: a little has to be there again before it goes on.
        if (taken < into.size) isFilling = true
    }

    @Synchronized
    fun empty() {
        played = 0
        end = 0
        isFilling = true
    }

    companion object {
        /** How much there is before it plays, in seconds. A proposed number, to be set by ear (watch-w1, D10). */
        const val lead = 0.3

        /** The most it may fall behind, in seconds. Proposed as well. */
        const val most = 1.5
    }
}

/** How loud it was, over the last while: one level for every 40 ms. It reaches [seconds] back. */
class SoundTrace(seconds: Double) {
    /** How many levels a full trace has. */
    val most: Int = max(1, (seconds / step).roundToInt())

    private val kept = ArrayDeque<Float?>()

    /** The next sample's number, as the stream counts them. */
    private var next: Int? = null

    // The sum of squares of a level that is not whole yet, and of how many samples.
    private var sum = 0.0
    private var count = 0

    /** Each 0 (silent) to 1, the newest last; `null` where nothing was heard. */
    val levels: List<Float?> @Synchronized get() = kept.toList()

    @Synchronized
    fun put(sound: SoundBlock) {
        val step = max(1, (SoundTrace.step * sound.rate).toInt())
        // What was lost on the way is a gap of its own length. The numbers begin anew at 2³², and so does this difference.
        val lost = next?.let { sound.first - it } ?: 0
        if (lost > step) {
            repeat(min(lost / step, most)) { kept.addLast(null) }
            begin()
        }
        next = sound.first + sound.samples.size
        for (sample in sound.samples) {
            val value = sample / 32_768.0
            sum += value * value
            if (++count < step) continue
            kept.addLast(level(of = sum / count))
            begin()
        }
        while (kept.size > most) kept.removeFirst()
    }

    /** Another stream begins: a mark's width of nothing before it. */
    @Synchronized
    fun `break`() {
        if (kept.lastOrNull() != null) repeat(6) { kept.addLast(null) }
        next = null
        begin()
    }

    private fun begin() {
        sum = 0.0
        count = 0
    }

    companion object {
        /** Seconds a level stands for. */
        const val step = 0.04

        /** The quietest that is drawn, in decibels under the loudest there is. */
        const val floor = 72.0

        /** Where the mean square of a sound stands between the floor and the loudest. */
        fun level(of: Double): Float = if (of > 0) (1 + 10 * log10(of) / floor).coerceIn(0.0, 1.0).toFloat() else 0f
    }
}
