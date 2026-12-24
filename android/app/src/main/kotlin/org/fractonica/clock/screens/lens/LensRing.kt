package org.fractonica.clock.screens.lens

import androidx.compose.ui.geometry.Offset
import org.fractonica.clock.design.InstrumentMetrics
import org.fractonica.clock.drawing.GlyphRenderer
import org.fractonica.clock.drawing.Marks
import org.fractonica.clock.drawing.NestRenderer
import org.fractonica.clock.drawing.PI_F
import org.fractonica.clock.drawing.SealRenderer
import org.fractonica.clock.drawing.fullCircle
import org.fractonica.clock.drawing.path
import org.fractonica.clock.instrument.InstrumentGeometry
import org.fractonica.clock.model.readings.LensReading
import org.fractonica.clock.model.readings.RungReading
import org.fractonica.kit.Arc
import org.fractonica.kit.Quarter
import org.fractonica.look.Ink
import org.fractonica.look.LayoutClass
import org.fractonica.look.TextAnchor
import org.fractonica.look.Weight
import org.fractonica.look.earthText
import org.fractonica.look.engraved
import org.fractonica.look.letter
import org.fractonica.look.polar
import org.fractonica.look.text
import org.fractonica.look.value
import org.fractonica.look.width
import kotlin.math.max
import kotlin.math.min

/**
 * The lens's ring (DESIGN.md §7 "Lens", §6): the inspected rung's running cycle at R 54 with two nested levels, its beads, the point
 * of now and its two-stroke quinary glyph (48 states, in place of the pair of ternary glyphs), and around it the four thresholds,
 * each with the quinary state the cycle shows from there on and how far away it is.
 *
 * Only a rung the instrument can show has a live ring (levels 0...13, design/README.md ruling 9). A deeper rung gets its seal in the
 * same place, engraved: a static fact, nothing lit.
 */
object LensRing {
    // The live ring

    /**
     * Where the thresholds stand: where the first counter ring of the instrument would be, 1.37 R. A level of few children has arcs
     * that reach further out than that, so its ring ([geometry]) is drawn smaller to stay inside them.
     */
    internal fun tickRadius(layout: LensLayout): Float = layout.ringRadius * 1.37f

    internal fun geometry(ring: LensReading.Ring, layout: LensLayout): InstrumentGeometry {
        val focus = ring.instrument.focus
        val wanted = InstrumentGeometry(InstrumentMetrics.inspector(layout.ringCenter, layout.ringRadius), focus)
        val radius = layout.ringRadius * min(1f, tickRadius(layout) / wanted.firstRingRadius)
        return InstrumentGeometry(InstrumentMetrics.inspector(layout.ringCenter, radius), focus)
    }

    fun draw(ring: LensReading.Ring, layout: LensLayout, earth: Float, ink: Ink) {
        val palette = ink.palette
        val line = ink.theme.line
        val center = layout.ringCenter
        val scale = layout.ringScale
        val reading = ring.instrument
        val live = reading.live
        val geometry = geometry(ring, layout)
        val radius = geometry.metrics.radius

        // The carrier and the arcs nested on it.
        val carrier = Arc.fullCircle(center, radius)
        val phase = live?.cycle?.phase?.value?.toFloat() ?: 0f
        ink.stroke(carrier.path(phase, 1f), palette.etch2, line.engraving)
        ink.stroke(carrier.path(0f, phase), palette.lumenDim, line.carrierLit)
        val nest = NestRenderer.build(carrier, reading.focus, live?.nested, depth = 2)
        NestRenderer.paint(nest, heroWidth = line.heroPhone * if (layout.layout == LayoutClass.Desktop) 1.1f else 0.93f, ink = ink)

        // Beads: the children's sibling counter.
        for (bead in 0 until reading.beadCount) {
            val at = center.polar(radius, -PI_F / 2 + bead * 2 * PI_F / reading.beadCount)
            val lit = bead < reading.beadsLit
            ink.circle(at, 1.5f * scale, fill = if (lit) palette.bone else palette.void, stroke = if (lit) palette.bone else palette.etch3, width = 0.7f)
        }
        val point = nest.nowPoint
        if (live != null && point != null) Marks.nowPoint(point, 2.2f * scale, ink = ink)
        if (live != null) {
            // The design sets the pair at 3.5 pt per unit in a ring of 54; the quinary glyph stands as tall as the pair did, where it
            // stood.
            GlyphRenderer.drawQuinary(
                live.glyph.state, center = Offset(center.x, center.y + 1), unit = geometry.glyphUnit * 0.754f * GlyphRenderer.quinaryScale,
                color = palette.lumen, glow = ink.theme.glow.glyph * 0.85f, ink = ink)
        }
        for (row in ring.thresholds) drawThreshold(row, layout, earth, ink)
    }

    /**
     * One threshold: its tick, the quinary state from there on, its name and its distance from the moment shown (Earth mode adds when
     * it falls).
     */
    private fun drawThreshold(row: LensReading.ThresholdRow, layout: LensLayout, earth: Float, ink: Ink) {
        val palette = ink.palette
        val theme = ink.theme
        val center = layout.ringCenter
        val tickRadius = tickRadius(layout)
        val k = layout.ringScale
        val angle = Marks.angle(row.quarter)
        val color = if (row.isNext) palette.now else palette.ash
        ink.line(center.polar(tickRadius, angle), center.polar(tickRadius + 6 * k, angle), if (row.isNext) palette.now else palette.etch3, 1f)

        // End and node sit above and below the ring, with their words beside the glyph; peak and valley sit either side, with their
        // words under it. Earth mode hangs a third line under peak and valley: they move up a little to keep clear of the title block
        // (and no further, or their words would meet the ticks).
        val side = center.y - (8 + 4 * earth) * k
        val glyph = when (row.quarter) {
            Quarter.Peak -> Offset(center.x + tickRadius + 22 * k, side)
            Quarter.Valley -> Offset(center.x - tickRadius - 22 * k, side)
            Quarter.End -> Offset(center.x - 24 * k, center.y - tickRadius - 18 * k)
            Quarter.Node -> Offset(center.x - 24 * k, center.y + tickRadius + 22 * k)
        }
        // As tall as the two-stroke ternary glyph that stood there.
        GlyphRenderer.drawQuinary(row.glyph, center = glyph, unit = layout.thresholdGlyphUnit * GlyphRenderer.quinaryScale, color = color, ink = ink)

        val wordStyle = theme.engraved(layout.thresholdWordSize, color)
        val valueStyle = theme.value(layout.thresholdValueSize, Weight.REGULAR, digits = if (row.isNext) palette.bone else palette.ash)
        val earthStyle = theme.earthText(layout.thresholdValueSize - 1)
        val span = row.span.orEmpty()
        val translation = if (earth > 0) row.earth?.let(Ink::earth) else null
        val lineHeight = layout.thresholdValueSize + 2.5f

        if (row.quarter == Quarter.End || row.quarter == Quarter.Node) {
            val x = glyph.x + 14 * k
            val y = glyph.y - 2
            ink.text(row.quarter.name, Offset(x, y), wordStyle)
            ink.text(span, Offset(x, y + lineHeight), valueStyle)
            // Beside the span: the line below would run into the ring.
            if (translation != null) ink.text(translation, Offset(x + ink.width(span, valueStyle) + 8, y + lineHeight), earthStyle, opacity = earth)
        } else {
            // Centred under the glyph, but never off the edge of the design.
            val size = layout.layout.designSize
            val room = 2 * (min(glyph.x, size.width - glyph.x) - 6)
            val lines = translation?.let { whole -> if (ink.width(whole, earthStyle) > room + 12) onTwoLines(whole) else listOf(whole) }.orEmpty()
            val widest = max(
                max(ink.width(span, valueStyle), ink.width(row.quarter.name, wordStyle)), lines.maxOfOrNull { ink.width(it, earthStyle) } ?: 0f)
            val x = min(max(glyph.x, widest / 2 + 6), size.width - widest / 2 - 6)
            val y = glyph.y + 22 * k
            ink.text(row.quarter.name, Offset(x, y), wordStyle, TextAnchor.Middle)
            ink.text(span, Offset(x, y + lineHeight), valueStyle, TextAnchor.Middle)
            lines.forEachIndexed { index, line ->
                ink.text(line, Offset(x, y + (2 + index) * lineHeight - 1), earthStyle, TextAnchor.Middle, opacity = earth)
            }
        }
    }

    /**
     * A translation with a date in it (`31 DEC 23:33`) is wider than the room between the ring and the edge: keeping it on one line
     * would push it into the ring, so it is set on two. One that is a time alone stays whole.
     */
    internal fun onTwoLines(translation: String): List<String> {
        val cut = translation.lastIndexOf(' ')
        val head = translation.take(cut.coerceAtLeast(0))
        return if (head.any(Char::isDigit)) listOf(head, translation.substring(cut + 1)) else listOf(translation)
    }

    // A rung with no live ring

    /**
     * The seal of a rung the instrument cannot show, where the ring would be: engraved, and in the one red for the rung that is visible
     * light.
     */
    fun drawSeal(rung: RungReading, layout: LensLayout, ink: Ink) {
        val palette = ink.palette
        val theme = ink.theme
        val center = layout.ringCenter
        val extent = layout.ringRadius * 1.19f
        if (rung.isVisibleLight) {
            SealRenderer.draw(rung.level, center, extent, palette.hAlpha, width = 1.3f, glow = if (theme.glow.arc > 0) 0.7f else null, ink = ink)
        } else {
            SealRenderer.draw(rung.level, center, extent, palette.etch3, width = theme.line.heroToCome, ink = ink)
        }
        ink.text(
            "${rung.level.depth}", Offset(center.x, center.y + 5.5f * layout.ringScale),
            theme.letter(16 * layout.ringScale, if (rung.isVisibleLight) palette.bone else palette.ash, Weight.LIGHT), TextAnchor.Middle)
        ink.text(
            NOT_SHOWN, Offset(center.x, center.y + extent + 22 * layout.ringScale), theme.engraved(6.5f, palette.etch3), TextAnchor.Middle)
    }

    /** What is said of a rung the instrument cannot show. */
    internal const val NOT_SHOWN = "finer than the instrument reads"
}
