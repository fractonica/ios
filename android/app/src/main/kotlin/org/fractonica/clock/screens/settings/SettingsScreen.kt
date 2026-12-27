package org.fractonica.clock.screens.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import org.fractonica.clock.drawing.PlateView
import org.fractonica.clock.drawing.SigilRenderer
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.clock.model.Screen
import org.fractonica.clock.model.readings.HubReading
import org.fractonica.clock.screens.alarms.AlarmsReading
import org.fractonica.clock.screens.standby.StandbyReading
import org.fractonica.instruments.DeviceReading
import org.fractonica.look.DesignCanvas
import org.fractonica.look.DesignSpace
import org.fractonica.look.LayoutClass
import org.fractonica.look.Line
import org.fractonica.look.LocalDesignSpace
import org.fractonica.look.LocalTheme
import org.fractonica.look.Scribe
import org.fractonica.look.capitalized
import org.fractonica.look.designFrame
import org.fractonica.look.engraved
import org.fractonica.look.inked
import org.fractonica.look.pressed
import org.fractonica.look.rect
import org.fractonica.look.text

/**
 * SETTINGS: the small fourth tab. A page that lists what it holds, each line with how that thing stands; a press opens it.
 *
 * It holds HUB, the link to the hub that keeps the records, ALARMS, the ring before each node of a Helion
 * (docs/design/tabs-alarms-stories.md, stage B), STANDBY, the screen saver and the events that film themselves
 * (docs/design/standby.md), and DEVICE, what this phone lends its hub (docs/design/phone-p1-stage-a.md).
 */
@Composable
fun SettingsScreen() {
    val model = LocalAppModel.current
    val space = LocalDesignSpace.current
    val places = SettingsPlaces(space.layout)
    val scribe = Scribe(LocalTheme.current, space)
    val lines by remember(model) { derivedStateOf { model.settingsLines() } }
    Box(Modifier.fillMaxSize()) {
        PlateView(places.plate, firstRadius = 150f)
        DesignCanvas { text(Screen.Settings.word, Offset(places.left, 85f), theme.engraved(8.5f, palette.ash)) }
        Column(Modifier.designFrame(places.content).padding(horizontal = scribe.length(20f))) {
            for (line in lines) SettingsRow(line, scribe) { model.screen = line.screen }
        }
    }
}

/** One thing SETTINGS holds and how it stands. */
private data class SettingsLine(val screen: Screen, val state: String, val isLit: Boolean)

private fun AppModel.settingsLines(): List<SettingsLine> {
    val hub = HubReading.read(journal.status, journal.entries, clock, now = instant, mode = mode, zone = timeZone)
    val alarms = AlarmsReading.read(
        settings = alarms.settings, permission = alarms.permission, next = alarms.next, queued = alarms.queued, testLead = null, clock = clock,
        now = now, mode = mode)
    val standing = StandbyReading.read(standby, name = "", clock = clock, now = now)
    val device = DeviceReading.read(live, isLent = fleet.standing?.mayBeDevice == true)
    return listOf(
        SettingsLine(Screen.Hub, hub.state, !hub.isTrouble),
        SettingsLine(Screen.Alarms, alarms.state, alarms.rings),
        SettingsLine(Screen.Standby, standing.state, standing.isOn),
        SettingsLine(Screen.Device, device.state, device.isLit),
    )
}

/** One line: its mark, its name, how it stands, and the way in. */
@Composable
private fun SettingsRow(line: SettingsLine, scribe: Scribe, open: () -> Unit) {
    val palette = scribe.palette
    Column(
        Modifier.pressed(line.screen.word.capitalized, identifier = "settings.${line.screen.rawValue}", action = open)
            .semantics { stateDescription = line.state },
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = scribe.length(52f).coerceAtLeast(48.dp)).clearAndSetSemantics {},
            Arrangement.spacedBy(scribe.length(12f)), Alignment.CenterVertically,
        ) {
            SigilView(line.screen, if (line.isLit) palette.lumenMid else palette.etch3, Modifier.size(scribe.length(22f)))
            Line(scribe.engraved(line.screen.word, 8.5f, palette.bone))
            Box(Modifier.weight(1f))
            Line(scribe.engraved(line.state, 7.5f, if (line.isLit) palette.lumen else palette.ash))
            Line(scribe.engraved("›", 9f, palette.etch3))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.etch2))
    }
}

/** A screen's sigil as a view, for a line of a list: drawn about the middle of its frame, at the scale of the design. */
@Composable
fun SigilView(screen: Screen, color: Color, modifier: Modifier = Modifier) {
    val space = LocalDesignSpace.current
    val theme = LocalTheme.current
    Canvas(modifier.clearAndSetSemantics {}) {
        val middle = Offset(size.width / 2 / density, size.height / 2 / density)
        inked(DesignSpace(space.layout, space.viewSize, space.scale, origin = middle), theme) { SigilRenderer.draw(screen, Offset.Zero, color, ink = this) }
    }
}

/** Where SETTINGS's pieces sit in each arrangement (design coordinates). */
class SettingsPlaces(layout: LayoutClass) {
    private val isPhone = layout == LayoutClass.Phone
    val left: Float = if (isPhone) 20f else 132f
    val plate: Offset = if (isPhone) Offset(196.5f, 430f) else Offset(684f, 400f)

    /** The lines, under the screen's name. */
    val content: Rect = if (isPhone) rect(0f, 112f, 393f, 620f) else rect(112f, 112f, 548f, 640f)
}
