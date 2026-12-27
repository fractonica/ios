package org.fractonica.clock.screens.stories

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.clock.screens.chrome.LeavesBySwipe
import org.fractonica.clock.stories.StoryCamera
import org.fractonica.clock.stories.StoryCameras
import org.fractonica.clock.stories.StoryFilming
import org.fractonica.clock.stories.StoryStage
import org.fractonica.clock.stories.StoryStandIn
import org.fractonica.clock.stories.StoryStrip
import org.fractonica.instruments.Awake
import org.fractonica.instruments.LiveModel
import org.fractonica.instruments.Permission
import org.fractonica.instruments.Permissions
import org.fractonica.kit.Instant
import org.fractonica.link.records.BlobRef
import org.fractonica.look.EngravedButton
import org.fractonica.look.HoldButton
import org.fractonica.look.Line
import org.fractonica.look.LocalTheme
import org.fractonica.look.Scribe
import org.fractonica.look.pressed
import org.fractonica.look.spoken
import java.io.File

/**
 * The story camera: the picture as it will be in the file, a black strip with the mirrored Earth, the Helion's name and the
 * moment, and under it the two cameras' squares; over its foot one button that films and stops
 * (docs/design/tabs-alarms-stories.md, D22 to D28, §8.6, §8.7). A story runs until that button is pressed
 * again, and for a Preon at the longest. While it is written, a button that is held lets go of it.
 *
 * Three words choose what is seen: the back camera, both at once (the front one's picture above the back one's), or the front
 * one. They work while the story runs too, and so does a double press on the picture, which turns the camera (the owner,
 * 2026-12-21).
 *
 * After Stop the story is written (`StoryWriter`), handed back with the moment it began, and the screen closes; the journal then
 * opens the composer with the story in it. Nothing here shows a count of Earth seconds: how long it runs is said in the core's
 * words, and the ring round the button fills in one Flavon and empties in the next.
 *
 * It is a cover, and leaves by a swipe or by Back; a story that runs, or is being written, is not left so.
 *
 * @param made the story as an entry lists it (the video, its still), and the moment its filming began.
 */
@Composable
fun StoryScreen(made: (List<BlobRef>, Instant) -> Unit, close: () -> Unit) {
    val model = LocalAppModel.current
    val scope = rememberCoroutineScope()
    val film = remember { StoryFilm(model, scope, made, close) }
    val scribe = Scribe(LocalTheme.current, 1f)
    LaunchedEffect(film) { film.open() }
    DisposableEffect(film) {
        Awake.shared.set(Awake.Reason.Story, true)
        onDispose {
            Awake.shared.set(Awake.Reason.Story, false)
            model.scope.launch { film.rest() }
        }
    }
    // Back from the system's settings, where the camera was allowed: this app is not ended for it.
    LifecycleResumeEffect(film) {
        if (film.phase == StoryPhase.Refused && Permissions.shared?.isAllowed(Permission.Camera) == true) film.again()
        onPauseOrDispose {}
    }
    val isHeld = film.phase == StoryPhase.Filming || film.phase == StoryPhase.Writing
    LeavesBySwipe(isOn = !isHeld, go = close) {
        BackHandler(enabled = isHeld) {}
        StoryFinder(
            film.stage, isSeen = film.isSeen, hasBand = film.isSeen, moment = film::now, isResting = film.phase == StoryPhase.Writing,
            doublePress = film::turnRound,
        )
        Words(film, scribe, Modifier.align(Alignment.Center))
        Foot(film, scribe, close)
        Box(Modifier.align(Alignment.Center).size(1.dp).spoken("Story", "story.state") { film.phase.spoken })
    }
}

private enum class StoryPhase(val spoken: String) {
    Asking("Asking"), Ready("Ready"), Filming("Filming"), Writing("Writing"), Refused("Refused"), None("No camera"), Failed("Failed")
}

/** What the story camera does. */
@Stable
private class StoryFilm(
    private val model: AppModel, private val scope: CoroutineScope, private val made: (List<BlobRef>, Instant) -> Unit, private val close: () -> Unit,
) {
    /** A pinned launch films at its own moment, not at the device's. */
    private val pinned: Instant? = if (model.isTimeFrozen) model.now else null
    val stage = StoryStage(StoryStrip(model.clock, model.theme) { pinned ?: it })
    private var camera: StoryCamera? = null
    private var standIn: StoryStandIn? = null
    private var opening: Job? = null
    private var filming: Job? = null

    /** The clean footage, while a story is made of it. */
    private var footage: File? = null
    var phase by mutableStateOf(StoryPhase.Asking)
        private set

    /** What is seen, and what this device can show. */
    var cameras by mutableStateOf(StoryCameras.Both)
        private set
    var offers by mutableStateOf(emptyList<StoryCameras>())
        private set

    /** When the filming began, and how long its first Flavon is, for the ring. */
    var began by mutableStateOf<Instant?>(null)
        private set
    var flavon by mutableDoubleStateOf(20.0)
        private set
    var written by mutableFloatStateOf(0f)
        private set

    val isSeen: Boolean get() = phase == StoryPhase.Ready || phase == StoryPhase.Filming || phase == StoryPhase.Writing
    val isReady: Boolean get() = phase == StoryPhase.Ready || phase == StoryPhase.Filming

    /** The moment the strip tells. */
    fun now(): Instant = pinned ?: Instant.now

    val said: String?
        get() = when (phase) {
            StoryPhase.Asking -> "The camera is being asked for."
            StoryPhase.Ready, StoryPhase.Filming -> null
            StoryPhase.Writing -> "The story is being written."
            StoryPhase.Refused -> "The camera is switched off for Fractonica. Allow it in Settings to film a story."
            StoryPhase.None -> "This device has no camera to film a story with."
            StoryPhase.Failed -> model.journal.problem ?: "Nothing was filmed."
        }

    fun again() {
        opening?.cancel()
        opening = scope.launch { open() }
    }

    suspend fun open() {
        began = null
        written = 0f
        phase = StoryPhase.Asking
        cameras = model.storyCameras
        // The cameras and the microphone are the story's from here on: what the hub shows of them waits (`LiveModel`).
        model.live.take(LiveModel.Taker.Story)
        val movie = model.storyFilm
        if (movie != null) {
            val source = standIn ?: StoryStandIn(stage, movie).also { standIn = it }
            if (source.start()) return ready(StoryCameras.entries)
            phase = StoryPhase.None
            return rest()
        }
        val source = camera ?: StoryCamera(stage).also { camera = it }
        when (val state = source.start(cameras)) {
            is StoryCamera.State.Ready -> ready(state.offers)
            StoryCamera.State.Refused -> {
                phase = StoryPhase.Refused
                rest()
            }
            StoryCamera.State.None -> {
                phase = StoryPhase.None
                rest()
            }
        }
    }

    /** What the device can show, and of it what is shown. */
    private fun ready(offers: List<StoryCameras>) {
        this.offers = offers
        if (cameras !in offers) cameras = offers.firstOrNull() ?: StoryCameras.Back
        stage.turn(cameras)
        phase = StoryPhase.Ready
    }

    /** Shows other cameras, in a story that runs too. */
    fun turn(to: StoryCameras) {
        if (to !in offers || to == cameras || !isReady) return
        cameras = to
        model.storyCameras = to
        camera?.turn(to) ?: stage.turn(to)
    }

    /** The other camera, where one is seen. */
    fun turnRound() = when (cameras) {
        StoryCameras.Back -> turn(StoryCameras.Front)
        StoryCameras.Front -> turn(StoryCameras.Back)
        StoryCameras.Both -> Unit
    }

    /** The cameras rest, and the hub may have them again. */
    suspend fun rest() {
        camera?.stop()
        standIn?.stop()
        model.live.giveBack(LiveModel.Taker.Story)
    }

    fun press() {
        when (phase) {
            StoryPhase.Ready -> filming = scope.launch { film() }
            StoryPhase.Filming -> stage.stop()
            else -> Unit
        }
    }

    /** Lets go of the story that is being written: nothing of it is kept. The screen does not wait for the writing to end. */
    fun discard() {
        if (phase != StoryPhase.Writing) return
        filming?.cancel()
        footage?.delete()
        close()
    }

    private suspend fun film() {
        phase = StoryPhase.Filming
        flavon = StoryFilming.flavon(model.clock, from = now())
        val film = stage.film(lasts = { StoryFilming.longest(model.clock, from = pinned ?: it) }) { start -> scope.launch { began = start } }
        if (film == null) {
            phase = StoryPhase.Failed
            return
        }
        try {
            // The cameras rest while the story is written.
            footage = film.url
            phase = StoryPhase.Writing
            rest()
            val start = pinned ?: film.start
            var blobs: List<BlobRef>? = null
            // The system may take the codecs from an app that is left in the middle of the writing: once more then, whole. A film
            // no story can be made of is kept as it is.
            for (turn in 1..2) {
                if (blobs != null) break
                untilInFront()
                written = 0f
                blobs = model.journal.addStory(film.url, start, model.clock, keepsPlain = true) { written = it.toFloat() }
            }
            currentCoroutineContext().ensureActive()
            if (blobs == null) blobs = model.journal.addFilm(film.url, name = "reel")
            if (blobs == null) {
                phase = StoryPhase.Failed
                return
            }
            made(blobs, start)
            close()
        } finally {
            film.url.delete()
        }
    }

    private suspend fun untilInFront() {
        ProcessLifecycleOwner.get().lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.STARTED) }
    }
}

/** What is said when there is no picture to show, or the last one. */
@Composable
private fun Words(film: StoryFilm, scribe: Scribe, modifier: Modifier) {
    val palette = scribe.palette
    val context = LocalContext.current
    Column(modifier.widthIn(max = 360.dp).padding(28.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
        film.said?.let {
            Line(scribe.letter(it, 13f, palette.bone), Modifier.testTag("story.words"), maxLines = Int.MAX_VALUE, align = TextAlign.Center)
        }
        if (film.phase == StoryPhase.Writing) {
            // How far the writing is: a line that fills.
            Canvas(Modifier.size(160.dp, 2.dp).clearAndSetSemantics {}) {
                drawRect(palette.etch2)
                drawRect(palette.lumen, size = Size(size.width * film.written, size.height))
            }
            HoldButton("Hold to discard", scribe, identifier = "story.discard", action = film::discard)
        }
        if (film.phase == StoryPhase.Refused) {
            EngravedButton("Open Settings", scribe, lit = true, identifier = "story.settings") {
                context.startActivity(Permissions.settings(context))
            }
        }
        if (film.phase == StoryPhase.Failed) EngravedButton("Again", scribe, lit = true, identifier = "story.again") { film.again() }
    }
}

@Composable
private fun BoxScope.Foot(film: StoryFilm, scribe: Scribe, close: () -> Unit) {
    val shown = if (film.isReady) 1f else 0.25f
    Column(
        Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars).widthIn(max = 400.dp).padding(bottom = 10.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
    ) {
        if (film.offers.size > 1) {
            Row(Modifier.alpha(shown), Arrangement.spacedBy(10.dp)) {
                for (choice in film.offers) {
                    EngravedButton(
                        choice.word, scribe, Modifier.semantics { selected = choice == film.cameras }, lit = choice == film.cameras,
                        overPicture = true,
                        enabled = film.isReady, identifier = "story.${choice.rawValue}",
                    ) { film.turn(choice) }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f), Alignment.Center) {
                // A story being written is let go by holding, not by a touch.
                if (film.phase != StoryPhase.Writing) {
                    EngravedButton("Close", scribe, overPicture = true, identifier = "story.close", action = close)
                }
            }
            RecordButton(film, Modifier.alpha(shown))
            // The button stands in the middle.
            Box(Modifier.weight(1f))
        }
        Note(film, scribe)
    }
}

@Composable
private fun RecordButton(film: StoryFilm, modifier: Modifier) {
    val palette = LocalTheme.current.palette
    val films = film.phase == StoryPhase.Filming
    val began = film.began
    // The ring fills in one Flavon and empties in the next.
    val turns by produceState(0.0, films, began) {
        while (films && began != null) withFrameNanos { value = maxOf(Instant.now.microseconds(since = began) / 1e6 / film.flavon, 0.0) }
    }
    Canvas(modifier.size(68.dp).pressed(if (films) "Stop" else "Film", enabled = film.isReady, identifier = "story.record", action = film::press)) {
        val width = 3.dp.toPx()
        drawCircle(palette.bone, style = Stroke(width))
        if (films && began != null) {
            val part = (turns % 1).toFloat()
            val empties = turns.toLong() % 2 == 1L
            val from = if (empties) part else 0f
            val to = if (empties) 1f else part
            drawArc(palette.now, -90f + 360 * from, 360 * (to - from), useCenter = false, style = Stroke(width, cap = StrokeCap.Round))
        }
        if (films) {
            val side = 26.dp.toPx()
            drawRoundRect(palette.now, Offset((size.width - side) / 2, (size.height - side) / 2), Size(side, side), CornerRadius(5.dp.toPx()))
        } else {
            drawCircle(palette.now, radius = size.minDimension / 2 - 7.dp.toPx())
        }
    }
}

/** Under the button. */
@Composable
private fun Note(film: StoryFilm, scribe: Scribe) {
    val clock = LocalAppModel.current.clock
    val note = when (film.phase) {
        StoryPhase.Filming -> "Filming"
        StoryPhase.Writing -> "Writing"
        else -> "Films for a Preon at most"
    }
    val began = film.began.takeIf { film.phase == StoryPhase.Filming }
    val ran by produceState("", began) {
        value = ""
        while (began != null) {
            value = StoryFilming.ran(clock, from = began, to = Instant.now)
            delay(100)
        }
    }
    Row(
        Modifier.height(16.dp).testTag("story.note").clearAndSetSemantics { contentDescription = "$note $ran".trim() },
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        Line(scribe.engraved(note, 7.5f, scribe.palette.ash))
        if (ran.isNotEmpty()) Line(scribe.value(ran, 11f))
    }
}
