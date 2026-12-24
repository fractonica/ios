package org.fractonica.clock.model.readings

import org.fractonica.clock.model.ShimCoreGaps
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Cycle
import org.fractonica.kit.Fraction
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.kit.attempt
import org.fractonica.kit.Unit as ClockUnit

/**
 * What the NUCLIDE screen shows at the moment shown: where the Nuclide's flower stands (web/lab/nuclide-phase, the owner's of
 * 2026-12-07) and the five periods the reading under it lists, each with its phase.
 *
 * The counts are the core's own cycles at the moment: the 13 stops (the Nuclides of a Delta, SPEC 3.0.0) and the running one, the ζ
 * step, the Helion (the region of the fan), the Preons completed in the Helion (the bin, the date's ι) and how far the running Preon
 * has got. The anchor, filling or clearing and the running bin are the shim's ([ShimCoreGaps]), until the core has the figure.
 */
data class NuclideReading(
    /** The stops round the flower (the Nuclides of the Delta) and the one the running Nuclide is at, from 0. */
    val stops: Int,
    val stop: Int,
    /** The stop the fan is drawn from. */
    val anchor: Int,
    /** The ζ of the Nuclide (from 0) and how many it has. */
    val step: Int,
    val steps: Int,
    /** The Helion of the ζ (from 0): the fan's running region, and how many. */
    val region: Int,
    val regions: Int,
    /** The Preons completed in the Helion (the date's ι): the running region's bins so far, and how many the region has. */
    val bin: Int,
    val bins: Int,
    /** How far the running Preon has got, 0..<1. */
    val fraction: Double,
    /** Whether the fan is being cleared (else filled). */
    val clearing: Boolean,
    /** ε ζ η θ ι, from the coarsest. */
    val periods: List<Period>,
) {
    /**
     * One line of the reading: a unit, which of its siblings is running, and how far the cycle they make up has run (the phase the glyph
     * shows when the line is picked).
     */
    data class Period(
        /** `ζ`: the letter of the unit counted. */
        val letter: String,
        /** `Zeta`: its word, for the screen reader. */
        val word: String,
        /** `2 of 7`. */
        val place: String,
        /** How many there are: 13, 7, 11, 9, 4. */
        val count: Int,
        /** How far the cycle they make up has run, 0..<1: the Delta, the Nuclide, the ζ, the Helion, the θ. */
        val phase: Double,
    )

    /** The bin that is changing; the bins before it are lit. */
    val runningBin: Int get() = ShimCoreGaps.runningBin(bin, of = bins, clearing = clearing)

    /** How lit the running bin is, 0...1: it grows as it fills, fades as it clears. */
    val runningLevel: Double get() = if (clearing) 1 - fraction else fraction

    /**
     * The regions lit whole: those the sweep has passed when filling, those it has not reached when clearing (counted from the anchor).
     */
    val wholeRegions: IntRange get() = if (clearing) minOf(region + 1, regions) until regions else 0 until region

    /** The glyph state (of [states]) that shows the phase of period [period]. */
    fun glyphState(period: Int, states: Int): Int = periods.getOrNull(period)?.let { ShimCoreGaps.glyphState(it.phase, states) } ?: 0

    companion object {
        /** The lines of the reading: ε ζ η θ ι. */
        const val periodCount = 5

        val empty = NuclideReading(
            stops = 0, stop = 0, anchor = 0, step = 0, steps = 0, region = 0, regions = 0, bin = 0, bins = 0, fraction = 0.0,
            clearing = false, periods = emptyList(),
        )

        fun read(clock: Catalogue, at: Instant): NuclideReading = attempt { readFlower(clock, clock.clamped(at)) } ?: empty

        private fun readFlower(clock: Catalogue, at: Instant): NuclideReading {
            val delta = clock.cycle(Level.delta, at = at)
            val nuclide = clock.cycle(Level.nuclide, at = at)
            val zeta = clock.cycle(Level.nuclide.child!!, at = at)
            val helion = clock.cycle(Level.helion, at = at)
            val theta = clock.cycle(Level.helion.child!!, at = at)
            val preon = clock.cycle(Level.preon, at = at)
            return NuclideReading(
                stops = nuclide.siblings,
                stop = nuclide.local,
                anchor = ShimCoreGaps.anchorStop(stop = nuclide.local, step = zeta.local, of = nuclide.siblings),
                step = zeta.local,
                steps = zeta.siblings,
                region = helion.local,
                regions = helion.siblings,
                bin = clock.date(at = at).iota,
                bins = ClockUnit.Helion.parts,
                fraction = preon.phase.value,
                clearing = ShimCoreGaps.isClearing(step = zeta.local),
                periods = listOf(
                    period(nuclide, delta.phase),
                    period(zeta, nuclide.phase),
                    period(helion, zeta.phase),
                    period(theta, helion.phase),
                    period(preon, theta.phase),
                ),
            )
        }

        private fun period(counted: Cycle, phase: Fraction) =
            Period(counted.level.name, counted.level.word, counted.placeText, counted.siblings, phase.value)
    }
}
