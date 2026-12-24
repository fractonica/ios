package org.fractonica.clock.model

import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.fractonica.clock.model.readings.WaveStepping
import org.fractonica.clock.model.readings.finerUnit
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.kit.attempt
import kotlin.math.abs
import kotlin.time.Duration.Companion.seconds
import org.fractonica.kit.Unit as ClockUnit

// Time travel (DESIGN.md §8, "Through time"): the ways the cursor moves. All of them end in `scrub(to)`, which clamps to the
// catalogue, so the instrument, the lens and the ladder show the scrubbed moment too.

/**
 * The tumbler the keys step: the one last touched, else the unit just finer than the focus (the wave's own grain: the Preon
 * for a Helion wave). An Earth field counts only in Earth mode.
 */
val AppModel.activeStampField: StampField
    get() = stampField?.takeUnless { it is StampField.Earth && mode == DisplayMode.Pure }
        ?: StampField.Unit(focus.finerUnit ?: ClockUnit.Blink)

/** Selects the tumbler beside the active one (Alt+← Alt+→): the nine terms of the stamp, then, in Earth mode, the six Earth fields. */
fun AppModel.selectStampField(by: Int) {
    val fields = ClockUnit.entries.map(StampField::Unit) + if (mode == DisplayMode.Earth) EarthField.entries.map(StampField::Earth) else emptyList()
    val index = fields.indexOf(activeStampField)
    if (index >= 0) stampField = fields[(index + by).coerceIn(fields.indices)]
}

/**
 * Steps one term of the moment by whole units (a tumbler, ↑ ↓). Does nothing when the step would leave the catalogue. An
 * Earth field is stepped only in Earth mode.
 *
 * @return whether the moment moved (a tumbler being pulled counts only the steps that were taken, so pulling it back undoes
 *   exactly those).
 */
fun AppModel.step(field: StampField, by: Int): Boolean {
    if (by == 0) return false
    val zone = if (mode == DisplayMode.Earth) timeZone else null
    scrub(to = WaveStepping.instant(clock, instant, field, by, zone) ?: return false)
    return true
}

/** Steps the active tumbler: the arrow keys on the WAVE screen. */
fun AppModel.stepStamp(by: Int) {
    step(activeStampField, by)
}

/** Moves the cursor along the wave of `level` by a number of its cycles, counted from `from` (a drag is measured from where it began). */
fun AppModel.scrubAlongWave(of: Level, from: Instant, cycles: Double) = scrub(to = WaveTrack.instant(clock, of, from, cycles))

/**
 * After a flick the wave keeps moving and slows by 0.92 a frame (DESIGN.md §10), then settles ([settleOnWave]). The coast is
 * the model's: any other move through time ([AppModel.scrub], [AppModel.returnToNow]) stops it.
 *
 * @param velocity points per second along the wave, positive to the right (the past comes under the hairline).
 * @param cycleWidth the wave's points per cycle.
 */
fun AppModel.glide(alongWaveOf: Level, velocity: Float, cycleWidth: Float) {
    stopGlide()
    coastTask = scope.launch {
        var speed = velocity.toDouble()
        val frame = 1.0 / 60
        while (abs(speed) > 14) {
            delay(frame.seconds)
            moveCursorWhileGliding(to = WaveTrack.instant(clock, alongWaveOf, instant, -speed * frame / cycleWidth))
            speed *= 0.92
        }
        coastTask = null
        settleOnWave(cycleWidth)
    }
}

/**
 * Where a released drag settles (DESIGN.md §10: "snap within 6 pt"): on the present when it is that close, else on the
 * nearest threshold of the focused cycle that is. `cycleWidth` is the wave's points per cycle.
 */
fun AppModel.settleOnWave(cycleWidth: Float, within: Float = 6f) {
    when (val target = WaveSnap.target(clock, focus, at = cursor ?: return, now, cycleWidth, within)) {
        WaveSnap.Target.Present -> returnToNow()
        is WaveSnap.Target.Threshold -> scrub(to = target.instant)
        null -> Unit
    }
}

/** The threshold of the focused level before (−1) or after (+1) the moment shown: how assistive technology walks the wave. */
fun AppModel.stepThreshold(by: Int) {
    val here = instant
    val cycle = attempt { clock.cycle(focus, here) } ?: return
    if (by > 0) {
        attempt { clock.nextThreshold(focus, here).instant }?.let { scrub(to = it) }
        return
    }
    // The latest boundary strictly before the moment: one of this cycle's, else the last quarter boundary of the cycle before it.
    val points = attempt { clock.points(cycle) }
    val earlier = listOfNotNull(points?.start, points?.peak, points?.node, points?.valley).filter { it < here }.maxOrNull()
        ?: if (cycle.index > 0) attempt { clock.points(focus, cycle.index - 1).valley } else null
    earlier?.let { scrub(to = it) }
}

/** Snapping a released drag of the wave. */
object WaveSnap {
    sealed interface Target {
        /** The present: the cursor is dropped. */
        data object Present : Target
        data class Threshold(val instant: Instant) : Target
    }

    /**
     * What lies within `within` points of the hairline at `at`, on a wave drawn `cycleWidth` points per cycle: the present
     * first, else the nearest of the five quarter points of the cycle under the hairline. Distances are measured along the
     * wave ([WaveTrack]); the instants snapped to are the core's.
     */
    fun target(clock: Catalogue, level: Level, at: Instant, now: Instant, cycleWidth: Float, within: Float): Target? {
        fun distance(to: Instant): Double? = WaveTrack.cycles(clock, level, at, to)?.let { abs(it) * cycleWidth }
        if (distance(now)?.let { it < within } == true) return Target.Present
        val points = attempt { clock.points(clock.cycle(level, at)) } ?: return null
        val (nearest, reach) = listOfNotNull(points.start, points.peak, points.node, points.valley, points.end)
            .mapNotNull { point -> distance(point)?.let { point to it } }.minByOrNull { it.second } ?: return null
        return if (reach < within && nearest != at) Target.Threshold(nearest) else null
    }
}
