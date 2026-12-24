package org.fractonica.clock.instrument

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs

/** One turn of a mouse's wheel (or a scroll of a keyboard's touch pad), as a screen wants it. */
data class ScrollInput(
    /** Whole steps along the scale: +1 finer (wheel up, fingers up), −1 coarser. Zero when the scroll was a sideways one. */
    val steps: Int = 0,
    /**
     * A sideways scroll (or a shift-turned wheel): points of travel, positive when the fingers move right (the content
     * follows them). Zero when the scroll was an up-and-down one.
     */
    val pan: Float = 0f,
    /** Where the pointer was, in dp of the element that listens: convert it with `DesignSpace.designPoint`. */
    val location: Offset = Offset.Zero,
)

/** Points of travel that make one step: a click of a wheel counts as so many. */
private const val POINTS_PER_STEP = 36f

/**
 * Calls `onStep` with +1 (finer) or −1 (coarser) as the wheel turns the limb (DESIGN.md §8). Both axes turn it: up, or
 * fingers to the left, is finer. Put it on the box that fills a screen with a limb.
 */
@Composable
fun Modifier.onScrollWheelStep(onStep: (Int) -> Unit): Modifier = scrollWheel(split = false) { if (it.steps != 0) onStep(it.steps) }

/**
 * The two axes apart, with the pointer's place: an up-and-down scroll arrives as [ScrollInput.steps], a sideways one as
 * [ScrollInput.pan] (a timeline moves through time sideways and changes its scale up and down).
 */
@Composable
fun Modifier.onScrollWheel(onInput: (ScrollInput) -> Unit): Modifier = scrollWheel(split = true, onInput)

@Composable
private fun Modifier.scrollWheel(split: Boolean, onInput: (ScrollInput) -> Unit): Modifier {
    val latest by rememberUpdatedState(onInput)
    return pointerInput(split) {
        // Clicks not yet made into a step: a touch pad scrolls by parts of one.
        var travelled = 0f
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                if (event.type != PointerEventType.Scroll) continue
                val change = event.changes.first()
                if (change.isConsumed) continue
                // Compose counts down and to the right; the fingers' way is the other.
                val right = -change.scrollDelta.x
                val up = -change.scrollDelta.y
                val location = Offset(change.position.x / density, change.position.y / density)
                if (split && abs(right) > abs(up)) {
                    latest(ScrollInput(pan = right * POINTS_PER_STEP, location = location))
                } else {
                    // Up, or (both axes one) fingers to the left, is finer: the limb's letters follow the hand.
                    travelled += if (split) up else up - right
                    val steps = travelled.toInt()
                    travelled -= steps
                    if (steps != 0) latest(ScrollInput(steps, location = location))
                }
                change.consume()
            }
        }
    }
}
