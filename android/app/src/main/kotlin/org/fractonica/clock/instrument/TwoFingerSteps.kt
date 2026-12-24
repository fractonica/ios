package org.fractonica.clock.instrument

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The levels a two-finger gesture on the instrument has moved the focus by: a pinch (one level per factor of the ring
 * ratio) OR a twist (one level per letter of the limb), never both at once.
 *
 * A pinch nearly always twists a little and a twist nearly always pinches a little. Summing the two let a stray 4° of twist
 * add a level to a pinch. So the first of the two to mean a step owns the gesture until the fingers lift: a pinch as soon as
 * it rounds to one level, a twist only past [ROTATION_THRESHOLD] (a deliberate turn, well beyond the 4° a pinch wobbles),
 * counting its first step there and one more per limb step beyond. One of these lives as long as one gesture.
 */
class TwoFingerSteps {
    enum class Owner { Pinch, Twist }

    var owner: Owner? = null
        private set
    private var pinchSteps = 0
    private var twistSteps = 0

    /** The angle at which the twist took the gesture. */
    private var twistStart = 0f

    /** Levels to add to the focus the gesture began on (+: finer). */
    val steps: Int get() = pinchSteps + twistSteps

    /** The pinch has reached `magnification`; `ratio` is the scale of one level (the first counter ring over the hero ring, about 1.37). */
    fun pinch(magnification: Float, ratio: Float) {
        if (owner == Owner.Twist || ratio <= 1) return
        val steps = (ln(max(magnification, 0.01f)) / ln(ratio)).roundToInt()
        if (owner == null && steps != 0) owner = Owner.Pinch
        if (owner == Owner.Pinch) pinchSteps = steps
    }

    /** The twist has reached `degrees` (clockwise positive); `step` is the limb's angle per letter. */
    fun twist(degrees: Float, step: Float) {
        if (owner == Owner.Pinch || step <= 0) return
        if (owner == null) {
            if (abs(degrees) < ROTATION_THRESHOLD) return
            owner = Owner.Twist
            twistStart = degrees
        }
        twistSteps = (if (twistStart > 0) 1 else -1) + ((degrees - twistStart) / step).roundToInt()
    }

    companion object {
        /** How far a twist must turn before it counts, in degrees. */
        const val ROTATION_THRESHOLD = 15f
    }
}
