package org.fractonica.clock.screens.nuclide

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import org.fractonica.clock.drawing.ClockMark
import org.fractonica.clock.drawing.placed
import org.fractonica.clock.model.Screen
import org.fractonica.clock.model.ShimCoreGaps
import org.fractonica.clock.model.readings.NuclideReading
import org.fractonica.clock.model.readings.NuclideSky
import org.fractonica.kit.Level
import org.fractonica.look.Ink
import org.fractonica.look.LayoutClass
import org.fractonica.look.TextAnchor
import org.fractonica.look.engraved
import org.fractonica.look.letter
import org.fractonica.look.text
import org.fractonica.look.value
import kotlin.math.max
import org.fractonica.kit.Unit as ClockUnit

/**
 * Draws the NUCLIDE screen (web/lab/nuclide-phase, the owner's look of 2026-12-07 and 2026-12-08): the title; the flower turned to its
 * anchor, its engraving, the regions lit whole, the lit bins of the running region and the running bin, which grows as it fills and
 * fades as it clears; the 13 stops round it (the Nuclides done, the running one, those to come), the anchor's bead and stem, the
 * stops' numerals as two-stroke quinary glyphs 0 to 12; the reading; and the 48-state phase glyph of the period picked. In place of
 * the flower and its stops the screen's other figure, the Earth's path through the Moon's frame ([NuclideSkyRenderer]), the two
 * cross-faded.
 *
 * Fractonica only, in either mode: there is no Earth text on this screen.
 */
object NuclideRenderer {
    /** The flower of a Delta (a petal per Nuclide: the core's 13 siblings of a Nuclide, SPEC 3.0.0), its bins worked out once. */
    val flower: NuclideFlower by lazy { NuclideFlower(petals = Level.nuclide.siblings, bins = ClockUnit.Helion.parts) }

    /** The states of the phase glyph: 48 (two strokes). */
    const val GLYPH_STROKES = 2
    val glyphStates: Int by lazy { ShimCoreGaps.quinaryStateCount(GLYPH_STROKES) }

    /**
     * @param figure 0 the flower, 1 the Earth's path, and in between while the two cross-fade.
     * @param sky the path, and `earth` the Earth's picture: neither is needed while the flower stands alone.
     */
    fun draw(
        reading: NuclideReading, period: Int, geometry: NuclideGeometry, figure: Float = 0f, sky: NuclideSky? = null, earth: Bitmap? = null,
        ink: Ink,
    ) {
        drawTitle(reading, figure, sky, geometry, ink)
        if (reading.stops <= 0) return
        ink.layer(1 - figure) { drawFigure(reading, geometry, ink = this) }
        ink.layer(figure) { NuclideSkyRenderer.draw(sky, earth, geometry, ink = this) }
        drawReading(reading, period, geometry, ink)
        drawPhaseGlyph(reading, period, geometry, ink)
    }

    /** The flower and its stops alone (the screen saver shows nothing else). */
    fun drawFigure(reading: NuclideReading, geometry: NuclideGeometry, ink: Ink) {
        if (reading.stops <= 0) return
        val flower = flower.takeIf { it.petals == reading.stops && it.bins == reading.bins } ?: NuclideFlower(reading.stops, reading.bins)
        drawFlower(reading, flower, geometry, ink)
        drawStops(reading, flower, geometry, ink)
    }

    /** `Nuclide`, and what the figure is: the Delta's Nuclides on the flower, or the Earth from the Moon and its cell. */
    private fun drawTitle(reading: NuclideReading, figure: Float, sky: NuclideSky?, g: NuclideGeometry, ink: Ink) {
        ink.text(ClockUnit.Nuclide.name, Offset(g.titleX + ClockMark.TITLE_SHIFT, g.titleY), ink.theme.engraved(8.5f, ink.palette.ash))
        if (reading.stops <= 0) return
        val at = Offset(g.titleX, g.titleY + 14)
        val style = ink.theme.engraved(6.5f, ink.palette.etch3)
        ink.text(subtitle(reading), at, style, opacity = 1 - figure)
        ink.text(NuclideSkyRenderer.subtitle(sky), at, style, opacity = figure)
    }

    /** `13 Nuclides of a Delta · 7 ζ · 11 η · 36 ι`: what the stops, the steps, the regions and the bins are. */
    fun subtitle(reading: NuclideReading): String {
        val letters = reading.periods.map { it.letter }
        if (letters.size != 5) return ""
        return "${reading.stops} ${ClockUnit.Nuclide.name(plural = true)} of a ${Level.delta.word} · " +
            "${reading.steps} ${letters[1]} · ${reading.regions} ${letters[2]} · ${reading.bins} ${letters[4]}"
    }

    // The flower

    private fun drawFlower(reading: NuclideReading, flower: NuclideFlower, g: NuclideGeometry, ink: Ink) {
        val palette = ink.palette
        val theme = ink.theme
        val n = flower.petals
        val scale = g.flowerScale(flower.radius)
        fun shape(arcs: List<NuclideFlower.Arc>) = NuclideFlower.path(arcs, closed = true, at = g.center, scale = scale)
        fun lines(arcs: List<NuclideFlower.Arc?>) = NuclideFlower.path(arcs.filterNotNull(), closed = false, at = g.center, scale = scale)

        // The flower is said with its anchor at the top: the canvas turns to where it is.
        ink.canvas.save()
        ink.canvas.rotate(g.flowerTurn(reading.anchor, reading.stops), g.center.x, g.center.y)

        // The engraving: the rim between the anchor's two neighbours the long way round, the petals, the ribs from the anchor.
        val cells = 1..n - 2
        val engraving = listOf(NuclideFlower.rim(n, 1.0, n - 1.0)) + cells.map { NuclideFlower.petal(n, it) } +
            (1..n - 1).map { NuclideFlower.rib(n, it) }
        ink.stroke(lines(engraving), palette.etch3, theme.line.engraving)

        // What is lit covers it: the whole regions as one shape, the lit bins of the running region, the running bin.
        val whole = reading.wholeRegions
        val cell = flower.cell(ofRegion = reading.region)
        val running = reading.runningBin
        val high = flower.cell(ofRegion = whole.first)
        val low = flower.cell(ofRegion = whole.last)
        if (!whole.isEmpty()) ink.fill(shape(NuclideFlower.whole(n, first = low, last = high)), palette.lumenDim)
        if (running > 0) ink.fill(shape(flower.part(cell, from = 0, to = running)), palette.lumenMid)
        val level = reading.runningLevel.toFloat()
        ink.fill(
            shape(flower.part(cell, from = running, to = running + 1)), palette.lumen, opacity = 0.35f + 0.65f * level,
            glow = theme.glow.now * (0.4f + 0.6f * level))

        // Dark seams over the light: the ribs between two whole regions, the rim under a lit petal.
        val seams = mutableListOf<NuclideFlower.Arc?>()
        if (!whole.isEmpty()) {
            (low + 1..high).mapTo(seams) { NuclideFlower.rib(n, it) }
            (low..high).mapTo(seams) { NuclideFlower.rim(n, it.toDouble(), it + 1.0) }
        }
        if (flower.way(cell, bin = running) > 1) seams += NuclideFlower.rim(n, cell.toDouble(), cell + 1.0)
        ink.stroke(lines(seams), palette.void, 1.2f)
        ink.canvas.restore()
    }

    // The stops

    private fun drawStops(reading: NuclideReading, flower: NuclideFlower, g: NuclideGeometry, ink: Ink) {
        val palette = ink.palette
        val glow = ink.theme.glow.now
        val stops = reading.stops
        fun radial(k: Int, from: Float, to: Float) = Path().apply {
            g.stop(k, of = stops, distance = from).let { moveTo(it.x, it.y) }
            g.stop(k, of = stops, distance = to).let { lineTo(it.x, it.y) }
        }
        // The Nuclides done, those to come; the running one long and lit.
        for (k in 0 until stops) if (k != reading.stop) {
            ink.stroke(radial(k, g.tick.start, g.tick.endInclusive), if (k < reading.stop) palette.lumenDim else palette.etch2, 1.4f * g.unit)
        }
        ink.stroke(radial(reading.stop, g.nowTick.start, g.nowTick.endInclusive), palette.lumen, 5 * g.unit, glow = glow)

        // The anchor: a lit bead at the flower's tip, a stem out to its stop.
        val bead = g.flowerScale(flower.radius) - g.ring
        ink.stroke(radial(reading.anchor, bead, 2 * g.unit), palette.lumen, 3 * g.unit, glow = glow)
        ink.circle(g.stop(reading.anchor, of = stops, distance = bead), 5 * g.unit, fill = palette.nowCore, glow = glow)

        // The numerals: upright two-stroke quinary glyphs, 0 to 12, their middle on the stop.
        val unit = g.numeralUnit
        for (k in 0 until stops) {
            val outline = ShimCoreGaps.quinaryOutline(k, dotted = false, strokes = 2)
            val at = g.stop(k, of = stops, distance = g.numeralDistance)
            val color = if (k == reading.anchor) palette.bone else if (k == reading.stop) palette.ash else palette.etch3
            ink.stroke(
                outline.strokes.placed(Offset(at.x, at.y - ShimCoreGaps.QuinaryMeasure.stem / 2 * unit), unit), color,
                max(ShimCoreGaps.QuinaryMeasure.ink * unit, 1f))
        }
    }

    // The reading

    private fun drawReading(reading: NuclideReading, period: Int, g: NuclideGeometry, ink: Ink) {
        val palette = ink.palette
        val theme = ink.theme
        val size = if (g.layout == LayoutClass.Desktop) 13f else 12f
        reading.periods.forEachIndexed { index, line ->
            val y = g.lineY(index)
            val picked = index == period
            // The picked line: its letter lit, a short lumen rule before it.
            if (picked) ink.line(Offset(g.rowX + 2, y - size * 0.35f), Offset(g.rowX + 10, y - size * 0.35f), palette.lumen, 1.4f)
            ink.text(line.letter, Offset(g.letterX, y), theme.letter(size * 1.1f, if (picked) palette.lumen else palette.ash), TextAnchor.Middle)
            ink.text(line.place, Offset(g.placeX, y), theme.value(size, digits = if (picked) palette.bone else palette.ash))
        }
        val y = g.lineY(reading.periods.size)
        ink.text(Screen.Now.word, Offset(g.letterX - 8, y), theme.engraved(6.5f, palette.etch3))
        ink.text(way(reading), Offset(g.placeX, y), theme.letter(size, palette.bone))
    }

    /** Which way the fan goes. */
    fun way(reading: NuclideReading): String = if (reading.clearing) "Clearing" else "Filling"

    // The phase glyph

    /** `ζ 7 · 18 of 48`: the period whose phase the glyph shows, and its state. */
    fun caption(reading: NuclideReading, period: Int): String {
        val line = reading.periods.getOrNull(period) ?: return ""
        return "${line.letter} ${line.count} · ${reading.glyphState(period, glyphStates) + 1} of $glyphStates"
    }

    private fun drawPhaseGlyph(reading: NuclideReading, period: Int, g: NuclideGeometry, ink: Ink) {
        if (period !in reading.periods.indices) return
        val state = ShimCoreGaps.quinaryState(reading.glyphState(period, glyphStates), GLYPH_STROKES)
        val outline = ShimCoreGaps.quinaryOutline(state.value, state.dotted, GLYPH_STROKES)
        val glow = ink.theme.glow.glyph
        ink.stroke(outline.strokes.placed(g.glyphTop, g.glyphUnit), ink.palette.lumen, ShimCoreGaps.QuinaryMeasure.ink * g.glyphUnit, glow = glow)
        ink.fill(outline.dot.placed(g.glyphTop, g.glyphUnit), ink.palette.lumen, glow = glow)
        ink.text(
            caption(reading, period), Offset(g.glyphTop.x, g.captionY),
            ink.theme.engraved(if (g.layout == LayoutClass.Desktop) 7f else 6.5f, ink.palette.ash), TextAnchor.Middle)
    }
}
