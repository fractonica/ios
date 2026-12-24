package org.fractonica.clock.screens.ladder

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import org.fractonica.clock.screens.chrome.BackSwipe
import org.fractonica.look.LocalDesignSpace
import org.fractonica.look.designFrame

/** One finger on a hit area, from its touch to its lift, in design points. */
class Finger(val start: Offset) {
    enum class Phase { Began, Moved, Lifted, Cancelled }

    var phase = Phase.Began
        internal set
    var point = start
        internal set

    /** Design points a second. Read when the finger lifts, else zero. */
    var velocity = Offset.Zero
        internal set

    val moved: Offset get() = point - start

    /** Where a throw would have carried it on to. */
    val predicted: Offset get() = point + velocity * BackSwipe.THROW
}

/**
 * A hit area at `frame` that tells every step of one finger's way over it: once with [Finger.Phase.Began], then for every
 * move, and in the end either `Lifted` or `Cancelled` (the system took the touch, or the area left the screen).
 */
@Composable
fun Modifier.follows(frame: Rect, onFinger: (Finger) -> Unit): Modifier {
    val space = LocalDesignSpace.current
    val tell by rememberUpdatedState(onFinger)
    return designFrame(frame).pointerInput(frame, space) {
        val scale = space.scale * density
        awaitEachGesture {
            val down = awaitFirstDown()
            down.consume()
            val speed = VelocityTracker().apply { addPointerInputChange(down) }
            val finger = Finger(frame.topLeft + down.position / scale)
            var ending = Finger.Phase.Cancelled
            try {
                tell(finger)
                finger.phase = Finger.Phase.Moved
                while (ending == Finger.Phase.Cancelled) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    // Consumed by somebody else: the touch is not ours any more.
                    if (change.isConsumed) break
                    speed.addPointerInputChange(change)
                    finger.point = frame.topLeft + change.position / scale
                    change.consume()
                    if (change.pressed) tell(finger) else ending = Finger.Phase.Lifted
                }
            } finally {
                if (ending == Finger.Phase.Lifted) finger.velocity = speed.calculateVelocity().let { Offset(it.x, it.y) / scale }
                finger.phase = ending
                tell(finger)
            }
        }
    }
}
