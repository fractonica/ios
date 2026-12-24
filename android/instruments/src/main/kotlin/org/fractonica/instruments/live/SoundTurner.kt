package org.fractonica.instruments

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Turns a microphone's sound into the rate the hub asked for, where the phone does not do that itself. In order and from one
 * thread.
 *
 * Each sample is a weighted sum of those around its moment (a windowed sinc, cut below half of the lower rate, so that nothing
 * folds back into what is heard).
 */
internal class SoundTurner(private val from: Int, private val to: Int) {
    private val cut = min(1.0, to / from.toDouble()) * 0.94

    /** Samples to each side: sixteen waves of the highest tone that passes. */
    private val reach = ceil(16 / cut).toInt()

    /** The weights by distance, `fine` for each sample, so that the sine is not reckoned for every one. */
    private val weights = FloatArray((reach + 1) * fine + 2) { weight(it / fine.toDouble()).toFloat() }

    /** What was heard and is still needed. It begins with silence, so that the first sample has something before it. */
    private var heard = FloatArray(reach)

    /** Where the next sample lies in [heard], in samples of the source. */
    private var next = reach.toDouble()
    private var turned = ShortArray(0)

    private fun weight(distance: Double): Double {
        if (distance >= reach) return 0.0
        val x = PI * distance * cut
        val window = 0.42 + 0.5 * cos(PI * distance / reach) + 0.08 * cos(2 * PI * distance / reach)
        return cut * window * if (x == 0.0) 1.0 else sin(x) / x
    }

    /** Hands over the samples of a block. Their number may differ by one from block to block. */
    fun turn(block: ShortArray, count: Int = block.size, take: (ShortArray, Int) -> Unit) {
        val all = heard.copyOf(heard.size + count)
        for (i in 0 until count) all[heard.size + i] = block[i].toFloat()
        val step = from / to.toDouble()
        val most = (count / step).toInt() + 2
        if (turned.size < most) turned = ShortArray(most)
        var made = 0
        while (next + reach < all.size) {
            val first = floor(next).toInt() - reach + 1
            var sum = 0f
            for (i in maxOf(first, 0)..floor(next).toInt() + reach) {
                val at = (if (i > next) i - next else next - i) * fine
                val whole = at.toInt()
                val part = (at - whole).toFloat()
                sum += all[i] * (weights[whole] * (1 - part) + weights[whole + 1] * part)
            }
            turned[made++] = sum.roundToInt().coerceIn(-32768, 32767).toShort()
            next += step
        }
        val done = maxOf(0, floor(next).toInt() - reach)
        heard = all.copyOfRange(done, all.size)
        next -= done
        if (made > 0) take(turned, made)
    }

    private companion object {
        const val fine = 64
    }
}
