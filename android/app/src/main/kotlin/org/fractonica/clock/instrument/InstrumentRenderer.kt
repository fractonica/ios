package org.fractonica.clock.instrument

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import org.fractonica.clock.design.InstrumentMetrics
import org.fractonica.clock.drawing.CounterRingRenderer
import org.fractonica.clock.drawing.GlobeRenderer
import org.fractonica.clock.drawing.GlyphRenderer
import org.fractonica.clock.drawing.Marks
import org.fractonica.clock.drawing.NestRenderer
import org.fractonica.clock.drawing.PI_F
import org.fractonica.clock.drawing.fullCircle
import org.fractonica.clock.drawing.path
import org.fractonica.clock.model.readings.InstrumentReading
import org.fractonica.kit.Arc
import org.fractonica.kit.Quarter
import org.fractonica.kit.Sync
import org.fractonica.look.Ink
import org.fractonica.look.TextAnchor
import org.fractonica.look.earthText
import org.fractonica.look.polar
import org.fractonica.look.text
import org.fractonica.look.value

/**
 * Draws THE INSTRUMENT (DESIGN.md §5): the focused cycle as a ring of nested alternating arcs, its ancestors as counter
 * rings outside it (an orrery: one planet per ring), the Sun's ring, the inner bezel with its graduations and the four
 * thresholds, the alidade, the point of now, and at the centre the focus level's quinary phase glyph or the Earth
 * ([Centre]). NOW draws no orrery and no name at the centre ([InstrumentMetrics.showsOrrery],
 * [InstrumentMetrics.showsWords]).
 *
 * `draw` takes what the core said ([InstrumentReading]) and where things are ([InstrumentGeometry]), and draws. It works for
 * any focus level 0...13 and for the engraved, out-of-catalogue state (`reading.live == null`: nothing lit).
 */
object InstrumentRenderer {
    /** The in-between states of DESIGN.md §10. The default is a still picture. */
    data class Blend(
        /** The threshold that was next before the last crossing, and how far the light has moved to the new one. */
        val previousQuarter: Quarter? = null,
        val threshold: Float = 1f,
        /** How far the newest bead has turned from hollow to lit. */
        val bead: Float = 1f,
        /** Opacity of the Earth additions (0 pure ... 1 Earth). */
        val earth: Float = 0f,
    )

    /** What stands inside the bezel. */
    sealed interface Centre {
        /** The focus level's two-stroke quinary glyph. */
        data object Glyph : Centre

        /** The Earth seen from the Moon: the painted picture ([GlobeRenderer]), `null` where there is none. */
        class Earth(val image: Bitmap?) : Centre

        /** Nothing (the zoom draws the Earth once over both levels). */
        data object Nothing : Centre
    }

    private val settled = Blend()

    fun draw(
        reading: InstrumentReading, geometry: InstrumentGeometry, earth: EarthLayer? = null, blend: Blend = settled, centre: Centre = Centre.Glyph,
        ink: Ink,
    ) {
        val metrics = geometry.metrics
        if (metrics.showsOrrery) drawOrrery(reading, geometry, earth, blend, ink)
        val nest = drawHero(reading, geometry, ink)
        drawBeads(reading, geometry, blend, ink)
        drawBezel(reading, geometry, blend, ink)
        reading.live?.let { live ->
            if (metrics.showsOrrery) {
                // The alidade: one hairline through now, from the bezel to just beyond the outermost ring. It is the hand.
                val angle = angle(live.cycle.phase.value)
                ink.line(
                    metrics.center.polar(geometry.bezelRadius, angle), metrics.center.polar(geometry.outerRadius + 5, angle), ink.palette.bone,
                    ink.theme.line.hairline, opacity = 0.42f)
            }
            nest.nowPoint?.let { Marks.nowPoint(it, metrics.nowPointRadius, ink = ink) }
        }
        drawCentre(reading, geometry, centre, ink)
    }

    /** Where a phase stands on a ring that starts at 12 o'clock. */
    private fun angle(phase: Double): Float = -PI_F / 2 + phase.toFloat() * 2 * PI_F

    // The orrery

    /** The counter rings of the ancestors and the Sun's ring. */
    private fun drawOrrery(reading: InstrumentReading, geometry: InstrumentGeometry, earth: EarthLayer?, blend: Blend, ink: Ink) {
        val metrics = geometry.metrics
        for (counter in reading.counters) {
            val radius = geometry.ringRadii[counter.level.index] ?: continue
            CounterRingRenderer.draw(
                metrics.center, radius, slots = counter.slots, currentSlot = counter.live?.child?.local,
                slotFill = counter.live?.child?.phase?.value ?: 0.0, planetPhase = counter.live?.cycle?.phase?.value ?: 0.0,
                letter = if (metrics.showsWords) counter.level.name else null,
                style = CounterRingRenderer.style(counter.isMajor, metrics, ink.theme), ink = ink,
            )
        }
        if (!reading.showsSunRing) return
        val radius = geometry.sunRadius ?: return
        val sun = reading.live?.sun
        CounterRingRenderer.draw(
            metrics.center, radius, slots = sun?.slots ?: Sync.helions, currentSlot = sun?.currentSlot, slotFill = sun?.slotFill ?: 0.0,
            planetPhase = sun?.sync?.phase?.value ?: 0.0, groupStarts = sun?.pentadStarts.orEmpty(), letter = null,
            style = CounterRingRenderer.sunStyle(metrics, ink.theme), ink = ink,
        )
        if (earth != null && blend.earth > 0) drawEarthDays(earth.sunTicks, radius, metrics, blend.earth, ink)
    }

    /** Earth mode: the civil days of this sync, hung on the Sun's ring. */
    private fun drawEarthDays(ticks: List<EarthLayer.SunTick>, radius: Float, metrics: InstrumentMetrics, opacity: Float, ink: Ink) {
        val large = metrics.isLarge
        val center = metrics.center
        val base = radius + 2.2f
        val hours = Path()
        val days = Path()
        for (tick in ticks) {
            val length = when (tick.kind) {
                EarthLayer.SunTick.Kind.Midnight -> if (large) 9f else 6.5f
                EarthLayer.SunTick.Kind.SixHours -> if (large) 5f else 3.6f
                EarthLayer.SunTick.Kind.Hour -> if (large) 2.6f else 1.8f
            }
            (if (tick.kind == EarthLayer.SunTick.Kind.Midnight) days else hours).tick(center, base, base + length, angle(tick.fraction))
        }
        ink.stroke(hours, ink.palette.etch3, 0.7f, opacity)
        ink.stroke(days, ink.palette.earth, 1f, opacity)
        for (tick in ticks) {
            val label = tick.label ?: continue
            val at = center.polar(base + if (large) 7 else 5, angle(tick.fraction) + (if (large) 9f else 7.5f) / radius)
            ink.text(
                label, Offset(at.x, at.y + 2.4f), ink.theme.earthText(if (large) 9f else 7f), TextAnchor.Middle, knockout = 3f, opacity = opacity)
        }
    }

    private fun Path.tick(center: Offset, from: Float, to: Float, angle: Float) {
        center.polar(from, angle).let { moveTo(it.x, it.y) }
        center.polar(to, angle).let { lineTo(it.x, it.y) }
    }

    // The hero ring

    /** The carrier and the nested arcs on it. Returns the nest for the point of now. */
    private fun drawHero(reading: InstrumentReading, geometry: InstrumentGeometry, ink: Ink): NestRenderer.Nest {
        val palette = ink.palette
        val line = ink.theme.line
        val metrics = geometry.metrics
        val carrier = Arc.fullCircle(metrics.center, geometry.heroRadius)
        val phase = (reading.live?.cycle?.phase?.value ?: 0.0).toFloat()
        // The cycle itself: its elapsed part in resting light.
        ink.stroke(carrier.path(phase, 1f), palette.etch2, line.engraving)
        ink.stroke(carrier.path(0f, phase), palette.lumenDim, line.carrierLit)
        val nest = NestRenderer.build(carrier, reading.focus, reading.live?.nested, metrics.nestDepth)
        NestRenderer.paint(nest, if (metrics.isLarge) line.heroDesktop else line.heroPhone, ink)
        return nest
    }

    /** One bead on the carrier at the start of each whole child cycle, lit through the current one: the children's sibling counter. */
    private fun drawBeads(reading: InstrumentReading, geometry: InstrumentGeometry, blend: Blend, ink: Ink) {
        val palette = ink.palette
        val metrics = geometry.metrics
        val count = reading.beadCount
        for (bead in 0 until count) {
            val at = metrics.center.polar(geometry.heroRadius, angle(bead / count.toDouble()))
            val lit = when {
                bead < reading.beadsLit - 1 -> 1f
                bead == reading.beadsLit - 1 -> blend.bead
                else -> 0f
            }
            if (lit < 1) ink.circle(at, metrics.beadRadius, fill = palette.void, stroke = palette.etch3, width = 0.8f)
            if (lit > 0) ink.circle(at, metrics.beadRadius, fill = palette.bone, stroke = palette.bone, width = 0.8f, opacity = lit)
        }
    }

    // The inner bezel

    /**
     * The bezel circle, its graduations (one per grandchild cycle, a long one per child cycle), and the ticks of the four
     * thresholds, the next one lit. The thresholds carry no words; the countdowns under the instrument name them.
     */
    private fun drawBezel(reading: InstrumentReading, geometry: InstrumentGeometry, blend: Blend, ink: Ink) {
        val metrics = geometry.metrics
        val palette = ink.palette
        val center = metrics.center
        val bezel = geometry.bezelRadius
        ink.circle(center, bezel, stroke = palette.etch2, width = ink.theme.line.engraving)

        val count = reading.graduationCount
        if (count in 1..400) {
            val lit = Path()
            val unlit = Path()
            val litThrough = reading.live?.graduationsLit ?: -1
            for (index in 0 until count) {
                val length = if (index % reading.graduationsPerBead == 0) metrics.longGraduationLength else metrics.graduationLength
                (if (index <= litThrough) lit else unlit).tick(center, bezel, bezel + length, angle(index / count.toDouble()))
            }
            ink.stroke(unlit, palette.etch3, 0.8f)
            ink.stroke(lit, palette.lumenMid, 0.9f)
        }

        // Thresholds: end at 12, peak at 3, node at 6, valley at 9 o'clock.
        val next = reading.live?.cycle?.quarter
        for (quarter in Quarter.entries) {
            // How lit this tick is: 1 for the next threshold, fading from the previous one during a crossing.
            val light = when (quarter) {
                next -> blend.threshold
                blend.previousQuarter -> 1 - blend.threshold
                else -> 0f
            }
            val angle = Marks.angle(quarter)
            val from = center.polar(bezel - metrics.thresholdTickLength, angle)
            val to = center.polar(bezel, angle)
            ink.line(from, to, palette.etch3, 0.9f, opacity = 1 - light)
            ink.line(from, to, palette.now, 1.3f, opacity = light)
        }
    }

    // The centre

    /**
     * The Earth or the focused level's two-stroke quinary glyph (48 states), and with the words the cycle's own name above it
     * (the glyph or the Earth then as tall as the pair of ternary glyphs was and where its row was; without, the Earth fills
     * the bezel).
     */
    private fun drawCentre(reading: InstrumentReading, geometry: InstrumentGeometry, centre: Centre, ink: Ink) {
        val metrics = geometry.metrics
        // The pair's unit (DESIGN.md §6: 8.8 on the phone); the name keeps its place above it.
        val unit = geometry.glyphUnit
        when (centre) {
            Centre.Glyph -> reading.live?.glyph?.let {
                GlyphRenderer.drawQuinary(
                    it.state, center = geometry.centrePoint, unit = unit * GlyphRenderer.quinaryScale, color = ink.palette.lumen,
                    glow = ink.theme.glow.glyph, snap = true, ink = ink)
            }
            // The engraved instrument (outside the catalogue) shows no Earth.
            is Centre.Earth -> if (centre.image != null && reading.live != null) {
                GlobeRenderer.draw(centre.image, geometry.centrePoint, geometry.earthRadius, ink = ink)
            }
            Centre.Nothing -> Unit
        }
        if (metrics.showsWords) {
            ink.text(
                reading.title, Offset(metrics.center.x, metrics.center.y - unit * 5.05f), ink.theme.value(metrics.titleSize), TextAnchor.Middle)
        }
    }
}
