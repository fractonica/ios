package org.fractonica.clock.screens.boards

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.fractonica.clock.fleet.InstrumentWords
import org.fractonica.clock.fleet.QuantityText
import org.fractonica.clock.fleet.SliderScale
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.clock.model.readings.Control
import org.fractonica.kit.Fractonica
import org.fractonica.link.client.CatalogField
import org.fractonica.link.records.JSONValue
import org.fractonica.look.EngravedButton
import org.fractonica.look.LampColour
import org.fractonica.look.Line
import org.fractonica.look.Scribe
import org.fractonica.look.adjustable
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * One value or field: its name, what it is, and under them the control that sets it. A value asked for and not answered yet is dim, its
 * knob hollow.
 *
 * @param isEnabled whether it can be set now.
 */
@Composable
internal fun FieldRow(
    words: String, field: CatalogField, value: JSONValue?, text: QuantityText, capability: String, control: Control, isPending: Boolean,
    isDim: Boolean,
    identifier: String, scribe: Scribe, isEnabled: Boolean = true, set: (JSONValue) -> Unit,
) {
    val model = LocalAppModel.current
    // What the finger is choosing, before it lets go.
    var sliding by remember { mutableStateOf<Long?>(null) }
    val shown = model.told(field, text) { sliding?.let { QuantityText.write(JSONValue.of(it), of = field, capability, clock, now, mode) } ?: text }
    Column(Modifier.dimmed(!isEnabled && control != Control.None)) {
        val name = when (control) {
            // Its switch says it.
            Control.Toggle -> Modifier
            // A slider says its value itself.
            is Control.Slider -> Modifier.clearAndSetSemantics {}
            else -> Modifier.said(words, shown.spoken, identifier)
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = scribe.length(if (control == Control.None) 34f else 38f)).then(name),
            Arrangement.spacedBy(scribe.length(10f)), Alignment.CenterVertically,
        ) {
            Line(scribe.engraved(words, 7.5f, scribe.palette.ash), Modifier.weight(1f).clearAndSetSemantics {}, maxLines = Int.MAX_VALUE)
            when {
                control == Control.Toggle -> {
                    val isOn = value?.bool == true
                    val word = InstrumentWords.yes(field.name).let { if (isOn) it.yes else it.no }
                    EngravedButton(
                        word, scribe, Modifier.switching(words, word, isOn), lit = isOn && !isPending, enabled = isEnabled,
                        identifier = "$identifier.set",
                    ) { set(JSONValue.Bool(!isOn)) }
                }
                control is Control.Slider && shown.share != null -> shown.earth?.let { Line(scribe.earth(it, 9f)) }
                control is Control.Number || control == Control.Text -> {}
                else -> QuantityView(shown, scribe, isDim = isDim || isPending)
            }
        }
        when (control) {
            Control.Choices -> Choices(field, value, capability, isPending, isEnabled, identifier, scribe, set)
            Control.Colour -> ColourSliders(words, LampColour.of(value?.integer ?: 0xFFFFFF), isPending, isDim, isEnabled, identifier, scribe) {
                set(JSONValue.of(it.rgb))
            }
            is Control.Slider -> {
                val scale = SliderScale(control.range)
                val now = sliding ?: value?.integer ?: control.range.first
                LightSlider(
                    scale.place(of = now), isPending && sliding == null, isDim, scribe,
                    Modifier.adjustable(words, shown.spoken, "$identifier.set") { if (isEnabled) set(JSONValue.of(scale.stepped(now, by = it))) },
                    isEnabled, slide = { place -> sliding = place?.let(scale::value) },
                ) { set(JSONValue.of(scale.value(at = it))) }
            }
            is Control.Number -> TypedField(words, value, control.range, isEnabled, "$identifier.set", scribe, set)
            Control.Text -> TypedField(words, value, null, isEnabled, "$identifier.set", scribe, set)
            Control.Toggle, Control.None -> {}
        }
    }
}

@Composable
private fun Choices(
    field: CatalogField, value: JSONValue?, capability: String, isPending: Boolean, isEnabled: Boolean, identifier: String, scribe: Scribe,
    set: (JSONValue) -> Unit,
) {
    val now = field.choice(value)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(scribe.length(6f))) {
        for (choice in (field.kind as? CatalogField.Kind.Choice)?.choices.orEmpty()) {
            EngravedButton(
                InstrumentWords.choice(capability, field.name, choice.name), scribe, Modifier.semantics { selected = choice.name == now },
                lit = choice.name == now && !isPending, enabled = isEnabled, identifier = "$identifier.${choice.name}",
            ) { set(JSONValue.String(choice.name)) }
        }
    }
}

/** A lamp's colour: round the hues, and from white to full. */
@Composable
private fun ColourSliders(
    words: String, lamp: LampColour, isHollow: Boolean, isDim: Boolean, isEnabled: Boolean, identifier: String, scribe: Scribe,
    set: (LampColour) -> Unit,
) {
    // White has no hue to turn: it takes a little of one.
    fun hue(at: Double) = set(LampColour(at, max(lamp.depth, 0.1)))
    LightSlider(
        lamp.hue, isHollow, isDim, scribe,
        Modifier.adjustable("$words, hue", "", "$identifier.hue") { step -> if (isEnabled) hue((lamp.hue + step / 24.0).let { it - floor(it) }) },
        isEnabled, line = LampColour.hues,
    ) {
        // The far end of the hues is the near one again.
        hue(min(it, 0.999))
    }
    LightSlider(
        lamp.depth, isHollow, isDim, scribe,
        Modifier.adjustable("$words, depth", "", "$identifier.depth") { step ->
            if (isEnabled) set(LampColour(lamp.hue, (lamp.depth + step * 0.1).coerceIn(0.0, 1.0)))
        },
        isEnabled, line = listOf(LampColour(lamp.hue, 0.0).color, LampColour(lamp.hue, 1.0).color),
    ) { set(LampColour(lamp.hue, it)) }
}

/**
 * A line a finger moves a bead along. Beside the scrolling of the page: a drag along the line is the slider's, one across it the page's.
 *
 * @param line the colours laid along it; `null` is the plain one, lit up to the bead.
 * @param slide hears the place as the finger goes, and `null` when it lets go or is taken away.
 * @param set hears the place once, when the finger lets go: nothing is sent before that.
 */
@Composable
internal fun LightSlider(
    place: Double, isHollow: Boolean, isDim: Boolean, scribe: Scribe, modifier: Modifier = Modifier, isEnabled: Boolean = true,
    line: List<Color>? = null,
    slide: (Double?) -> Unit = {}, set: (Double) -> Unit,
) {
    val palette = scribe.palette
    val radius = scribe.length(6f)
    var held by remember { mutableStateOf<Double?>(null) }
    val tell by rememberUpdatedState(slide)
    val done by rememberUpdatedState(set)
    fun hold(at: Double?) {
        held = at
        tell(at)
    }
    val touch = if (!isEnabled) Modifier else Modifier
        .pointerInput(Unit) {
            fun at(x: Float) = ((x - radius.toPx()) / max(size.width - 2 * radius.toPx(), 1f)).toDouble().coerceIn(0.0, 1.0)
            detectHorizontalDragGestures(
                onDragStart = { hold(at(it.x)) },
                onDragEnd = {
                    val last = held
                    hold(null)
                    last?.let(done)
                },
                onDragCancel = { hold(null) },
            ) { change, _ -> hold(at(change.position.x)) }
        }
        .pointerInput(Unit) {
            detectTapGestures { done(((it.x - radius.toPx()) / max(size.width - 2 * radius.toPx(), 1f)).toDouble().coerceIn(0.0, 1.0)) }
        }
    Canvas(modifier.fillMaxWidth().height(48.dp).then(touch)) {
        val from = Offset(radius.toPx(), center.y)
        val width = max(size.width - 2 * from.x, 1f)
        val bead = from.copy(x = from.x + width * (held ?: place.coerceIn(0.0, 1.0)).toFloat())
        val end = from.copy(x = from.x + width)
        val color = if (isDim) palette.etch3 else palette.lumen
        if (line != null) {
            drawLine(Brush.horizontalGradient(line, from.x, end.x), from, end, 2.dp.toPx(), alpha = if (isDim) 0.4f else 1f)
        } else {
            drawLine(palette.etch2, from, end, 1.dp.toPx())
            drawLine(color, from, bead, 2.dp.toPx())
        }
        drawCircle(if (isHollow || isDim) palette.void else color, from.x, bead)
        drawCircle(color, from.x, bead, style = Stroke(1.dp.toPx()))
    }
}

/**
 * A number or a text that is typed. It counts when the keyboard's return is pressed, or when the field is left. [range] is a number's;
 * `null` for a text.
 */
@Composable
private fun TypedField(
    words: String, value: JSONValue?, range: LongRange?, isEnabled: Boolean, identifier: String, scribe: Scribe, set: (JSONValue) -> Unit,
) {
    val model = LocalAppModel.current
    val palette = scribe.palette
    val focus = LocalFocusManager.current
    var text by remember { mutableStateOf("") }
    var hasKeyboard by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { if (hasKeyboard) model.isTyping = false } }
    fun take() {
        val taken = typed(text, range)?.takeIf { text.isNotEmpty() } ?: return
        if (taken != value) set(taken)
        text = written(taken)
    }
    Column(Modifier.padding(bottom = scribe.length(8f)), Arrangement.spacedBy(scribe.length(4f))) {
        BasicTextField(
            text, { text = it },
            Modifier.fillMaxWidth().testTag(identifier).semantics { contentDescription = words }.onFocusChanged {
                if (it.isFocused == hasKeyboard) return@onFocusChanged
                hasKeyboard = it.isFocused
                model.isTyping = it.isFocused
                if (!it.isFocused) take()
            },
            enabled = isEnabled, textStyle = scribe.font(12.5f), singleLine = true, cursorBrush = SolidColor(palette.lumen),
            keyboardOptions = KeyboardOptions(
                KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Done,
                // The keyboard of digits has no minus on every phone.
                keyboardType = if (range != null && range.first >= 0) KeyboardType.Number else KeyboardType.Text),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            decorationBox = { field ->
                Box(Modifier.fillMaxWidth().heightIn(min = 30.dp), Alignment.CenterStart) {
                    if (text.isEmpty()) Line(scribe.letter(written(value).ifEmpty { "—" }, 12.5f, palette.etch3))
                    field()
                }
            },
        )
        Rule(if (hasKeyboard) palette.lumen else palette.etch2)
    }
}

/** What was typed, brought into the range; `null` for something that is no whole number. */
internal fun typed(text: String, range: LongRange?): JSONValue? {
    if (range == null) return JSONValue.String(text)
    val digits = text.filterNot { it.isWhitespace() }.replace('−', '-')
    return digits.toLongOrNull()?.let { JSONValue.of(it.coerceIn(range)) }
}

/** What a field says that nobody has typed in. */
internal fun written(value: JSONValue?): String = value?.string ?: value?.integer?.let(Fractonica::countSigned).orEmpty()
