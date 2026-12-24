package org.fractonica.clock.instrument

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import org.fractonica.clock.design.InstrumentMetrics
import org.fractonica.clock.drawing.GlobeRenderer
import org.fractonica.clock.drawing.PI_F
import org.fractonica.clock.drawing.rememberGlobe
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.DisplayMode
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.clock.model.readings.InstrumentReading
import org.fractonica.clock.model.readings.NowReading
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.look.DesignCanvas
import org.fractonica.look.Ink
import org.fractonica.look.LocalDesignSpace
import org.fractonica.look.LocalReduceMotion
import org.fractonica.look.Motion
import org.fractonica.look.designFrame
import org.fractonica.look.polar
import org.fractonica.look.spoken
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt

/** How far outside the Earth's disc a tap still turns it, in design points. */
private const val EARTH_TAP_SLACK = 4f

/**
 * The hero: the instrument for the model's focus at the model's instant, with its motion, its gestures and its
 * accessibility elements.
 *
 *     InstrumentView(InstrumentMetrics.standard(space.layout))
 *
 * - **Drawing**: [InstrumentRenderer], on a canvas that reads the moment itself: a tick composes nothing.
 * - **Centre**: the Earth seen from the Moon ([GlobeRenderer]), whole or one half beside its mirror image
 *   ([AppModel.centreEarth]).
 * - **Motion** (DESIGN.md §10): the zoom between focus levels, and the cross-fades of the threshold ticks and the beads, see
 *   [InstrumentMotion].
 * - **Gestures** (§8): pinch or two-finger rotate to change the scale, tap the Earth to show its next view, tap the rest of
 *   the instrument to open the lens on the focus (with the orrery, which NOW does not draw: the rest of the centre, and a
 *   counter ring focuses its level).
 * - **Accessibility**: the hero ring and the Earth are one element each (with the orrery, each counter ring and the Sun's
 *   ring too), described with their reading in the current mode.
 */
@Composable
fun InstrumentView(metrics: InstrumentMetrics) {
    val model = LocalAppModel.current
    val clock = model.clock
    val focus = model.focus
    val reduceMotion = LocalReduceMotion.current
    val reading by remember(metrics) {
        derivedStateOf(referentialEqualityPolicy()) { InstrumentReading.read(clock, model.instant, model.focus, metrics.nestDepth) }
    }
    val geometry = remember(metrics, focus) { InstrumentGeometry(metrics, focus) }
    // The Earth at the centre, made once a Flavon.
    val globe by rememberGlobe(clock, model.centreEarth, geometry.earthRadius, ahead = model.isAtNow && !model.isTimeFrozen) { model.instant }

    val motion = remember { InstrumentMotion(focus) }
    val earth by animateFloatAsState(if (model.mode == DisplayMode.Earth) 1f else 0f, Motion.Mode.spec(reduceMotion), label = "earth")
    LaunchedEffect(focus) { motion.zoom.animateTo(focus.index.toFloat(), Motion.Zoom.spec(reduceMotion)) }
    LaunchedEffect(metrics, reduceMotion) {
        var shown = InstrumentSteps(reading)
        snapshotFlow { InstrumentSteps(reading) }.collect { steps ->
            if (steps != shown) motion.step(shown, steps, reduceMotion, this)
            shown = steps
        }
    }

    DesignCanvas {
        val place = motion.zoom.value
        val low = floor(place).toInt()
        val part = place - low
        val settled = Level.of(place.roundToInt()) ?: focus
        if (part in 0.002f..0.998f && Level.of(low) != null) {
            // Between two levels: the coarser one swells past 1.37 R to become the innermost counter ring of the finer one.
            drawZoom(clock, model.instant, low, part, metrics, if (reading.live == null) null else globe)
        } else if (settled != focus) {
            // The focus has changed and the zoom towards it begins with the next frame.
            drawStill(InstrumentReading.read(clock, model.instant, settled, metrics.nestDepth), InstrumentGeometry(metrics, settled), globe)
        } else {
            // Settled on one level: the still instrument with its cross-fades.
            val previous = motion.previous?.takeIf { it.focus == focus }
            val blend = InstrumentRenderer.Blend(
                previousQuarter = previous?.quarter, threshold = if (previous == null) 1f else motion.threshold.value,
                bead = if (previous == null) 1f else motion.bead.value, earth = earth)
            // Earth mode's marks hang on the Sun's ring, which only the orrery has.
            val days = if (earth > 0 && metrics.showsOrrery) EarthLayer.read(reading, clock, model.timeZone) else null
            InstrumentRenderer.draw(reading, geometry, days, blend, InstrumentRenderer.Centre.Earth(globe), ink = this)
        }
    }
    TouchLayer(model, metrics, geometry)
    SpokenRings(model, metrics, geometry) { reading }
}

private fun Ink.drawStill(reading: InstrumentReading, geometry: InstrumentGeometry, globe: Bitmap?) =
    InstrumentRenderer.draw(reading, geometry, centre = InstrumentRenderer.Centre.Earth(globe), ink = this)

/**
 * The instrument between two focus levels: both drawn, scaled about the centre so that the coarser one's hero ring and the
 * finer one's first counter ring coincide, and cross-faded. The Earth is not a level's: it stays, drawn once over both, its
 * size and place passing from the one's to the other's.
 */
private fun Ink.drawZoom(clock: Catalogue, instant: Instant, low: Int, part: Float, metrics: InstrumentMetrics, globe: Bitmap?) {
    val ratio = metrics.firstRingRadius / metrics.radius
    var weight = 0f
    var y = 0f
    var radius = 0f
    for ((index, opacity, exponent) in listOf(Triple(low, 1 - part, part), Triple(low + 1, part, part - 1))) {
        val level = Level.of(index) ?: continue
        val geometry = InstrumentGeometry(metrics, level)
        weight += opacity
        y += geometry.centrePoint.y * opacity
        radius += geometry.earthRadius * opacity
        layer(opacity, ratio.pow(exponent), metrics.center) {
            InstrumentRenderer.draw(
                InstrumentReading.read(clock, instant, level, metrics.nestDepth), geometry, centre = InstrumentRenderer.Centre.Nothing, ink = this)
        }
    }
    if (globe != null && weight > 0) GlobeRenderer.draw(globe, Offset(metrics.center.x, y / weight), radius / weight, ink = this)
}

/** One clear disc over the instrument that takes the taps, the pinch and the rotation. */
@Composable
private fun TouchLayer(model: AppModel, metrics: InstrumentMetrics, geometry: InstrumentGeometry) {
    val scale = LocalDesignSpace.current.scale
    val reach = geometry.outerRadius + 8
    val current by rememberUpdatedState(geometry)
    Box(
        Modifier.designFrame(metrics.center, reach).clip(CircleShape)
            .pointerInput(model, metrics, scale) {
                detectTapGestures { place ->
                    val shape = current
                    // From the middle of the disc, in design points.
                    val from = Offset(place.x - size.width / 2f, place.y - size.height / 2f) / (scale * density)
                    val point = metrics.center + from
                    val radius = from.getDistance()
                    if (model.isInCatalogue && (point - shape.centrePoint).getDistance() <= shape.earthRadius + EARTH_TAP_SLACK) {
                        model.showNextCentreEarth()
                    } else if (radius < shape.bezelRadius || !metrics.showsOrrery) {
                        model.openLens()
                    } else {
                        shape.ring(radius)?.let(model::setFocus)
                    }
                }
            }
            .pointerInput(model, metrics) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    /** The focus when the second finger came down. */
                    var base: Level? = null
                    val fingers = TwoFingerSteps()
                    var magnification = 1f
                    var degrees = 0f
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.count { it.pressed } >= 2) {
                            val from = base ?: model.focus.also { base = it }
                            magnification *= event.calculateZoom()
                            degrees += event.calculateRotation()
                            // One level per factor of 1.37: the ratio between the hero ring and the first counter ring.
                            fingers.pinch(magnification, metrics.firstRingRadius / metrics.radius)
                            // The limb turns with the fingers: one letter per step.
                            fingers.twist(degrees, metrics.limbStepDegrees)
                            model.setFocus(Level.of(from.index + fingers.steps) ?: if (fingers.steps > 0) Level.all.last() else Level.alpha)
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
    )
}

/**
 * One element per ring, placed where the ring's planet (or the hero's centre) is. Pure mode passes no zone, so nothing
 * Earthly is spoken.
 */
@Composable
private fun SpokenRings(model: AppModel, metrics: InstrumentMetrics, geometry: InstrumentGeometry, reading: () -> InstrumentReading) {
    val zone = if (model.mode == DisplayMode.Earth) model.timeZone else null
    fun now() = NowReading.read(model.clock, model.instant, model.focus)
    fun outOfCatalogue() = if (reading().live == null) now().outOfCatalogue else ""
    // Its name follows the focus alone.
    val name = remember(model.focus) { InstrumentSpeech.heroLabel(reading()) }
    Box(
        Modifier.designFrame(metrics.center, if (metrics.showsOrrery) geometry.bezelRadius else geometry.outerRadius)
            .spoken(name, hint = "Opens the lens", action = { model.openLens() }) { InstrumentSpeech.heroValue(reading(), outOfCatalogue(), zone) })
    if (metrics.showsOrrery) SpokenOrrery(model, metrics, geometry, reading(), if (reading().showsSunRing) now() else null, outOfCatalogue())
    if (model.isInCatalogue) {
        Box(
            Modifier.designFrame(geometry.centrePoint, geometry.earthRadius)
                .spoken("The Earth from the Moon", "now.earth", "Shows the next view", model::showNextCentreEarth) { model.centreEarth.spoken })
    }
}

@Composable
private fun SpokenOrrery(
    model: AppModel, metrics: InstrumentMetrics, geometry: InstrumentGeometry, reading: InstrumentReading, now: NowReading?, outOfCatalogue: String,
) {
    /** Where a ring's planet is (12 o'clock when the ring is engraved). */
    fun planet(phase: Double?, radius: Float?) =
        metrics.center.polar(radius ?: metrics.firstRingRadius, -PI_F / 2 + (phase ?: 0.0).toFloat() * 2 * PI_F)
    for (counter in reading.counters) {
        Box(
            Modifier.designFrame(planet(counter.live?.cycle?.phase?.value, geometry.ringRadii[counter.level.index]), 14f)
                .spoken(InstrumentSpeech.counterLabel(counter), action = { model.setFocus(counter.level) }) {
                    InstrumentSpeech.counterValue(counter, outOfCatalogue)
                })
    }
    if (now != null) {
        val zone = if (model.mode == DisplayMode.Earth) model.timeZone else null
        Box(
            Modifier.designFrame(planet(reading.live?.sun?.sync?.phase?.value, geometry.sunRadius), 14f)
                .spoken(InstrumentSpeech.SUN_LABEL) { InstrumentSpeech.sunValue(now, zone) })
    }
}
