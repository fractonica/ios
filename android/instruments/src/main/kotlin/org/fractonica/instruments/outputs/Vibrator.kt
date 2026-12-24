package org.fractonica.instruments

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import org.fractonica.node.VibrationStep

/**
 * `haptic`: the phone's vibration, by what the phone has. A good motor knocks as the system's own keys do; a plain one is
 * switched on for a moment. Some know one strength only: weaker or stronger, they shake the same.
 */
internal class Vibrator(context: Context) {
    private val motor = motor(context)
    private var isBuzzing = false

    fun play(step: VibrationStep?) {
        when (val shape = VibrationShape.of(step)) {
            // A knock is over by itself, and cut short it would not be felt.
            VibrationShape.Still -> if (isBuzzing) motor?.cancel()
            is VibrationShape.Tap -> play(knock(shape.level))
            is VibrationShape.Buzz -> {
                play(VibrationEffect.createOneShot((shape.seconds * 1000).roundToLong().coerceAtLeast(1), strength(shape.level)))
            }
        }
        isBuzzing = VibrationShape.of(step) is VibrationShape.Buzz
    }

    private fun knock(level: Double): VibrationEffect {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && motor?.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK) == true) {
            return VibrationEffect.startComposition().addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, level.toFloat()).compose()
        }
        // A motor that turns a weight needs this long to get going at all.
        return VibrationEffect.createOneShot(if (motor?.hasAmplitudeControl() == true) 20 else 35, strength(level))
    }

    private fun strength(level: Double): Int =
        if (motor?.hasAmplitudeControl() == true) (level * 255).roundToInt().coerceIn(1, 255) else VibrationEffect.DEFAULT_AMPLITUDE

    /** As what is played, not as an answer to a touch, which many people have switched off. */
    private fun play(effect: VibrationEffect) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            motor?.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_MEDIA))
        } else {
            @Suppress("DEPRECATION")
            motor?.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
        }
    }

    companion object {
        /** A tablet often has none. */
        fun isThere(context: Context): Boolean = motor(context)?.hasVibrator() == true

        private fun motor(context: Context): android.os.Vibrator? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                context.getSystemService(android.os.Vibrator::class.java)
            }
    }
}
