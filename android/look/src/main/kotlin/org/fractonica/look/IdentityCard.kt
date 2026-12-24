package org.fractonica.look

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp

/**
 * The name this device shows while someone looks for it (`fr identify`, the dashboard, another app): over whatever is on
 * screen, still, for a while. The small app Fractonica Device shows the same.
 *
 * It fills the place it is laid in, and a finger goes through it.
 */
@Composable
fun IdentityCard(name: String?, scribe: Scribe, modifier: Modifier = Modifier) {
    val palette = scribe.palette
    val shape = RoundedCornerShape(scribe.length(10f))
    // While it fades away it says what it said.
    var last by remember { mutableStateOf(name) }
    if (name != null) last = name
    val shown by animateFloatAsState(if (name != null) 1f else 0f, Motion.Screen.spec(LocalReduceMotion.current), label = "identity")
    Box(modifier.fillMaxSize(), Alignment.Center) {
        if (name != null || shown > 0f) {
            Column(
                Modifier.alpha(shown).padding(horizontal = scribe.length(30f)).background(palette.void, shape).border(1.dp, palette.lumenDim, shape)
                    .padding(horizontal = scribe.length(30f), vertical = scribe.length(20f)).testTag("identity")
                    .clearAndSetSemantics { contentDescription = "This is ${last.orEmpty()}" },
                Arrangement.spacedBy(scribe.length(8f)), Alignment.CenterHorizontally,
            ) {
                Line(scribe.engraved("This is", 8f, palette.ash))
                FittedLine(last.orEmpty(), scribe, 26f, palette.lumen)
            }
        }
    }
}
