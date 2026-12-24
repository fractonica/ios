package org.fractonica.device

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.fractonica.instruments.DeviceModel
import org.fractonica.instruments.DeviceReading
import org.fractonica.instruments.HubPairing
import org.fractonica.instruments.LiveInstrument
import org.fractonica.instruments.LiveModel
import org.fractonica.instruments.LoneDevice
import org.fractonica.instruments.Permissions
import org.fractonica.instruments.ScreenModel
import org.fractonica.instruments.ThisDevice
import org.fractonica.look.DesignSpace
import org.fractonica.look.EngravedButton
import org.fractonica.look.FittedLine
import org.fractonica.look.IdentityCard
import org.fractonica.look.InstrumentRow
import org.fractonica.look.LayoutClass
import org.fractonica.look.Line
import org.fractonica.look.LiveLine
import org.fractonica.look.LocalTheme
import org.fractonica.look.PairingScanner
import org.fractonica.look.PhoneMark
import org.fractonica.look.PressField
import org.fractonica.look.ScreenStage
import org.fractonica.look.Scribe
import org.fractonica.look.Weight
import org.fractonica.look.inked
import org.fractonica.look.pressed

/**
 * What the app shows: the hub's page over the whole glass, once it is paired with a hub that has one, and else its own
 * ([OwnPage]). A small phone at the upper right leads to that one, which stands over the hub's: what is shown there goes on.
 */
@Composable
fun DevicePages(lone: LoneDevice) {
    val scribe = Scribe(LocalTheme.current, scale = 1.2f)
    val screen = lone.device.screen
    val isSeen = screen?.isOffered == true && screen.isUp
    var scans by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        if (screen?.isOffered == true) {
            // Not there for TalkBack either before it is up.
            Box(if (isSeen) Modifier else Modifier.clearAndSetSemantics {}) {
                ScreenStage(screen, lone.live, scribe) { WayOut(lone.device.isDevice, scribe, screen::lookAway) }
                IdentityCard(lone.device.identity, scribe)
            }
        }
        if (!isSeen) OwnPage(lone.pairing, lone.live, lone.device, scribe) { scans = true }
        if (scans) PairingScanner(lone.live, dismiss = { scans = false }, app = "Fractonica Device", found = lone.pairing::take)
        // Back from the page is the way to the switches, and there it leaves the app.
        BackHandler(enabled = isSeen && !scans) { screen?.lookAway() }
    }
}

/** To the switches. The phone is lit while the hub is there. */
@Composable
private fun WayOut(isLit: Boolean, scribe: Scribe, go: () -> Unit) {
    Box(
        Modifier.semantics { stateDescription = if (isLit) "Connected" else "Looking for the hub" }
            .pressed("What this device lends", identifier = "screen.out", action = go).size(48.dp),
        Alignment.Center,
    ) {
        // It may lie over a film.
        Box(Modifier.background(scribe.palette.void.copy(alpha = 0.5f), CircleShape)) { Mark(isLit, radius = 9f, scribe, Modifier.size(32.dp)) }
    }
}

@Composable
private fun Mark(isLit: Boolean, radius: Float, scribe: Scribe, modifier: Modifier) {
    val color = if (isLit) scribe.palette.lumenMid else scribe.palette.etch3
    Canvas(modifier) {
        val space = DesignSpace(LayoutClass.Phone, Size(size.width / density, size.height / density), scale = 1f, Offset.Zero)
        inked(space, scribe.theme) { PhoneMark.draw(Offset(space.viewSize.width / 2, space.viewSize.height / 2), radius, color, this) }
    }
}

/** The app's own page: how it is paired while it is not, and what it lends once it is. */
@Composable
fun OwnPage(pairing: HubPairing, live: LiveModel, device: DeviceModel, scribe: Scribe, scan: () -> Unit) {
    val palette = scribe.palette
    val link = pairing.link
    var asksForget by remember { mutableStateOf(false) }
    // The hub's page may lie under it, and gets none of its touches.
    Box(Modifier.fillMaxSize().background(palette.void).pointerInput(Unit) {}) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).union(WindowInsets.ime))) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(Modifier.widthIn(max = 476.dp).fillMaxWidth(), Arrangement.spacedBy(scribe.length(18f))) {
                    if (link != null) LentPage(link.name, scribe, live, device) { asksForget = true } else PairPage(scribe, pairing, scan)
                }
            }
            // What is live, and STOP, always in sight, and the button always at hand: the page may be scrolled. The field stays
            // where it is when a stream begins, so that nobody presses STOP in its place.
            Column(Modifier.align(Alignment.CenterHorizontally).padding(horizontal = 22.dp).widthIn(max = 476.dp).fillMaxWidth()) {
                if (live.live.isNotEmpty()) {
                    LiveLine(LiveInstrument.words(live.live), scribe, Modifier.fillMaxWidth().height(56.dp), stop = live::stop)
                }
                if (link != null && LiveInstrument.Button in live.switches) {
                    PressField(
                        live.isPressed, scribe,
                        Modifier.padding(top = if (live.live.isEmpty()) 10.dp else 0.dp, bottom = 12.dp).fillMaxWidth().height(104.dp),
                        press = live::press,
                    )
                }
            }
        }
        if (asksForget && link != null) {
            Question(
                title = "Forget ${link.name}?", yes = "Forget", no = "Stay paired", scribe = scribe,
                text = "Nothing is lent to it any more, and all switches go off. To come back, pair with a new code.",
                putAway = { asksForget = false },
            ) { pairing.scope.launch { pairing.forget() } }
        }
        IdentityCard(device.identity, scribe)
    }
}

/** The mark, a word beside it, and what it is about under them. */
@Composable
fun PageHead(word: String, isLit: Boolean, title: String, scribe: Scribe) {
    val palette = scribe.palette
    Column(verticalArrangement = Arrangement.spacedBy(scribe.length(12f))) {
        Line(scribe.engraved("Fractonica Device", 8.5f, palette.ash))
        Row(horizontalArrangement = Arrangement.spacedBy(scribe.length(10f)), verticalAlignment = Alignment.CenterVertically) {
            Mark(isLit, radius = scribe.length(26f).value / 2 - 1, scribe, Modifier.size(scribe.length(16f), scribe.length(26f)))
            Line(scribe.engraved(word, 11f, if (isLit) palette.lumen else palette.ash), Modifier.testTag("state"))
        }
        FittedLine(title, scribe, 24f, palette.bone, Modifier.testTag("title"), least = 0.6f, weight = Weight.THIN, maxLines = 2)
    }
}

/** How the device stands with its hub. */
data class Connection(val word: String, val isLit: Boolean, val problem: String?) {
    companion object {
        fun read(standing: DeviceModel.Standing?, isDevice: Boolean, problem: String?, hub: String): Connection = when {
            standing?.mayBeDevice == false -> Connection(
                "Not allowed", isLit = false,
                "$hub does not let this app be one of its devices. Forget the hub here, then pair with a code from PAIR on its DEVICES page.")
            isDevice -> Connection("Connected", isLit = true, problem = null)
            else -> Connection("Looking for the hub", isLit = false, problem)
        }
    }
}

/** What this device lends, each with its switch. */
@Composable
private fun LentPage(hub: String, scribe: Scribe, live: LiveModel, device: DeviceModel, forget: () -> Unit) {
    val palette = scribe.palette
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reading = DeviceReading.read(
        live, isLent = device.standing?.mayBeDevice != false, DeviceReading.Teller.Device, hasPage = device.standing?.screens)
    val connection = Connection.read(device.standing, device.isDevice, device.problem, hub)

    device.screen?.let { BackToScreen(it, scribe) }
    Column(verticalArrangement = Arrangement.spacedBy(scribe.length(4f))) {
        PageHead(connection.word, connection.isLit, title = device.standing?.alias ?: ThisDevice.name, scribe)
        Line(scribe.letter("at $hub", 12f, palette.ash), Modifier.testTag("hub"))
    }
    connection.problem?.let { Words(it, 11f, palette.ash, scribe, "problem") }
    Column {
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.etch2))
        for (line in reading.lines) InstrumentRow(line, scribe) { on -> scope.launch { live.setSwitch(on, of = line.instrument) } }
    }
    if (reading.isRefused) {
        Column(verticalArrangement = Arrangement.spacedBy(scribe.length(8f))) {
            Words(DeviceReading.refusedNote(live.refused, DeviceReading.Teller.Device), 11f, palette.ash, scribe, "device.refused")
            EngravedButton("Open Settings", scribe, lit = true, identifier = "device.settings") {
                context.startActivity(Permissions.settings(context))
            }
        }
    }
    Words(reading.what, 11f, palette.ash, scribe)
    Words(DeviceReading.note(live.table, DeviceReading.Teller.Device), 10f, palette.etch3, scribe)
    EngravedButton("Forget this hub", scribe, identifier = "forget", action = forget)
}

/** Text that flows over lines. */
@Composable
internal fun Words(text: String, size: Float, color: Color, scribe: Scribe, identifier: String? = null) =
    Line(scribe.letter(text, size, color), if (identifier != null) Modifier.testTag(identifier) else Modifier, maxLines = Int.MAX_VALUE)

/** Back to what the hub shows, where it shows something. */
@Composable
private fun BackToScreen(screen: ScreenModel, scribe: Scribe) {
    if (!screen.isOffered) return
    Box(Modifier.pressed("Back to the screen", identifier = "screen.back", action = screen::open).size(88.dp, 48.dp), Alignment.CenterStart) {
        Line(scribe.engraved("‹  Screen", 8.5f, scribe.palette.ash), Modifier.clearAndSetSemantics {})
    }
}
