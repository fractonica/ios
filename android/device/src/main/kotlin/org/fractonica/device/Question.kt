package org.fractonica.device

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import org.fractonica.look.EngravedButton
import org.fractonica.look.Scribe
import org.fractonica.look.pressed

/**
 * Asked before something that cannot be taken back. Back, and a tap beside it, are a no.
 *
 * A layer and not a window of the system's: over one of those its bars come back, and with them its clock.
 */
@Composable
fun Question(title: String, text: String, yes: String, no: String, scribe: Scribe, putAway: () -> Unit, act: () -> Unit) {
    val palette = scribe.palette
    val shape = RoundedCornerShape(scribe.length(10f))
    BackHandler(onBack = putAway)
    Box(Modifier.fillMaxSize().background(palette.void.copy(alpha = 0.72f)).pressed(no, action = putAway), Alignment.Center) {
        Column(
            Modifier.padding(22.dp).widthIn(max = 400.dp).fillMaxWidth().pointerInput(Unit) {}.background(palette.void, shape)
                .border(1.dp, palette.etch3, shape).padding(scribe.length(18f)),
            Arrangement.spacedBy(scribe.length(12f)),
        ) {
            Words(title, 15f, palette.bone, scribe)
            Words(text, 11f, palette.ash, scribe)
            Row(Modifier.align(Alignment.End), Arrangement.spacedBy(scribe.length(10f))) {
                EngravedButton(no, scribe, action = putAway)
                EngravedButton(yes, scribe, lit = true) {
                    putAway()
                    act()
                }
            }
        }
    }
}
