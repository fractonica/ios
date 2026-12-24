package org.fractonica.clock.screens.boards

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.fractonica.clock.fleet.FleetNodeProfile
import org.fractonica.clock.journal.RecordTime
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.DisplayMode
import org.fractonica.clock.model.EarthText
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.clock.stories.StoryFilming
import org.fractonica.clock.watch.Taking
import org.fractonica.clock.watch.WatchFrame
import org.fractonica.clock.watch.WatchLess
import org.fractonica.clock.watch.WatchState
import org.fractonica.clock.watch.WatchTarget
import org.fractonica.clock.watch.WatchWords
import org.fractonica.clock.watch.WatchedImage
import org.fractonica.clock.watch.WatchedOn
import org.fractonica.instruments.LiveInstrument
import org.fractonica.kit.Instant
import org.fractonica.link.attempt
import org.fractonica.link.client.Board
import org.fractonica.link.client.NamedCapture
import org.fractonica.look.EngravedButton
import org.fractonica.look.Ink
import org.fractonica.look.Line
import org.fractonica.look.Palette
import org.fractonica.look.Scribe
import org.fractonica.look.pressed
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The live part of an instrument's page: a camera's picture or a microphone's trace, how it stands, and what can be taken of it
 * (WATCH-1, docs/design/watch-w1.md). For any other instrument: the board's captures of it, where the owner made some.
 */
@Composable
internal fun WatchPane(target: WatchTarget, board: Board, scribe: Scribe) {
    val model = LocalAppModel.current
    val watch = model.watch
    val medium = target.medium
    val captures = model.told(target) { watch.captures(of = target) }
    val isEmpty = medium == null && captures.isEmpty() && watch.outcomes[target] == null
    Column(Modifier.padding(bottom = if (isEmpty) 0.dp else scribe.length(12f)), Arrangement.spacedBy(scribe.length(6f))) {
        if (medium != null) {
            val words = model.told(medium, board) { WatchWords.read(watch.state, of = medium, board) }
            when (medium) {
                WatchTarget.Medium.Picture -> Box(
                    Modifier.pressed("Picture of ${target.instrument}", identifier = "watch.picture") { watch.isFull = true }.semantics {
                        stateDescription = if (words.isLive) "Live" else "Still"
                        onClick("Fills the screen", null)
                    },
                ) {
                    val most = Modifier.heightIn(max = scribe.length(380f))
                    WatchedPicture(watch.frame, words.isLive, board.watchedOn.usualShape, scribe.palette, most)
                }
                WatchTarget.Medium.Sound ->
                    SoundTraceView(watch.frame, words.isLive, scribe.palette, Modifier.fillMaxWidth().height(scribe.length(74f)))
            }
            WatchStanding(target, board, words, scribe)
            if (medium == WatchTarget.Medium.Sound && watch.isListening && LiveInstrument.Mic in model.live.live) {
                Letter("This device's own microphone is live: it hears what is played here.", scribe, size = 10.5f)
            }
            WatchControls(target, board, words, scribe)
        }
        if (captures.isNotEmpty()) Captures(captures, target, board, scribe)
        WatchOutcome(target, scribe)
    }
}

/** The captures the owner made for the board and gave names. */
@Composable
private fun Captures(captures: List<NamedCapture>, target: WatchTarget, board: Board, scribe: Scribe) {
    val model = LocalAppModel.current
    val isHere = model.told(board) { fleet.canReach(board) }
    Column(Modifier.padding(top = scribe.length(6f))) {
        Line(scribe.engraved("Its captures", 6.5f, scribe.palette.etch3))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(scribe.length(8f))) {
            for (capture in captures) {
                val canRun = capture.problem == null && isHere && !model.watch.isRunning(capture, of = target)
                EngravedButton(
                    capture.name, scribe,
                    Modifier.dimmed(!canRun).semantics { onClick(capture.problem ?: "Takes a ${Taking.word(capture.take).lowercase()}", null) },
                    enabled = canRun, identifier = "capture.${capture.name}",
                ) { model.watch.run(capture) }
            }
        }
        for (capture in captures) capture.problem?.let { Letter("${capture.name}: $it", scribe, size = 10.5f) }
    }
}

/** How the stream stands: one word, since when, and a sentence where the word does not say enough. */
@Composable
internal fun WatchStanding(target: WatchTarget, board: Board, words: WatchWords, scribe: Scribe, modifier: Modifier = Modifier) {
    val model = LocalAppModel.current
    val palette = scribe.palette
    val since = model.told(words.hasSince) { if (words.hasSince) since() else null }
    val less = if (words.isLive) WatchLess.words(board.values[target.instrument]?.get("less")?.string, on = board.watchedOn) else null
    val line = words.line ?: less
    Column(
        modifier.heightIn(min = scribe.length(22f))
            .said("Stream", listOfNotNull(words.word, since?.span, since?.earth, line).joinToString(", "), "watch.state"),
        Arrangement.spacedBy(scribe.length(3f)),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(scribe.length(8f)), verticalAlignment = Alignment.CenterVertically) {
            PresenceBead(words.isLive, scribe)
            Line(scribe.engraved(words.word, 7.5f, if (words.isLive) palette.lumen else palette.ash))
            if (since != null) {
                Line(scribe.value(since.span, 10f, digits = palette.ash, letters = palette.etch3))
                since.earth?.let { Line(scribe.earth(it, 8.5f)) }
            }
        }
        line?.let { Letter(it, scribe, size = 10.5f) }
    }
}

private data class Since(val span: String, val earth: String?)

/** How long ago the last picture or sound came. */
private fun AppModel.since(): Since? {
    val last = watch.state.last?.takeIf { it < now } ?: return null
    val span = attempt { clock.span(from = last, to = now) } ?: return null
    val earth = if (mode == DisplayMode.Earth) Ink.earth(EarthText.`when`(last, from = now, timeZone, seconds = false)) else null
    return Since(span.text(maxParts = 1), earth)
}

/** LISTEN, PHOTO, RECORD and STOP: under the page's picture, and over the one that fills the screen. */
@Composable
internal fun WatchControls(target: WatchTarget, board: Board, words: WatchWords, scribe: Scribe, overPicture: Boolean = false) {
    val model = LocalAppModel.current
    val watch = model.watch
    val isSound = target.medium == WatchTarget.Medium.Sound
    val takes = if (isSound) "audio" else "video"
    val recording = watch.recording(of = target)
    val canTake = model.told(board) { fleet.canReach(board) }

    @Composable
    fun Press(title: String, identifier: String, lit: Boolean = false, enabled: Boolean = true, hint: String? = null, action: () -> Unit) {
        val hinted = if (hint != null) Modifier.semantics { onClick(hint, null) } else Modifier
        EngravedButton(title, scribe, Modifier.dimmed(!enabled).then(hinted), lit, overPicture, enabled, identifier, action)
    }

    Column(verticalArrangement = Arrangement.spacedBy(scribe.length(2f))) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(scribe.length(8f))) {
            if (isSound) Press(if (watch.isListening) "Stop listening" else "Listen", "watch.listen", lit = true) { watch.listen(!watch.isListening) }
            if (words.canStart && (!isSound || watch.isListening)) Press("Start", "watch.start", lit = true, action = watch::startAgain)
            // The hub takes one thing at a time of a camera: a photo would wait for the film's end.
            if (!isSound) {
                Press("Photo", "watch.photo", enabled = canTake && recording == null && !watch.isTaking("photo", of = target)) { watch.take("photo") }
            }
            if (recording != null) {
                val isEnding = recording.id in watch.ending
                Press(
                    if (isEnding) "Being kept" else "Stop", "watch.stop", lit = true, enabled = !isEnding,
                    hint = "Ends the ${Taking.word(recording.medium).lowercase()} and keeps it",
                ) { watch.finish(recording) }
            } else {
                Press("Record", "watch.record", enabled = canTake && !watch.isTaking(takes, of = target)) { watch.take(takes) }
            }
        }
        if (recording != null) RecordingLine(recording, isQueued = recording.id in watch.queued, scribe)
    }
}

/**
 * `● FILM 1λ 12ν`: what is recorded, and how long it runs. The length is the core's in both modes, as in the story camera.
 *
 * @param isQueued it waits for another that has the camera or the microphone.
 */
@Composable
private fun RecordingLine(taking: Taking, isQueued: Boolean, scribe: Scribe) {
    val model = LocalAppModel.current
    val palette = scribe.palette
    val word = taking.capture ?: Taking.word(taking.medium)
    val said = if (isQueued) "$word waits for its turn" else "$word runs"
    Row(
        Modifier.said(said, "", "watch.recording"), Arrangement.spacedBy(scribe.length(8f)), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(scribe.length(6f)).background(palette.now, CircleShape))
        Line(scribe.engraved(if (isQueued) said else word, 7.5f, palette.bone))
        if (!isQueued) {
            val ran by produceState("", taking.id) {
                while (true) {
                    value = StoryFilming.ran(model.clock, from = RecordTime.instant(taking.began), to = Instant.now)
                    delay(200)
                }
            }
            Line(scribe.value(ran, 10.5f))
        }
    }
}

/** What came of the last thing taken: the way to its entry, or why there is none. */
@Composable
internal fun WatchOutcome(target: WatchTarget, scribe: Scribe, overPicture: Boolean = false) {
    val model = LocalAppModel.current
    val palette = scribe.palette
    val color = if (overPicture) palette.bone else palette.ash
    val outcome = model.watch.outcomes[target]
    val entry = outcome?.entry
    val problem = outcome?.problem
    when {
        outcome != null && entry != null -> Box(
            Modifier.pressed("${outcome.word}, in the journal", identifier = "watch.entry") { model.openEntry(entry) }.heightIn(min = 48.dp),
            Alignment.CenterStart,
        ) { Line(scribe.engraved("${outcome.word} · in journal  ›", 7.5f, palette.lumen), Modifier.clearAndSetSemantics {}) }
        outcome != null && problem != null -> Letter("${outcome.word}: $problem", scribe, Modifier.testTag("watch.problem"), color = color)
        outcome == null && model.watch.isTaking("photo", of = target) -> Line(scribe.engraved("Taking the photo", 7.5f, color))
    }
}

/**
 * A camera's last picture: whole, and dimmed when it is not live. A new one is drawn without composing anything again.
 *
 * @param usual width over height, as long as no picture came.
 */
@Composable
internal fun WatchedPicture(frame: WatchFrame, isLive: Boolean, usual: Float, palette: Palette, modifier: Modifier = Modifier) {
    Box(Modifier.fillMaxWidth(), Alignment.Center) {
        Canvas(modifier.aspectRatio(frame.shape ?: usual)) {
            val image = frame.image
            val round = CornerRadius(3.dp.toPx())
            clipPath(Path().apply { addRoundRect(RoundRect(size.toRect(), round)) }) {
                drawRect(palette.plate)
                if (image != null) picture(image, Offset.Zero, size, isLive)
            }
            if (image == null) drawRoundRect(palette.etch2, cornerRadius = round, style = Stroke(1.dp.toPx()))
        }
    }
}

/** The picture in that frame, dimmed when it is not live. */
internal fun DrawScope.picture(image: WatchedImage, at: Offset, size: Size, isLive: Boolean) {
    val bitmap = image.bitmap ?: return
    drawImage(
        bitmap.asImageBitmap(), dstOffset = IntOffset(at.x.roundToInt(), at.y.roundToInt()),
        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        alpha = if (isLive) 1f else 0.35f, filterQuality = FilterQuality.Medium)
}

/** The largest frame of that shape in [room], and where it begins in the middle of it. */
internal fun fitted(image: WatchedImage, room: Size): Pair<Offset, Size> {
    val scale = min(room.width / image.width, room.height / image.height)
    val size = Size(image.width * scale, image.height * scale)
    return Offset((room.width - size.width) / 2, (room.height - size.height) / 2) to size
}

/**
 * How loud it was over the last Flavon, the newest at the right: a stroke about a hairline for each moment, none where nothing was
 * heard.
 */
@Composable
internal fun SoundTraceView(frame: WatchFrame, isLive: Boolean, palette: Palette, modifier: Modifier = Modifier) {
    Canvas(modifier.clearAndSetSemantics {}) {
        // The trace is no state: this says that it has grown.
        frame.heard
        val levels = frame.trace.levels
        val most = frame.trace.most
        val middle = size.height / 2
        val unit = 1.dp.toPx()
        drawRect(palette.etch2, Offset(0f, middle - unit / 2), Size(size.width, unit))
        // More moments than a line has room for: the loudest of each few.
        val room = max(1, (size.width / unit / 2).toInt())
        val each = max(1, (most + room - 1) / room)
        val step = size.width / most * each
        // Counted from the end, the last one its few: a stroke moves on as the trace grows.
        for (end in levels.size downTo 1 step each) {
            val level = levels.subList(max(0, end - each), end).filterNotNull().maxOrNull() ?: continue
            val x = size.width - (levels.size - end).toFloat() / most * size.width - step / 2
            val half = max(level * middle, unit / 2)
            drawRect(if (isLive) palette.lumen else palette.etch3, Offset(x - unit / 2, middle - half), Size(unit, half * 2))
        }
    }
}

/** A board, or this app on somebody's phone or Mac. */
internal val Board.watchedOn: WatchedOn
    get() = if (profile != FleetNodeProfile.app) WatchedOn.Board else if (kind == "apple-mac") WatchedOn.Mac else WatchedOn.Phone

internal fun WatchWords.Companion.read(state: WatchState, of: WatchTarget.Medium, board: Board): WatchWords =
    // Before LISTEN nothing is asked of a microphone, and nothing is wrong.
    if (of == WatchTarget.Medium.Sound && state.phase == WatchState.Phase.Off) WatchWords("Not listening", hasSince = false)
    else read(state, of, on = board.watchedOn, isAway = !board.isHere)
