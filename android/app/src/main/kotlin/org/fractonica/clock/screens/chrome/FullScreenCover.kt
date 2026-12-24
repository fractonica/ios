package org.fractonica.clock.screens.chrome

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import org.fractonica.look.LocalReduceMotion
import org.fractonica.look.Motion

/** What covers the app's screens and their chrome now, in the order it came. The root shows them ([Covers.Shown]). */
@Stable
class Covers {
    internal class Entry(val content: @Composable () -> Unit) {
        var isLeaving by mutableStateOf(false)
    }

    internal val entries = mutableStateListOf<Entry>()

    /** Whether anything covers the screens (the arrow keys are then not theirs, nor is assistive technology). */
    val isEmpty: Boolean get() = entries.none { !it.isLeaving }

    @Composable
    fun Shown() {
        for (entry in entries) key(entry) {
            val spec = Motion.Screen.spec<Float>(LocalReduceMotion.current)
            val opacity = remember { Animatable(0f) }
            LaunchedEffect(entry.isLeaving) {
                opacity.animateTo(if (entry.isLeaving) 0f else 1f, spec)
                if (entry.isLeaving) entries.remove(entry)
            }
            // The empty `pointerInput`: no touch goes through to what is covered.
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = opacity.value }.pointerInput(Unit) {}) { entry.content() }
        }
    }
}

val LocalCovers = staticCompositionLocalOf { Covers() }

/**
 * Shows `content` over the whole display, chrome included, while there is an `item`: SwiftUI's `fullScreenCover(item:)`.
 * It may be asked for anywhere; the root is where it is shown, with the root's composition locals.
 *
 * It fades in and out. It has no ground and no way out of its own: put [LeavesBySwipe] in it, and around that [CarriesLiveLine]
 * and [ShowsIdentity], as the iPhone's covers have them:
 *
 *     FullScreenCover(filming) { film ->
 *         ShowsIdentity { CarriesLiveLine { LeavesBySwipe(isOn = !isRunning, go = { filming = null }) { StoryScreen(film) } } }
 *     }
 */
@Composable
fun <T : Any> FullScreenCover(item: T?, content: @Composable (T) -> Unit) {
    val covers = LocalCovers.current
    val shown by rememberUpdatedState(content)
    if (item != null) {
        DisposableEffect(covers, item) {
            val entry = Covers.Entry { shown(item) }
            covers.entries += entry
            onDispose { entry.isLeaving = true }
        }
    }
}

/** The same while `isShown`. */
@Composable
fun FullScreenCover(isShown: Boolean, content: @Composable () -> Unit) = FullScreenCover(if (isShown) Unit else null) { _ -> content() }
