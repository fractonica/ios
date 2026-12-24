package org.fractonica.clock.screens.boards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.fractonica.clock.drawing.Scroll
import org.fractonica.clock.fleet.ControlKey
import org.fractonica.clock.fleet.InstrumentWords
import org.fractonica.clock.fleet.QuantityText
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.clock.model.Screen
import org.fractonica.clock.model.readings.CommandForm
import org.fractonica.clock.model.readings.Control
import org.fractonica.clock.model.readings.PartReading
import org.fractonica.link.client.Board
import org.fractonica.link.client.CatalogCommand
import org.fractonica.link.client.CommandAnswer
import org.fractonica.link.client.Instrument
import org.fractonica.link.records.JSONObject
import org.fractonica.link.records.JSONValue
import org.fractonica.look.EngravedButton
import org.fractonica.look.Line
import org.fractonica.look.Scribe

/**
 * One instrument: its values, each with the control that sets it where a command does, the commands that remain, then what else it
 * tells. All of it comes of the hub's catalog, so an instrument nobody thought of here has its page too. A camera or a microphone is
 * seen and heard over them ([WatchPane]).
 */
@Composable
internal fun InstrumentPage(board: Board, instrument: Instrument, scribe: Scribe, covers: Boolean) {
    val model = LocalAppModel.current
    val palette = scribe.palette
    val reading = model.told(board, instrument) { PartReading.read(instrument, on = board, fleet, clock, now, mode) }
    val isHere = model.told(board) { fleet.canReach(board) }
    val watched = model.told { watchable }
    Column {
        if (covers) PageBack(board.alias, scribe) { model.screen = Screen.Board }
        Row(
            Modifier.fillMaxWidth().heightIn(min = scribe.length(34f)).said(reading.name, reading.kind, "instrument.state"),
            Arrangement.spacedBy(scribe.length(10f)), Alignment.CenterVertically,
        ) {
            Line(scribe.letter(reading.name, 17f, palette.bone), Modifier.weight(1f))
            Line(scribe.engraved(reading.kind, 7.5f, palette.ash))
        }
        Scroll(Modifier.imePadding()) {
            watched?.let { WatchPane(it, board, scribe) }
            if (!isHere) Letter(
                "${board.alias} is out of reach: these are the last values it told.", scribe,
                Modifier.padding(bottom = scribe.length(6f)), size = 10.5f)
            for (value in reading.values) key(value.id) { ValueRow(value, board, instrument, isHere, scribe) }
            if (reading.commands.isNotEmpty()) Commands(reading.commands, board, instrument, isHere, scribe)
            for (value in reading.others) key(value.id) { ValueRow(value, board, instrument, isHere, scribe) }
            if (reading.values.isEmpty() && reading.commands.isEmpty() && reading.others.isEmpty()) {
                Letter("It tells nothing and takes no command from here.", scribe, Modifier.padding(vertical = scribe.length(8f)))
            }
            Box(Modifier.padding(bottom = scribe.length(24f)))
        }
    }
}

@Composable
private fun ValueRow(value: PartReading.Value, board: Board, instrument: Instrument, isHere: Boolean, scribe: Scribe) {
    val model = LocalAppModel.current
    val setter = value.setter
    FieldRow(
        value.words, value.field, value.value, value.text, instrument.capability, if (setter == null) Control.None else Control.of(value.field),
        isPending = value.isPending, isDim = !isHere, identifier = "value.${value.id}", scribe = scribe, isEnabled = isHere,
    ) { new -> if (setter != null) model.scope.launch { model.fleet.set(value.field, to = new, with = setter, of = instrument, on = board) } }
    model.fleet.answer(board, instrument, value.id)?.let { AnswerLine(it, scribe, Modifier.padding(bottom = scribe.length(6f))) }
    Rule(scribe.palette.etch1)
}

/** The commands as buttons, and the fields of the one that is open. */
@Composable
private fun Commands(commands: List<CatalogCommand>, board: Board, instrument: Instrument, isHere: Boolean, scribe: Scribe) {
    val model = LocalAppModel.current
    // The command whose fields are open, and what was set in them.
    var openCommand by remember { mutableStateOf<String?>(null) }
    var touched by remember { mutableStateOf(emptyMap<String, JSONValue>()) }

    /** A command that asks for nothing is given at once; another opens its fields. */
    fun press(command: CatalogCommand) {
        if (command.fields.isEmpty()) {
            openCommand = null
            model.scope.launch { model.fleet.run(command.name, of = instrument, on = board) }
        } else {
            openCommand = command.name.takeIf { it != openCommand }
            touched = emptyMap()
        }
    }

    Column(Modifier.padding(vertical = scribe.length(12f)), Arrangement.spacedBy(scribe.length(4f))) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(scribe.length(8f))) {
            for (command in commands) {
                val asks = command.fields.isNotEmpty()
                EngravedButton(
                    InstrumentWords.command(instrument.capability, command.name), scribe,
                    Modifier.dimmed(!isHere).semantics { if (asks) onClick("Shows its fields", null) },
                    lit = openCommand == command.name || !asks, enabled = isHere, identifier = "command.${command.name}",
                ) { press(command) }
            }
        }
        commands.find { it.name == openCommand }?.let { command ->
            CommandFields(command, touched, board, instrument, isHere, scribe) { name, value -> touched += name to value }
        }
        for (command in commands) if (command.name != openCommand) {
            model.fleet.answer(board, instrument, command.name)?.let { Outcome(it, instrument, scribe) }
        }
    }
}

@Composable
private fun CommandFields(
    command: CatalogCommand, touched: Map<String, JSONValue>, board: Board, instrument: Instrument, isHere: Boolean, scribe: Scribe,
    touch: (String, JSONValue) -> Unit,
) {
    val model = LocalAppModel.current
    val palette = scribe.palette
    val capability = instrument.capability
    val values = board.values[instrument.name] ?: JSONObject()
    val missing = CommandForm.missing(command, touched, values, capability)
    val isRunning = ControlKey(board.id, instrument.name, command.name) in model.fleet.running
    val inset = scribe.length(10f)
    Column(Modifier.drawBehind { drawLine(palette.lumenDim, Offset.Zero, Offset(0f, size.height), 1.dp.toPx()) }.padding(start = inset)) {
        for (field in command.fields.filter { Control.of(it) != Control.None }) key(field.name) {
            val standing = CommandForm.standing(field, now = values[field.name])
            // One that may be left out says nothing until it was touched.
            val now = touched[field.name] ?: standing.takeUnless { field.isOptional }
            val text = model.told(field, now) { QuantityText.write(now, of = field, capability, clock, this.now, mode) }
            FieldRow(
                InstrumentWords.member(capability, field.name, unit = field.unit).words, field, now ?: standing, text, capability, Control.of(field),
                isPending = now == null, isDim = false, identifier = "field.${field.name}", scribe = scribe,
            ) { touch(field.name, it) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(scribe.length(12f)), verticalAlignment = Alignment.CenterVertically) {
            val canSend = isHere && !isRunning && missing.isEmpty()
            EngravedButton(
                InstrumentWords.command(capability, command.name), scribe, Modifier.dimmed(!canSend),
                lit = true, enabled = canSend, identifier = "command.send",
            ) {
                val arguments = CommandForm.arguments(command, touched, values)
                model.scope.launch { model.fleet.run(command.name, arguments, of = instrument, on = board) }
            }
            if (missing.isNotEmpty()) Letter("Fill in ${missing.joinToString(", ")}", scribe, size = 10.5f)
        }
        model.fleet.answer(board, instrument, command.name)?.let { Outcome(it, instrument, scribe) }
    }
}

/** What came of a command, with what the board answered. */
@Composable
private fun Outcome(answer: CommandAnswer, instrument: Instrument, scribe: Scribe) {
    val model = LocalAppModel.current
    Column(Modifier.padding(vertical = scribe.length(6f)), Arrangement.spacedBy(scribe.length(4f))) {
        AnswerLine(answer, scribe)
        for ((name, value) in answer.fields.members.filter { (_, value) -> value.array == null && value.`object` == null }) key(name) {
            val words = InstrumentWords.member(instrument.capability, name, unit = null).words
            val text = model.told(instrument.capability, name, value) { answered(instrument.capability, name, value) }
            Row(Modifier.fillMaxWidth().said(words, text.spoken), Arrangement.spacedBy(scribe.length(6f)), Alignment.CenterVertically) {
                Line(scribe.engraved(words, 6.5f, scribe.palette.etch3), Modifier.weight(1f))
                QuantityView(text, scribe, size = 11.5f)
            }
        }
    }
}

/** A value a board answered with: written as the property of that name, or as its own name says. */
private fun AppModel.answered(capability: String, name: String, value: JSONValue): QuantityText {
    val property = fleet.link.fleet.catalog?.capabilities?.get(capability)?.property(name)
    if (property != null) return QuantityText.write(value, of = property, capability, clock, now, mode)
    value.number?.let { number ->
        val member = InstrumentWords.member(capability, name, unit = null)
        return QuantityText.write(number * member.scale, member.unit, member.earthUnit, clock, now, mode)
    }
    return QuantityText(value.bool?.let { if (it) "yes" else "no" } ?: value.string ?: "—")
}
