package org.fractonica.clock.screens.wave

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.DisplayMode
import org.fractonica.clock.model.GoTo
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.kit.DateForm
import org.fractonica.kit.Fractonica
import org.fractonica.kit.attempt
import org.fractonica.look.DesignCanvas
import org.fractonica.look.LocalDesignSpace
import org.fractonica.look.LocalTheme
import org.fractonica.look.Scribe
import org.fractonica.look.Weight
import org.fractonica.look.designFrame
import org.fractonica.look.engraved
import org.fractonica.look.letter
import org.fractonica.look.pressed
import org.fractonica.look.rect
import org.fractonica.look.spoken
import org.fractonica.look.text
import org.fractonica.look.width
import org.fractonica.kit.Unit as ClockUnit

/**
 * "Go to": a small field on the WAVE screen that jumps to a typed moment. It accepts everything the core reads as a date ([GoTo]), and
 * in Earth mode an Earth date as well.
 *
 * At rest it is engraving on the canvas (two words and a rule) with a ghosted example over the rule: the moment shown, written in the
 * plain ASCII shorthand the core reads (`a#6 b#4 g#9 d#3 e#5 34h 29i`), so the field says what it takes and how to type the Greek
 * letters. The text field exists only while it is being typed in; the example stays until the first character. An entry that cannot be
 * read stays in the field with a note under it; one that is outside the catalogue goes to the nearest end of it and says so.
 *
 * @param outOfCatalogue `OUT OF CATALOGUE · α#1 – α#18`, the note for an entry beyond it.
 */
@Composable
fun WaveGoToField(layout: WaveLayout, outOfCatalogue: String) {
    val model = LocalAppModel.current
    var typed by remember { mutableStateOf("") }
    var isEditing by remember { mutableStateOf(false) }
    var note: String? by remember { mutableStateOf(null) }
    val examples by remember(model) { derivedStateOf { examples(model) } }
    val frame = layout.goToFrame
    val baseline = layout.goToBaseline
    // Where the typed text starts: after the engraved words.
    val textX = frame.left + 42

    DesignCanvas {
        text("Go to", Offset(frame.left, baseline), theme.engraved(6.8f, palette.etch3))
        line(
            Offset(textX, baseline + 4.5f), Offset(frame.right, baseline + 4.5f), if (isEditing) palette.lumen else palette.etch2,
            if (isEditing) 1f else theme.line.engraving)
        // The ghosted example: the longest wording that fits the rule.
        val ghost = theme.letter(9f, palette.etch3, Weight.REGULAR)
        if (typed.isEmpty()) {
            examples.firstOrNull { width(it, ghost) <= frame.right - textX - 2 }?.let { text(it, Offset(textX + 1, baseline), ghost) }
        }
        note?.let { text(it, Offset(textX, baseline + 14), theme.engraved(6.2f, palette.ash)) }
    }
    if (!isEditing) {
        val takes = if (model.mode == DisplayMode.Earth) "A stamp, a date, or an Earth date" else "A stamp or a date"
        Box(Modifier.designFrame(frame).pressed(null) {
            note = null
            isEditing = true
        }.spoken("Go to", "wave.goto") { listOfNotNull(takes, note).joinToString(", ") })
        return
    }

    /** Reads the entry and moves the cursor there. */
    fun go() {
        val zone = if (model.mode == DisplayMode.Earth) model.timeZone else null
        note = when (val outcome = GoTo.resolve(typed, model.clock, model.instant, zone)) {
            is GoTo.Outcome.Moment -> null.also { model.scrub(to = outcome.instant) }
            is GoTo.Outcome.OutOfCatalogue -> outOfCatalogue.also { model.scrub(to = outcome.instant) }
            GoTo.Outcome.Unreadable -> NOT_A_MOMENT
        }
        if (note == NOT_A_MOMENT) return
        typed = ""
        isEditing = false
    }
    TypedMoment(
        typed, { typed = it }, Modifier.designFrame(rect(textX, baseline - 14, frame.right - textX, 20f)), onGo = ::go, onLeave = { isEditing = false })
}

private const val NOT_A_MOMENT = "Not a moment"

/** The moment shown as the core's ASCII shorthand, longest first: down to the Preon, then from the Delta. Empty outside the catalogue. */
private fun examples(model: AppModel): List<String> {
    val date = attempt { model.clock.date(at = model.instant) } ?: return emptyList()
    return listOf(DateForm.Letters, DateForm.ShortLetters).map { Fractonica.ascii(date.text(it, finest = ClockUnit.Preon)) }
}

/** The text field itself: it takes the keyboard when it appears, and leaves with it. */
@Composable
private fun TypedMoment(text: String, onText: (String) -> Unit, modifier: Modifier, onGo: () -> Unit, onLeave: () -> Unit) {
    val model = LocalAppModel.current
    val theme = LocalTheme.current
    val scribe = Scribe(theme, LocalDesignSpace.current)
    val focus = remember { FocusRequester() }
    var hasKeyboard by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    DisposableEffect(model) { onDispose { model.isTyping = false } }
    BackHandler(onBack = onLeave)
    Box(modifier, Alignment.CenterStart) {
        BasicTextField(
            text, onText,
            Modifier.fillMaxWidth().testTag("wave.goto").focusRequester(focus).semantics { contentDescription = "Go to" }.onFocusChanged {
                model.isTyping = it.isFocused
                if (hasKeyboard && !it.isFocused) onLeave()
                hasKeyboard = it.isFocused
            },
            textStyle = scribe.font(12.5f), singleLine = true, cursorBrush = SolidColor(theme.palette.lumen),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onAny = { onGo() }),
        )
    }
}
