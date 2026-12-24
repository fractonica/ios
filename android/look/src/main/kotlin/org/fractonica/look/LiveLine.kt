package org.fractonica.look

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

/**
 * What streams to the hub now, and STOP: on every screen of the app while anything does (PHONE-1 stage A, D3). It stands
 * still: nothing in it blinks. The small app Fractonica Device shows the same line.
 *
 * @param words what is live, in words (`LiveInstrument.words`).
 * @param open opens DEVICE; `null` where there is nothing to open.
 */
@Composable
fun LiveLine(words: List<String>, scribe: Scribe, modifier: Modifier = Modifier, open: (() -> Unit)? = null, stop: () -> Unit) {
    val palette = scribe.palette
    Row(modifier, Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Row(
            Modifier.fillMaxHeight().then(if (open != null) Modifier.pressed(null, action = open) else Modifier).testTag("live.words")
                .clearAndSetSemantics {
                    contentDescription = "Live to the hub"
                    stateDescription = words.joinToString(", ")
                    if (open != null) onClick { open(); true }
                },
            Arrangement.spacedBy(scribe.length(8f)), Alignment.CenterVertically,
        ) {
            Box(Modifier.size(scribe.length(6f)).background(palette.now, CircleShape))
            for (word in words) Line(scribe.engraved(word, 7.5f, palette.bone))
        }
        Box(Modifier.fillMaxHeight().pressed("Stop what is live", identifier = "live.stop", action = stop).padding(start = scribe.length(16f)), Alignment.Center) {
            Box(Modifier.height(scribe.length(22f)).border(1.dp, palette.lumenDim, CircleShape).padding(horizontal = scribe.length(12f)), Alignment.Center) {
                Line(scribe.engraved("Stop", 7.5f, palette.lumen), Modifier.clearAndSetSemantics {})
            }
        }
    }
}
