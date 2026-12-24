package org.fractonica.clock.screens.sequence

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import org.fractonica.clock.drawing.PlateView
import org.fractonica.clock.instrument.onScrollWheelStep
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.DisplayMode
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.clock.model.readings.SequenceReading
import org.fractonica.clock.screens.ladder.Finger
import org.fractonica.clock.screens.ladder.WHEEL_SLOP
import org.fractonica.clock.screens.ladder.Wheel
import org.fractonica.clock.screens.ladder.follows
import org.fractonica.clock.screens.ladder.rememberWheel
import org.fractonica.look.DesignCanvas
import org.fractonica.look.LocalDesignSpace
import org.fractonica.look.LocalReduceMotion
import org.fractonica.look.Motion
import org.fractonica.look.adjustable
import org.fractonica.look.designFrame
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * SEQUENCE: the names of the Helions of a Nuclide (SPEC §15.7), Adam to Jesus, on the rim of the LADDER's wheel, gathered in their
 * seven ζ of eleven. The wheel has no ends: past `Jesus · God`, the entry that closes the circle (drawn in red), it goes on with
 * Adam.
 *
 * - **State**: the entry at the middle is `model.sequenceEntry`, a place on the circle counted without end; until it is first
 *   turned the running Helion is at the middle.
 * - **Gestures**: drag vertically to turn the wheel (it settles on an entry, a flick carries on); tap a row to bring it to the
 *   middle; the spine at the right scrubs over all the entries. The scroll wheel and the arrow keys turn it.
 * - **Drawing**: [SequenceRenderer], placed by [SequenceGeometry].
 * - **Redraw**: the entries are read again only when the Helion at the moment shown changes.
 */
@Composable
fun SequenceScreen() {
    val model = LocalAppModel.current
    // A reading is a few hundred cycles of the core: it is made when the running Helion ends, not at every tick.
    val kept = remember(model) { KeptSequence(model) }
    val reading by remember(kept) { derivedStateOf { kept.read() } }
    SequenceWheel(model, reading, SequenceGeometry.standard(LocalDesignSpace.current.layout))
}

/** The last reading, given again while the moment shown is inside the Helion it was made in. */
private class KeptSequence(private val model: AppModel) {
    private var last = SequenceReading.empty

    fun read(): SequenceReading {
        val at = model.instant
        val running = last.running?.let(last.entries::getOrNull)
        if (running == null || at < running.start || at >= running.end) last = SequenceReading.read(model.clock, at)
        return last
    }
}

/** The wheel with its gestures and its accessibility element. */
@Composable
private fun SequenceWheel(model: AppModel, reading: SequenceReading, geometry: SequenceGeometry) {
    // The model's entry, or the running Helion before the wheel is turned.
    val entry = model.sequenceEntry ?: reading.running ?: 0
    val wheel = rememberWheel(entry)
    val touch = remember(model, wheel) { SequenceTouch(model, wheel) }
    val isEarth = model.mode == DisplayMode.Earth
    val earth = animateFloatAsState(if (isEarth) 1f else 0f, Motion.Mode.spec(LocalReduceMotion.current), label = "earth")
    LaunchedEffect(model.sequenceEntry) {
        // Placed once; then moved from elsewhere (a key, the scroll wheel, TalkBack): turn to it.
        val place = model.sequenceEntry
        if (place == null) model.sequenceEntry = entry else if (!wheel.isHeld) wheel.settle(place)
    }

    Box(Modifier.fillMaxSize().onScrollWheelStep(model::step)) {
        PlateView(geometry.wheel.wheelCenter, firstRadius = 6f)
        DesignCanvas { SequenceRenderer.draw(reading, geometry, wheel.position, earth.value, model.timeZone, ink = this) }
        Box(Modifier.follows(geometry.wheelHitFrame) { touch.turning(it, geometry) })
        Box(Modifier.follows(geometry.dial?.hitFrame ?: geometry.wheel.spineHitFrame) { touch.scrubbing(it, geometry, reading.entries.size) })
        // The entry at the middle is one adjustable element: a swipe up or down turns the wheel. In pure mode no Earth time is
        // built or spoken.
        Box(
            Modifier.designFrame(geometry.focusFrame).adjustable(
                SequenceSpeech.label, SequenceSpeech.value(reading, entry, if (isEarth) model.timeZone else null), "sequence.entry", model::step))
    }
}

/** What a finger does to the sequence's wheel. */
private class SequenceTouch(private val model: AppModel, private val wheel: Wheel) {
    /** Where the wheel stood when the finger came down, and whether it has wandered since. */
    private var start = 0.0
    private var moved = false

    fun turning(finger: Finger, geometry: SequenceGeometry) {
        // Dragging up brings the later entries to the middle.
        fun place(y: Float) = start + (finger.start.y - y) / geometry.wheel.pitch
        when (finger.phase) {
            Finger.Phase.Began -> {
                wheel.isHeld = true
                start = wheel.position
                moved = false
            }
            Finger.Phase.Moved -> {
                if (abs(finger.moved.y) > WHEEL_SLOP || abs(finger.moved.x) > WHEEL_SLOP) moved = true
                if (moved) turn(place(finger.point.y))
            }
            Finger.Phase.Lifted, Finger.Phase.Cancelled -> {
                wheel.isHeld = false
                settle(
                    when {
                        finger.phase == Finger.Phase.Cancelled -> wheel.position.roundToInt()
                        // A flick carries the wheel on to where it would have stopped.
                        moved -> place(finger.predicted.y).roundToInt()
                        else -> geometry.place(finger.point.y, start)
                    })
            }
        }
    }

    /**
     * The spine (the dial on the desktop) scrubs: the entry under the finger, or in its direction from the dial's centre, comes to
     * the middle, on the lap of the circle the wheel is on (it never spins round to get there).
     */
    fun scrubbing(finger: Finger, geometry: SequenceGeometry, count: Int) {
        if (count == 0) return
        when (finger.phase) {
            Finger.Phase.Began, Finger.Phase.Moved -> {
                wheel.isHeld = true
                val index = geometry.dial?.index(finger.point, count) ?: geometry.spineIndex(finger.point.y, count)
                val lap = floor(wheel.position / count) * count
                turn(listOf(lap - count, lap, lap + count).map { it + index }.minBy { abs(it - wheel.position) })
            }
            Finger.Phase.Lifted, Finger.Phase.Cancelled -> {
                wheel.isHeld = false
                settle(wheel.position.roundToInt())
            }
        }
    }

    /** Follows the finger: the wheel is between entries, the model's entry is the nearest one. */
    private fun turn(to: Double) {
        wheel.turn(to)
        model.sequenceEntry = to.roundToInt()
    }

    /** Brings the entry at `place` to the middle and lets the wheel come to rest. */
    private fun settle(on: Int) {
        model.sequenceEntry = on
        wheel.settle(on)
    }
}
