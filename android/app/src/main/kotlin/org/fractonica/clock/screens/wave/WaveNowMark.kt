package org.fractonica.clock.screens.wave

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.clock.model.Screen
import org.fractonica.kit.attempt
import org.fractonica.look.DesignCanvas
import org.fractonica.look.TextAnchor
import org.fractonica.look.designFrame
import org.fractonica.look.engraved
import org.fractonica.look.pressed
import org.fractonica.look.spoken
import org.fractonica.look.text
import org.fractonica.look.value
import org.fractonica.look.width

/**
 * The NOW mark at the right of the stamp (DESIGN.md §8, "Through time"): lit while the moment shown is the present; away from it, it
 * shows how far away as a signed span (`+3η 12ι`) and a tap returns.
 *
 * It is a composable of its own so that it alone follows the running clock while the cursor stands still. On this screen it replaces
 * the floating return mark of the other screens (`chrome/ReturnMark.kt`).
 */
@Composable
fun WaveNowMark(layout: WaveLayout) {
    val model = LocalAppModel.current
    val isAway by remember(model) { derivedStateOf { model.cursor != null } }
    // The signed span from the present to the cursor, as the core measures it; `null` at the present.
    val offset by remember(model) {
        derivedStateOf { model.cursor?.let { cursor -> attempt { model.clock.span(from = model.now, to = cursor).signedText() } } }
    }
    DesignCanvas {
        val word = Screen.Now.word
        val y = layout.captionY
        val style = theme.engraved(6.8f, if (isAway) palette.ash else palette.lumen)
        // Tracking trails the last letter: the word ends that much early.
        val wordWidth = width(word, style) - style.tracking
        text(word, Offset(layout.nowMarkRight - wordWidth, y), style)
        val sign = Offset(layout.nowMarkRight - wordWidth - 8.5f, y - 2.5f)
        circle(sign, 3.6f, stroke = if (isAway) palette.etch3 else palette.lumen, width = 0.9f)
        if (!isAway) circle(sign, 1.2f, fill = palette.lumen)
        offset?.let { text(it, Offset(sign.x - 9, y + 0.4f), theme.value(11f), TextAnchor.End) }
    }
    Box(
        Modifier.designFrame(layout.nowMarkFrame).pressed(null, enabled = isAway, action = model::returnToNow)
            .spoken(if (isAway) "Return to now" else "Now", "wave.now") { offset ?: "the present" })
}
