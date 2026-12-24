package org.fractonica.clock.screens.ladder

import androidx.compose.animation.core.animate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.fractonica.look.LocalReduceMotion
import org.fractonica.look.Motion

/**
 * Where a great wheel stands (the LADDER's, the SEQUENCE's): under a finger, or coming to rest on a row. Read [position] in
 * the drawing, so that turning the wheel composes nothing.
 */
@Stable
class Wheel(start: Int, private val scope: CoroutineScope, private val reduceMotion: () -> Boolean) {
    /** The scale position at the wheel's middle, fractional while it turns. */
    var position by mutableDoubleStateOf(start.toDouble())
        private set

    /** The row it rests on or is coming to rest on; `null` under a finger. */
    var rest: Int? = start
        private set

    /** A finger is on it: what moves the selection from elsewhere does not turn it. */
    var isHeld = false
    private var settling: Job? = null

    /** Follows the finger. */
    fun turn(to: Double) {
        settling?.cancel()
        rest = null
        position = to
    }

    /** Lets the wheel come to rest on a row. */
    fun settle(on: Int) {
        if (rest == on) return
        settling?.cancel()
        rest = on
        val from = position
        settling = scope.launch {
            animate(0f, 1f, animationSpec = Motion.Zoom.spec(reduceMotion())) { part, _ -> position = from + (on - from) * part }
        }
    }
}

@Composable
fun rememberWheel(start: Int): Wheel {
    val scope = rememberCoroutineScope()
    val reduceMotion by rememberUpdatedState(LocalReduceMotion.current)
    return remember(scope) { Wheel(start, scope) { reduceMotion } }
}

/** How far a finger may wander on a wheel and still be a tap or a long press, in design points. */
internal const val WHEEL_SLOP = 6f
