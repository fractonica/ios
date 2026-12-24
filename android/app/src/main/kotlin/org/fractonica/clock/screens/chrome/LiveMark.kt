package org.fractonica.clock.screens.chrome

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.clock.model.Screen
import org.fractonica.instruments.LiveInstrument
import org.fractonica.look.LayoutClass
import org.fractonica.look.LiveLine
import org.fractonica.look.LocalDesignSpace
import org.fractonica.look.LocalTheme
import org.fractonica.look.Scribe
import org.fractonica.look.designFrame
import org.fractonica.look.rect

/** What streams to the hub, over the app's own screens: above the tabs on the phone, at the lower right on the desktop. */
@Composable
fun LiveMark() {
    val model = LocalAppModel.current
    val space = LocalDesignSpace.current
    val theme = LocalTheme.current
    val live = model.live.live
    if (live.isEmpty()) return
    val scribe = Scribe(theme, space)
    LiveLine(
        LiveInstrument.words(live), scribe,
        Modifier.designFrame(ChromePlaces(space.layout).liveLine).background(theme.palette.void)
            .padding(horizontal = scribe.length(if (space.layout == LayoutClass.Phone) 20f else 12f)),
        open = { model.screen = Screen.Device }, stop = model.live::stop)
}

/** Between a screen's content and the tabs. Some lists reach under its upper part; they scroll. */
val ChromePlaces.liveLine: Rect
    get() = if (layout == LayoutClass.Phone) rect(0f, 730f, 393f, 40f) else rect(853f, 760f, 392f, 40f)

/**
 * The live line under a screen that covers the app (the composer, the story camera, the code scanner), in a row of its own:
 * it covers nothing.
 */
@Composable
fun CarriesLiveLine(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val model = LocalAppModel.current
    val theme = LocalTheme.current
    val live = model.live.live
    Column(modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth(), content = content)
        if (live.isNotEmpty()) {
            LiveLine(
                LiveInstrument.words(live), Scribe(theme, 1f),
                Modifier.fillMaxWidth().background(theme.palette.void).windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Bottom))
                    .height(44.dp).padding(horizontal = 20.dp),
                stop = model.live::stop)
        }
    }
}
