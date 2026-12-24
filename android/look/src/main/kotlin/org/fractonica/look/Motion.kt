package org.fractonica.look

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * The durations of DESIGN.md §10. Nothing blinks, bounces or pulses; where the person has switched animations off every
 * one of these becomes a cut.
 */
enum class Motion(private val milliseconds: Int, private val eases: Boolean) {
    /** Scale change: the zoom between focus levels and the limb's turn. */
    Zoom(320, true),

    /** Screen change. */
    Screen(240, true),

    /** The Earth annotations appearing or leaving. */
    Mode(200, true),

    /** A phase glyph changing state: redrawn, cross-faded. */
    Glyph(120, false),

    /** A threshold tick on the bezel handing the light to the next one. */
    Threshold(600, false),

    /** A bead turning from hollow to bone. */
    Bead(400, false);

    fun <T> spec(reduceMotion: Boolean): FiniteAnimationSpec<T> =
        if (reduceMotion) snap() else tween(milliseconds, easing = if (eases) easeInOut else LinearEasing)

    companion object {
        /** SwiftUI's `easeInOut`. */
        private val easeInOut = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)
    }
}

/** Whether the person asked for no animations (the system's "Remove animations"). */
val LocalReduceMotion = compositionLocalOf { false }

/** What [LocalReduceMotion] is to be provided with at the root. */
@Composable
fun systemReducesMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}
