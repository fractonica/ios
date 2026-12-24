package org.fractonica.clock.screens.boards

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.clock.watch.WatchTarget
import org.fractonica.clock.watch.WatchWords
import org.fractonica.link.client.Board
import org.fractonica.look.EngravedButton
import org.fractonica.look.Line
import org.fractonica.look.LocalTheme
import org.fractonica.look.Scribe
import org.fractonica.look.pressed

/**
 * A camera's picture over the whole screen, with what is said and pressed over it. A press on it takes those away and brings them back.
 *
 * A picture that is wider than it is high fills an upright phone lying on its side, and with it the words and the buttons: the phone is
 * turned to look at it (its screens are upright only).
 */
@Composable
fun WatchCover(target: WatchTarget, close: () -> Unit) {
    val model = LocalAppModel.current
    val palette = LocalTheme.current.palette
    val isPhone = LocalConfiguration.current.smallestScreenWidthDp < 600
    val board = model.told(target) { fleet.board(target.board) }
    var isBare by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize().background(palette.void), Alignment.Center) {
        val turned = isPhone && isTurned(model.watch.frame.shape, width = maxWidth.value, height = maxHeight.value)
        val size = if (turned) DpSize(maxHeight, maxWidth) else DpSize(maxWidth, maxHeight)
        if (board != null) Box(Modifier.requiredSize(size).rotate(if (turned) 90f else 0f)) {
            val words = model.told(board) { WatchWords.read(watch.state, of = WatchTarget.Medium.Picture, board) }
            FullPicture(target, words, isBare) { isBare = !isBare }
            if (!isBare) {
                val void = palette.void
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(170.dp).background(
                        Brush.verticalGradient(0f to void.copy(alpha = 0f), 0.45f to void.copy(alpha = 0.62f), 1f to void.copy(alpha = 0.84f))))
                // Lying on its side, its left is the display's top, where the front camera is.
                val top = with(LocalDensity.current) { WindowInsets.displayCutout.getTop(this).toDp() }
                Foot(
                    target, board, words, close,
                    Modifier.align(Alignment.BottomStart)
                        .padding(start = if (turned) top else 0.dp, end = if (turned) 24.dp else 0.dp, bottom = if (turned) 8.dp else 30.dp))
            }
        }
    }
}

/** Whether a picture lies on its side: where the display is upright and the picture is not. [shape] is its width over its height. */
internal fun isTurned(shape: Float?, width: Float, height: Float): Boolean = shape != null && shape > 1 && height > width

@Composable
private fun FullPicture(target: WatchTarget, words: WatchWords, isBare: Boolean, press: () -> Unit) {
    val frame = LocalAppModel.current.watch.frame
    Canvas(
        Modifier.fillMaxSize().pressed("Picture of ${target.instrument}", identifier = "watch.full", action = press).semantics {
            stateDescription = if (words.isLive) "Live" else "Still"
            onClick(if (isBare) "Shows the buttons" else "Hides the buttons", null)
        },
    ) {
        val image = frame.image ?: return@Canvas
        val (at, room) = fitted(image, size)
        picture(image, at, room, words.isLive)
    }
}

@Composable
private fun Foot(target: WatchTarget, board: Board, words: WatchWords, close: () -> Unit, modifier: Modifier) {
    val theme = LocalTheme.current
    val scribe = Scribe(theme, 1f)
    Column(modifier.fillMaxWidth().padding(horizontal = 20.dp), Arrangement.spacedBy(4.dp)) {
        WatchOutcome(target, scribe, overPicture = true)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            WatchStanding(target, board, words, scribe, Modifier.weight(1f))
            Line(scribe.engraved(board.alias, 7.5f, theme.palette.ash))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            EngravedButton("Close", scribe, overPicture = true, identifier = "watch.close", action = close)
            WatchControls(target, board, words, scribe, overPicture = true)
        }
    }
}
