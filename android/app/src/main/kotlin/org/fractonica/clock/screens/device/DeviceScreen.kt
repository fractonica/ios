package org.fractonica.clock.screens.device

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.fractonica.clock.drawing.PlateView
import org.fractonica.clock.drawing.Scroll
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.clock.model.Screen
import org.fractonica.instruments.DeviceReading
import org.fractonica.instruments.LiveInstrument
import org.fractonica.look.DesignCanvas
import org.fractonica.look.EngravedButton
import org.fractonica.look.InstrumentRow
import org.fractonica.look.LayoutClass
import org.fractonica.look.Line
import org.fractonica.look.LocalDesignSpace
import org.fractonica.look.LocalTheme
import org.fractonica.look.PhoneMark
import org.fractonica.look.PressField
import org.fractonica.look.Scribe
import org.fractonica.look.capitalized
import org.fractonica.look.designFrame
import org.fractonica.look.engraved
import org.fractonica.look.pressed
import org.fractonica.look.rect
import org.fractonica.look.text

/**
 * DEVICE: what this phone lends its hub, each with a switch of its own (PHONE-1 stage A, docs/design/phone-p1-stage-a.md, D1; the
 * sensors and the button: docs/design/device-app.md). One of the things SETTINGS holds.
 *
 * A switch here is the only consent to a stream: the system's question may have been answered for stories long before. So whatever the
 * system asks about is off at first, and off again when the app is paired with another hub.
 */
@Composable
fun DeviceScreen() {
    val model = LocalAppModel.current
    val space = LocalDesignSpace.current
    val places = DevicePlaces(space.layout)
    val scribe = Scribe(LocalTheme.current, space)
    val palette = scribe.palette
    val reading by remember(model) {
        derivedStateOf {
            val standing = model.fleet.standing
            DeviceReading.read(model.live, isLent = standing?.mayBeDevice == true, hasPage = standing?.screens)
        }
    }
    val hasField = reading.lines.any { it.instrument == LiveInstrument.Button && it.isOn }
    Box(Modifier.fillMaxSize()) {
        PlateView(places.plate, firstRadius = 150f)
        DesignCanvas {
            text(Screen.Device.word, Offset(places.left, 85f), theme.engraved(8.5f, this.palette.ash))
            PhoneMark.draw(places.mark, radius = 11f, if (reading.isLit) this.palette.lumenMid else this.palette.etch3, ink = this)
            text(
                reading.state, Offset(places.mark.x + 22, places.mark.y + 4.5f),
                theme.engraved(11f, if (reading.isLit) this.palette.lumen else this.palette.ash))
        }
        Box(
            Modifier.designFrame(rect(places.left, places.mark.y - 16, 230f, 32f)).testTag("device.state").clearAndSetSemantics {
                contentDescription = "Device"
                stateDescription = reading.state.capitalized
            })
        Box(
            Modifier.designFrame(places.back).pressed("Back to settings", identifier = "device.close") { model.screen = Screen.Settings }
                .padding(top = scribe.length(10f)),
            Alignment.TopEnd,
        ) { Line(scribe.engraved("‹  Settings", 7.5f, palette.ash), Modifier.clearAndSetSemantics {}) }
        Scroll(Modifier.designFrame(if (hasField) places.contentOverAField else places.content)) {
            Column(Modifier.padding(horizontal = scribe.length(20f)).padding(bottom = scribe.length(24f)), Arrangement.spacedBy(scribe.length(14f))) {
                Line(scribe.letter(reading.what, 11f, palette.ash), maxLines = Int.MAX_VALUE)
                Column {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(palette.etch2))
                    for (line in reading.lines) key(line.instrument) {
                        InstrumentRow(line, scribe, more = { if (line.instrument == LiveInstrument.Screen) ShowsIt(scribe) }) { on ->
                            model.scope.launch { model.live.setSwitch(on, of = line.instrument) }
                        }
                    }
                }
                if (reading.isRefused) Refused(model.live.refused, scribe)
                Line(scribe.letter(DeviceReading.note(model.live.table), 10f, palette.etch3), maxLines = Int.MAX_VALUE)
            }
        }
        if (hasField) PressField(model.live.isPressed, scribe, Modifier.designFrame(places.field)) { model.live.press(it) }
    }
}

/** The hub's page is there and not over the app: the way to it. */
@Composable
private fun ShowsIt(scribe: Scribe) {
    val screen = LocalAppModel.current.fleet.device.screen?.takeIf { it.isOffered } ?: return
    EngravedButton("Show it", scribe, Modifier.padding(bottom = scribe.length(12f)), identifier = "device.screen.open", action = screen::open)
}

/** The system refuses: where that is changed. */
@Composable
private fun Refused(refused: Set<LiveInstrument>, scribe: Scribe) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(scribe.length(8f))) {
        Line(scribe.letter(DeviceReading.refusedNote(refused), 11f, scribe.palette.ash), Modifier.testTag("device.refused"), maxLines = Int.MAX_VALUE)
        EngravedButton("Open Settings", scribe, lit = true, identifier = "device.settings") { context.openAppSettings() }
    }
}

/** The page of the system's settings where this app's permissions are. */
private fun Context.openAppSettings() {
    try {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    } catch (_: ActivityNotFoundException) {
        // A device without that page: the note above says what to do.
    }
}

/** Where DEVICE's pieces sit in each arrangement (design coordinates): as ALARMS has them, and the button. */
class DevicePlaces(layout: LayoutClass) {
    private val isPhone = layout == LayoutClass.Phone
    val left: Float = if (isPhone) 20f else 132f
    val plate: Offset = if (isPhone) Offset(196.5f, 430f) else Offset(684f, 400f)
    val mark: Offset = Offset(left + 11, 124f)

    /** The way back, in the empty band the head keeps. */
    val back: Rect = rect(if (isPhone) 260f else 527f, 111f, 113f, 44f)
    val content: Rect = if (isPhone) rect(0f, 152f, 393f, 602f) else rect(112f, 152f, 548f, 624f)

    /** The button, above the live line. It stands still while the list scrolls. */
    val field: Rect = if (isPhone) rect(20f, 648f, 353f, 74f) else rect(132f, 700f, 508f, 74f)

    /** The list above that field. */
    val contentOverAField: Rect = Rect(content.left, content.top, content.right, field.top - 8)
}
