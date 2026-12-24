package org.fractonica.clock.model.readings

import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.kit.Libration
import org.fractonica.kit.MoonCell
import org.fractonica.kit.MoonView
import org.fractonica.kit.attempt
import kotlin.math.floor
import org.fractonica.kit.Unit as ClockUnit

/**
 * The NUCLIDE screen's second figure (the owner, 2026-12-15: "Earth trajectory view inside 8x8 grid, with current grid highlighted"):
 * the Earth's path through the Moon's frame over the running Nuclide (SPEC §19.1), where it is now and the cell it is in.
 *
 * Everything is the core's: the librations from the Nuclide's start to its end, four a Helion (`frc_moon_path`; fractonica.h gives a
 * Nuclide 308 steps, a tick every 4 and a long one every 44, a ζ, as `frc_raster_frame` draws it), the view at the moment shown
 * (`frc_moon_view`: the point, the cell, the Earth's size) and how far the Nuclide has run (its phase). The path is evenly spaced in
 * time, so point `k` of a ζ's [pointsPerStep] starts its Helions and the elapsed part ends at [elapsed] of the way. No Earth unit: drawn
 * in either mode.
 */
data class NuclideSky(
    /** The Nuclide's path, its start first: [pointsPerHelion] × its Helions steps (309 points for 77 Helions). */
    val path: List<Libration>,
    /** Points a Helion and a ζ (4, 44): where the ticks go. */
    val pointsPerHelion: Int,
    val pointsPerStep: Int,
    /** How far the Nuclide has run, 0..<1 (the core's phase). */
    val elapsed: Double,
    /** Where the Earth is at the moment shown, and its cell. */
    val now: Libration,
    val cell: MoonCell,
    /** The Earth's angular radius from the Moon, degrees. */
    val angularRadius: Float,
) {
    /** The last point of the path already passed: the elapsed part is the path up to it, then the Earth where it is now. */
    val lastPassed: Int
        get() = if (path.size > 1) floor(elapsed * (path.size - 1)).toInt().coerceIn(0, path.size - 1) else 0

    companion object {
        /** Points of the path a Helion. */
        const val pointsPerHelion = 4

        /** The path at the moment shown, or `null` outside the catalogue and where the core's model has no view. */
        fun read(clock: Catalogue, at: Instant): NuclideSky? = attempt {
            val shown = clock.clamped(at)
            val nuclide = clock.cycle(Level.nuclide, at = shown)
            val view = MoonView(at = shown)
            NuclideSky(
                // The Nuclide's Helions (77), and a ζ's (11): the core's counts.
                path = MoonView.path(from = nuclide.start, to = nuclide.end, steps = pointsPerHelion * ClockUnit.Nuclide.parts),
                pointsPerHelion = pointsPerHelion,
                pointsPerStep = pointsPerHelion * clock.cycle(Level.helion, at = shown).siblings,
                elapsed = nuclide.phase.value,
                now = view.point,
                cell = view.point.cell,
                angularRadius = view.angularRadius,
            )
        }
    }
}
