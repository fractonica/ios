package org.fractonica.clock.instrument

import androidx.compose.animation.core.Animatable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.fractonica.clock.model.readings.InstrumentReading
import org.fractonica.kit.Level
import org.fractonica.kit.Quarter
import org.fractonica.look.Motion

/**
 * The animated state of the instrument (DESIGN.md §10), read inside its draw block.
 *
 * [zoom] is a position on the ladder of focus levels: 6 is the Helion's instrument, 6.5 is half way through the zoom from
 * the Helion to θ. The other two are the progress of the latest cross-fade, 0..1: 1 at rest, the new state fully shown.
 */
class InstrumentMotion(focus: Level) {
    val zoom = Animatable(focus.index.toFloat())
    val threshold = Animatable(1f)
    val bead = Animatable(1f)

    /** What was shown before the last step. */
    var previous: InstrumentSteps? = null
        private set

    /**
     * Something changed in a step: remembers what was shown and runs the matching cross-fade. A change of focus is the
     * zoom's business, and a focus finer than ι changes state faster than a fade lasts.
     */
    fun step(from: InstrumentSteps, to: InstrumentSteps, reduceMotion: Boolean, scope: CoroutineScope) {
        if (from.focus != to.focus || to.focus > Level.preon) {
            previous = null
            return
        }
        previous = from
        if (from.quarter != to.quarter) scope.launch {
            threshold.snapTo(0f)
            threshold.animateTo(1f, Motion.Threshold.spec(reduceMotion))
        }
        if (to.beads == from.beads + 1) scope.launch {
            bead.snapTo(0f)
            bead.animateTo(1f, Motion.Bead.spec(reduceMotion))
        }
    }
}

/** What can change in steps on the instrument, and so cross-fades instead of jumping: the next threshold, the count of lit beads. */
data class InstrumentSteps(val focus: Level, val quarter: Quarter?, val beads: Int) {
    constructor(reading: InstrumentReading) : this(reading.focus, reading.live?.cycle?.quarter, reading.beadsLit)
}
