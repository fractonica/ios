package org.fractonica.device

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.fractonica.instruments.HubPairing
import org.fractonica.look.EngravedButton
import org.fractonica.look.Line
import org.fractonica.look.RuledField
import org.fractonica.look.Scribe
import org.fractonica.look.pressed

/** How the phone is paired: with the code that PAIR on the hub's DEVICES page shows, held to the camera or typed. */
@Composable
fun PairPage(scribe: Scribe, pairing: HubPairing, scan: () -> Unit) {
    val palette = scribe.palette
    val draft = pairing.draft
    DisposableEffect(pairing) {
        pairing.lookNearby()
        onDispose { pairing.stopLooking() }
    }

    PageHead("Not paired", isLit = false, title = "Lend this device to your hub", scribe)
    pairing.ending?.let { Words(it, 12f, palette.bone, scribe, "ending") }
    Words("On the hub's DEVICES page press PAIR. Scan the code it shows, or type the address and the code.", 12f, palette.ash, scribe)
    EngravedButton("Scan code", scribe, lit = true, identifier = "scan", action = scan)
    RuledField(
        "Address", draft.address, { pairing.typed(address = it) }, "address", scribe, prompt = "hub.local",
        options = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, KeyboardType.Uri, ImeAction.Next),
    )
    RuledField(
        "Code", draft.code, { pairing.typed(code = it) }, "code", scribe, prompt = "XXXX-XXXX",
        options = KeyboardOptions(KeyboardCapitalization.Characters, autoCorrectEnabled = false, KeyboardType.Text, ImeAction.Go),
    ) { pairing.scope.launch { pairing.pair() } }
    draft.problem?.let { Words(it, 12f, palette.now, scribe, "pair.problem") }
    EngravedButton(if (draft.isBusy) "Pairing" else "Pair", scribe, lit = true, enabled = !draft.isBusy, identifier = "pair") {
        pairing.scope.launch { pairing.pair() }
    }
    Column {
        if (pairing.nearby.isNotEmpty()) Line(scribe.engraved("Nearby", 6.5f, palette.etch3))
        for (hub in pairing.nearby) {
            Box(
                Modifier.fillMaxWidth()
                    .pressed(hub.name, identifier = "nearby") { pairing.scope.launch { pairing.choose(hub) } }.heightIn(min = 48.dp),
                Alignment.CenterStart,
            ) { Line(scribe.letter(hub.name, 13f, palette.bone), Modifier.clearAndSetSemantics {}) }
        }
    }
}
