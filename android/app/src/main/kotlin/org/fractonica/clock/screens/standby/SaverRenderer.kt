package org.fractonica.clock.screens.standby

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.fractonica.clock.design.InstrumentMetrics
import org.fractonica.clock.drawing.GlobeRenderer
import org.fractonica.clock.drawing.GlyphRenderer
import org.fractonica.clock.instrument.InstrumentGeometry
import org.fractonica.clock.instrument.InstrumentRenderer
import org.fractonica.clock.model.EarthText
import org.fractonica.clock.model.readings.InstrumentReading
import org.fractonica.clock.model.readings.NowReading
import org.fractonica.clock.model.readings.NuclideReading
import org.fractonica.clock.model.readings.NuclideSky
import org.fractonica.clock.screens.now.NowPieces
import org.fractonica.clock.screens.nuclide.NuclideGeometry
import org.fractonica.clock.screens.nuclide.NuclideRenderer
import org.fractonica.clock.screens.nuclide.NuclideSkyRenderer
import org.fractonica.clock.standby.SaverVariant
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.look.Ink
import org.fractonica.look.LayoutClass
import org.fractonica.look.TextAnchor
import org.fractonica.look.earthText
import org.fractonica.look.engraved
import org.fractonica.look.text
import org.fractonica.look.value
import java.time.ZoneId

/**
 * Draws the screen saver's faces, each about (0, 0) in a box of its own (docs/design/standby.md, S1). They are the app's own
 * figures without its words: the instrument, the reading, the mirrored Earth, the flower, the Earth's path, the Octant's glyphs.
 */
object SaverRenderer {
    /** The radius of each of the two discs of the mirrored Earth, and half the room between them. */
    const val EARTH = 124f

    private fun between(wide: Boolean): Float = if (wide) 112f else 38f

    fun layout(wide: Boolean): LayoutClass = if (wide) LayoutClass.Desktop else LayoutClass.Phone

    /**
     * How large a face is, in design points. On a wide display the figures are the desktop's, and what is stacked on a phone
     * stands side by side.
     */
    fun size(variant: SaverVariant, wide: Boolean): Size = when (variant) {
        SaverVariant.Ring -> square(2 * metrics(wide).maxOuterRadius + 6)
        SaverVariant.Reading -> Size(if (wide) 460f else 366f, 130f)
        SaverVariant.Earths -> {
            val disc = GlobeRenderer.BOX * EARTH
            val both = 2 * disc + 2 * between(wide)
            if (wide) Size(both, disc) else Size(disc, both)
        }
        SaverVariant.Flower -> NuclideGeometry.figure(layout(wide)).flowerFrame.size
        SaverVariant.Sky -> NuclideGeometry.figure(layout(wide)).let { square(2 * (it.skyHalf + 22 * it.unit)) }
        SaverVariant.Glyphs -> Size(330f, 196f)
    }

    private fun square(side: Float) = Size(side, side)

    private fun metrics(wide: Boolean): InstrumentMetrics = InstrumentMetrics.standard(layout(wide)).copy(center = Offset.Zero)

    /** The instrument's rings, and with them the size of the Earth inside. */
    fun ring(wide: Boolean): InstrumentGeometry = InstrumentGeometry(metrics(wide), Level.helion)

    /**
     * @param zone the Earth's date line is drawn in this zone; `null` in pure mode.
     * @param globe the Earth's picture: whole, or the mirror pair's first disc, and `second` its other one.
     */
    fun draw(
        variant: SaverVariant, clock: Catalogue, instant: Instant, zone: ZoneId?, wide: Boolean, globe: Bitmap?, second: Bitmap?, ink: Ink,
    ) {
        val theme = ink.theme
        when (variant) {
            SaverVariant.Ring -> {
                val geometry = ring(wide)
                val reading = InstrumentReading.read(clock, instant, Level.helion, geometry.metrics.nestDepth)
                InstrumentRenderer.draw(reading, geometry, centre = InstrumentRenderer.Centre.Earth(globe), ink = ink)
            }
            SaverVariant.Reading -> {
                val reading = NowReading.read(clock, instant, Level.helion)
                val width = size(variant, wide).width
                val live = reading.live ?: return outside(reading, ink)
                NowPieces.helionTitle(live, Offset(0f, -22f), TextAnchor.Middle, nameSize = 40f, width, meaningSize = 9f, meaningGap = 18f, ink)
                // From the Helion down to the Blink; the longer periods stand still for weeks.
                NowPieces.readingLine(
                    live.terms.drop(1), Offset(0f, 40f), TextAnchor.Middle, size = 40f, trail = 24f, gap = 12f, trailGap = 8f, width, ink)
                if (zone != null) {
                    ink.text(Ink.earth(EarthText.dateLine(instant, zone)), Offset(0f, 62f), theme.earthText(11.5f, 0.04f), TextAnchor.Middle)
                }
            }
            SaverVariant.Earths -> {
                val away = GlobeRenderer.BOX * EARTH / 2 + between(wide)
                for ((image, side) in listOf(globe to -away, second to away)) {
                    if (image != null) GlobeRenderer.draw(image, if (wide) Offset(side, 0f) else Offset(0f, side), EARTH, ink = ink)
                }
                NowReading.read(clock, instant, Level.helion).live?.let {
                    NowPieces.helionTitle(
                        it, Offset(0f, 5f), TextAnchor.Middle, nameSize = 34f, width = if (wide) 2 * between(true) - 24 else 240f,
                        meaningSize = 8f, meaningGap = 15f, ink)
                }
            }
            SaverVariant.Flower -> NuclideRenderer.drawFigure(NuclideReading.read(clock, instant), NuclideGeometry.figure(layout(wide)), ink)
            SaverVariant.Sky -> NuclideSkyRenderer.draw(NuclideSky.read(clock, instant), globe, NuclideGeometry.figure(layout(wide)), ink)
            SaverVariant.Glyphs -> {
                val reading = NowReading.read(clock, instant, Level.helion)
                val octant = reading.live?.octant ?: return outside(reading, ink)
                GlyphRenderer.drawQuinaryRow(
                    octant.glyphs, strokes = 1, Offset(0f, -30f), unit = 15f, pitch = 5.2f, theme.palette.lumen, glow = theme.glow.glyph, ink = ink)
                val figures = listOf(Triple("Octant", octant.ordinal, -108f), Triple("Phase", octant.phase, -8f), Triple("Slip", octant.slip, 104f))
                for ((label, figure, x) in figures) {
                    ink.text(label, Offset(x, 62f), theme.engraved(7.2f, theme.palette.ash), TextAnchor.Middle)
                    ink.text(figure, Offset(x, 86f), theme.value(20f), TextAnchor.Middle)
                }
            }
        }
    }

    /** Outside the catalogue there is one line to say. */
    private fun outside(reading: NowReading, ink: Ink) =
        ink.text(reading.outOfCatalogue, Offset.Zero, ink.theme.engraved(9.5f, ink.palette.ash), TextAnchor.Middle)
}
