package org.fractonica.clock.screens.ladder

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.fractonica.clock.drawing.PlateView
import org.fractonica.clock.instrument.onScrollWheelStep
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.DisplayMode
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.clock.model.readings.LadderReading
import org.fractonica.kit.Level
import org.fractonica.kit.SarosInterval
import org.fractonica.look.DesignCanvas
import org.fractonica.look.LocalDesignSpace
import org.fractonica.look.LocalReduceMotion
import org.fractonica.look.Motion
import org.fractonica.look.adjustable
import org.fractonica.look.designFrame
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * LADDER: the spectral catalogue. All 63 rungs on the rim of a great wheel, the rung at its middle enlarged (DESIGN.md §7
 * "Ladder", §8, §9; design/astrolabe/screen3.png and screen3_pure.png).
 *
 * - **State**: the rung at the middle is `model.lensLevel`, the rung of interest that the lens inspects too. Turning the wheel
 *   never changes the instrument's focus; a long press does.
 * - **Gestures** (§8): drag vertically to turn the wheel (it settles on a rung); tap the focused row to open the LENS on it, tap
 *   another row to bring it to the middle; long-press a row to focus the instrument on it when it is focusable (levels 0...13).
 *   The spine at the right edge is a scrubber over the whole ladder. The scroll wheel and ↑ ↓ turn the wheel, Return opens the lens.
 * - **Drawing**: [LadderRenderer] (rows, rim, headings) and [LadderSpine], placed by [LadderGeometry], on one canvas.
 * - **Redraw**: nothing here moves with time; only the Saros interval at the cursor is read from the clock (Earth values and bands
 *   are laid from it).
 */
@Composable
fun LadderScreen() {
    val model = LocalAppModel.current
    // Equal until an eclipse: the wheel below is made again when the interval changes, not at every tick of the clock.
    val interval by remember(model) { derivedStateOf { LadderReading.interval(model.clock, model.instant) } }
    LadderWheel(model, interval, LadderGeometry.standard(LocalDesignSpace.current.layout))
}

/** The wheel with its gestures and its accessibility element. */
@Composable
private fun LadderWheel(model: AppModel, interval: SarosInterval, geometry: LadderGeometry) {
    val reduceMotion = LocalReduceMotion.current
    val wheel = rememberWheel(model.lensLevel.index)
    val scope = rememberCoroutineScope()
    val touch = remember(model, wheel) { LadderTouch(model, wheel, scope) }
    val rungs = remember(interval) { LadderRungs(interval) }
    val marks = remember(interval) { LadderSpine.Mark.read(interval) }
    val isEarth = model.mode == DisplayMode.Earth
    val earth = animateFloatAsState(if (isEarth) 1f else 0f, Motion.Mode.spec(reduceMotion), label = "earth")
    val refusal = animateFloatAsState(if (touch.refused == null) 0f else 1f, Motion.Mode.spec(reduceMotion), label = "refusal")
    // Moved from elsewhere (a key, the scroll wheel, a long press): turn to it.
    LaunchedEffect(model.lensLevel) { if (!wheel.isHeld) wheel.settle(model.lensLevel.index) }

    Box(Modifier.fillMaxSize().onScrollWheelStep(model::step)) {
        // The plate was turned on the wheel's own centre.
        PlateView(geometry.wheelCenter, firstRadius = 6f)
        DesignCanvas {
            LadderRenderer.draw(rungs, geometry, wheel.position, earth.value, touch.refusedLast, refusal.value, ink = this)
            LadderSpine.draw(marks, geometry, wheel.position, model.focus, ink = this)
        }
        Box(Modifier.follows(geometry.wheelHitFrame) { touch.turning(it, geometry) })
        Box(Modifier.follows(geometry.spineHitFrame) { touch.scrubbing(it, geometry) })
        SpokenRung(model, rungs, isEarth, geometry)
    }
}

/** What a finger does to the ladder's wheel. */
private class LadderTouch(private val model: AppModel, private val wheel: Wheel, private val scope: CoroutineScope) {
    /** Where the wheel stood when the finger came down, whether it has wandered since, and whether the long press fired. */
    private var start = 0.0
    private var moved = false
    private var pressFired = false
    private var press: Job? = null

    /** A rung a long press could not focus (finer than the instrument reads): its row says so for a moment. */
    var refused: Level? by mutableStateOf(null)
        private set

    /** The same, kept while the words fade away. */
    var refusedLast: Level? by mutableStateOf(null)
        private set
    private var refusalClear: Job? = null

    fun turning(finger: Finger, geometry: LadderGeometry) {
        // Dragging up brings the finer rungs to the middle.
        fun place(y: Float) = start + (finger.start.y - y) / geometry.pitch
        when (finger.phase) {
            Finger.Phase.Began -> {
                wheel.isHeld = true
                start = wheel.position
                moved = false
                beginPress(finger.start.y, geometry)
            }
            Finger.Phase.Moved -> {
                if (!moved && (abs(finger.moved.y) > WHEEL_SLOP || abs(finger.moved.x) > WHEEL_SLOP)) {
                    moved = true
                    press?.cancel()
                }
                if (moved && !pressFired) turn(place(finger.point.y))
            }
            Finger.Phase.Lifted, Finger.Phase.Cancelled -> {
                wheel.isHeld = false
                press?.cancel()
                val row = geometry.level(finger.point.y, start)
                when {
                    pressFired || finger.phase == Finger.Phase.Cancelled -> settle(model.lensLevel)
                    // A flick carries the wheel on to where it would have stopped.
                    moved -> settle(nearest(place(finger.predicted.y)))
                    // A tap on the focused row opens the lens on it.
                    geometry.isOnFocus(finger.point.y) -> model.openLens(model.lensLevel)
                    row != null -> settle(row)
                }
            }
        }
    }

    /** The spine scrubs: the rung under the finger comes to the middle. */
    fun scrubbing(finger: Finger, geometry: LadderGeometry) = when (finger.phase) {
        Finger.Phase.Began, Finger.Phase.Moved -> {
            wheel.isHeld = true
            turn(geometry.spinePosition(finger.point.y))
        }
        Finger.Phase.Lifted, Finger.Phase.Cancelled -> {
            wheel.isHeld = false
            settle(model.lensLevel)
        }
    }

    private fun LadderGeometry.isOnFocus(y: Float) = abs(y - focusY) <= halfHeight(0f)

    /** Follows the finger: the wheel is between rungs, the rung of interest is the nearest one. */
    private fun turn(to: Double) {
        val turned = to.coerceIn(-0.3, Level.count - 1 + 0.3)
        wheel.turn(turned)
        val nearest = nearest(turned)
        if (nearest != model.lensLevel) model.inspect(nearest)
    }

    private fun nearest(position: Double): Level = Level.of(position.roundToInt().coerceIn(0, Level.count - 1)) ?: model.lensLevel

    /** Brings `level` to the middle and lets the wheel come to rest there. */
    private fun settle(on: Level) {
        if (on != model.lensLevel) model.inspect(on)
        wheel.settle(on.index)
    }

    /**
     * A finger resting on a row for half a second focuses the instrument on that rung, if the instrument can show it
     * (design/README.md ruling 9). A rung finer than that comes to the middle and its row says, for a moment, that it is finer
     * than the instrument reads: the press is answered, never silently dropped.
     */
    private fun beginPress(y: Float, geometry: LadderGeometry) {
        pressFired = false
        press?.cancel()
        val pressed = (if (geometry.isOnFocus(y)) nearest(start) else geometry.level(y, start)) ?: return
        press = scope.launch {
            delay(500)
            pressFired = true
            // The focus brings the rung of interest with it: the wheel turns to it.
            if (pressed.index in AppModel.focusRange) model.setFocus(pressed) else refuse(pressed)
            settle(pressed)
        }
    }

    /** Shows the refusal on `level`'s row, then lets it fade. */
    private fun refuse(level: Level) {
        refused = level
        refusedLast = level
        refusalClear?.cancel()
        refusalClear = scope.launch {
            delay(1800)
            refused = null
        }
    }
}

/**
 * The rung at the middle is one adjustable element: a swipe up or down turns the wheel, a press opens the lens. In pure mode the
 * rung is read without its Earth translation, so none is spoken.
 */
@Composable
private fun SpokenRung(model: AppModel, rungs: LadderRungs, isEarth: Boolean, geometry: LadderGeometry) {
    val level = model.lensLevel
    val rung = rungs.read(level, isEarth)
    Box(
        Modifier.designFrame(geometry.focusFrame).adjustable(LadderSpeech.label(rung), LadderSpeech.value(rung), "ladder.rung", model::step).semantics {
            role = Role.Button
            onClick("Opens the lens") {
                model.openLens(level)
                true
            }
            if (rung.isFocusable) {
                customActions = listOf(CustomAccessibilityAction("Focus the instrument") {
                    model.setFocus(level)
                    true
                })
            }
        })
}
