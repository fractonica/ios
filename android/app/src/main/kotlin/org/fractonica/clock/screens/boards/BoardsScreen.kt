package org.fractonica.clock.screens.boards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.launch
import org.fractonica.clock.drawing.PlateView
import org.fractonica.clock.drawing.Scroll
import org.fractonica.clock.fleet.FleetModel
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.clock.model.Screen
import org.fractonica.clock.model.readings.BoardReading
import org.fractonica.clock.model.readings.BoardsReading
import org.fractonica.clock.screens.settings.SigilView
import org.fractonica.link.client.Board
import org.fractonica.link.records.JSONValue
import org.fractonica.look.DesignCanvas
import org.fractonica.look.EngravedButton
import org.fractonica.look.LayoutClass
import org.fractonica.look.Line
import org.fractonica.look.LocalDesignSpace
import org.fractonica.look.LocalTheme
import org.fractonica.look.Scribe
import org.fractonica.look.designFrame
import org.fractonica.look.engraved
import org.fractonica.look.rect
import org.fractonica.look.text

/**
 * BOARDS: the devices of the paired hub (the owner, 2026-12-22: "a tab of its own"; docs/design/unify-u1-stage3.md).
 *
 * Three pages: the list of the boards, a board with the instruments it has, an instrument with its values and commands. On the phone
 * each covers the one before it; on the desktop they stand side by side, as many as are open. [depth] is the page in front: 0 the list,
 * 1 a board, 2 an instrument.
 */
@Composable
fun BoardsScreen(depth: Int) {
    val model = LocalAppModel.current
    val space = LocalDesignSpace.current
    val places = BoardsPlaces(space.layout)
    val scribe = Scribe(LocalTheme.current, space)
    val board = model.told { fleet.board(fleet.shownBoard) }
    Box(Modifier.fillMaxSize()) {
        PlateView(places.plate, firstRadius = 150f)
        DesignCanvas {
            text(Screen.Boards.word, Offset(places.left, 85f), theme.engraved(8.5f, palette.ash))
            if (!places.covers) for (column in 1..depth) {
                val x = places.column(column).left
                line(Offset(x, 112f), Offset(x, 760f), palette.etch1, width = 1f)
            }
        }
        for (page in if (places.covers) depth..depth else 0..depth) key(page) {
            Box(Modifier.designFrame(places.column(page)).padding(horizontal = scribe.length(20f))) {
                when (page) {
                    0 -> BoardList(scribe, selected = board?.id.takeUnless { places.covers || depth == 0 })
                    1 -> {
                        val opened = model.fleet.shownInstrument.takeUnless { places.covers || depth < 2 }
                        if (board != null) BoardPage(board, scribe, places.covers, opened)
                        else Gone("The hub no longer has this board.", scribe, places.covers)
                    }
                    else -> {
                        val instrument = model.fleet.shownInstrument?.let { board?.instrument(it) }
                        // Another instrument begins with its own fields.
                        if (board != null && instrument != null) key(board.id, instrument.name) {
                            InstrumentPage(board, instrument, scribe, places.covers)
                        } else Gone("The board no longer has this instrument.", scribe, places.covers)
                    }
                }
            }
        }
    }
}

@Composable
private fun Gone(words: String, scribe: Scribe, covers: Boolean) {
    val model = LocalAppModel.current
    Column(verticalArrangement = Arrangement.spacedBy(scribe.length(10f))) {
        if (covers) PageBack("Boards", scribe) { model.screen = Screen.Boards }
        Letter(words, scribe)
    }
}

/** The boards, those that are here first. */
@Composable
private fun BoardList(scribe: Scribe, selected: String?) {
    val model = LocalAppModel.current
    val palette = scribe.palette
    val reading = model.told { BoardsReading.read(fleet.link, fleet.deviceID, clock, now, mode, timeZone) }
    Column {
        Row(
            Modifier.heightIn(min = scribe.length(34f)).said("Boards", reading.state, "boards.state"), Arrangement.spacedBy(scribe.length(10f)),
            Alignment.CenterVertically,
        ) {
            SigilView(Screen.Boards, if (reading.isOpen) palette.lumenMid else palette.etch3, Modifier.size(scribe.length(22f)))
            Line(scribe.engraved(reading.state, 9.5f, if (reading.isOpen) palette.lumen else palette.ash))
        }
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = scribe.length(24f))) {
            reading.problem?.let { problem ->
                item { Letter(problem, scribe, Modifier.padding(vertical = scribe.length(8f)).testTag("boards.problem")) }
            }
            if (reading.isOpen && reading.rows.isEmpty()) {
                item { Letter("This hub knows no board yet.", scribe, Modifier.padding(vertical = scribe.length(8f))) }
            }
            items(reading.rows, key = { it.id }) { BoardLine(it, scribe, isSelected = it.id == selected) { model.openBoard(it.id) } }
        }
    }
}

@Composable
private fun BoardLine(row: BoardsReading.Row, scribe: Scribe, isSelected: Boolean, open: () -> Unit) {
    val palette = scribe.palette
    val what = if (row.isThisDevice) "This device" else row.what
    val value = listOf(if (row.isHere) "Here" else "", what, row.earth.orEmpty()).filter { it.isNotEmpty() }.joinToString(", ")
    PageLine(row.name, value, "board.${row.name}", scribe, isSelected, open) {
        PresenceBead(row.isHere, scribe)
        Line(scribe.letter(row.name, 13.5f, if (row.isHere) palette.bone else palette.ash))
        Column(Modifier.weight(1f), Arrangement.spacedBy(scribe.length(2f)), Alignment.End) {
            Line(scribe.engraved(what, 6.5f, if (row.isThisDevice) palette.lumen else palette.ash), maxLines = 2, align = TextAlign.End)
            row.earth?.let { Line(scribe.earth(it, 8.5f)) }
        }
    }
}

/** One board: what it is, and what it has. */
@Composable
private fun BoardPage(board: Board, scribe: Scribe, covers: Boolean, selected: String?) {
    val model = LocalAppModel.current
    val fleet = model.fleet
    val palette = scribe.palette
    val reading = model.told(board) { BoardReading.read(board, fleet.link.fleet, fleet.pending, fleet.deviceID, clock, now, mode, timeZone) }
    val isHere = model.told(board) { fleet.canReach(board) }
    Column {
        if (covers) PageBack("Boards", scribe) { model.screen = Screen.Boards }
        Row(
            Modifier.fillMaxWidth().heightIn(min = scribe.length(34f))
                .said(reading.name, listOfNotNull(reading.state, reading.earth).joinToString(", "), "board.state"),
            Arrangement.spacedBy(scribe.length(10f)), Alignment.CenterVertically,
        ) {
            PresenceBead(isHere, scribe)
            Line(scribe.letter(reading.name, 17f, palette.bone), Modifier.weight(1f))
            Line(scribe.engraved(reading.state, 7.5f, if (isHere) palette.lumen else palette.ash))
        }
        Scroll {
            Column(Modifier.padding(vertical = scribe.length(8f)), Arrangement.spacedBy(scribe.length(6f))) {
                for (fact in reading.facts) PageFact(fact.label, fact.value, scribe)
                reading.earth?.let { Line(scribe.earth(it, 10f)) }
                if (reading.isThisDevice) Letter("Fractonica on this device. The hub sees its battery while the app is open.", scribe, size = 10.5f)
            }
            if (reading.canIdentify) Row(Modifier, Arrangement.spacedBy(scribe.length(12f)), Alignment.CenterVertically) {
                EngravedButton("Identify", scribe, Modifier.dimmed(!isHere), enabled = isHere, identifier = "board.identify") {
                    model.scope.launch { fleet.identify(board) }
                }
                fleet.answer(board, FleetModel.itself, "identify")?.let { AnswerLine(it, scribe) }
            }
            for (row in reading.rows) key(row.id) {
                Box(contentAlignment = Alignment.CenterEnd) {
                    PartLine(row, scribe, isDim = !board.isHere, isSelected = row.id == selected) { model.openInstrument(row.id) }
                    row.power?.let {
                        PowerButton(it, row, isHere, scribe, Modifier.padding(end = scribe.length(20f))) { on -> model.switch(it, row, board, on) }
                    }
                }
            }
            if (reading.rows.isEmpty()) {
                val words = if (reading.isHere) "It has told of nothing it has." else "What it has is told when it comes back."
                Letter(words, scribe, Modifier.padding(vertical = scribe.length(8f)))
            }
            Box(Modifier.padding(bottom = scribe.length(24f)))
        }
    }
}

private fun AppModel.switch(power: BoardReading.Power, row: BoardReading.Row, board: Board, on: Boolean) {
    val instrument = board.instrument(row.id) ?: return
    scope.launch { fleet.set(power.field, to = JSONValue.Bool(on), with = power.setter, of = instrument, on = board) }
}

/** A light is switched right on its line, without opening it. */
@Composable
private fun PowerButton(
    power: BoardReading.Power, row: BoardReading.Row, isHere: Boolean, scribe: Scribe, modifier: Modifier, set: (Boolean) -> Unit,
) {
    val isOn = power.isOn == true
    EngravedButton(
        row.value?.text ?: "—", scribe,
        modifier.dimmed(!isHere).switching(row.id, row.value?.spoken.orEmpty(), isOn),
        lit = isOn && !power.isPending && isHere, enabled = isHere, identifier = "power.${row.id}",
    ) { set(!isOn) }
}

@Composable
private fun PartLine(row: BoardReading.Row, scribe: Scribe, isDim: Boolean, isSelected: Boolean, open: () -> Unit) {
    val palette = scribe.palette
    PageLine("${row.id}, ${row.kind}", row.value?.spoken.orEmpty(), "instrument.${row.id}", scribe, isSelected, open) {
        Column(verticalArrangement = Arrangement.spacedBy(scribe.length(2f))) {
            Line(scribe.letter(row.id, 13.5f, palette.bone))
            Line(scribe.engraved(row.kind, 6.5f, palette.ash))
        }
        Box(Modifier.weight(1f), Alignment.CenterEnd) {
            row.value?.takeIf { row.power == null }?.let { QuantityView(it, scribe, size = 11.5f, isDim = isDim) }
        }
    }
}

/** Where BOARDS's pieces sit in each arrangement (design coordinates). */
class BoardsPlaces(layout: LayoutClass) {
    /** Whether a page covers the one before it. */
    val covers: Boolean = layout == LayoutClass.Phone
    val left: Float = if (covers) 20f else 132f
    val plate: Offset = if (covers) Offset(196.5f, 430f) else Offset(684f, 400f)

    /**
     * The frame of a page. On the phone under the head and above the tabs; on the desktop three columns between the rail and the right
     * margin.
     */
    fun column(page: Int): Rect = when {
        !covers -> rect(112f + page * 380f, 112f, if (page == 2) 388f else 380f, 648f)
        page == 0 -> rect(0f, 112f, 393f, 642f)
        else -> rect(0f, 96f, 393f, 658f)
    }
}
