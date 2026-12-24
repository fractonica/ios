package org.fractonica.link

import java.util.concurrent.CancellationException

/**
 * A moment of a clock that runs evenly, whatever happens to the wall clock, and goes on while the device sleeps.
 *
 * The JVM's own even clock stands still while a phone sleeps. An Android app gives the one that does not, once, before
 * anything else starts: `Tick.clock = TickClock { SystemClock.elapsedRealtimeNanos() }`.
 */
@JvmInline
value class Tick private constructor(private val nanoseconds: Long) {
    /** How long ago it was, in seconds. */
    val age: Double get() = (clock.nanoseconds() - nanoseconds) / 1e9

    companion object {
        @Volatile
        var clock: TickClock = TickClock { System.nanoTime() }

        val now: Tick get() = Tick(clock.nanoseconds())
    }
}

/** Where [Tick] reads the time: nanoseconds since any moment that stays the same while the process runs. */
fun interface TickClock {
    fun nanoseconds(): Long
}

/**
 * What [block] gives, or `null` when it throws: Swift's `try?`. A cancellation is no failure and goes on up, so this is safe
 * around suspending calls too. (`:kit` has the same for those who do not know this module.)
 */
inline fun <T> attempt(block: () -> T): T? = try {
    block()
} catch (cancellation: CancellationException) {
    throw cancellation
} catch (_: Exception) {
    null
}
