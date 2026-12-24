package org.fractonica.clock.screens.chrome

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.fractonica.look.LocalReduceMotion
import org.fractonica.look.LocalTheme

/** How far a swipe back has moved the screen in front. While it moves, the screen behind is drawn under it. */
class BackSwipe {
    /** Pixels, 0 at rest. Read it where it is drawn (`graphicsLayer { translationX = swipe.travel }`). */
    var travel by mutableFloatStateOf(0f)
        private set
    var isMoving by mutableStateOf(false)
        private set
    private var isSettling = false

    /** Where the screen underneath stands. */
    fun behind(width: Float): Float = (travel - width) * LAG

    /** The finger is here. */
    fun move(to: Float, width: Float) {
        if (isSettling) return
        isMoving = true
        travel = to.coerceIn(0f, width)
    }

    /**
     * The finger has let go: the screen slides out, and then `go` takes it away, or it returns. After `go` it stays where it
     * is: whoever took the screen away calls [reset], in `go` itself, or lets it go with the screen.
     */
    suspend fun settle(leaves: Boolean, width: Float, reduceMotion: Boolean, go: () -> Unit) {
        if (isSettling || !isMoving) return
        isSettling = true
        try {
            animate(travel, if (leaves) width else 0f, animationSpec = if (reduceMotion) snap() else tween(200, easing = easeOut)) { place, _ -> travel = place }
        } finally {
            isSettling = false
            if (leaves) go() else reset()
        }
    }

    fun reset() {
        travel = 0f
        isMoving = false
    }

    companion object {
        /** How far behind the finger the screen underneath lies, as a part of the width: it slides in as the one in front slides out. */
        const val LAG = 0.3f

        /** The strip at the screen's left edge a swipe begins in, in dp: the empty margin of every screen. */
        const val EDGE = 18f

        /** How far a throw carries on, in seconds of its speed: iOS's predicted end of a drag. */
        const val THROW = 0.25f
        private val easeOut = CubicBezierEasing(0f, 0f, 0.58f, 1f)

        /** Whether a swipe let go here goes back: past a third of the width, or thrown past half of it. */
        fun leaves(travel: Float, thrown: Float, width: Float): Boolean =
            travel > 0 && thrown > travel * 0.5f && (travel > width / 3 || thrown > width / 2)
    }
}

/**
 * The strip along the left edge that a swipe back begins in. The screen follows the finger; let go early, it returns. With
 * the system's bars hidden the system leaves this edge to the app; its own Back is handled apart ([LeavesBySwipe], the root).
 *
 * @param width of the screen, in pixels.
 * @param allows whether the screen leaves when the swipe is let go far enough. A screen with something to ask first answers
 *   no here and asks.
 */
@Composable
fun BackEdge(swipe: BackSwipe, width: Float, allows: () -> Boolean = { true }, go: () -> Unit) {
    val scope = rememberCoroutineScope()
    val reduceMotion by rememberUpdatedState(LocalReduceMotion.current)
    val mayLeave by rememberUpdatedState(allows)
    val leave by rememberUpdatedState(go)
    Box(
        Modifier.width(BackSwipe.EDGE.dp).fillMaxHeight().pointerInput(swipe, width) {
            fun settle(leaves: Boolean) {
                scope.launch { swipe.settle(leaves, width, reduceMotion) { leave() } }
            }
            awaitEachGesture {
                val down = awaitFirstDown()
                val speed = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
                var isHeld = false
                var hasEnded = false
                try {
                    while (!hasEnded) {
                        val finger = awaitPointerEvent().changes.find { it.id == down.id } ?: break
                        val moved: Offset = finger.position - down.position
                        if (finger.changedToUpIgnoreConsumed()) {
                            hasEnded = true
                            // Consumed: the system took the touch away, and the screen returns.
                            if (isHeld) settle(!finger.isConsumed && BackSwipe.leaves(moved.x, moved.x + speed.calculateVelocity().x * BackSwipe.THROW, width) && mayLeave())
                        } else {
                            speed.addPosition(finger.uptimeMillis, finger.position)
                            if (!isHeld && moved.getDistance() < 6.dp.toPx()) continue
                            isHeld = true
                            finger.consume()
                            swipe.move(moved.x, width)
                        }
                    }
                } finally {
                    if (isHeld && !hasEnded) settle(false)
                }
            }
        },
    )
}

/**
 * A screen that covers the whole display (the composer, the cameras) and is left by the same swipe or by the system's Back,
 * with what it covers seen under it. It paints its own ground, so that a swipe uncovers what is under it.
 *
 * @param isOn off while leaving would lose what runs (a filming).
 * @param allows asked when the swipe is let go; `false` keeps the screen.
 */
@Composable
fun LeavesBySwipe(
    modifier: Modifier = Modifier, isOn: Boolean = true, allows: () -> Boolean = { true }, go: () -> Unit, content: @Composable BoxScope.() -> Unit,
) {
    val swipe = remember { BackSwipe() }
    val ground = LocalTheme.current.palette.void
    BackHandler(enabled = isOn) { if (allows()) go() }
    BoxWithConstraints(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().graphicsLayer { translationX = swipe.travel }.background(ground), content = content)
        if (isOn || swipe.isMoving) BackEdge(swipe, constraints.maxWidth.toFloat(), allows, go)
    }
}
