package org.fractonica.look

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import org.fractonica.instruments.LiveInstrument
import org.fractonica.instruments.LiveModel
import org.fractonica.instruments.ScreenModel
import org.fractonica.instruments.ScreenView

/**
 * The screen that is lent to the hub: its page over the whole glass, and at the edges what is the app's (SCREEN-1,
 * docs/design/screen-s1.md, S5). The big app and Fractonica Device both show it.
 *
 * It has to be there from [ScreenModel.isNeeded] on, also while it is not seen: a page in no window plays nothing. What it
 * lies over gets none of its touches.
 *
 * @param way the way out of it, at the upper right.
 */
@Composable
fun ScreenStage(screen: ScreenModel, live: LiveModel, scribe: Scribe, modifier: Modifier = Modifier, way: @Composable () -> Unit) {
    val palette = scribe.palette
    val glass = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val own = glass.asPaddingValues()
    val isLive = live.live.isNotEmpty()
    val top = max(own.calculateTopPadding(), EDGE)
    val bottom = if (isLive) own.calculateBottomPadding() + EDGE else 0.dp
    val keyboard = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    Box(modifier.fillMaxSize().background(palette.void).pointerInput(Unit) {}) {
        ScreenView(
            screen,
            Modifier.fillMaxSize().windowInsetsPadding(glass.only(WindowInsetsSides.Horizontal)).padding(top = top, bottom = max(bottom, keyboard))
                .alpha(if (screen.isThere) 1f else 0f).testTag("screen.page"),
        )
        if (!screen.isThere) Waits(screen.problem, scribe, Modifier.align(Alignment.Center))
        Box(Modifier.align(Alignment.TopEnd).padding(end = 16.dp).height(top), Alignment.Center) { way() }
        if (isLive) {
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(palette.void).height(bottom), Alignment.TopCenter) {
                LiveLine(LiveInstrument.words(live.live), scribe, Modifier.fillMaxWidth().height(EDGE).padding(horizontal = 20.dp), stop = live::stop)
            }
        }
    }
}

/** While the page is not there. */
@Composable
private fun Waits(problem: String?, scribe: Scribe, modifier: Modifier) {
    Column(
        modifier.padding(horizontal = 40.dp).testTag("screen.waits").semantics(mergeDescendants = true) {},
        Arrangement.spacedBy(scribe.length(10f)), Alignment.CenterHorizontally,
    ) {
        Line(scribe.engraved("Looking for the hub", 9f, scribe.palette.ash))
        if (problem != null) Line(scribe.letter(problem, 12f, scribe.palette.ash), maxLines = Int.MAX_VALUE, align = TextAlign.Center)
    }
}

/** How deep the upper edge is at the least, and the live line: a finger's height. */
private val EDGE = 48.dp
