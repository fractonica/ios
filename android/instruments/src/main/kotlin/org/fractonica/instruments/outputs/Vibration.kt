package org.fractonica.instruments

import org.fractonica.node.VibrationStep

/** How one step of a vibration is played (docs/design/device-app.md, §8). */
internal sealed interface VibrationShape {
    data object Still : VibrationShape

    /** So short that the hand feels one knock. */
    data class Tap(val level: Double) : VibrationShape

    data class Buzz(val level: Double, val seconds: Double) : VibrationShape

    companion object {
        /** A step up to this long is a knock, a longer one is felt as lasting. */
        const val longestTap = 0.04

        fun of(step: VibrationStep?): VibrationShape {
            if (step == null || step.level <= 0) return Still
            val level = minOf(step.level, 1.0)
            return if (step.seconds <= longestTap) Tap(level) else Buzz(level, step.seconds)
        }
    }
}
