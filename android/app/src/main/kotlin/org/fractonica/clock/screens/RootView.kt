package org.fractonica.clock.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.DisplayMode
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.clock.model.Screen
import org.fractonica.clock.screens.alarms.AlarmsScreen
import org.fractonica.clock.screens.boards.BoardsScreen
import org.fractonica.clock.screens.boards.WatchCover
import org.fractonica.clock.screens.calls.CallScreen
import org.fractonica.clock.screens.chrome.BackEdge
import org.fractonica.clock.screens.chrome.BackSwipe
import org.fractonica.clock.screens.chrome.CarriesLiveLine
import org.fractonica.clock.screens.chrome.Covers
import org.fractonica.clock.screens.chrome.FullScreenCover
import org.fractonica.clock.screens.chrome.IdentityMark
import org.fractonica.clock.screens.chrome.LeavesBySwipe
import org.fractonica.clock.screens.chrome.LiveMark
import org.fractonica.clock.screens.chrome.LocalCovers
import org.fractonica.clock.screens.chrome.NavigationChrome
import org.fractonica.clock.screens.chrome.ReturnMark
import org.fractonica.clock.screens.chrome.ShowsIdentity
import org.fractonica.clock.screens.clock.ClockScreen
import org.fractonica.clock.screens.device.DeviceScreen
import org.fractonica.clock.screens.hub.HubScreen
import org.fractonica.clock.screens.journal.JournalScreen
import org.fractonica.clock.screens.journal.StoryCover
import org.fractonica.clock.screens.ladder.LadderScreen
import org.fractonica.clock.screens.lens.LensScreen
import org.fractonica.clock.screens.now.NowScreen
import org.fractonica.clock.screens.nuclide.NuclideScreen
import org.fractonica.clock.screens.sequence.SequenceScreen
import org.fractonica.clock.screens.settings.SettingsScreen
import org.fractonica.clock.screens.standby.SaverView
import org.fractonica.clock.screens.standby.StandbyScreen
import org.fractonica.clock.screens.wave.WaveScreen
import org.fractonica.instruments.LiveModel
import org.fractonica.instruments.ScreenModel
import org.fractonica.look.DesignSpace
import org.fractonica.look.EngravedButton
import org.fractonica.look.LocalDesignSpace
import org.fractonica.look.LocalReduceMotion
import org.fractonica.look.LocalTheme
import org.fractonica.look.Motion
import org.fractonica.look.SafeArea
import org.fractonica.look.Scribe
import org.fractonica.look.ScreenStage
import org.fractonica.look.systemReducesMotion

/**
 * What everything on the display stands in: the design fitted into it, the theme and the model. It is the one place that
 * measures the display. Both windows of the app have it: the app's own ([RootView]) and a call's over the lock screen.
 */
@Composable
fun Display(model: AppModel, content: @Composable BoxWithConstraintsScope.(DesignSpace) -> Unit) {
    val density = LocalDensity.current
    val insets = WindowInsets.displayCutout.union(WindowInsets.systemBars)
    BoxWithConstraints(Modifier.fillMaxSize().background(model.theme.palette.void)) {
        val space = DesignSpace.fitting(
            Size(maxWidth.value, maxHeight.value), model.forcedLayout,
            SafeArea(insets.getTop(density) / density.density, insets.getBottom(density) / density.density))
        val covers = remember { Covers() }
        CompositionLocalProvider(
            LocalAppModel provides model, LocalTheme provides model.theme, LocalDesignSpace provides space, LocalCovers provides covers,
            LocalReduceMotion provides systemReducesMotion(),
            // The app is a drawing: its texts scale with the design, not with the system's font size.
            LocalDensity provides Density(density.density, fontScale = 1f),
        ) { content(space) }
    }
}

/**
 * The root of the app: shows the current screen in the [Display], and lays the shared chrome over it.
 *
 * Screens are cross-faded over 240 ms (DESIGN.md §10). What the iPhone shows in windows of its own are layers here, in the
 * same order: the screens and their chrome, the covers, the screen saver, the hub's page, a node's call.
 */
@Composable
fun RootView(model: AppModel) = Display(model) { space ->
    val covers = LocalCovers.current
    val width = constraints.maxWidth.toFloat()
    SideEffect { model.layout = space.layout }
    LaunchedEffect(model) { model.followScreen() }
    val call = model.calls.session
    val page = model.fleet.device.screen?.takeIf { it.isNeeded }
    val isPageUp = page?.isUp == true
    val isSaverUp = model.saver.isUp
    // Opaque while the hub's page lies under it.
    Box(
        Modifier.fillMaxSize().hidden(call != null || isPageUp || isSaverUp || !covers.isEmpty)
            .then(if (page != null) Modifier.background(model.theme.palette.void) else Modifier),
    ) { Screens(model, width) }
    Box(Modifier.fillMaxSize().hidden(call != null || isPageUp || isSaverUp)) { covers.Shown() }
    AppCovers(model)
    SaverLayer(model, isHidden = call != null || isPageUp)
    if (page != null) HubPageLayer(page, model.live, isHidden = call != null)
    if (call != null) key(call.id) {
        // Nothing is left by accident while a node calls: the call's own screen says what Back does.
        BackHandler {}
        Box(Modifier.fillMaxSize().zIndex(3f).background(model.theme.palette.void).pointerInput(Unit) {}) {
            ShowsIdentity { CarriesLiveLine { CallScreen(call) } }
        }
    }
    // What is being typed waits: the keyboard would stand over the call, or the page.
    val focus = LocalFocusManager.current
    LaunchedEffect(call?.id, isPageUp, isSaverUp) { if (call != null || isPageUp || isSaverUp) focus.clearFocus() }
}

/** The screen in front, the one behind it while a swipe goes back, and the chrome over them. */
@Composable
private fun BoxScope.Screens(model: AppModel, width: Float) {
    val palette = LocalTheme.current.palette
    val reduceMotion = LocalReduceMotion.current
    val swipe = remember { BackSwipe() }
    val fade = remember { ScreenFade(model.screen) }
    val step = remember(model.screen) { fade.step(to = model.screen) }
    LaunchedEffect(step) { step.run(Motion.Screen.spec(reduceMotion)) }
    // The screen behind is in its place already: no cross-fade.
    fun leave() {
        fade.isCut = true
        model.goBack()
        swipe.reset()
    }

    PredictiveBackHandler(enabled = model.screenBehind != null) { progress ->
        try {
            // A third of the way with the finger, the rest when it is let go.
            progress.collect { swipe.move(it.progress * width / 3, width) }
            if (swipe.isMoving) swipe.settle(true, width, reduceMotion, ::leave) else model.goBack()
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) { swipe.settle(false, width, reduceMotion, ::leave) }
            throw cancelled
        }
    }

    // While a swipe goes back, the screen behind stands under the one in front. It keeps its identity when it takes its place.
    for (shown in listOfNotNull(model.screenBehind.takeIf { swipe.isMoving }, step.from, step.to).distinct()) key(shown) {
        val isFront = shown == model.screen
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                translationX = if (isFront) swipe.travel else if (swipe.isMoving) swipe.behind(width) else 0f
                alpha = when (shown) {
                    step.from -> 1 - step.opacity.value
                    step.to -> step.opacity.value
                    else -> 1f
                }
            }.then(if (swipe.isMoving) Modifier.background(palette.void) else Modifier).hidden(!isFront).deaf(!isFront || swipe.isMoving),
        ) {
            ScreenContent(shown)
            if (isFront && swipe.isMoving) Box(Modifier.width(1.dp).fillMaxHeight().background(palette.etch2))
        }
    }
    // Under the chrome, so that its marks keep the whole of their places.
    if (model.screenBehind != null || swipe.isMoving) BackEdge(swipe, width, go = ::leave)
    NavigationChrome(travel = { swipe.travel })
    ReturnMark()
    LiveMark()
    IdentityMark()
}

/** The covers that are the app's own: a story, a board's camera. A screen may add its own ([FullScreenCover]). */
@Composable
private fun AppCovers(model: AppModel) {
    val live = model.watch.target.takeIf { model.watch.isFull }
    fun close() {
        model.watch.isFull = false
    }
    FullScreenCover(model.watched) { story ->
        ShowsIdentity { CarriesLiveLine { LeavesBySwipe(go = { model.watched = null }) { StoryCover(story, close = { model.watched = null }) } } }
    }
    FullScreenCover(live) { target ->
        ShowsIdentity { CarriesLiveLine { LeavesBySwipe(go = ::close) { WatchCover(target, close = ::close) } } }
    }
}

/** The screen saver (docs/design/standby.md, S2): over every screen and whatever covers one, and under the hub's page and a node's call. */
@Composable
private fun SaverLayer(model: AppModel, isHidden: Boolean) {
    val isUp = model.saver.isUp
    val opacity by animateFloatAsState(if (isUp) 1f else 0f, Motion.Screen.spec(LocalReduceMotion.current), label = "saver")
    if (!isUp && opacity == 0f) return
    if (isUp && !isHidden) BackHandler { model.saver.end() }
    // The hub's page fades away over it, not under.
    Box(Modifier.fillMaxSize().zIndex(1f).graphicsLayer { alpha = opacity }.hidden(isHidden || !isUp)) {
        ShowsIdentity { CarriesLiveLine { SaverView() } }
    }
}

/**
 * The hub's page as the screen (docs/design/screen-s1.md, S2 and S4): over every screen and whatever covers one, and under a
 * node's call. It is there before it is seen, under the app: a page in no window plays nothing, and what cannot be shown should
 * disturb nobody.
 */
@Composable
private fun HubPageLayer(page: ScreenModel, live: LiveModel, isHidden: Boolean) {
    val opacity by animateFloatAsState(if (page.isUp) 1f else 0f, Motion.Screen.spec(LocalReduceMotion.current), label = "page")
    val scribe = Scribe(LocalTheme.current, 1f)
    // Asked for only now: Back goes to the handler that came last, and a cover may have come since the page was made ready.
    if (page.isUp && !isHidden) BackHandler { page.putAway() }
    // Up, it is over everything; on its way out it still is, until it has faded. Else it lies under the app, whole.
    val isOver = page.isUp || opacity > 0
    Box(
        Modifier.fillMaxSize().zIndex(if (isOver) 2f else -1f).graphicsLayer { alpha = if (isOver) opacity else 1f }
            .hidden(isHidden || !page.isUp).then(if (page.isUp) Modifier.pointerInput(Unit) {} else Modifier),
    ) {
        ShowsIdentity { ScreenStage(page, live, scribe) { EngravedButton("Close", scribe, overPicture = true, identifier = "screen.close") { page.putAway() } } }
    }
}

@Composable
private fun ScreenContent(shown: Screen) = when (shown) {
    Screen.Now -> NowScreen()
    Screen.Ladder -> LadderScreen()
    Screen.Lens -> LensScreen()
    Screen.Wave -> WaveScreen()
    Screen.Sequence -> SequenceScreen()
    Screen.Nuclide -> NuclideScreen()
    Screen.Journal -> JournalScreen()
    Screen.Hub -> HubScreen()
    Screen.Alarms -> AlarmsScreen()
    Screen.Standby -> StandbyScreen()
    Screen.Device -> DeviceScreen()
    Screen.Clock -> ClockScreen()
    Screen.Settings -> SettingsScreen()
    Screen.Boards -> BoardsScreen(depth = 0)
    Screen.Board -> BoardsScreen(depth = 1)
    Screen.Instrument -> BoardsScreen(depth = 2)
}

/** The screen in front, and the change from the one before it. Touched while composing only. */
private class ScreenFade(private var front: Screen) {
    /** The next change is a cut. */
    var isCut = false

    fun step(to: Screen): Step = Step(front.takeUnless { isCut || it == to }, to).also {
        front = to
        isCut = false
    }

    class Step(from: Screen?, val to: Screen) {
        /** The screen that fades away; `null` when it has. */
        var from by mutableStateOf(from)
            private set
        val opacity = Animatable(if (from == null) 1f else 0f)

        suspend fun run(spec: AnimationSpec<Float>) {
            opacity.animateTo(1f, spec)
            from = null
        }
    }
}

/** Not there for assistive technology. */
private fun Modifier.hidden(isHidden: Boolean): Modifier = if (isHidden) clearAndSetSemantics {} else this

/** No touch reaches what is in it. */
private fun Modifier.deaf(isDeaf: Boolean): Modifier = if (!isDeaf) this else pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
}

/** What follows from what is shown, for as long as the app has its window. */
private suspend fun AppModel.followScreen() = coroutineScope {
    fun <T> on(value: () -> T, atFirst: Boolean = true, act: (T) -> Unit) {
        launch { snapshotFlow(value).drop(if (atFirst) 0 else 1).collect { act(it) } }
    }
    // The boards' link is open only while one of their screens is shown.
    on({ screen.tab == Screen.Boards }) { fleet.isWatched = it }
    // A camera is watched while its page is shown.
    on({ watchable }) { watch.show(it) }
    // What another hub was taking is none of this one's.
    on({ fleet.standing?.client }, atFirst = false) { watch.belongs() }
    // A call stands over whatever is shown and has the sound to itself.
    on({ calls.session?.id }) { if (it != null) live.hold(LiveModel.Taker.Call) else live.giveBack(LiveModel.Taker.Call) }
    on({ isInterrupted }) { watch.isHushed = it }
    on({ fleet.device.screen to mode }) { (page, mode) -> page?.isEarth = mode == DisplayMode.Earth }
    // Another had the cameras when a node rang: it rings now.
    on({ live.isFilming }, atFirst = false) { if (!it) calls.look() }
    // Standby, which brings the screen saver back.
    on({ standby.isOn }) { followStandby(isShown = true) }
    on({ standby.settings }, atFirst = false) { calls.standbyChanged() }
    // Unpaired, or no longer allowed: there is nothing left to show there.
    on({ fleet.showsTab }, atFirst = false) { if (!it && screen.tab == Screen.Boards) screen = Screen.Settings }
}
