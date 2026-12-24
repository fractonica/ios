package org.fractonica.clock.screens.alarms

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.fractonica.clock.alarms.AlarmPermission
import org.fractonica.clock.alarms.AlarmSettings
import org.fractonica.clock.alarms.AlarmsPage
import org.fractonica.clock.alarms.HelionNode
import org.fractonica.clock.alarms.NodeAlarms
import org.fractonica.clock.alarms.PeriodEvent
import org.fractonica.clock.alarms.QuietHours
import org.fractonica.clock.alarms.RingGroup
import org.fractonica.clock.alarms.RingingPermission
import org.fractonica.clock.drawing.NodeMark
import org.fractonica.clock.drawing.PlateView
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.DisplayMode
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.clock.model.Screen
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.kit.Quarter
import org.fractonica.kit.attempt
import org.fractonica.look.DesignCanvas
import org.fractonica.look.EngravedButton
import org.fractonica.look.Ink
import org.fractonica.look.LayoutClass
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

/**
 * ALARMS: a ring before each node of a Helion (the owner, 2026-12-21; docs/design/tabs-alarms-stories.md, stage B). One of the
 * things SETTINGS holds. Where there is a camera a node rings as a call that films itself (docs/design/calls.md), with the
 * sound of its ζ, which can be heard here.
 *
 * It says how the alarms stand (`OFF`, `ON`, `REFUSED`), which node rings next and how far off that is, and it is where they
 * are switched, where the quiet hours are set, and where one can be rung to hear it. The quiet hours are hours of the Earth's
 * day: pure mode says only whether they are kept, Earth mode shows and sets them.
 */
@Composable
fun AlarmsScreen() {
    val model = LocalAppModel.current
    val space = LocalDesignSpace.current
    val places = AlarmsPlaces(space.layout)
    val scribe = Scribe(LocalTheme.current, space)
    val reading by remember(model) { derivedStateOf { AlarmsReading.read(model) } }
    LaunchedEffect(model) { model.refillAlarms() }
    Box(Modifier.fillMaxSize()) {
        PlateView(places.plate, firstRadius = 150f)
        DesignCanvas {
            val color = if (reading.rings) palette.lumen else palette.ash
            text(Screen.Alarms.word, Offset(places.left, 85f), theme.engraved(8.5f, palette.ash))
            NodeMark.draw(places.mark, radius = 11f, color = if (reading.rings) palette.lumenMid else palette.etch3, ink = this)
            text(reading.state, Offset(places.mark.x + 22, places.mark.y + 4.5f), theme.engraved(11f, color))
        }
        Box(Modifier.designFrame(rect(places.left, places.mark.y - 16, 240f, 32f)).spoken("Alarms", "alarms.state") { reading.state.capitalized })
        // ALARMS is one of the things SETTINGS holds, and leaves to it.
        Box(
            Modifier.designFrame(places.back).pressed("Back to settings", identifier = "alarms.close") { model.screen = Screen.Settings },
            Alignment.TopEnd,
        ) { Line(scribe.engraved("‹  Settings", 7.5f, scribe.palette.ash), Modifier.padding(top = scribe.length(10f)).clearAndSetSemantics {}) }
        Column(
            Modifier.designFrame(places.content).verticalScroll(rememberScrollState())
                .padding(start = scribe.length(20f), end = scribe.length(20f), bottom = scribe.length(24f)),
            Arrangement.spacedBy(scribe.length(14f)),
        ) { Content(model, reading, scribe) }
    }
}

@Composable
private fun Content(model: AppModel, reading: AlarmsReading, scribe: Scribe) {
    val palette = scribe.palette
    val alarms = model.alarms
    Words(reading.what, 11f, palette.ash, scribe)
    Row(horizontalArrangement = Arrangement.spacedBy(scribe.length(10f))) {
        EngravedButton(reading.switchWord, scribe, lit = !reading.isOn, identifier = "alarms.switch") {
            model.scope.launch {
                alarms.setOn(!reading.isOn, now = model.now, zone = model.timeZone)
                model.calls.beginAnew()
            }
        }
        if (reading.isAllowed) {
            EngravedButton("Ring once", scribe, identifier = "alarms.test") {
                model.scope.launch {
                    alarms.test(now = if (model.isTimeFrozen) model.now else Instant.now, zone = model.timeZone)
                    model.calls.reschedule()
                }
            }
        }
    }
    reading.test?.let { Words(it, 11f, palette.ash, scribe, "alarms.testing") }
    if (reading.isRefused) {
        Group(scribe) {
            Words(AlarmsReading.REFUSED_NOTE, 11f, palette.ash, scribe, "alarms.refused")
            ToSettings(AlarmsPage.Notifications, scribe)
        }
    }
    if (reading.rings) {
        // The node that rings next, how far off its ring is, and how many wait.
        Column(verticalArrangement = Arrangement.spacedBy(scribe.length(9f))) {
            reading.next?.let { Fact("Next", it, scribe, "alarms.next") }
            reading.ringsIn?.let { Fact("Rings in", it, scribe, "alarms.in") }
            Fact("Queued", "${reading.queued}", scribe, "alarms.queued")
        }
    }
    reading.how?.let { TheCall(model, it, reading, scribe) }
    if (reading.isAllowed) Events(model, reading, scribe)
    Quiet(model, reading, scribe)
    Words(reading.note, 10f, palette.etch3, scribe)
}

/** Text over as many lines as it needs. */
@Composable
private fun Words(text: String, size: Float, color: Color, scribe: Scribe, identifier: String? = null) {
    val modifier = if (identifier != null) Modifier.testTag(identifier) else Modifier
    Line(scribe.letter(text, size, color), modifier, style = scribe.font(size), maxLines = Int.MAX_VALUE)
}

@Composable
private fun Group(scribe: Scribe, content: @Composable () -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(scribe.length(8f))) { content() }

@Composable
private fun Rule(scribe: Scribe) = Box(Modifier.fillMaxWidth().height(1.dp).background(scribe.palette.etch2))

/** Where a refusal is taken back. The queue is filled again when the person comes back from there. */
@Composable
private fun ToSettings(page: AlarmsPage, scribe: Scribe) {
    val context = LocalContext.current
    EngravedButton("Open Settings", scribe, lit = true, identifier = "alarms.settings") { page.open(context) }
}

@Composable
private fun Fact(label: String, value: String, scribe: Scribe, identifier: String) = Row(
    Modifier.testTag(identifier).clearAndSetSemantics { contentDescription = "$label, $value" }, Arrangement.spacedBy(scribe.length(10f)),
) {
    Label(label, scribe, Modifier.alignByBaseline())
    Line(scribe.value(value, 12.5f), Modifier.alignByBaseline(), maxLines = 2)
}

@Composable
private fun Label(label: String, scribe: Scribe, modifier: Modifier = Modifier) =
    Line(scribe.engraved(label, 6.5f, scribe.palette.etch3), modifier.width(scribe.length(74f)))

/** How a call reaches the person here, and what it sounds like. */
@Composable
private fun TheCall(model: AppModel, how: String, reading: AlarmsReading, scribe: Scribe) = Group(scribe) {
    val palette = scribe.palette
    val groups by remember(model) { derivedStateOf { RingGroup.all(model.clock, at = model.now) } }
    Rule(scribe)
    Line(scribe.engraved("The call", 8.5f, palette.bone))
    Words(how, 10f, palette.etch3, scribe, "alarms.how")
    reading.page?.let { ToSettings(it, scribe) }
    Words(reading.sounds, 10f, palette.etch3, scribe)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(scribe.length(6f))) {
        for (group in groups) {
            val isNext = model.alarms.next?.group == group.id
            Box(
                Modifier.pressed("Hear ${group.first} to ${group.last}", identifier = "alarms.sound.${group.id}") { model.calls.preview(group.tone) }
                    .semantics { if (isNext) stateDescription = "Rings next" }.heightIn(min = 48.dp),
                Alignment.Center,
            ) {
                Box(
                    Modifier.heightIn(min = scribe.length(30f).coerceAtLeast(30.dp))
                        .border(1.dp, if (isNext) palette.lumenDim else palette.etch2, CircleShape).padding(horizontal = scribe.length(12f))
                        .clearAndSetSemantics {},
                    Alignment.Center,
                ) { Line(scribe.value("${group.first}–${group.last}", 11.5f, digits = if (isNext) palette.lumen else palette.bone)) }
            }
        }
    }
}

/** The events that are told of and do not ring. */
@Composable
private fun Events(model: AppModel, reading: AlarmsReading, scribe: Scribe) = Group(scribe) {
    Rule(scribe)
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Line(scribe.engraved("Events", 8.5f, scribe.palette.bone))
        EngravedButton(reading.eventsWord, scribe, lit = reading.tellsEvents, identifier = "alarms.events") {
            model.scope.launch { model.alarms.setTellsEvents(!reading.tellsEvents, now = model.now, zone = model.timeZone) }
        }
    }
    reading.event?.let { Fact("Next", it, scribe, "alarms.event") }
    reading.eventIn?.let { Fact("In", it, scribe, "alarms.event.in") }
    Words(reading.eventsNote, 10f, scribe.palette.etch3, scribe)
}

/** The quiet hours: whether they are kept, and in Earth mode which. */
@Composable
private fun Quiet(model: AppModel, reading: AlarmsReading, scribe: Scribe) = Group(scribe) {
    val quiet = model.alarms.settings.quiet
    fun set(changed: QuietHours) {
        model.scope.launch {
            model.alarms.setQuiet(changed, now = model.now, zone = model.timeZone)
            model.calls.beginAnew()
        }
    }
    Rule(scribe)
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Line(scribe.engraved("Quiet hours", 8.5f, scribe.palette.bone))
        EngravedButton(
            reading.quietWord, scribe, Modifier.semantics {
                contentDescription = "Quiet hours"
                stateDescription = reading.quietWord
            }, lit = reading.quietOn, identifier = "alarms.quiet",
        ) { set(quiet.copy(isOn = !quiet.isOn)) }
    }
    val hours = reading.quietHours
    if (hours == null) {
        Words(reading.quietNote, 10f, scribe.palette.etch3, scribe)
    } else {
        Line(scribe.earth(hours, 12f), Modifier.testTag("alarms.hours").clearAndSetSemantics { contentDescription = "Quiet hours, Earth, $hours" })
        if (reading.quietOn) {
            Hour("From", scribe, "alarms.from") { set(quiet.copy(from = QuietHours.stepped(quiet.from, it))) }
            Hour("To", scribe, "alarms.to") { set(quiet.copy(to = QuietHours.stepped(quiet.to, it))) }
        }
    }
}

/** One end of the quiet hours, moved an hour earlier or later. */
@Composable
private fun Hour(label: String, scribe: Scribe, identifier: String, move: (Int) -> Unit) =
    Row(horizontalArrangement = Arrangement.spacedBy(scribe.length(10f)), verticalAlignment = Alignment.CenterVertically) {
        Label(label, scribe)
        EngravedButton("Earlier", scribe, identifier = "$identifier.earlier") { move(-1) }
        EngravedButton("Later", scribe, identifier = "$identifier.later") { move(1) }
    }

/**
 * What ALARMS says, read once for the moment shown. Every Fractonica word and number in it is the core's; the Earth hours
 * appear in Earth mode only.
 */
data class AlarmsReading(
    /** `OFF`, `ON` or `REFUSED`. */
    val state: String,
    /** The switch stands on. */
    val isOn: Boolean,
    /** The system allows notifications. */
    val isAllowed: Boolean,
    val isRefused: Boolean,
    /** Nodes ring: switched on and allowed. */
    val rings: Boolean,
    /** What the alarms are, with the lead in the core's words. */
    val what: String,
    /** `35η Obed, Begins`. */
    val next: String?,
    /** How far off the next ring is, in the core's words. */
    val ringsIn: String?,
    val queued: Int,
    /** The events that do not ring are told of. */
    val tellsEvents: Boolean,
    /** `Helion Peak, 35η David`: the next that is told of. */
    val event: String?,
    val eventIn: String?,
    val quietOn: Boolean,
    /** `⊕ 23:00 to 07:00`: Earth mode only. */
    val quietHours: String?,
    /** `A test rings in 1λ.` */
    val test: String?,
    /** How a node calls on this device; `null` where it does not call. */
    val how: String?,
    /** Where the system's settings hold back what [how] says is missing; `null` when nothing is. */
    val page: AlarmsPage?,
) {
    val switchWord: String get() = if (isOn) "Switch off" else "Switch on"
    val quietWord: String get() = if (quietOn) "Kept" else "Not kept"
    val eventsWord: String get() = if (tellsEvents) "Told" else "Not told"

    /** Which events are told of. */
    val eventsNote: String
        get() = "A notification, without a ring, at the ${Quarter.Peak.name} and the ${Quarter.Valley.name} of each Helion, and at all four points " +
            "of each longer period: where it begins, its ${Quarter.Peak.name}, ${Quarter.Node.name} and ${Quarter.Valley.name}."

    /** What stands in place of the hours in pure mode. */
    val quietNote: String
        get() = "Nothing rings and nothing is told in the quiet hours. They are hours of the Earth's day: Earth mode shows and sets them."

    /** What keeps the nodes ringing, and whose the setting is. */
    val note: String
        get() = "The alarms are set on this device alone. It queues them ahead and fills the queue whenever Fractonica is opened; left closed for " +
            "long, the last one queued says so."

    /** What the nodes sound like. */
    val sounds: String get() = "Each ζ of a Nuclide rings with a sound of its own. Press one to hear it; the lit one rings next."

    companion object {
        const val REFUSED_NOTE = "The system refuses notifications from Fractonica. Allow them in its settings, under Notifications."

        fun read(model: AppModel): AlarmsReading = model.alarms.run {
            read(
                settings, permission, next, queued, testLead, model.clock, model.now, model.mode, event = nextEvent,
                ringing = if (asCalls) ringingPermission else null, fillsScreen = fillsScreen,
            )
        }

        /**
         * @param ringing whether calls may ring as alarms; `null` where a node does not call.
         * @param fillsScreen whether a call may light the locked phone and fill its screen.
         */
        fun read(
            settings: AlarmSettings, permission: AlarmPermission, next: HelionNode?, queued: Int, testLead: String?, clock: Catalogue, now: Instant,
            mode: DisplayMode, event: PeriodEvent? = null, ringing: RingingPermission? = null, fillsScreen: Boolean = true,
        ): AlarmsReading {
            val isAllowed = permission == AlarmPermission.Allowed
            val rings = settings.isOn && isAllowed
            val isRefused = settings.isOn && permission == AlarmPermission.Refused
            val lead = NodeAlarms.lead(clock, at = now)
            val node = Quarter.Node.name
            val quiet = settings.quiet
            val told = event?.takeIf { rings && settings.tellsEvents }
            fun left(until: Instant) = attempt { clock.span(now, until).text(maxParts = 2) }
            return AlarmsReading(
                state = if (rings) "ON" else if (isRefused) "REFUSED" else "OFF",
                isOn = settings.isOn && permission != AlarmPermission.NotAsked, isAllowed = isAllowed, isRefused = isRefused, rings = rings,
                what = if (ringing == null) {
                    "A ring $lead before each Helion begins, and $lead before its $node."
                } else {
                    "A call $lead before each Helion begins, and $lead before its $node. Answer, and the node comes in the middle of the story it " +
                        "films; the entry is written by itself."
                },
                next = next?.let { "${it.title}, ${it.what}" }, ringsIn = next?.let { left(it.rings) }, queued = queued,
                tellsEvents = settings.tellsEvents, event = told?.let { "${it.title}, ${it.subtitle}" }, eventIn = told?.let { left(it.instant) },
                quietOn = quiet.isOn,
                quietHours = if (mode == DisplayMode.Earth) Ink.earth("${QuietHours.text(quiet.from)} to ${QuietHours.text(quiet.to)}") else null,
                test = testLead?.let { "A test rings in $it." }, how = ringing?.let { how(it, fillsScreen) },
                page = when {
                    !rings || ringing == null -> null
                    ringing == RingingPermission.Refused -> AlarmsPage.Alarms
                    else -> AlarmsPage.FullScreen.takeUnless { fillsScreen }
                },
            )
        }

        private fun how(ringing: RingingPermission, fillsScreen: Boolean): String = when {
            ringing == RingingPermission.Refused -> "A node rings as a notification, and may come late: Fractonica may not set alarms. Allow them " +
                "in the system's settings and it rings through silence and Do Not Disturb."
            fillsScreen -> "The nodes ring as the system's alarms do: through silence and Do Not Disturb, until they are taken."
            else -> "The nodes ring as the system's alarms do: through silence and Do Not Disturb, until they are taken. On a locked phone a call " +
                "is a notification only: Fractonica may not fill the screen. Allow it in the system's settings."
        }
    }
}

/** Where ALARMS's pieces sit in each arrangement (design coordinates): as HUB's. */
class AlarmsPlaces(layout: LayoutClass) {
    private val isPhone = layout == LayoutClass.Phone
    val left: Float = if (isPhone) 20f else 132f
    val plate: Offset = if (isPhone) Offset(196.5f, 430f) else Offset(684f, 400f)
    val mark: Offset = Offset(left + 11, 124f)

    /** The way back to SETTINGS, at the right of the state line. */
    val back: Rect = rect(if (isPhone) 260f else 527f, 111f, 113f, 44f)
    val content: Rect = if (isPhone) rect(0f, 152f, 393f, 602f) else rect(112f, 152f, 548f, 624f)
}
