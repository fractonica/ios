package org.fractonica.look

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The button this device lends its hub: a field that is held down and let go. What a press means is the hub's to say. The
 * small app Fractonica Device shows the same.
 */
@Composable
fun PressField(isPressed: Boolean, scribe: Scribe, modifier: Modifier = Modifier, press: (Boolean) -> Unit) {
    val palette = scribe.palette
    val shape = RoundedCornerShape(scribe.length(10f))
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val now by rememberUpdatedState(press)
    Box(
        modifier.testTag("device.press")
            .clearAndSetSemantics {
                contentDescription = "Button"
                role = Role.Button
                onClick("Presses the button this device lends its hub") {
                    scope.launch {
                        now(true)
                        try {
                            delay(120)
                        } finally {
                            now(false)
                        }
                    }
                    true
                }
            }
            // The touches as they come: a press may be shorter than what `clickable` waits for.
            .pointerInput(Unit) {
                awaitEachGesture {
                    val finger = awaitFirstDown(requireUnconsumed = false).also { it.consume() }.id
                    now(true)
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    // Also when the page is left with the finger on the field, or the system takes the finger away.
                    try {
                        do {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == finger }
                            change?.consume()
                        } while (change?.pressed == true)
                    } finally {
                        now(false)
                    }
                }
            }
            .background(palette.lumenDim.copy(alpha = if (isPressed) 0.35f else 0f), shape)
            .border(1.dp, if (isPressed) palette.lumen else palette.etch3, shape),
        Alignment.Center,
    ) { Line(scribe.engraved("Press", 11f, if (isPressed) palette.lumen else palette.ash)) }
}
