package org.fractonica.clock.screens.chrome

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
import org.fractonica.look.LocalDesignSpace
import org.fractonica.look.designFrame
import org.fractonica.look.engraved
import org.fractonica.look.rect
import org.fractonica.look.spoken
import org.fractonica.look.pressed
import org.fractonica.look.text
import org.fractonica.look.value
import org.fractonica.look.width

/**
 * The NOW return mark (DESIGN.md §8, "Through time"): visible on every screen while the cursor is away from the present. It
 * shows how far away as a span and a tap returns. While the present is shown it is absent, and on the WAVE screen too: there
 * the stamp carries its own NOW mark (`WaveNowMark`).
 */
@Composable
fun ReturnMark() {
    val model = LocalAppModel.current
    // The journal, the hub and the settings show what is kept, not the moment the instrument is turned to: no mark over
    // their heads.
    if (model.isAtNow || model.screen in markless) return
    val at = ChromePlaces(LocalDesignSpace.current.layout).returnMark
    // How far the cursor is from now, as a signed span (`+3η 12ι`).
    val offset by remember(model) {
        derivedStateOf { model.cursor?.let { cursor -> attempt { model.clock.span(from = model.now, to = cursor).signedText() } } ?: "" }
    }
    DesignCanvas {
        val word = Screen.Now.word
        val engraved = theme.engraved(7.5f, palette.lumen)
        val wordWidth = width(word, engraved)
        val x = at.x - (14 + wordWidth + 6 + width(offset, theme.value(12.5f))) / 2
        // A small point of now leads the word.
        circle(Offset(x + 4, at.y - 2.6f), radius = 4f, stroke = palette.lumen, width = 0.8f)
        circle(Offset(x + 4, at.y - 2.6f), radius = 1.5f, fill = palette.lumen)
        text(word, Offset(x + 14, at.y), engraved)
        text(offset, Offset(x + 14 + wordWidth + 6, at.y + 0.6f), theme.value(12.5f))
    }
    Box(
        Modifier.designFrame(rect(at.x - 90, at.y - 20, 180f, 32f)).pressed(null, action = model::returnToNow)
            .spoken("Return to now", "return.now") { offset })
}

private val markless = setOf(Screen.Wave, Screen.Journal, Screen.Hub, Screen.Settings, Screen.Alarms, Screen.Device)
