package org.fractonica.clock.screens.standby

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.fractonica.clock.alarms.NodeAlarms
import org.fractonica.clock.alarms.NodeKind
import org.fractonica.clock.calls.deviceName
import org.fractonica.clock.drawing.PlateView
import org.fractonica.clock.drawing.StandbyMark
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.clock.model.Screen
import org.fractonica.clock.screens.alarms.AlarmsPlaces
import org.fractonica.clock.standby.StandbyModel
import org.fractonica.clock.standby.StandbyTrouble
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.kit.Quarter
import org.fractonica.kit.Span
import org.fractonica.kit.attempt
import org.fractonica.look.DesignCanvas
import org.fractonica.look.EngravedButton
import org.fractonica.look.Line
import org.fractonica.look.LocalDesignSpace
import org.fractonica.look.LocalTheme
import org.fractonica.look.Scribe
import org.fractonica.look.capitalized
import org.fractonica.look.designFrame
import org.fractonica.look.engraved
import org.fractonica.look.pressed
import org.fractonica.look.rect
import org.fractonica.look.spoken
import org.fractonica.look.text
import org.fractonica.kit.Unit as ClockUnit

/**
 * STANDBY (docs/design/standby.md): the screen saver, which is started here, and the standby mode, in which the chosen events of
 * each Helion film themselves with the front camera and nothing rings. One of the things SETTINGS holds. Where nothing films it has
 * the screen saver alone.
 */
@Composable
fun StandbyScreen() {
    val model = LocalAppModel.current
    val space = LocalDesignSpace.current
    val places = AlarmsPlaces(space.layout)
    val scribe = Scribe(LocalTheme.current, space)
    val reading by remember(model) { derivedStateOf { StandbyReading.read(model.standby, model.deviceName, model.clock, model.now) } }
    Box(Modifier.fillMaxSize()) {
        PlateView(places.plate, firstRadius = 150f)
        DesignCanvas {
            val color = if (reading.isOn) palette.lumen else palette.ash
            text(Screen.Standby.word, Offset(places.left, 85f), theme.engraved(8.5f, palette.ash))
            StandbyMark.draw(places.mark, radius = 9f, color = if (reading.isOn) palette.lumenMid else palette.etch3, ink = this)
            text(reading.state, Offset(places.mark.x + 22, places.mark.y + 4.5f), theme.engraved(11f, color))
        }
        Box(Modifier.designFrame(rect(places.left, places.mark.y - 16, 240f, 32f)).spoken("Standby", "standby.state") { reading.state.capitalized })
        Box(
            Modifier.designFrame(places.back).pressed("Back to settings", identifier = "standby.close") { model.screen = Screen.Settings },
            Alignment.TopEnd,
        ) { Line(scribe.engraved("‹  Settings", 7.5f, scribe.palette.ash), Modifier.padding(top = scribe.length(10f)).clearAndSetSemantics {}) }
        Column(
            Modifier.designFrame(places.content).verticalScroll(rememberScrollState())
                .padding(start = scribe.length(20f), end = scribe.length(20f), bottom = scribe.length(24f)),
            Arrangement.spacedBy(scribe.length(14f)),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(scribe.length(8f))) {
                Head("Screen saver", "Start", isLit = true, "standby.saver", scribe) { model.saver.start() }
                Note(StandbyReading.SAVER_NOTE, scribe)
            }
            if (model.standby.isOffered) Standby(model, reading, scribe)
        }
    }
}

@Composable
private fun Standby(model: AppModel, reading: StandbyReading, scribe: Scribe) {
    Group(scribe) {
        Head("Standby", reading.switchWord, isLit = !reading.isOn, "standby.switch", scribe) {
            model.scope.launch { model.setStandby(!reading.isOn) }
        }
        Note(reading.what, scribe)
        reading.trouble?.let { Note(it, scribe, 11f, "standby.trouble") }
        reading.next?.let { Fact("Next", it, scribe, "standby.next") }
        reading.filmsIn?.let { Fact("Films in", it, scribe, "standby.in") }
    }
    Group(scribe) {
        Line(scribe.engraved("Events", 8.5f, scribe.palette.bone))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(scribe.length(6f))) {
            for (kind in NodeKind.entries) {
                val isChosen = kind in reading.events
                EngravedButton(
                    kind.way, scribe, Modifier.semantics { selected = isChosen }, lit = isChosen, identifier = "standby.event.${kind.rawValue}",
                ) { model.standby.set(kind, !isChosen) }
            }
        }
        Note(StandbyReading.eventsNote, scribe)
    }
    Group(scribe) {
        Fact("Its name", reading.name, scribe, "standby.name")
        Note(StandbyReading.NAME_NOTE, scribe)
    }
}

/** A part of the page, under a rule. */
@Composable
private fun Group(scribe: Scribe, content: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(scribe.length(8f))) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(scribe.palette.etch2))
    content()
}

/** What a part is, and its button. */
@Composable
private fun Head(title: String, word: String, isLit: Boolean, identifier: String, scribe: Scribe, action: () -> Unit) =
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Line(scribe.engraved(title, 8.5f, scribe.palette.bone))
        EngravedButton(word, scribe, lit = isLit, identifier = identifier, action = action)
    }

@Composable
private fun Note(text: String, scribe: Scribe, size: Float = 10.5f, identifier: String? = null) = Line(
    scribe.letter(text, size, scribe.palette.ash), if (identifier != null) Modifier.testTag(identifier) else Modifier, style = scribe.font(size),
    maxLines = Int.MAX_VALUE,
)

@Composable
private fun Fact(label: String, value: String, scribe: Scribe, identifier: String) = Row(
    Modifier.testTag(identifier).clearAndSetSemantics { contentDescription = "$label, $value" }, Arrangement.spacedBy(scribe.length(10f)),
) {
    Line(scribe.engraved(label, 6.5f, scribe.palette.etch3), Modifier.alignByBaseline().width(scribe.length(74f)))
    Line(scribe.value(value, 12.5f), Modifier.alignByBaseline(), maxLines = 2)
}

/** What STANDBY says, read once for the moment it is. Every span is the core's. */
data class StandbyReading(
    /** `OFF`, `ON`, `REFUSED`; `SCREEN SAVER` where nothing films. */
    val state: String,
    val isOn: Boolean,
    val what: String,
    val events: Set<NodeKind>,
    /** `35η Obed, Descent` */
    val next: String?,
    /** How far off its film's beginning is. */
    val filmsIn: String?,
    val trouble: String?,
    /** What the stories are called. */
    val name: String,
) {
    val switchWord: String get() = if (isOn) "Switch off" else "Switch on"

    companion object {
        const val SAVER_NOTE = "The clock in six faces that fade in and out, each at another place, so that nothing burns into the display. " +
            "A touch or a key ends it."
        val eventsNote: String
            get() = "The points of each Helion that are filmed. The ${NodeKind.Start.way} is where it begins, the ${NodeKind.Node.way} its " +
                "${Quarter.Node.name}. Nothing is filmed in the quiet hours that ALARMS keeps."
        const val NAME_NOTE = "Each story is written into the journal under the name of this device."

        fun read(standby: StandbyModel, name: String, clock: Catalogue, now: Instant): StandbyReading {
            val isOn = standby.isOn
            val flavon = NodeAlarms.lead(clock, at = now)
            val next = if (isOn) standby.next else null
            val count = Span(blinks = ClockUnit.Flavon.blinks).text(unit = ClockUnit.Blink)
            val trouble = when (standby.trouble) {
                StandbyTrouble.Refused -> "Fractonica may not use the camera. Allow it in the system's settings."
                StandbyTrouble.NoCamera -> "The camera did not come at the last event. Nothing was filmed."
                StandbyTrouble.NotKept -> "The last story could not be written into the journal. It is tried again when Fractonica is opened next."
                null -> null
            }
            return StandbyReading(
                state = when {
                    !standby.isOffered -> "SCREEN SAVER"
                    !isOn -> "OFF"
                    else -> if (standby.trouble == StandbyTrouble.Refused) "REFUSED" else "ON"
                },
                isOn = isOn,
                what = "While Fractonica is in front nothing rings. The front camera films each event by itself, from $flavon before it to $flavon " +
                    "after it, and $count are counted down before that. Then the screen saver comes back. Left, Fractonica rings as ALARMS says.",
                events = standby.settings.events, next = next?.let { "${it.node.title}, ${it.node.kind.way}" },
                filmsIn = next?.takeIf { now < it.films }?.let { shot -> attempt { clock.span(now, shot.films) }?.text(maxParts = 2) },
                trouble = trouble.takeIf { isOn }, name = name,
            )
        }
    }
}
