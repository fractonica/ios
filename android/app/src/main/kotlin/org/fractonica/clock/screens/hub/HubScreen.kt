package org.fractonica.clock.screens.hub

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.fractonica.clock.drawing.HubMark
import org.fractonica.clock.drawing.PlateView
import org.fractonica.clock.drawing.Scroll
import org.fractonica.clock.journal.JournalModel
import org.fractonica.clock.model.DisplayMode
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.clock.model.Screen
import org.fractonica.clock.model.readings.HubReading
import org.fractonica.clock.model.readings.RightsReading
import org.fractonica.clock.screens.chrome.CarriesLiveLine
import org.fractonica.clock.screens.chrome.FullScreenCover
import org.fractonica.clock.screens.chrome.LeavesBySwipe
import org.fractonica.clock.screens.chrome.ShowsIdentity
import org.fractonica.clock.screens.journal.Question
import org.fractonica.link.client.SyncEngine
import org.fractonica.look.DesignCanvas
import org.fractonica.look.EngravedButton
import org.fractonica.look.LayoutClass
import org.fractonica.look.Line
import org.fractonica.look.LocalDesignSpace
import org.fractonica.look.LocalTheme
import org.fractonica.look.PairingScanner
import org.fractonica.look.RuledField
import org.fractonica.look.Scribe
import org.fractonica.look.designFrame
import org.fractonica.look.engraved
import org.fractonica.look.pressed
import org.fractonica.look.rect
import org.fractonica.look.spoken
import org.fractonica.look.text

/**
 * HUB: the link between this device's journal and the hub that keeps the records for every device.
 *
 * It says how the link stands (`NOT PAIRED`, `IN SYNC`, `SYNCING`, `OFFLINE`, `REVOKED`, `ANOTHER HUB`), what waits to be sent and
 * what the hub refused, and it is where a link is made: with the code that PAIR on the hub's DEVICES page shows, or the link or
 * the code that `fr records pair` prints on its machine (the QR code of either can be read with the camera, [PairingScanner]), to
 * an address typed or to a hub found on the local network.
 *
 * The journal works with no hub at all: nothing here is needed to read or to write.
 */
@Composable
fun HubScreen() {
    val model = LocalAppModel.current
    val journal = model.journal
    val space = LocalDesignSpace.current
    val places = HubPlaces(space.layout)
    val scribe = Scribe(LocalTheme.current, space)
    val palette = scribe.palette
    var asksUnpair by remember { mutableStateOf(false) }
    var pairsAnew by remember { mutableStateOf(false) }
    var scans by remember { mutableStateOf(false) }
    val reading by remember(model) {
        derivedStateOf {
            HubReading.read(journal.status, journal.entries, model.clock, now = model.instant, mode = model.mode, zone = model.timeZone)
        }
    }
    val showsForm = !reading.isPaired || (reading.isTrouble && journal.status.state != SyncEngine.State.Offline) || pairsAnew ||
        journal.pairing.address.isNotEmpty()

    Box(Modifier.fillMaxSize()) {
        PlateView(places.plate, firstRadius = 150f)
        DesignCanvas {
            text(Screen.Hub.word, Offset(places.left, 85f), theme.engraved(8.5f, this.palette.ash))
            HubMark.draw(places.mark, 11f, if (reading.isTrouble) this.palette.etch3 else this.palette.lumenMid, ink = this)
            text(
                reading.state, Offset(places.mark.x + 22, places.mark.y + 4.5f),
                theme.engraved(11f, if (reading.isTrouble) this.palette.ash else this.palette.lumen))
        }
        Box(Modifier.designFrame(rect(places.left, places.mark.y - 16, 240f, 32f)).spoken("Link", "hub.state") { reading.state })
        // HUB is one of the things SETTINGS holds, and leaves to it.
        Box(
            Modifier.designFrame(places.back).pressed("Back to settings", identifier = "hub.close") { model.screen = Screen.Settings }
                .padding(top = scribe.length(10f)),
            Alignment.TopEnd,
        ) { Line(scribe.engraved("‹  Settings", 7.5f, palette.ash), Modifier.clearAndSetSemantics {}) }
        Scroll(Modifier.designFrame(places.content).imePadding()) {
            Column(
                Modifier.fillMaxWidth().padding(start = scribe.length(20f), end = scribe.length(20f), bottom = scribe.length(24f)),
                Arrangement.spacedBy(scribe.length(14f)),
            ) {
                if (reading.isPaired) LinkFacts(reading, scribe, isEarth = model.mode == DisplayMode.Earth)
                (reading.problem ?: journal.problem)?.let { Said(it, 11f, palette.ash, scribe, Modifier.testTag("hub.problem")) }
                if (reading.isPaired) {
                    Row(horizontalArrangement = Arrangement.spacedBy(scribe.length(10f))) {
                        EngravedButton("Sync now", scribe, lit = true, identifier = "hub.sync") {
                            model.scope.launch { journal.syncNow() }
                            model.fleet.askAgain()
                        }
                        EngravedButton("Unpair", scribe, identifier = "hub.unpair") { asksUnpair = true }
                        if (!showsForm) EngravedButton("Pair anew", scribe, identifier = "hub.again") { pairsAnew = true }
                    }
                }
                if (reading.refused.isNotEmpty()) RefusedEntries(reading, scribe)
                if (reading.isPaired) RightsReading.read(model.fleet)?.let { Boards(it, scribe) }
                if (showsForm) Form(journal, scribe) { scans = true }
                if (reading.tokenInFile) {
                    Said(
                        "This phone's Keystore does not work: the hub's token is kept in a file of the app, which only the app reads.",
                        10f, palette.etch3, scribe)
                }
            }
        }
    }
    Question(
        asksUnpair, "Unpair from this hub?", yes = "Unpair", no = "Stay paired",
        message = "The journal stays on this device, and the hub keeps what it has. The hub is told, and this app's key stops working there. " +
            "If the hub cannot be reached now, it lists this app until it is revoked there.",
    ) {
        asksUnpair = false
        if (it) model.scope.launch { journal.unpair() }
    }
    // What was missing may have been allowed since.
    LaunchedEffect(model) { if (model.fleet.lacksRights) model.fleet.askAgain() }
    if (showsForm) DisposableEffect(journal) {
        journal.lookNearby()
        onDispose { journal.stopLooking() }
    }
    LaunchedEffect(reading.isPaired) { if (reading.isPaired) pairsAnew = false }
    FullScreenCover(scans) {
        ShowsIdentity {
            CarriesLiveLine {
                LeavesBySwipe(go = { scans = false }) {
                    PairingScanner(model.live, dismiss = { scans = false }) { link -> journal.take(scanned = link) }
                }
            }
        }
    }
}

/** A sentence, over as many lines as it takes. */
@Composable
private fun Said(text: String, size: Float, color: Color, scribe: Scribe, modifier: Modifier = Modifier) =
    Line(scribe.letter(text, size, color), modifier, maxLines = Int.MAX_VALUE)

/** The hub and how far the two agree. */
@Composable
private fun LinkFacts(reading: HubReading, scribe: Scribe, isEarth: Boolean) = Column(verticalArrangement = Arrangement.spacedBy(scribe.length(9f))) {
    Fact("Hub", reading.name, scribe, "hub.name")
    Fact("Address", reading.address, scribe, "hub.address")
    reading.lastSync?.let { Fact("Last sync", it, scribe, "hub.last", isEarth) }
    Fact("Waiting", "${reading.waiting}", scribe, "hub.waiting")
    if (reading.refused.isNotEmpty()) Fact("Refused", "${reading.refused.size}", scribe, "hub.refused")
}

@Composable
private fun Fact(label: String, value: String, scribe: Scribe, identifier: String, isEarth: Boolean = false) =
    Row(Modifier.testTag(identifier).clearAndSetSemantics { contentDescription = "$label, $value" }, Arrangement.spacedBy(scribe.length(10f))) {
        Line(scribe.engraved(label, 6.5f, scribe.palette.etch3), Modifier.width(scribe.length(74f)).alignByBaseline())
        Line(if (isEarth) scribe.earth(value, 11f) else scribe.value(value, 12.5f), Modifier.alignByBaseline(), maxLines = 2)
    }

/** What the hub lets this app do with its boards, and what it is among them. */
@Composable
private fun Boards(rights: RightsReading, scribe: Scribe) = Column(verticalArrangement = Arrangement.spacedBy(scribe.length(9f))) {
    Fact("Boards", rights.boards, scribe, "hub.boards")
    Fact("This device", rights.device, scribe, "hub.device")
    rights.note?.let { SelectionContainer(Modifier.testTag("hub.rights")) { Said(it, 10.5f, scribe.palette.ash, scribe) } }
}

/** What the hub would not take, and why, in its own words. */
@Composable
private fun RefusedEntries(reading: HubReading, scribe: Scribe) = Column(verticalArrangement = Arrangement.spacedBy(scribe.length(8f))) {
    Line(scribe.engraved("Refused by the hub", 6.5f, scribe.palette.etch3))
    for (entry in reading.refused) {
        Column(verticalArrangement = Arrangement.spacedBy(scribe.length(3f))) {
            Line(scribe.letter(entry.what, 12.5f, scribe.palette.bone))
            Said(entry.why, 10.5f, scribe.palette.ash, scribe)
        }
    }
    Said("Correct the entry, or press Sync now to send it again.", 10f, scribe.palette.etch3, scribe)
}

/** How a link is made, in one sentence. */
private const val HOW_TO_PAIR = "On the hub's DEVICES page press PAIR. Scan the code it shows, or type the address and the code. " +
    "On its machine  fr records pair  does the same, and prints a link to paste here."

/** Where a link is made. A pasted link, or the lines the hub printed, fills both fields. */
@Composable
private fun Form(journal: JournalModel, scribe: Scribe, scan: () -> Unit) {
    val model = LocalAppModel.current
    val palette = scribe.palette
    val draft = journal.pairing
    fun pair() {
        model.scope.launch { journal.pair() }
    }
    Column(verticalArrangement = Arrangement.spacedBy(scribe.length(14f))) {
        Row(horizontalArrangement = Arrangement.spacedBy(scribe.length(8f)), verticalAlignment = Alignment.CenterVertically) {
            Line(scribe.engraved("Pair", 7.5f, palette.ash))
            Box(Modifier.weight(1f).height(1.dp).background(palette.etch2))
        }
        Said(HOW_TO_PAIR, 10.5f, palette.etch3, scribe)
        RuledField(
            "Address", draft.address, { journal.pairing = journal.pairing.typed(address = it) }, "hub.field.address", scribe, prompt = "hub.local",
            onTyping = { model.isTyping = it })
        RuledField(
            "Code", draft.code, { journal.pairing = journal.pairing.typed(code = it) }, "hub.field.code", scribe, prompt = "XXXX-XXXX",
            onTyping = { model.isTyping = it }, onSubmit = ::pair)
        draft.problem?.let { Said(it, 11f, palette.now, scribe, Modifier.testTag("hub.pair.problem")) }
        Row(horizontalArrangement = Arrangement.spacedBy(scribe.length(10f))) {
            val word = if (draft.isBusy) "Pairing" else "Pair"
            EngravedButton(word, scribe, lit = true, enabled = !draft.isBusy, identifier = "hub.pair", action = ::pair)
            EngravedButton("Scan code", scribe, identifier = "hub.scan", action = scan)
        }
        if (journal.nearby.isNotEmpty()) {
            Line(scribe.engraved("Nearby", 6.5f, palette.etch3))
            for (hub in journal.nearby) {
                Box(
                    Modifier.fillMaxWidth().pressed(hub.name, identifier = "hub.nearby") { model.scope.launch { journal.choose(hub) } }
                        .heightIn(min = 48.dp),
                    Alignment.CenterStart,
                ) { Line(scribe.letter(hub.name, 12.5f, palette.bone), Modifier.clearAndSetSemantics {}) }
            }
        }
    }
}

/** Where HUB's pieces sit in each arrangement (design coordinates). */
class HubPlaces(layout: LayoutClass) {
    private val isPhone = layout == LayoutClass.Phone
    val left: Float = if (isPhone) 20f else 132f
    val plate: Offset = if (isPhone) Offset(196.5f, 430f) else Offset(684f, 400f)

    /** Centre of the hub's mark; the state word stands beside it. */
    val mark: Offset = Offset(left + 11, 124f)

    /** The way back to SETTINGS: on the phone under the mode control's frame, clear of it; on the desktop at the column's right end. */
    val back: Rect = rect(if (isPhone) 260f else 527f, 111f, 113f, 44f)

    /** The facts, the buttons and the form. */
    val content: Rect = if (isPhone) rect(0f, 152f, 393f, 602f) else rect(112f, 152f, 548f, 624f)
}
