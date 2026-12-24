package org.fractonica.clock.model

import org.fractonica.kit.Catalogue
import org.fractonica.kit.Fraction
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.kit.attempt
import kotlin.math.floor

/**
 * The cycles of one level laid one after another along a line (the wave, the Sun's lane of Helions), and the two conversions a
 * drawing of them needs: how far along the line an instant is, and which instant a distance along the line is. Distances are in
 * **cycles of the level** (the view multiplies by its points per cycle).
 *
 * A place on the line is a cycle's index and its phase, both the core's: `frc_cycle_at` reads them at an instant,
 * `frc_time_at_phase` gives the instant of a phase (the inverse the core provides for a scrub). The phase is linear in POSITION,
 * not in time, so the line agrees with the drawing of the wave even across an eclipse inside a coarse cycle. Its grain is the
 * phase's, 2⁻³² of a cycle: 4 µs of a Helion, half a second of an Alpha.
 */
object WaveTrack {
    /** 2³², the phase's denominator (`frc_frac_t`). */
    private const val phaseScale = 4_294_967_296.0

    /**
     * How many cycles of [level] lie from [from] to [to] along the line: negative when [to] is earlier. `null` when either is
     * outside the catalogue.
     */
    fun cycles(clock: Catalogue, level: Level, from: Instant, to: Instant): Double? {
        val here = attempt { clock.cycle(level, at = from) } ?: return null
        val there = attempt { clock.cycle(level, at = to) } ?: return null
        return (there.index - here.index).toDouble() + there.phase.value - here.phase.value
    }

    /**
     * The instant [movedBy] cycles of [level] along the line from [from] (negative: earlier), kept inside the catalogue
     * (design/README.md ruling 7: time travel clamps).
     */
    fun instant(clock: Catalogue, level: Level, from: Instant, movedBy: Double): Instant {
        val here = if (movedBy.isFinite()) attempt { clock.cycle(level, at = from) } else null
        if (here == null) return clock.clamped(from)
        if (movedBy == 0.0) return from
        // The place counted from the start of the cycle `from` is in.
        val place = here.phase.value + movedBy
        val whole = floor(place)
        val steps = whole.toLong()
        if (steps < -here.index) return clock.first
        if (steps >= clock.cycleCount(level) - here.index) return clock.last
        val phase = Fraction(raw = ((place - whole) * phaseScale).coerceIn(0.0, phaseScale - 1).toLong().toInt())
        // A phase of the last (clipped) cycle beyond the closing instant has no instant.
        val moved = clock.instant(level, index = here.index + steps, atPhase = phase) ?: return clock.last
        return clock.clamped(moved)
    }
}
