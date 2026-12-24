package org.fractonica.clock.screens.nuclide

import org.fractonica.clock.model.NuclideFigure
import org.fractonica.clock.model.ShimCoreGaps
import org.fractonica.clock.model.readings.NuclideReading
import org.fractonica.clock.model.readings.NuclideSky
import org.fractonica.kit.Unit as ClockUnit

/** What TalkBack says on the NUCLIDE screen, in the words it draws. Fractonica only, in either mode. */
object NuclideSpeech {
    /** `Nuclide`: the figure's label. */
    val figureLabel: String get() = ClockUnit.Nuclide.name

    /** `ε 3 of 13, ζ 2 of 7, η 5 of 11, θ 4 of 9, ι 2 of 4, Filling`. */
    fun figure(reading: NuclideReading): String {
        if (reading.periods.isEmpty()) return ""
        return (reading.periods.map { "${it.letter} ${it.place}" } + NuclideRenderer.way(reading)).joinToString(", ")
    }

    const val periodHint = "Shows its phase on the glyph"

    /** What a tap on the figure does. */
    fun figureHint(figure: NuclideFigure): String =
        if (figure == NuclideFigure.Flower) "Shows the Earth's path seen from the Moon" else "Shows the flower"

    /** `The Earth from the Moon, cell 45, its path over the Nuclide`. */
    fun sky(sky: NuclideSky?): String {
        if (sky == null) return NuclideSkyRenderer.TITLE
        return "${NuclideSkyRenderer.TITLE}, cell ${NuclideSkyRenderer.cellText(sky.cell)}, its path over the Nuclide"
    }

    /** `Phase`: the glyph's label. */
    const val glyphLabel = "Phase"

    /** `ζ 7, 18 of 48, falling`. */
    fun glyph(reading: NuclideReading, period: Int): String {
        val line = reading.periods.getOrNull(period) ?: return ""
        val states = NuclideRenderer.glyphStates
        val index = reading.glyphState(period, states)
        val derivative = ShimCoreGaps.quinaryState(index, NuclideRenderer.GLYPH_STROKES).derivative
        val way = if (derivative > 0) "rising" else if (derivative < 0) "falling" else "turning"
        return "${line.letter} ${line.count}, ${index + 1} of $states, $way"
    }
}
