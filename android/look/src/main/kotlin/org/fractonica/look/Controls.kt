package org.fractonica.look

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.withTimeoutOrNull

/** A press with no ripple: the design's marks change their light, nothing spreads. `identifier` is the test tag. */
fun Modifier.pressed(label: String?, enabled: Boolean = true, identifier: String? = null, role: Role = Role.Button, action: () -> Unit): Modifier =
    then(if (identifier != null) Modifier.testTag(identifier) else Modifier)
        .clickable(interactionSource = null, indication = null, enabled = enabled, onClickLabel = null, role = role, onClick = action)
        .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier)

/**
 * An element for assistive technology alone, laid over a drawing: a finger goes through it. `value` is read where the
 * semantics are made, so a value that follows the clock composes nothing again; it is said after the label and not as the
 * element's state, which TalkBack would read out at every tick.
 *
 * @param hint what pressing it does, without a subject: `Opens the lens`.
 */
fun Modifier.spoken(
    label: String, identifier: String? = null, hint: String? = null, action: (() -> Unit)? = null, value: (() -> String)? = null,
): Modifier = then(if (identifier != null) Modifier.testTag(identifier) else Modifier).semantics {
    contentDescription = listOfNotNull(label, value?.invoke()?.takeIf(String::isNotEmpty)).joinToString(", ")
    if (action != null) {
        role = Role.Button
        onClick(hint) {
            action()
            true
        }
    }
}

/**
 * One adjustable element, for assistive technology alone: TalkBack's volume keys (or a swipe up and down) call `adjust`
 * with +1 or −1, and the new `value` is then read out.
 */
fun Modifier.adjustable(label: String, value: String, identifier: String? = null, adjust: (Int) -> Unit): Modifier =
    then(if (identifier != null) Modifier.testTag(identifier) else Modifier).semantics {
        contentDescription = label
        stateDescription = value
        // Always in the middle of three places, so that there is a step to take either way.
        progressBarRangeInfo = ProgressBarRangeInfo(0f, -1f..1f, steps = 1)
        setProgress { place ->
            adjust(if (place > 0) 1 else -1)
            true
        }
    }

/** A word that is pressed: engraved capitals in a hairline frame, at least 48 dp tall to the finger. */
@Composable
fun EngravedButton(
    title: String, scribe: Scribe, modifier: Modifier = Modifier, lit: Boolean = false,
    /** It stands over a camera's picture or a video: on a ground of its own. */
    overPicture: Boolean = false,
    enabled: Boolean = true, identifier: String? = null, action: () -> Unit,
) {
    val palette = scribe.palette
    val color = if (lit) palette.lumen else if (overPicture) palette.bone else palette.ash
    val frame = if (lit) palette.lumenDim else if (overPicture) palette.etch3 else palette.etch2
    Box(modifier.pressed(title.lowercase().replaceFirstChar(Char::uppercase), enabled, identifier ?: title, action = action).heightIn(min = 48.dp), Alignment.Center) {
        Box(
            Modifier.heightIn(min = scribe.length(30f).coerceAtLeast(30.dp))
                .background(if (overPicture) palette.void.copy(alpha = 0.5f) else Color.Transparent, CircleShape)
                .border(1.dp, frame, CircleShape).padding(horizontal = scribe.length(12f)),
            Alignment.Center,
        ) { Line(scribe.engraved(title, 7.5f, color), Modifier.clearAndSetSemantics {}) }
    }
}

/** How long a [HoldButton] is held, in milliseconds. */
const val HOLD: Long = 1000

/**
 * A button that acts only when it is held for a second, for what cannot be taken back: it fills while it is pressed, and empties
 * when it is let go.
 */
@Composable
fun HoldButton(title: String, scribe: Scribe, modifier: Modifier = Modifier, identifier: String? = null, action: () -> Unit) {
    val palette = scribe.palette
    val act by rememberUpdatedState(action)
    var isHeld by remember { mutableStateOf(false) }
    val full by animateFloatAsState(if (isHeld) 1f else 0f, tween(if (isHeld) HOLD.toInt() else 200, easing = LinearEasing), label = "hold")
    Box(
        modifier.testTag(identifier ?: title)
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    isHeld = true
                    // Let go, or slid off, before the time is over, it does nothing.
                    val isDone = withTimeoutOrNull(HOLD) { tryAwaitRelease() } == null
                    isHeld = false
                    if (isDone) act()
                })
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = title.lowercase().replaceFirstChar(Char::uppercase)
                onClick {
                    act()
                    true
                }
            }
            .heightIn(min = 48.dp),
        Alignment.Center,
    ) {
        Box(
            Modifier.heightIn(min = scribe.length(34f).coerceAtLeast(34.dp)).clip(CircleShape).background(palette.void.copy(alpha = 0.5f))
                .drawBehind { drawRect(palette.now.copy(alpha = 0.7f), size = Size(size.width * full, size.height)) }
                .border(1.dp, palette.etch3, CircleShape).padding(horizontal = scribe.length(16f)),
            Alignment.Center,
        ) { Line(scribe.engraved(title, 7.5f, palette.bone), Modifier.clearAndSetSemantics {}) }
    }
}

/**
 * A line to type on: an engraved label, the text, a rule under it. `onTyping` hears whether it has the keyboard (the
 * arrow keys then belong to the text, not to the instrument).
 */
@Composable
fun RuledField(
    label: String, text: String, onText: (String) -> Unit, identifier: String, scribe: Scribe, modifier: Modifier = Modifier, prompt: String = "",
    options: KeyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Done),
    onTyping: (Boolean) -> Unit = {}, onSubmit: () -> Unit = {},
) {
    val palette = scribe.palette
    var hasKeyboard by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { if (hasKeyboard) onTyping(false) } }
    Column(modifier) {
        Line(scribe.engraved(label, 6.5f, palette.etch3))
        Spacer(Modifier.height(scribe.length(4f)))
        BasicTextField(
            text, onText,
            Modifier.fillMaxWidth().heightIn(min = scribe.length(18f)).testTag(identifier)
                .semantics { contentDescription = label.lowercase().replaceFirstChar(Char::uppercase) }
                .onFocusChanged {
                    if (it.isFocused != hasKeyboard) {
                        hasKeyboard = it.isFocused
                        onTyping(it.isFocused)
                    }
                },
            textStyle = scribe.font(12.5f), singleLine = true, cursorBrush = SolidColor(palette.lumen), keyboardOptions = options,
            keyboardActions = KeyboardActions(onAny = { onSubmit() }),
            decorationBox = { field ->
                Box(Modifier.fillMaxWidth(), Alignment.CenterStart) {
                    if (text.isEmpty()) Line(scribe.letter(prompt, 12.5f, palette.etch3))
                    field()
                }
            },
        )
        Spacer(Modifier.height(scribe.length(2f)))
        Box(Modifier.fillMaxWidth().height(1.dp).background(if (hasKeyboard) palette.lumen else palette.etch2))
    }
}

/** `SEQUENCE` said as a word: `Sequence`. */
val String.capitalized: String get() = lowercase().replaceFirstChar(Char::uppercase)
