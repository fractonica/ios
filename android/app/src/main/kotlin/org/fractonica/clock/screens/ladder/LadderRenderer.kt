package org.fractonica.clock.screens.ladder

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import org.fractonica.clock.drawing.ClockMark
import org.fractonica.clock.drawing.Marks
import org.fractonica.clock.drawing.PI_F
import org.fractonica.clock.drawing.SealRenderer
import org.fractonica.clock.model.ShimCoreGaps
import org.fractonica.clock.model.readings.RungReading
import org.fractonica.clock.model.readings.edgeTexts
import org.fractonica.clock.model.readings.neighbours
import org.fractonica.clock.model.readings.title
import org.fractonica.kit.Band
import org.fractonica.kit.Fractonica
import org.fractonica.kit.Level
import org.fractonica.kit.SarosInterval
import org.fractonica.look.Ink
import org.fractonica.look.LayoutClass
import org.fractonica.look.TextAnchor
import org.fractonica.look.Weight
import org.fractonica.look.earthText
import org.fractonica.look.engraved
import org.fractonica.look.fitting
import org.fractonica.look.letter
import org.fractonica.look.text
import org.fractonica.look.value
import org.fractonica.look.width
import kotlin.math.asin
import kotlin.math.max
import kotlin.math.min
import org.fractonica.kit.Unit as ClockUnit

/** The rungs of one Saros interval, each read from the core the first time it comes into the wheel's window. */
class LadderRungs(val interval: SarosInterval) {
    private val pure = arrayOfNulls<RungReading>(Level.count)
    private val translated = arrayOfNulls<RungReading>(Level.count)

    /** @param earth with its Earth translation: Earth mode only. */
    fun read(level: Level, earth: Boolean): RungReading {
        val kept = if (earth) translated else pure
        return kept[level.index] ?: RungReading.read(level, interval, earth).also { kept[level.index] = it }
    }
}

/**
 * Draws the LADDER (DESIGN.md §7–§9; design/astrolabe/screen3.png and screen3_pure.png): the title, the rim of the great wheel
 * with its band rail, the rows in the window and the column headings. The spine is drawn by [LadderSpine].
 *
 * `earth` is 0 in pure mode and 1 in Earth mode; in between the Earth values fade in. On the phone they take the place of the
 * pure values in the one value column (as the design draws it); on the desktop they are three more columns under one Earth-sign
 * heading.
 */
object LadderRenderer {
    /**
     * @param refused a rung a long press could not focus, and `refusal` how far that is shown (0...1).
     */
    fun draw(
        rungs: LadderRungs, geometry: LadderGeometry, position: Double, earth: Float, refused: Level? = null, refusal: Float = 0f, ink: Ink,
    ) {
        // The desktop's pure columns spread out where the Earth ones are absent.
        val g = geometry.blended(earth)
        drawTitle(g, ink)
        drawHeadings(g, earth, ink)
        drawRim(g, ink)

        val rows = g.visibleLevels(position).map { level ->
            val offset = (level.index - position).toFloat()
            Row(rungs.read(level, earth > 0), offset, g.rowY(offset))
        }
        drawBandRail(rows, g, ink)
        for (row in rows) {
            val focus = handOver(g.focus(row.offset))
            val x = g.rimX(row.y)
            // A row is a list row, the focused row, or on its way between the two.
            ink.row(row.y, 24f, g.rowOpacity(row.offset) * (1 - focus)) { drawListRow(row.rung, x, row.y, g, earth, ink = this) }
            ink.row(row.y, GLOW_REACH, focus) {
                drawFocusedRow(row.rung, x, row.y, g, rungs.interval, earth, if (row.rung.level == refused) refusal else 0f, ink = this)
            }
        }
    }

    /** One row of the window: the rung, how far it is from the middle, where it is. */
    private class Row(val rung: RungReading, val offset: Float, val y: Float)

    /** How far the red glow of an enlarged row reaches. */
    internal const val GLOW_REACH = 120f

    /** A layer that is no larger than its row: a dozen of the whole display would be too many to blend in a frame. */
    internal fun Ink.row(y: Float, reach: Float, opacity: Float, body: Ink.() -> Unit) {
        if (opacity <= 0f) return
        clipped(Rect(0f, y - reach, layout.designSize.width, y + reach)) { layer(opacity, body = body) }
    }

    /**
     * Eases the hand-over between a list row and the enlarged row (the SEQUENCE's too), so that two half-enlarged rows are on
     * screen only for the middle of a step.
     */
    internal fun handOver(focus: Float): Float {
        val x = ((focus - 0.25f) / 0.5f).coerceIn(0f, 1f)
        return x * x * (3 - 2 * x)
    }

    /** The soft red disc behind the one enlarged row that is red: visible light here, the closing name on the SEQUENCE. */
    internal fun drawGlow(center: Offset, color: Color, ink: Ink) =
        ink.vignette(center, GLOW_REACH, listOf(0f to color.copy(alpha = 0.13f), 1f to color.copy(alpha = 0f)))

    // Furniture

    private fun drawTitle(g: LadderGeometry, ink: Ink) {
        ink.text("Spectral ladder", Offset(g.titleX + ClockMark.TITLE_SHIFT, g.titleY), ink.theme.engraved(8.5f, ink.palette.ash))
        ink.text(
            "${Level.count} rungs · ${Level.alpha.title} to the Planck edge", Offset(g.titleX, g.titleY + 14), ink.theme.engraved(6.5f, ink.palette.etch3))
    }

    /** The column headings. A column that is wholly Earth units carries one Earth sign in its heading (DESIGN.md §9). */
    private fun drawHeadings(g: LadderGeometry, earth: Float, ink: Ink) {
        val style = ink.theme.engraved(6.3f, ink.palette.etch3)
        val columns = g.columns
        val y = g.headingY
        fun heading(word: String, x: Float, y: Float, opacity: Float = 1f) = ink.text(word, Offset(x, y), style, TextAnchor.End, opacity = opacity)
        when (g.layout) {
            LayoutClass.Phone -> {
                val x = columns.primary
                heading("length · rate", x, y, 1 - earth)
                heading("made of", x, y + 11, 1 - earth)
                heading("period", x, y, earth)
                heading("frequency · light in vacuum", x, y + 11, earth)
                Marks.earthSign(Offset(x - ink.width("period", style) - 7, y - 2.4f), earth, ink)
            }
            LayoutClass.Desktop -> {
                heading("length", columns.length, y + 11)
                heading("rate", columns.rate, y + 11)
                heading("made of", columns.madeOf, y + 11)
                if (earth <= 0) return
                heading("period", columns.period, y + 11, earth)
                heading("frequency", columns.frequency, y + 11, earth)
                heading("light in vacuum", columns.light, y + 11, earth)
                // One sign over the three Earth columns, and the rule that gathers them.
                val left = columns.period - 58
                Marks.earthSign(Offset(left + 3.4f, y - 2.4f), earth, ink)
                ink.line(Offset(left + 12, y - 2.4f), Offset(columns.light, y - 2.4f), ink.palette.etch2, ink.theme.line.engraving, earth)
            }
        }
    }

    /** The rim of the wheel, fading out towards the top and the bottom (the SEQUENCE screen draws the same rim). */
    fun drawRim(geometry: LadderGeometry, ink: Ink) {
        val color = ink.palette.etch3
        val clear = color.copy(alpha = 0f)
        val top = geometry.focusY - geometry.rimReach
        val bottom = geometry.focusY + geometry.rimReach
        ink.stroke(
            rimArc(geometry, geometry.wheelRadius, top, bottom), listOf(0f to clear, 0.2f to color, 0.8f to color, 1f to clear),
            Offset(0f, top), Offset(0f, bottom), ink.theme.line.heroToCome)
    }

    /** The piece of a circle concentric with the wheel between two heights. */
    fun rimArc(geometry: LadderGeometry, radius: Float, from: Float, to: Float): Path {
        val center = geometry.wheelCenter
        fun degrees(y: Float) = (PI_F - asin(((y - center.y) / radius).coerceIn(-1f, 1f))) * 180 / PI_F
        val start = degrees(from)
        return Path().apply { arcTo(Rect(center, radius), start, degrees(to) - start, forceMoveTo = true) }
    }

    /**
     * The band rail: the bands as broken arcs just outside the rim, one arc per run of rows in the same band. Visible light is
     * the one red; rungs outside every band have no rail.
     */
    private fun drawBandRail(rows: List<Row>, g: LadderGeometry, ink: Ink) {
        var start = 0
        while (start < rows.size) {
            var end = start
            while (end + 1 < rows.size && rows[end + 1].rung.band == rows[start].rung.band) end += 1
            val first = rows[start]
            val last = rows[end]
            start = end + 1
            if (first.rung.band == Band.NoBand) continue
            val isLight = first.rung.isVisibleLight
            // A run at the end of the window leaves with its last row.
            val leaving = min(1f, 2.5f * max(g.rowOpacity(first.offset), g.rowOpacity(last.offset)))
            ink.stroke(
                rimArc(g, g.wheelRadius + 9, first.y - g.halfHeight(first.offset), last.y + g.halfHeight(last.offset)),
                if (isLight) ink.palette.hAlpha else ink.palette.etch3, if (isLight) 1.2f else 0.9f, (if (isLight) 1f else 0.8f) * leaving)
        }
    }

    // A list row

    private fun drawListRow(rung: RungReading, x: Float, y: Float, g: LadderGeometry, earth: Float, ink: Ink) {
        val palette = ink.palette
        val theme = ink.theme
        SealRenderer.draw(rung.level, Offset(x, y), extent = 11f, color = if (rung.isVisibleLight) palette.hAlpha else palette.seal, ink = ink)
        ink.circle(Offset(x, y), 2.6f, fill = palette.void)
        ink.text("${rung.level.depth}", Offset(x - 17, y + 3), theme.letter(9f, palette.etch3, Weight.REGULAR), TextAnchor.End)

        val nameStyle = theme.letter(19f, palette.bone)
        ink.text(rung.name, Offset(x + 22, y + 2), nameStyle)
        // Where the name (and its unit word) ends: the size must stop short of it.
        var nameEnd = x + 22 + ink.width(rung.name, nameStyle)
        val small = theme.engraved(6.3f, palette.ash, tracking = 0.2f)
        if (rung.unitName != null) {
            ink.text(rung.unitName, Offset(nameEnd + 8, y + 2), small)
            nameEnd += 8 + ink.width(rung.unitName, small)
        }
        ink.text(rung.caption, Offset(x + 22, y + 15), small)

        val columns = g.columns
        val translation = rung.earth.takeIf { earth > 0 }
        val valueStyle = theme.value(12.5f)
        when (g.layout) {
            LayoutClass.Phone -> {
                // One column: the pure values, or their Earth translation.
                val size = ink.fitting(rung.sizeWordings, valueStyle, min(columns.primary - nameEnd - 12, columns.listValueWidth))
                ink.text(size, Offset(columns.primary, y + 1), valueStyle, TextAnchor.End, opacity = 1 - earth)
                if (rung.madeOf != null) {
                    ink.text(
                        rung.madeOf, Offset(columns.primary, y + 15), theme.letter(9f, palette.ash, Weight.REGULAR), TextAnchor.End,
                        opacity = 1 - earth)
                }
                if (translation == null) return
                ink.text(translation.period, Offset(columns.primary, y + 1), theme.letter(12.5f, palette.bone), TextAnchor.End, opacity = earth)
                // The second line shares its baseline with the caption: where the deepest rungs' powers of ten would run into it,
                // the frequency stands alone.
                val style = theme.earthText(9f)
                val room = columns.primary - (x + 22 + ink.width(rung.caption, small) + 8)
                val line = ink.fitting(listOf("${translation.frequency} · ${translation.length}", translation.frequency), style, room)
                ink.text(line, Offset(columns.primary, y + 15), style, TextAnchor.End, opacity = earth)
            }
            LayoutClass.Desktop -> {
                val baseline = y + 4
                if (rung.length != null) ink.text(rung.length, Offset(columns.length, baseline), valueStyle, TextAnchor.End)
                val rate = ink.fitting(rung.rateWordings, valueStyle, columns.rate - columns.length - 16)
                ink.text(rate, Offset(columns.rate, baseline), valueStyle, TextAnchor.End)
                if (rung.madeOf != null) {
                    ink.text(rung.madeOf, Offset(columns.madeOf, baseline), theme.value(11f, digits = palette.ash), TextAnchor.End)
                }
                if (translation == null) return
                val style = theme.earthText(11f)
                ink.text(translation.period, Offset(columns.period, baseline), style, TextAnchor.End, opacity = earth)
                ink.text(translation.frequency, Offset(columns.frequency, baseline), style, TextAnchor.End, opacity = earth)
                ink.text(translation.length, Offset(columns.light, baseline), style, TextAnchor.End, opacity = earth)
            }
        }
    }

    // The focused row

    /** The measures of the enlarged row in one arrangement. */
    private class FocusMetrics(
        val sealExtent: Float, val sealX: Float, val depthSize: Float, val textX: Float, val nameSize: Float, val nameY: Float,
        val titleSize: Float, val titleY: Float, val noteSize: Float, val noteY: Float, val valueSize: Float, val valueY: Float,
        val captionY: Float, val ruleY: Float,
    )

    private val phoneFocus = FocusMetrics(
        sealExtent = 30f, sealX = 16f, depthSize = 12f, textX = 62f, nameSize = 46f, nameY = -14f, titleSize = 8f, titleY = -36f,
        noteSize = 6.5f, noteY = -23f, valueSize = 19f, valueY = 18f, captionY = 33f, ruleY = 55f)
    private val desktopFocus = FocusMetrics(
        sealExtent = 34f, sealX = 18f, depthSize = 13f, textX = 68f, nameSize = 50f, nameY = -12f, titleSize = 8.5f, titleY = -36f,
        noteSize = 7f, noteY = -22f, valueSize = 21f, valueY = 21f, captionY = 36f, ruleY = 55f)

    private fun drawFocusedRow(
        rung: RungReading, x: Float, y: Float, g: LadderGeometry, interval: SarosInterval, earth: Float, refused: Float, ink: Ink,
    ) {
        val palette = ink.palette
        val theme = ink.theme
        val phone = g.layout == LayoutClass.Phone
        val m = if (phone) phoneFocus else desktopFocus
        val isLight = rung.isVisibleLight
        // The rung that is visible light is drawn in its own colour, once.
        val accent = if (isLight) palette.hAlpha else palette.lumen
        if (isLight) drawGlow(Offset(x, y), accent, ink)
        val seal = Offset(x + m.sealX, y)
        SealRenderer.draw(rung.level, seal, m.sealExtent, accent, width = 1.3f, glow = if (theme.glow.arc > 0) 0.7f else null, ink = ink)
        ink.text(
            "${rung.level.depth}", Offset(seal.x, y + m.depthSize * 0.35f), theme.letter(m.depthSize, palette.bone, Weight.REGULAR), TextAnchor.Middle)

        // The letter, and what the rung is.
        val left = x + m.textX
        val nameStyle = theme.letter(m.nameSize, palette.bone, theme.type.readingWeight)
        ink.text(rung.name, Offset(left, y + m.nameY), nameStyle)
        val noteX = left + ink.width(rung.name, nameStyle) + 16
        ink.text(title(rung), Offset(noteX, y + m.titleY), theme.engraved(m.titleSize, if (isLight) accent else palette.bone, tracking = 0.26f))
        val note = listOfNotNull(rung.inParent, rung.madeOf?.let { "made of $it" }).joinToString(" · ")
        // A long press on a rung the instrument cannot show is answered here, in the note's place (clear of the Earth lines), for
        // a moment.
        ink.text(note, Offset(noteX, y + m.noteY), theme.engraved(m.noteSize, palette.ash, tracking = 0.2f), opacity = 1 - refused)
        ink.text(
            "finer than the instrument reads", Offset(noteX, y + m.noteY), theme.engraved(m.noteSize, palette.lumen, tracking = 0.2f), opacity = refused)

        // Its size: a span down to the Blink, then the exact rate.
        val valueStyle = theme.value(m.valueSize, theme.type.readingWeight)
        val size = ink.fitting(rung.sizeWordings, valueStyle, g.columns.ruleEnd - left)
        val caption = if (rung.length == null) "cycles per ${ClockUnit.Blink.name}" else rung.rate
        val pureOpacity = if (phone) 1 - earth else 1f
        ink.text(size, Offset(left, y + m.valueY), valueStyle, opacity = pureOpacity)
        ink.text(caption, Offset(left, y + m.captionY), theme.engraved(6.5f, palette.ash), opacity = pureOpacity)

        // Earth: visible light leads with its wavelength, any other rung with its period.
        val translation = rung.earth
        if (translation != null && earth > 0) {
            val lead = if (isLight) translation.length else translation.period
            val rest = if (isLight) "${translation.period} · ${translation.frequency}" else "${translation.frequency} · ${translation.length}"
            val leadStyle = theme.letter(25f, palette.bone, theme.type.readingWeight)
            if (phone) {
                drawEarthSign(Offset(left, y + 20), earth, ink)
                ink.text(lead, Offset(left + EARTH_LEAD, y + 20), leadStyle, opacity = earth)
                ink.text(rest, Offset(left, y + 40), theme.earthText(11f), opacity = earth)
            } else {
                drawEarthSign(Offset(g.columns.light - ink.width(lead, leadStyle) - EARTH_LEAD, y + 2), earth, ink)
                ink.text(lead, Offset(g.columns.light, y + 2), leadStyle, TextAnchor.End, opacity = earth)
                ink.text(rest, Offset(g.columns.light, y + 22), theme.earthText(11f), TextAnchor.End, opacity = earth)
            }
        }
        drawBandRule(rung, left, g.columns.ruleEnd, y + m.ruleY, accent, interval, earth, ink)
    }

    /**
     * The Earth sign before a 25 point reading, as tall and as thin as its digits: the system's character for it comes in one weight, and
     * stands bold beside them at this size.
     */
    private fun drawEarthSign(at: Offset, opacity: Float, ink: Ink) {
        val radius = 9f
        val center = Offset(at.x + radius + 0.5f, at.y - radius)
        ink.circle(center, radius, stroke = ink.palette.bone, width = ink.theme.line.engraving, opacity = opacity)
        for (arm in listOf(Offset(radius, 0f), Offset(0f, radius))) {
            ink.line(center - arm, center + arm, ink.palette.bone, ink.theme.line.engraving, opacity = opacity)
        }
    }

    /** What the Earth sign takes before the reading, its space included. */
    private const val EARTH_LEAD = 26f

    /** What the focused rung is, in a word or two. */
    private fun title(rung: RungReading): String = when {
        rung.isVisibleLight -> "${rung.band.name} ${Fractonica.lightWord}"
        rung.unitName != null -> "${rung.unitName} · ${rung.kind.text}"
        rung.band == Band.NoBand -> rung.kind.text
        else -> "${rung.kind.text} · ${rung.band.name}"
    }

    /**
     * Where the rung sits in its band: a rule from one edge of the band to the other with the rung marked on it (logarithmic, so
     * unitless). The ends name the bands beyond; Earth mode adds the edges.
     */
    private fun drawBandRule(
        rung: RungReading, x0: Float, x1: Float, y: Float, accent: Color, interval: SarosInterval, earth: Float, ink: Ink,
    ) {
        val neighbours = rung.band.neighbours ?: return
        val place = ShimCoreGaps.placeInBand(rung.level, interval) ?: return
        val palette = ink.palette
        val theme = ink.theme
        ink.line(Offset(x0, y), Offset(x1, y), palette.etch3, theme.line.engraving)
        for (x in listOf(x0, x1)) ink.line(Offset(x, y - 3), Offset(x, y + 3), palette.etch3, theme.line.engraving)
        val at = x0 + (x1 - x0) * place.toFloat()
        val mark = Path().apply {
            moveTo(at, y - 6)
            lineTo(at, y + 6)
        }
        ink.stroke(mark, accent, 1.4f, glow = if (theme.glow.arc > 0) 0.8f else null)

        val style = theme.engraved(6.2f, palette.etch3, tracking = 0.16f)
        val below = neighbours.below.name
        val above = neighbours.above.name
        ink.text(below, Offset(x0, y + 13), style, opacity = 1 - earth)
        ink.text(above, Offset(x1, y + 13), style, TextAnchor.End, opacity = 1 - earth)
        val edges = if (earth > 0) rung.band.edgeTexts else null
        if (edges != null) {
            ink.text("$below · ${edges.low}", Offset(x0, y + 13), style, opacity = earth)
            ink.text("${edges.high} · $above", Offset(x1, y + 13), style, TextAnchor.End, opacity = earth)
        }
    }
}
