package org.fractonica.clock.screens.boards

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import org.fractonica.clock.fleet.QuantityText
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.readings.words
import org.fractonica.link.client.CommandAnswer
import org.fractonica.look.LampColour
import org.fractonica.look.Line
import org.fractonica.look.Scribe
import org.fractonica.look.pressed
import kotlin.math.min
import kotlin.math.roundToInt

// The pieces of the pages.

/**
 * What [read] gives of the model as it is now. It is read again at every tick and at everything a board tells, and composed again only
 * where that makes a difference. [keys] are what it uses besides the model.
 */
@Composable
internal fun <T> AppModel.told(vararg keys: Any?, read: AppModel.() -> T): T = remember(this, *keys) { derivedStateOf { read() } }.value

/** One element of assistive technology for a head or a line that is only read. */
internal fun Modifier.said(label: String, value: String, identifier: String? = null): Modifier =
    then(if (identifier != null) Modifier.testTag(identifier) else Modifier).clearAndSetSemantics {
        contentDescription = label
        stateDescription = value
    }

/** What a button that turns something on and off is to assistive technology. */
internal fun Modifier.switching(label: String, value: String, isOn: Boolean): Modifier = semantics {
    contentDescription = label
    stateDescription = value
    role = Role.Switch
    toggleableState = ToggleableState(isOn)
}

/** Dark where it cannot be pressed. */
internal fun Modifier.dimmed(isDim: Boolean): Modifier = if (isDim) alpha(0.4f) else this

/** Set smaller where there is no room for it, down to [least] of its size. */
internal fun Modifier.shrinking(least: Float): Modifier = layout { measurable, constraints ->
    val room = constraints.maxWidth
    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = if (room == Constraints.Infinity) room else (room / least).toInt()))
    val scale = min(1f, room.toFloat() / placeable.width.coerceAtLeast(1))
    layout((placeable.width * scale).roundToInt(), (placeable.height * scale).roundToInt()) {
        placeable.placeWithLayer(0, 0) {
            scaleX = scale
            scaleY = scale
            transformOrigin = TransformOrigin(0f, 0f)
        }
    }
}

/** Whether a board is here: a lit bead, or a hollow one. */
@Composable
internal fun PresenceBead(isHere: Boolean, scribe: Scribe) {
    val palette = scribe.palette
    Box(
        Modifier.size(scribe.length(7f)).background(if (isHere) palette.lumen else Color.Transparent, CircleShape)
            .border(1.dp, if (isHere) palette.lumen else palette.etch3, CircleShape))
}

/** A line that opens the next page: what it says, the way in, a rule under it. */
@Composable
internal fun PageLine(
    label: String, value: String, identifier: String, scribe: Scribe, isSelected: Boolean, open: () -> Unit, content: @Composable RowScope.() -> Unit,
) {
    val palette = scribe.palette
    Column(
        Modifier.pressed(label, identifier = identifier, action = open).semantics {
            stateDescription = value
            if (isSelected) selected = true
        },
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = scribe.length(52f).coerceAtLeast(48.dp)).clearAndSetSemantics {},
            Arrangement.spacedBy(scribe.length(10f)), Alignment.CenterVertically,
        ) {
            content()
            Line(scribe.engraved("›", 9f, if (isSelected) palette.lumen else palette.etch3))
        }
        Rule(if (isSelected) palette.lumenDim else palette.etch2)
    }
}

@Composable
internal fun Rule(color: Color) = Box(Modifier.fillMaxWidth().height(1.dp).background(color))

/** The way back to the page before, on the phone. */
@Composable
internal fun PageBack(to: String, scribe: Scribe, action: () -> Unit) {
    Box(
        Modifier.pressed("Back to $to", identifier = "boards.back", action = action).widthIn(min = 64.dp).heightIn(min = 48.dp),
        Alignment.CenterStart,
    ) { Line(scribe.engraved("‹  $to", 7.5f, scribe.palette.ash), Modifier.clearAndSetSemantics {}) }
}

/** `RUNS   c6-pad`. */
@Composable
internal fun PageFact(label: String, value: String, scribe: Scribe) {
    Row(Modifier.said(label, value), Arrangement.spacedBy(scribe.length(10f))) {
        Line(scribe.engraved(label, 6.5f, scribe.palette.etch3), Modifier.width(scribe.length(60f)).alignByBaseline())
        Line(scribe.letter(value, 11.5f, scribe.palette.ash), Modifier.alignByBaseline())
    }
}

/**
 * A value: its text, or for a share a line lit so far, or a colour's bead; in Earth mode the value in its own unit under it. [isDim]: not
 * said by a board that is here.
 */
@Composable
internal fun QuantityView(text: QuantityText, scribe: Scribe, size: Float = 12.5f, isDim: Boolean = false) {
    val palette = scribe.palette
    val color = palette.etch3.takeIf { isDim }
    Column(Modifier.clearAndSetSemantics {}, Arrangement.spacedBy(scribe.length(2f)), Alignment.End) {
        val colour = text.colour
        val share = text.share
        when {
            colour != null -> Box(
                Modifier.size(scribe.length(14f)).background(LampColour.color(rgb = colour), CircleShape).border(1.dp, palette.etch3, CircleShape))
            share != null -> ShareLine(share, scribe, isDim)
            else -> Line(scribe.value(text.text.orEmpty(), size, digits = color, letters = color), Modifier.shrinking(least = 0.7f))
        }
        text.earth?.let { Line(scribe.earth(it, 9f)) }
    }
}

/** A share as light on a hairline. */
@Composable
internal fun ShareLine(share: Double, scribe: Scribe, isDim: Boolean = false) {
    val palette = scribe.palette
    Canvas(Modifier.width(scribe.length(64f)).height(scribe.length(12f))) {
        fun rule(to: Float, width: Float, color: Color) = drawLine(color, Offset(0f, center.y), Offset(to, center.y), width)
        rule(size.width, 1.dp.toPx(), palette.etch2)
        rule(size.width * share.toFloat(), 2.dp.toPx(), if (isDim) palette.etch3 else palette.lumen)
    }
}

/** What came of a command. */
@Composable
internal fun AnswerLine(answer: CommandAnswer, scribe: Scribe, modifier: Modifier = Modifier) {
    Letter(answer.words, scribe, modifier.testTag("answer"), color = if (answer.ok) scribe.palette.lumen else scribe.palette.now)
}

/** A sentence over as many lines as it needs. */
@Composable
internal fun Letter(text: String, scribe: Scribe, modifier: Modifier = Modifier, size: Float = 11f, color: Color = scribe.palette.ash) =
    Line(scribe.letter(text, size, color), modifier, maxLines = Int.MAX_VALUE)
