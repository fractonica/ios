package org.fractonica.clock.screens.wave

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import org.fractonica.clock.drawing.ClockMark
import org.fractonica.clock.drawing.PlateView
import org.fractonica.clock.instrument.LimbControl
import org.fractonica.clock.instrument.LimbShape
import org.fractonica.clock.instrument.ScrollInput
import org.fractonica.clock.instrument.onScrollWheel
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.DisplayMode
import org.fractonica.clock.model.EarthField
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.clock.model.Screen
import org.fractonica.clock.model.StampField
import org.fractonica.clock.model.WaveTrack
import org.fractonica.clock.model.activeStampField
import org.fractonica.clock.model.glide
import org.fractonica.clock.model.readings.StampGhosts
import org.fractonica.clock.model.readings.WaveEarth
import org.fractonica.clock.model.readings.WaveReading
import org.fractonica.clock.model.scrubAlongWave
import org.fractonica.clock.model.settleOnWave
import org.fractonica.clock.model.step
import org.fractonica.clock.model.stepThreshold
import org.fractonica.clock.screens.ladder.Finger
import org.fractonica.clock.screens.ladder.follows
import org.fractonica.kit.Instant
import org.fractonica.kit.Sync
import org.fractonica.look.DesignSpace
import org.fractonica.look.LocalDesignSpace
import org.fractonica.look.LocalReduceMotion
import org.fractonica.look.Motion
import org.fractonica.look.MotionCanvas
import org.fractonica.look.capitalized
import org.fractonica.look.designFrame
import org.fractonica.look.engraved
import org.fractonica.look.spoken
import org.fractonica.look.text
import kotlin.math.abs
import kotlin.math.roundToInt
import org.fractonica.kit.Unit as ClockUnit

/**
 * WAVE: the timeline. Time moves under a fixed hairline (DESIGN.md §7 "Timeline", §8 "Through time", §9, §10;
 * design/astrolabe/screen5.png and screen5_greg.png).
 *
 * From the top: the **stamp** (nine tumblers; in Earth mode the Earth date-time under them, six tumblers more) with the NOW mark and
 * the "go to" field; the **Sun's lane** (one solar sync, its Pentads and quarters); the **wave** of the focused level with its
 * threshold rule; the straight **limb** that changes the focus (the wave re-scales to it); the **list** of next thresholds.
 *
 * - **State**: the moment is `model.instant`. Everything here that moves it goes through `model.scrub(to)`, so the scrubbing is
 *   global: the instrument, the lens and the ladder show the scrubbed moment until NOW is tapped. The focus is `model.focus`, the
 *   selected tumbler `model.activeStampField`.
 * - **Gestures** (§8, §10): drag the wave to scrub (inertia, then a snap to a threshold or to the present within 6 pt); drag the
 *   Sun's lane for coarse moves (one sync per width), or tap it to go there; drag a tumbler up or down to step its term. The keys ↑ ↓
 *   step the selected tumbler; a wheel turned up and down steps the tumbler under the pointer and turns the limb elsewhere; a
 *   sideways one over the wave or the Sun's lane moves through time as a drag there does; ← → turn the limb. The coast after a flick
 *   is the model's (`AppModel.glide`): any other move through time stops it.
 * - **Drawing**: [WaveStampRenderer], [WaveSunRenderer], [WaveRenderer], [WaveListRenderer], placed by [WaveLayout], from one
 *   [WaveReading] per redraw (and one [WaveEarth], in Earth mode only).
 * - **Redraw**: with the model's clock; the scheduler paces it by the focus.
 */
@Composable
fun WaveScreen() {
    val model = LocalAppModel.current
    val space = LocalDesignSpace.current
    val reduceMotion = LocalReduceMotion.current
    val layout = WaveLayout.standard(space.layout)
    val moment = remember(model, layout) { WaveMoment(model, layout) }
    val touch = remember(model, moment) { WaveTouch(model, moment, layout) }
    touch.reduceMotion = reduceMotion
    DisposableEffect(model) { onDispose(model::stopGlide) }

    // The frames that are touched stand where the mode puts them at once; what is drawn slides there.
    val earth = if (model.mode == DisplayMode.Earth) 1f else 0f
    Box(Modifier.fillMaxSize().onScrollWheel { touch.scrolled(it, space) }) {
        PlateView(Offset(layout.hairlineX, layout.waveY), firstRadius = 0f)
        MotionCanvas(earth, Motion.Mode) { shown ->
            // The Earth texts exist only while Earth mode is on screen: nothing reads them in pure mode.
            val lines = if (shown > 0) moment.earth else null
            val live = moment.reading.live
            val shift = layout.shift(shown)
            text(Screen.Wave.word, Offset(layout.title.x + ClockMark.TITLE_SHIFT, layout.title.y), theme.engraved(8.5f, palette.ash))
            WaveStampRenderer.draw(moment.reading, layout, model.activeStampField, moment.ghosts, touch.pull, lines?.fields, shown, ink = this)
            WaveSunRenderer.draw(live?.sun, layout, layout.sunY + shift, moment.sunWindow, lines?.sunQuarters, shown, ink = this)
            WaveRenderer.draw(moment.reading, layout, layout.waveY + shift, lines?.waveQuarters, shown, moment.present, ink = this)
            WaveListRenderer.draw(live?.upcoming.orEmpty(), layout, lines?.upcoming, shown, ink = this)
        }

        Box(Modifier.follows(layout.stampRowFrame) { finger -> touch.pulling(finger) { StampField.Unit(layout.unit(it.x)) } })
        if (earth > 0) Box(Modifier.follows(layout.earthRowFrame) { finger -> touch.pulling(finger) { StampField.Earth(layout.earthField(it.x)) } })
        Box(Modifier.follows(layout.sunFrame(earth), touch::draggingSun))
        Box(Modifier.follows(layout.waveFrame(earth), touch::scrubbing))
        // Over the hit areas: the mark's own frame reaches into the stamp's.
        WaveNowMark(layout)
        WaveGoToField(layout, moment.outOfCatalogue)

        // The limb slides with the rest of the lower screen in Earth mode.
        val drop = animateFloatAsState(layout.lowerShift(earth), Motion.Mode.spec(reduceMotion), label = "limb")
        Box(Modifier.fillMaxSize().offset { IntOffset(0, space.length(drop.value).roundToPx()) }) {
            LimbControl(model.focus, model::setFocus, AppModel.focusRange, LimbShape.Straight(layout.limb, layout.limbSpan))
        }
        SpokenElements(model, moment, layout, earth)
    }
}

/**
 * The moment shown as the screen reads it. Every part is read from the core when something asks for it and kept until the moment moves:
 * what only a drawing asks for composes nothing.
 */
private class WaveMoment(private val model: AppModel, layout: WaveLayout) {
    val reading by read { WaveReading.read(model.clock, model.instant, model.focus, layout.reach, layout.depth) }

    /** Earth mode only. */
    val earth by read { WaveEarth.read(reading, model.clock, model.instant, model.timeZone) }
    val ghosts by read {
        StampGhosts.read(model.clock, model.instant, model.activeStampField, zone = if (model.mode == DisplayMode.Earth) model.timeZone else null)
    }

    /** Where the present is on the wave, in cycles from the hairline, while the cursor is away from it. */
    val present by read { if (model.isAtNow) null else WaveTrack.cycles(model.clock, model.focus, from = model.instant, to = model.now) }

    /** Where the wave's window falls on the Sun's lane: its two edges, in Helions from the start of the sync. */
    val sunWindow by read {
        val sync = reading.live?.sun?.sync ?: return@read null
        fun helions(x: Float): Double? {
            val edge = WaveTrack.instant(model.clock, model.focus, model.instant, movedBy = ((x - layout.hairlineX) / layout.cycleWidth).toDouble())
            return WaveTrack.cycles(model.clock, Sync.level, from = sync.start, to = edge)
        }
        val from = helions(layout.waveLeft) ?: return@read null
        val to = helions(layout.waveRight) ?: return@read null
        if (from <= to) from..to else null
    }

    /** `OUT OF CATALOGUE · α#1 – α#18`: the same at every moment. */
    val outOfCatalogue: String by lazy { WaveReading.read(model.clock, model.clock.first, model.focus, reach = 0, depth = 0).outOfCatalogue }

    private fun <T> read(calculation: () -> T): State<T> = derivedStateOf(referentialEqualityPolicy(), calculation)
}

/** What a finger and the scroll wheel do on the wave. */
private class WaveTouch(private val model: AppModel, private val moment: WaveMoment, private val layout: WaveLayout) {
    var reduceMotion = false

    /** The tumbler in the hand, as it is drawn. */
    var pull: WaveStampRenderer.Pull? by mutableStateOf(null)
        private set

    /** Steps already applied to the moment during this pull. */
    private var applied = 0

    /** Where a drag of the wave or of the Sun's lane began, and whether it is more than a tap by now. */
    private var start: Instant = model.instant
    private var moved = false

    // Tumblers

    /**
     * Drag a tumbler up or down: one step of its term per pitch of travel. Pulling up brings the later value from below, as on a wheel.
     */
    fun pulling(finger: Finger, field: (Offset) -> StampField) {
        when (finger.phase) {
            Finger.Phase.Began -> {
                model.stopGlide()
                val pulled = field(finger.start)
                model.stampField = pulled
                applied = 0
                pull = WaveStampRenderer.Pull(pulled, 0f)
            }
            Finger.Phase.Moved -> {
                val pulled = pull?.field ?: return
                val pitch = if (pulled is StampField.Earth) layout.earthPitch else layout.tumblerPitch
                val steps = (-finger.moved.y / pitch).roundToInt()
                // Only a step the moment took counts: a refused one (the catalogue's edge) leaves nothing to undo on the way back.
                if (steps != applied && model.step(pulled, steps - applied)) applied = steps
                pull = WaveStampRenderer.Pull(pulled, finger.moved.y + steps * pitch)
            }
            Finger.Phase.Lifted, Finger.Phase.Cancelled -> pull = null
        }
    }

    // The wave

    /** Drag the wave: the moment under the hairline follows the finger. */
    fun scrubbing(finger: Finger) {
        // Pulling the wave to the right brings the past under the hairline.
        if (dragged(finger)) model.scrubAlongWave(model.focus, from = start, cycles = (-finger.moved.x / layout.cycleWidth).toDouble())
        if (moved && finger.phase == Finger.Phase.Lifted) coast(finger.velocity.x)
        if (moved && finger.phase == Finger.Phase.Cancelled) model.settleOnWave(layout.cycleWidth)
    }

    /** One step of a drag through time. @return whether the moment follows the finger. */
    private fun dragged(finger: Finger): Boolean {
        when (finger.phase) {
            Finger.Phase.Began -> {
                model.stopGlide()
                start = model.instant
                moved = false
            }
            Finger.Phase.Moved -> if (abs(finger.moved.x) > SLOP) moved = true
            Finger.Phase.Lifted, Finger.Phase.Cancelled -> return false
        }
        return moved
    }

    /**
     * After a flick the wave keeps moving and slows (the model's `glide`, which any other move through time stops); then, or at once
     * without animations, it settles on a threshold or on the present if one is within 6 pt.
     */
    private fun coast(velocity: Float) {
        if (reduceMotion || abs(velocity) <= 60) model.settleOnWave(layout.cycleWidth)
        else model.glide(alongWaveOf = model.focus, velocity = velocity, cycleWidth = layout.cycleWidth)
    }

    // The Sun's lane

    /**
     * Drag along the lane for coarse moves: the point of now follows the finger, one sync per width. A tap goes to the place tapped.
     */
    fun draggingSun(finger: Finger) {
        if (dragged(finger)) model.scrubAlongWave(Sync.level, from = start, cycles = (finger.moved.x / layout.helionWidth).toDouble())
        if (moved || finger.phase != Finger.Phase.Lifted) return
        val sun = moment.reading.live?.sun ?: return
        val helions = ((finger.point.x - layout.sunLeft) / layout.helionWidth).toDouble().coerceIn(0.0, Sync.helions.toDouble())
        model.scrubAlongWave(Sync.level, from = sun.sync.start, cycles = helions)
    }

    // The scroll wheel and a keyboard's touch pad

    /**
     * Up and down: over the stamp the wheel steps the tumbler under the pointer (wheel up: the value above); anywhere else it turns the
     * limb. Sideways: over the wave or the Sun's lane it moves through time as a drag there would, the content following the fingers;
     * elsewhere it does nothing.
     */
    fun scrolled(input: ScrollInput, space: DesignSpace) {
        val point = space.designPoint(input.location)
        val earth = if (model.mode == DisplayMode.Earth) 1f else 0f
        if (input.pan != 0f) {
            val pan = input.pan / space.scale
            if (point in layout.waveFrame(earth)) {
                model.scrubAlongWave(model.focus, from = model.instant, cycles = (-pan / layout.cycleWidth).toDouble())
            } else if (point in layout.sunFrame(earth)) {
                model.scrubAlongWave(Sync.level, from = model.instant, cycles = (pan / layout.helionWidth).toDouble())
            }
            return
        }
        val field = when {
            point in layout.stampRowFrame -> StampField.Unit(layout.unit(point.x))
            earth > 0 && point in layout.earthRowFrame -> StampField.Earth(layout.earthField(point.x))
            else -> return model.stepFocus(input.steps)
        }
        model.stampField = field
        model.step(field, -input.steps)
    }

    private companion object {
        /** How far a finger may wander and still be a tap. */
        const val SLOP = 4f

        operator fun Rect.contains(point: Offset): Boolean = contains(offset = point)
    }
}

// Accessibility

/** What stands on the screen, as far as its elements go: it changes at a threshold, not at a tick. */
private data class Blocks(val title: String, val terms: List<ClockUnit>, val rows: List<String>)

/**
 * One element per tumbler, one for the Sun's lane, one for the wave and one per row of the list. Pure mode is given no Earth text to
 * speak.
 */
@Composable
private fun SpokenElements(model: AppModel, moment: WaveMoment, layout: WaveLayout, earth: Float) {
    val blocks by remember(moment) {
        derivedStateOf {
            val reading = moment.reading
            Blocks(reading.title, reading.live?.terms.orEmpty().map { it.unit }, reading.live?.upcoming.orEmpty().take(layout.maxRows).map(WaveSpeech::rowLabel))
        }
    }
    val isEarth = earth > 0
    fun lines() = if (isEarth) moment.earth else null
    Box(Modifier.designFrame(layout.titleFrame).spoken(Screen.Wave.word.capitalized, "wave.moment") { WaveSpeech.moment(moment.reading, lines()) }
        .semantics { heading() })
    blocks.terms.forEachIndexed { index, unit ->
        Box(Modifier.designFrame(layout.stampFrame(index)).walks(model, unit.name, value = { moment.reading.live?.terms?.getOrNull(index)?.text.orEmpty() }) {
            model.step(StampField.Unit(unit), it)
        })
    }
    if (isEarth && blocks.terms.isNotEmpty()) for (field in EarthField.entries) {
        Box(Modifier.designFrame(layout.earthFrame(field)).walks(model, "Earth ${field.word}", value = { lines()?.fields?.get(field).orEmpty() }) {
            model.step(StampField.Earth(field), it)
        })
    }
    // A coarse move: one Helion.
    Box(Modifier.designFrame(layout.sunFrame(earth)).walks(model, "Sun", value = { WaveSpeech.sun(moment.reading, lines()) }) {
        model.step(StampField.Unit(ClockUnit.Helion), it)
    })
    // From threshold to threshold of the focused level.
    Box(Modifier.designFrame(layout.waveFrame(earth)).walks(
        model, blocks.title, "wave.track", value = { WaveSpeech.wave(moment.reading, lines()) }, step = model::stepThreshold))
    blocks.rows.forEachIndexed { index, label ->
        Box(Modifier.designFrame(layout.rowFrame(index, earth)).spoken(label) {
            moment.reading.live?.upcoming?.getOrNull(index)?.let { WaveSpeech.rowValue(it, lines()?.upcoming?.getOrNull(index)) }.orEmpty()
        })
    }
}

/**
 * An adjustable element that walks through time by ±1. While the clock runs its value is a part of what it is called; once it has been
 * stepped the moment stands, and the value is the element's state: TalkBack reads the new one out, and never one that merely ticked.
 */
private fun Modifier.walks(model: AppModel, label: String, identifier: String? = null, value: () -> String, step: (Int) -> Unit): Modifier =
    then(if (identifier != null) Modifier.testTag(identifier) else Modifier).semantics {
        val said = value()
        if (model.cursor == null) {
            contentDescription = listOf(label, said).filter(String::isNotEmpty).joinToString(", ")
        } else {
            contentDescription = label
            stateDescription = said
        }
        // Always in the middle of three places, so that there is a step to take either way.
        progressBarRangeInfo = ProgressBarRangeInfo(0f, -1f..1f, steps = 1)
        setProgress { place ->
            step(if (place > 0) 1 else -1)
            true
        }
    }
