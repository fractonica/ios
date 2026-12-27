package org.fractonica.clock.standby

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** What the screen saver shows, one after another (docs/design/standby.md, S1). */
enum class SaverVariant {
    /** The Helion's instrument with the Earth in it. */
    Ring,

    /** The Helion's name and the reading, large. */
    Reading,

    /** The mirrored Earth, the name between its two discs. */
    Earths,

    /** The Nuclide's flower with its stops. */
    Flower,

    /** The Earth's path through the Moon's frame. */
    Sky,

    /** The Octant's four glyphs. */
    Glyphs;

    val rawValue: String get() = name.lowercase()

    companion object {
        fun of(rawValue: String?): SaverVariant? = entries.find { it.rawValue == rawValue }
    }
}

/**
 * One showing: what, and where on the display.
 *
 * @param x where it stands in the room the display leaves it: −1 at the left, 1 at the right; `y` the same from the top down.
 * @param scale how large it is, of the largest that fits.
 */
data class SaverShowing(val variant: SaverVariant, val x: Float, val y: Float, val scale: Float) {
    companion object {
        /**
         * The places, one after another. There are seven and the variants are six, so that a variant comes to each of them in its
         * turn: no pixel is lit all the time (S3). Nothing is drawn at random: a picture can be made again.
         */
        val places: List<Triple<Float, Float, Float>> = listOf(
            Triple(0f, -0.5f, 0.94f), Triple(0.7f, 0.4f, 0.8f), Triple(-0.8f, -0.9f, 0.86f), Triple(0.3f, 0.9f, 0.9f),
            Triple(-0.5f, 0.2f, 0.78f), Triple(0.9f, -0.2f, 0.84f), Triple(-0.2f, 0.7f, 0.88f),
        )

        /** The showing numbered `index`, from 0 on, without end. */
        fun at(index: Int): SaverShowing {
            val (x, y, scale) = places[index % places.size]
            return SaverShowing(SaverVariant.entries[index % SaverVariant.entries.size], x, y, scale)
        }
    }
}

/**
 * The screen saver as a clock: faces that fade in and out, one after another, each at another place, against burning in. It is
 * started by hand, or in standby by itself when nobody has touched the display for a while; any touch or key ends it.
 *
 * @param idle the time it comes back after.
 * @param only the one variant shown (`--saver`); `null`: all of them, in their turn.
 */
class SaverModel(private val idle: Duration, private val scope: CoroutineScope, isUp: Boolean = false, val only: SaverVariant? = null) {
    var isUp: Boolean by mutableStateOf(isUp)
        private set

    /** Whether it may come by itself now: nothing is filmed, written or played. */
    var mayStart: () -> Boolean = { true }
    private var touched = TimeSource.Monotonic.markNow()
    private var waiting: Job? = null

    /** The showing numbered `index`, from 0 on. */
    fun showing(index: Int): SaverShowing = only?.let { SaverShowing(it, 0f, 0f, 0.94f) } ?: SaverShowing.at(index)

    fun start() {
        isUp = true
    }

    fun end() {
        touch()
        isUp = false
    }

    /** The display was touched, or a key pressed. */
    fun touch() {
        touched = TimeSource.Monotonic.markNow()
    }

    /** Whether it comes back by itself. */
    fun comesBack(does: Boolean) {
        waiting?.cancel()
        waiting = null
        if (!does) return
        touch()
        waiting = scope.launch { while (isActive) delay(look()) }
    }

    /** Starts when it is time to; answers how long until it looks again. */
    private fun look(): Duration {
        val left = idle - touched.elapsedNow()
        if (left > Duration.ZERO) return left
        // What is filmed or written is no touch: the wait begins anew after it.
        if (mayStart()) start() else touch()
        return idle
    }

    companion object {
        /** How many Flavons each variant stands, its fades among them. */
        const val SHOWS_FLAVONS = 2

        /** With standby on it comes back after this many Flavons without a touch. */
        const val IDLE_FLAVONS = 3

        /** How long a fade takes. */
        val FADE = 3.seconds
    }
}
