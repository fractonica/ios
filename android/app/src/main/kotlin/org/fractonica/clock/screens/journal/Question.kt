package org.fractonica.clock.screens.journal

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.fractonica.clock.screens.chrome.FullScreenCover
import org.fractonica.look.EngravedButton
import org.fractonica.look.Line
import org.fractonica.look.LocalTheme
import org.fractonica.look.Scribe

/**
 * A question before something that cannot be taken back, over the whole display. It is drawn here and is no system dialog: that
 * one is a window of its own, over which the system may show its status bar, and with it an Earth clock (AGENTS.md, rule 3).
 *
 * Back, and a press beside it, answer [no].
 *
 * @param yes the word for doing it; not the word on the button that asked, for the two may be on screen at once.
 */
@Composable
fun Question(
    isAsked: Boolean, title: String, yes: String, no: String, message: String? = null, answer: (Boolean) -> Unit,
) = FullScreenCover(isAsked) {
    val scribe = Scribe(LocalTheme.current, 1f)
    val palette = scribe.palette
    val shape = RoundedCornerShape(14.dp)
    BackHandler { answer(false) }
    Box(
        Modifier.fillMaxSize().background(palette.void.copy(alpha = 0.72f)).pointerInput(Unit) { detectTapGestures { answer(false) } }
            .semantics { paneTitle = title }.padding(24.dp),
        Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 340.dp).fillMaxWidth().background(palette.plate, shape).border(1.dp, palette.etch2, shape)
                .pointerInput(Unit) { detectTapGestures {} }.padding(20.dp),
            Arrangement.spacedBy(12.dp),
        ) {
            Line(scribe.letter(title, 17f, palette.bone), Modifier.semantics { heading() }, maxLines = Int.MAX_VALUE)
            if (message != null) Line(scribe.letter(message, 13f, palette.ash), maxLines = Int.MAX_VALUE)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp, Alignment.End)) {
                EngravedButton(no, scribe, identifier = "question.no") { answer(false) }
                EngravedButton(yes, scribe, lit = true, identifier = "question.yes") { answer(true) }
            }
        }
    }
}
