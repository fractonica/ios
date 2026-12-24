package org.fractonica.clock.screens.nuclide

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import org.fractonica.clock.drawing.PlateView
import org.fractonica.clock.drawing.rememberGlobe
import org.fractonica.clock.instrument.onScrollWheelStep
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.CentreEarth
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.clock.model.NuclideFigure
import org.fractonica.clock.model.readings.NuclideReading
import org.fractonica.clock.model.readings.NuclideSky
import org.fractonica.kit.MoonView
import org.fractonica.kit.attempt
import org.fractonica.look.LocalDesignSpace
import org.fractonica.look.Motion
import org.fractonica.look.MotionCanvas
import org.fractonica.look.adjustable
import org.fractonica.look.designFrame
import org.fractonica.look.pressed
import org.fractonica.look.spoken
import kotlin.math.roundToInt

/**
 * NUCLIDE: the phase of a Nuclide on its flower (web/lab/nuclide-phase, the owner's of 2026-12-07 and 2026-12-08), at the moment shown:
 * now, or wherever time travel has taken the app.
 *
 * - **State**: the period whose phase the glyph shows, `model.nuclidePeriod` (0 ε … 4 ι), and what the figure shows,
 *   `model.nuclideFigure`: the flower or the Earth's path through the Moon's frame (the owner, 2026-12-15).
 * - **Gestures**: tap a line of the reading to pick its period; tap the figure to turn to the other one. ← → ↑ ↓ and the scroll wheel
 *   step through the periods.
 * - **Drawing**: [NuclideRenderer] (the path: [NuclideSkyRenderer]), placed by [NuclideGeometry]; the two figures cross-fade.
 * - **Redraw**: with the moment shown; the running bin moves within a Preon (about eight minutes), so the app's usual pace is ample.
 */
@Composable
fun NuclideScreen() {
    val model = LocalAppModel.current
    val space = LocalDesignSpace.current
    val geometry = NuclideGeometry.standard(space.layout)
    val read = remember(model) { derivedStateOf(referentialEqualityPolicy()) { NuclideReading.read(model.clock, model.instant) } }
    val reading by read
    // 309 of the core's librations: read only while something of the path is on screen.
    val sky by remember(model) { derivedStateOf(referentialEqualityPolicy()) { NuclideSky.read(model.clock, model.instant) } }
    // The Earth's size in the frame, in half pixels: it changes a few times in a Nuclide, not with every tick. The picture is made while
    // the flower still stands, so the cross-fade has both.
    val pixels = 2 * space.scale * LocalDensity.current.density
    val earthRadius by remember(model, geometry, pixels) {
        derivedStateOf {
            val degrees = attempt { MoonView(at = model.clock.clamped(model.instant)).angularRadius } ?: 0f
            (geometry.skyLength(degrees) * pixels).roundToInt() / pixels
        }
    }
    val earth by rememberGlobe(model.clock, CentreEarth.Whole, earthRadius, ahead = false) { model.clock.clamped(model.instant) }

    Box(Modifier.fillMaxSize().onScrollWheelStep(model::step)) {
        PlateView(geometry.center, firstRadius = geometry.ring + geometry.numeralDistance + 22)
        MotionCanvas(if (model.nuclideFigure == NuclideFigure.Earth) 1f else 0f, Motion.Screen) { mix ->
            NuclideRenderer.draw(reading, model.nuclidePeriod, geometry, mix, if (mix > 0) sky else null, earth, ink = this)
        }

        val figure = model.nuclideFigure
        Box(
            Modifier.designFrame(geometry.flowerFrame).pressed(null, action = model::toggleNuclideFigure)
                .spoken(NuclideSpeech.figureLabel, "nuclide.figure", NuclideSpeech.figureHint(figure), model::toggleNuclideFigure) {
                    if (figure == NuclideFigure.Earth) NuclideSpeech.sky(sky) else NuclideSpeech.figure(reading)
                })

        val words by remember(read) { derivedStateOf { reading.periods.map { it.word } } }
        words.forEachIndexed { index, word ->
            val pick = { model.nuclidePeriod = index }
            Box(
                Modifier.designFrame(geometry.rowFrame(index)).pressed(null, action = pick)
                    .spoken(word, "nuclide.period.$index", NuclideSpeech.periodHint, pick) { reading.periods.getOrNull(index)?.place.orEmpty() }
                    .semantics { selected = index == model.nuclidePeriod })
        }
        SpokenGlyph(model, geometry) { reading }
    }
}

/** The phase glyph: what it shows changes a few times an hour, and only this element is made again for it. */
@Composable
private fun SpokenGlyph(model: AppModel, geometry: NuclideGeometry, reading: () -> NuclideReading) {
    val said by remember(model) { derivedStateOf { NuclideSpeech.glyph(reading(), model.nuclidePeriod) } }
    Box(Modifier.designFrame(geometry.glyphFrame).adjustable(NuclideSpeech.glyphLabel, said, "nuclide.phase", model::step))
}
