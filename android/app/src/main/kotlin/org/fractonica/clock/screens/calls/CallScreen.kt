package org.fractonica.clock.screens.calls

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.fractonica.clock.calls.CallOutcome
import org.fractonica.clock.calls.CallPicture
import org.fractonica.clock.calls.CallReading
import org.fractonica.clock.calls.CallSession
import org.fractonica.clock.calls.callNow
import org.fractonica.clock.calls.deviceName
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.clock.screens.stories.StoryFinder
import org.fractonica.clock.screens.stories.speaksForPicture
import org.fractonica.clock.standby.StandbyShots
import org.fractonica.clock.stories.StoryCameras
import org.fractonica.clock.stories.StorySide
import org.fractonica.instruments.Awake
import org.fractonica.look.EngravedButton
import org.fractonica.look.HoldButton
import org.fractonica.look.Line
import org.fractonica.look.LocalReduceMotion
import org.fractonica.look.LocalTheme
import org.fractonica.look.Scribe
import org.fractonica.look.polar
import org.fractonica.look.pressed
import org.fractonica.look.radians
import org.fractonica.look.spoken
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.microseconds
import org.fractonica.kit.Unit as ClockUnit

/**
 * A node that calls (docs/design/calls.md). It is laid over everything, on its own ground, by the root, or by the page that
 * comes up over the lock screen (`CallActivity`).
 *
 * While it rings: the caller's picture (the emoji drawn for it), which node it is and how far off, and three answers: slide to
 * answer, Mute, Decline. Answered, the cameras' picture as the story will have it, and one button that hangs up. Nothing is
 * asked after that: the story and the entry are written, and the journal shows them.
 *
 * In standby (docs/design/standby.md) nothing rings: the Blinks to the film are counted over the darkened picture, which lights up
 * as it begins.
 */
@Composable
fun CallScreen(call: CallSession) {
    val scribe = Scribe(LocalTheme.current, 1f)
    // A muted call stays dark until its entry is written.
    val isDark = call.isMuted && (call.phase == CallSession.Phase.Filming || call.phase == CallSession.Phase.Writing)
    DisposableEffect(Unit) {
        Awake.shared.set(Awake.Reason.Call, true)
        onDispose { Awake.shared.set(Awake.Reason.Call, false) }
    }
    if (isDark) Darkness()
    // Not in standby, where the phone stands on something and the film would shake.
    if (call.phase == CallSession.Phase.Filming && !call.isStandby) NodeTap(call)
    Box(Modifier.fillMaxSize().background(scribe.palette.void)) {
        when (val phase = call.phase) {
            CallSession.Phase.Ringing -> Ringing(call, scribe)
            CallSession.Phase.Counting -> Counting(call, scribe)
            CallSession.Phase.Filming, CallSession.Phase.Writing -> if (isDark) Dark(call, scribe) else Filming(call, scribe)
            is CallSession.Phase.Ended -> Over(call, phase.outcome, scribe)
            CallSession.Phase.Failed -> Failed(call, scribe)
        }
        Box(Modifier.align(Alignment.Center).size(1.dp).spoken("Call", "call.state") { spoken(call) })
    }
}

private fun spoken(call: CallSession): String = when (val phase = call.phase) {
    CallSession.Phase.Ringing -> "Ringing"
    CallSession.Phase.Counting -> "Counting"
    CallSession.Phase.Filming -> if (call.isMuted) "Muted" else if (call.isFilming) "Filming" else "Answered"
    CallSession.Phase.Writing -> "Writing"
    is CallSession.Phase.Ended -> phase.outcome.title
    CallSession.Phase.Failed -> "Failed"
}

/** Clear of the display's cutout, and of the system's bars while a swipe shows them. */
@Composable
private fun Modifier.clearOfEdges() = windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.systemBars))

/** The screen's light while a muted call films: as dark as it goes, and as it was afterwards. */
@Composable
private fun Darkness() {
    val window = LocalActivity.current?.window ?: return
    fun light(value: Float) {
        window.attributes = window.attributes.apply { screenBrightness = value }
    }
    DisposableEffect(window) {
        light(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_OFF)
        onDispose { light(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) }
    }
}

/** The phone taps once at the node itself. */
@Composable
private fun NodeTap(call: CallSession) {
    val model = LocalAppModel.current
    val view = LocalView.current
    LaunchedEffect(call) {
        val left = call.node.instant.microseconds(since = model.callNow)
        if (left <= 0) return@LaunchedEffect
        delay(left.microseconds)
        val isNew = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        view.performHapticFeedback(if (isNew) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS)
    }
}

// Ringing

@Composable
private fun Ringing(call: CallSession, scribe: Scribe) {
    val palette = scribe.palette
    Column(Modifier.fillMaxSize().clearOfEdges(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f).padding(vertical = 20.dp), Alignment.Center) { Who(call, scribe) }
        Row(Modifier.padding(bottom = 34.dp), Arrangement.spacedBy(72.dp)) {
            RoundButton("Decline", palette.now, scribe, "call.decline", call::decline) { color -> cross(17.dp, color) }
            RoundButton("Mute", palette.ash, scribe, "call.mute", call::mute) { color -> halfDark(22.dp, color) }
        }
        AnswerSlide(scribe, Modifier.padding(horizontal = 28.dp).padding(bottom = 28.dp).widthIn(max = 340.dp), answer = call::answer)
    }
}

/** The caller: its picture, its name, and when it is. */
@Composable
private fun Who(call: CallSession, scribe: Scribe) {
    val palette = scribe.palette
    val node = call.node
    Column(Modifier.padding(horizontal = 24.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        Box(
            Modifier.padding(bottom = 18.dp).size(132.dp).testTag("call.emoji").clearAndSetSemantics { contentDescription = "Emoji, ${call.emoji}" },
            Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(palette.plate)
                drawCircle(palette.lumenDim, style = Stroke(1.dp.toPx()))
                drawCircle(palette.etch2, radius = size.minDimension / 2 + 9.dp.toPx(), style = Stroke(1.dp.toPx()))
            }
            Line(scribe.letter(call.emoji, 64f, palette.bone))
        }
        Column(
            Modifier.testTag("call.node").clearAndSetSemantics { contentDescription = "Node, ${node.title}, ${node.whatOfRank}, ${node.stamp}" },
            Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally,
        ) {
            Line(scribe.engraved(if (node.isTest) "Fractonica" else node.rank.rarity, 8f, palette.etch3))
            Line(scribe.value(node.title, 27f))
            Line(scribe.engraved(node.whatOfRank, 10f, palette.lumen))
            Line(scribe.value(node.stamp, 12f, digits = palette.ash, letters = palette.etch3))
        }
        Distance(call, scribe, 15f)
    }
}

/** How far the node is, in the core's words, before and after it. */
@Composable
private fun Distance(call: CallSession, scribe: Scribe, size: Float) {
    val model = LocalAppModel.current
    fun read() = CallReading.distance(model.clock, to = call.node.instant, from = model.callNow)
    val text by produceState(read(), call) {
        while (true) {
            delay(LOOK)
            value = read()
        }
    }
    Line(scribe.value(text, size), Modifier.testTag("call.distance"))
}

// Standby

/** The Blinks to the film, one mark for each round the number, and the event they lead to. */
@Composable
private fun Counting(call: CallSession, scribe: Scribe) {
    val model = LocalAppModel.current
    val palette = scribe.palette
    val node = call.node
    fun read() = call.shot?.let { StandbyShots.blinks(model.clock, to = it.films, from = model.callNow) } ?: 0
    val left by produceState(read(), call) {
        while (true) {
            delay(LOOK / 2)
            value = read()
        }
    }
    Box(Modifier.fillMaxSize()) {
        StoryFinder(call.cameras.stage, isSeen = call.picture == CallPicture.Ready, hasBand = true, moment = { model.callNow }, isResting = true)
        Column(Modifier.align(Alignment.Center).padding(horizontal = 24.dp), Arrangement.spacedBy(22.dp), Alignment.CenterHorizontally) {
            Box(
                Modifier.size(232.dp).testTag("call.count").clearAndSetSemantics { contentDescription = "Blinks to the film, $left" },
                Alignment.Center,
            ) {
                CountRing(count = ClockUnit.Flavon.blinks.toInt(), left)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Line(scribe.value("$left", 76f, weight = scribe.theme.type.readingWeight))
                    Line(scribe.engraved(ClockUnit.Blink.name(plural = left != 1), 8f, palette.ash))
                }
            }
            Column(
                Modifier.testTag("call.node").clearAndSetSemantics { contentDescription = "Event, ${node.title}, ${node.kind.way}" },
                Arrangement.spacedBy(9.dp), Alignment.CenterHorizontally,
            ) {
                Line(scribe.value(node.title, 24f))
                Line(scribe.engraved(node.kind.way, 10f, palette.lumen))
            }
        }
        EngravedButton(
            "Not this one", scribe, Modifier.align(Alignment.BottomCenter).clearOfEdges().padding(bottom = 40.dp), overPicture = true,
            identifier = "call.pass", action = call::letPass,
        )
    }
}

/** A mark for each Blink of the countdown, the first at the top and the others clockwise: those to come are lit, those gone engraved. */
@Composable
private fun CountRing(count: Int, left: Int) {
    val palette = LocalTheme.current.palette
    Canvas(Modifier.fillMaxSize()) {
        val radius = size.minDimension / 2 - 2.dp.toPx()
        for (mark in 0 until count) {
            val angle = (-90 + 360 * (mark + 0.5f) / count).radians
            val color = if (mark < count - left) palette.etch3 else palette.lumen
            drawLine(color, center.polar(radius - 11.dp.toPx(), angle), center.polar(radius, angle), 2.dp.toPx(), StrokeCap.Round)
        }
    }
}

// Answered

/**
 * The picture as the story camera shows it, with what is said and done over it. A press keeps a photo of the camera it was on.
 */
@Composable
private fun Filming(call: CallSession, scribe: Scribe) {
    val model = LocalAppModel.current
    val hasPicture = call.picture == CallPicture.Ready
    val isResting = call.phase == CallSession.Phase.Writing
    var chosen by remember { mutableStateOf<StoryCameras?>(null) }
    // Standby films with the front camera alone.
    val offers = if (hasPicture && !call.isStandby) call.cameras.offers else emptyList()
    val wanted = chosen ?: model.storyCameras
    val seen = if (call.isStandby) StoryCameras.Front else if (wanted in offers) wanted else offers.firstOrNull() ?: StoryCameras.Back
    fun keepPhoto(upper: Boolean) {
        val side = when (seen) {
            StoryCameras.Back -> StorySide.Back
            StoryCameras.Front -> StorySide.Front
            StoryCameras.Both -> if (upper) StorySide.Front else StorySide.Back
        }
        model.scope.launch { call.takePhoto(side) }
    }
    Box(Modifier.fillMaxSize()) {
        StoryFinder(
            call.cameras.stage, isSeen = hasPicture, hasBand = hasPicture || isResting, moment = { model.callNow }, isResting = isResting,
            press = { upper -> keepPhoto(upper) },
        )
        if (hasPicture && !isResting) Box(Modifier.speaksForPicture().spoken("Keep a photo", "call.picture", action = { keepPhoto(upper = false) }))
        Words(call, scribe, Modifier.align(Alignment.Center))
        Foot(call, offers, seen, scribe) {
            chosen = it
            model.storyCameras = it
            call.turn(it)
        }
    }
}

@Composable
private fun Words(call: CallSession, scribe: Scribe, modifier: Modifier) {
    val palette = scribe.palette
    Column(modifier.widthIn(max = 360.dp).padding(28.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
        CallReading.said(call)?.let { Said(it, 13f, scribe) }
        if (call.phase == CallSession.Phase.Writing) {
            Canvas(Modifier.size(160.dp, 2.dp).clearAndSetSemantics {}) {
                drawRect(palette.etch2)
                drawRect(palette.lumen, size = Size(size.width * call.written.toFloat(), size.height))
            }
            HoldButton("Hold to discard", scribe, identifier = "call.discard", action = call::discard)
        }
    }
}

@Composable
private fun Said(text: String, size: Float, scribe: Scribe) = Line(
    scribe.letter(text, size, scribe.palette.bone), Modifier.testTag("call.words"), style = scribe.font(size), maxLines = Int.MAX_VALUE,
    align = TextAlign.Center,
)

@Composable
private fun BoxScope.Foot(call: CallSession, offers: List<StoryCameras>, seen: StoryCameras, scribe: Scribe, turn: (StoryCameras) -> Unit) {
    val model = LocalAppModel.current
    val palette = scribe.palette
    val films = call.phase == CallSession.Phase.Filming
    val shown = Modifier.alpha(if (films) 1f else 0.25f)
    Column(Modifier.align(Alignment.BottomCenter).clearOfEdges().padding(bottom = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        if (offers.size > 1) {
            Row(shown, Arrangement.spacedBy(10.dp)) {
                for (choice in offers) {
                    EngravedButton(
                        choice.word, scribe, Modifier.semantics { selected = choice == seen }, lit = choice == seen, overPicture = true,
                        enabled = films, identifier = "call.${choice.rawValue}",
                    ) { turn(choice) }
                }
            }
        }
        HangUp(palette.now, palette.bone, films, shown, full = { call.balance(at = model.callNow) }, action = call::hangUp)
        Row(Modifier.height(16.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            if (films || call.photos.isNotEmpty()) {
                Line(scribe.engraved(CallReading.kept(call.photos.size), 7.5f, palette.ash), Modifier.testTag("call.photos"))
            }
            if (films) Distance(call, scribe, 11f)
        }
    }
}

// Muted, over, failed

/** Muted: it films with the screen dark. A press in the lower half's middle still hangs up. */
@Composable
private fun Dark(call: CallSession, scribe: Scribe) {
    val palette = scribe.palette
    val films = call.phase == CallSession.Phase.Filming
    Column(
        Modifier.fillMaxSize().clearOfEdges().padding(bottom = 40.dp), Arrangement.spacedBy(16.dp, Alignment.Bottom), Alignment.CenterHorizontally,
    ) {
        Line(scribe.engraved("Muted", 8f, palette.etch3))
        if (films) {
            HangUp(palette.etch2, palette.etch1, films, Modifier, action = call::hangUp)
        } else {
            HoldButton("Hold to discard", scribe, Modifier.height(68.dp), identifier = "call.discard", action = call::discard)
        }
    }
}

@Composable
private fun Over(call: CallSession, outcome: CallOutcome, scribe: Scribe) = Middle(20.dp, 34.dp) {
    Who(call, scribe)
    Line(scribe.engraved(if (outcome == CallOutcome.Standby) LocalAppModel.current.deviceName else outcome.title, 12f, scribe.palette.ash))
}

@Composable
private fun Failed(call: CallSession, scribe: Scribe) = Middle(28.dp, 18.dp) {
    Said(LocalAppModel.current.journal.problem ?: "The entry could not be kept.", 14f, scribe)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        EngravedButton("Again", scribe, lit = true, identifier = "call.again", action = call::again)
        EngravedButton("Drop it", scribe, identifier = "call.drop", action = call::giveUp)
    }
}

/** What stands in the middle of an empty screen. */
@Composable
private fun Middle(margin: Dp, spacing: Dp, content: @Composable () -> Unit) = Column(
    Modifier.fillMaxSize().clearOfEdges().padding(margin), Arrangement.spacedBy(spacing, Alignment.CenterVertically), Alignment.CenterHorizontally,
) { content() }

// The buttons

/** A round button with its word under it. */
@Composable
private fun RoundButton(
    word: String, color: Color, scribe: Scribe, identifier: String, action: () -> Unit, mark: DrawScope.(Color) -> Unit,
) = Column(Modifier.pressed(word, identifier = identifier, action = action), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
    Canvas(Modifier.size(62.dp)) {
        drawCircle(scribe.palette.plate)
        drawCircle(color, style = Stroke(1.5.dp.toPx()))
        mark(color)
    }
    Line(scribe.engraved(word, 8f, scribe.palette.ash), Modifier.clearAndSetSemantics {})
}

private fun DrawScope.cross(side: Dp, color: Color) {
    val half = side.toPx() / 2
    for (up in listOf(half, -half)) drawLine(color, center + Offset(-half, -up), center + Offset(half, up), 1.5.dp.toPx(), StrokeCap.Round)
}

/** A disc half in the dark: a muted call goes on with the screen dark. */
private fun DrawScope.halfDark(side: Dp, color: Color) {
    val radius = side.toPx() / 2
    val corner = center - Offset(radius, radius)
    drawCircle(color, radius, style = Stroke(1.5.dp.toPx()))
    drawArc(color, startAngle = -90f, sweepAngle = 180f, useCenter = true, topLeft = corner, size = Size(2 * radius, 2 * radius))
}

/**
 * The button that ends the call: the square that ends a story's filming. The ring round it is half full at the node and full
 * once as much is filmed after it as before: the node is then in the story's middle. Nothing ends by itself there.
 *
 * @param full how full the ring is, 0 ... 1; `null`: it says nothing.
 */
@Composable
private fun HangUp(color: Color, ring: Color, enabled: Boolean, modifier: Modifier = Modifier, full: () -> Double? = { null }, action: () -> Unit) {
    val read by rememberUpdatedState(full)
    val part by produceState(0f) {
        while (true) {
            value = read()?.toFloat() ?: 0f
            delay(LOOK)
        }
    }
    Canvas(modifier.size(68.dp).pressed("Hang up", enabled, "call.hangup", action = action)) {
        val line = Stroke(3.dp.toPx())
        drawCircle(ring, style = line)
        drawArc(color, startAngle = -90f, sweepAngle = 360 * part, useCenter = false, style = line)
        val side = 26.dp.toPx()
        drawRoundRect(color, center - Offset(side / 2, side / 2), Size(side, side), CornerRadius(5.dp.toPx()))
    }
}

/** Slide to answer: a call in a pocket is not answered by a touch. */
@Composable
private fun AnswerSlide(scribe: Scribe, modifier: Modifier, answer: () -> Unit) = BoxWithConstraints(modifier.fillMaxWidth().height(SLIDE)) {
    val palette = scribe.palette
    val scope = rememberCoroutineScope()
    val way = (constraints.maxWidth - with(LocalDensity.current) { (KNOB + 12.dp).toPx() }).coerceAtLeast(1f)
    val travel = remember { Animatable(0f) }
    val back: AnimationSpec<Float> = if (LocalReduceMotion.current) snap() else tween(200, easing = LinearOutSlowInEasing)
    var pulled by remember { mutableFloatStateOf(0f) }
    val pull = rememberDraggableState {
        pulled += it
        scope.launch { travel.snapTo(pulled.coerceIn(0f, way)) }
    }
    Box(
        Modifier.fillMaxSize().testTag("call.answer").background(palette.plate, CircleShape).border(1.dp, palette.etch3, CircleShape)
            .draggable(
                pull, Orientation.Horizontal, onDragStarted = { pulled = 0f },
                onDragStopped = {
                    // How far along it answers.
                    if (pulled >= way * 0.75f) answer() else travel.animateTo(0f, back)
                },
            ).clearAndSetSemantics {
                contentDescription = "Slide to answer"
                role = Role.Button
                onClick {
                    answer()
                    true
                }
            },
        Alignment.CenterStart,
    ) {
        Box(
            Modifier.fillMaxSize().padding(start = KNOB).graphicsLayer { alpha = 1 - (travel.value / way * 1.6f).coerceAtMost(1f) }, Alignment.Center,
        ) { Line(scribe.engraved("Slide to answer", 9f, palette.ash)) }
        Box(
            Modifier.offset { IntOffset(6.dp.roundToPx() + travel.value.roundToInt(), 0) }.size(KNOB).background(palette.lumenDim, CircleShape)
                .border(1.5.dp, palette.lumen, CircleShape),
            Alignment.Center,
        ) { Line(scribe.letter("›", 26f, palette.bone)) }
    }
}

private val SLIDE = 68.dp
private val KNOB = SLIDE - 12.dp

/** Milliseconds between two looks at the clock. */
private const val LOOK = 100L
