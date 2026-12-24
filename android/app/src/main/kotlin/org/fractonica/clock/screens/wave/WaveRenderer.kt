package org.fractonica.clock.screens.wave

import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.toArgb
import org.fractonica.clock.drawing.Marks
import org.fractonica.clock.drawing.NestRenderer
import org.fractonica.clock.drawing.WaveArcs
import org.fractonica.clock.drawing.addPath
import org.fractonica.clock.model.readings.WaveReading
import org.fractonica.kit.Cycle
import org.fractonica.kit.Fraction
import org.fractonica.kit.Quarter
import org.fractonica.look.Ink
import org.fractonica.look.LayoutClass
import org.fractonica.look.TextAnchor
import org.fractonica.look.earthText
import org.fractonica.look.engraved
import org.fractonica.look.rect
import org.fractonica.look.text
import org.fractonica.look.value
import org.fractonica.look.width
import kotlin.math.max
import kotlin.math.min

/**
 * The wave itself (DESIGN.md §7–9, "Timeline"; screen5.png): the cycles of the focused level laid along a line, each half-cycle a
 * semicircle alternately above and below the axis and carrying its children as on the instrument's ring; elapsed lit up to the fixed
 * hairline; each cycle named where it starts; and under it the rule with the four thresholds of the cycle under the hairline, the
 * next one lit.
 *
 * Geometry is the core's (`Arc.waveRoot`, `Arc.child`); what is lit comes from the running cycles the core returned
 * (`NestRenderer.buildHalf`).
 */
object WaveRenderer {
    /**
     * @param y the wave's axis.
     * @param quarterTimes Earth mode: when each threshold falls.
     * @param present where the present is, in cycles from the hairline, while the cursor is away from it.
     */
    fun draw(reading: WaveReading, layout: WaveLayout, y: Float, quarterTimes: List<String>?, earth: Float, present: Double?, ink: Ink) {
        val palette = ink.palette
        val theme = ink.theme
        val k = layout.waveScale
        val hairline = layout.hairlineX
        val large = layout.layout == LayoutClass.Desktop

        ink.text(reading.title, Offset(layout.left, y - 96 * k), theme.engraved(6.8f, palette.ash))
        ink.text(reading.madeOf, Offset(layout.right, y - 96 * k), theme.engraved(6.8f, palette.etch3), TextAnchor.End)

        // Everything that moves is seen through the window (the desktop's rail stays clear).
        var now: Offset? = null
        ink.pane(rect(layout.waveLeft, y - 120 * k, layout.waveRight - layout.waveLeft, 250 * k)) { now = drawMoving(reading, layout, y, quarterTimes, earth, present, ink = this) }

        // The cursor: a fixed hairline. Time moves under it.
        ink.line(Offset(hairline, y - 84 * k), Offset(hairline, y + 86 * k), palette.bone, theme.line.hairline, opacity = 0.45f)
        now?.let { Marks.nowPoint(it, if (large) 3.2f else 2.6f, ink = ink) }
    }

    /** What time carries along under the hairline. @return the point of now on the wave. */
    private fun drawMoving(
        reading: WaveReading, layout: WaveLayout, y: Float, quarterTimes: List<String>?, earth: Float, present: Double?, ink: Ink,
    ): Offset? {
        val palette = ink.palette
        val theme = ink.theme
        val k = layout.waveScale
        val width = layout.cycleWidth
        val large = layout.layout == LayoutClass.Desktop
        ink.line(Offset(layout.waveLeft, y), Offset(layout.waveRight, y), palette.etch2, theme.line.engraving)

        // Where the cycle under the hairline starts.
        val live = reading.live
        val start = layout.hairlineX - (live?.cycle?.phase?.value ?: 0.5).toFloat() * width
        // Outside the catalogue the wave is engraved: unnamed cycles to come.
        val offsets = live?.laps?.map { it.offset } ?: (-layout.reach..layout.reach).toList()

        var now: Offset? = null
        val carrierLit = Path()
        val carrierRest = Path()
        val nests = mutableListOf<Pair<Float, NestRenderer.Nest>>()
        for (offset in offsets) {
            val x = start + offset * width
            if (x + width <= layout.waveLeft - 30 || x >= layout.waveRight + 30) continue
            for (half in 0..1) {
                val stage = stage(half, offset, live?.cycle)
                val progress = when (stage) {
                    NestRenderer.Stage.Elapsed -> 1f
                    NestRenderer.Stage.ToCome -> 0f
                    NestRenderer.Stage.Current -> live?.cycle?.halfProgress?.value?.toFloat() ?: 0f
                }
                val carrier = WaveArcs.half(half, layout.halfRadius, Offset(x, y))
                carrier.addPath(carrierLit, 0f, progress)
                carrier.addPath(carrierRest, progress, 1f)
                // Built once at the axis's origin and carried along: a nest that moved with the wave would be another one, and
                // built again, every frame.
                val nest = NestRenderer.buildHalf(
                    WaveArcs.half(half, layout.halfRadius, Offset.Zero), reading.focus, secondHalf = half == 1, stage,
                    running = if (offset == 0) live?.nested else null, depth = layout.depth)
                nests += x to nest
                nest.nowPoint?.let { now = Offset(x + it.x, y + it.y) }
            }
        }
        ink.stroke(carrierRest, palette.etch2, theme.line.engraving)
        ink.stroke(carrierLit, palette.lumenDim, theme.line.carrierLit)
        for ((x, nest) in nests) {
            ink.canvas.save()
            ink.canvas.translate(x, y)
            NestRenderer.paint(nest, heroWidth = if (large) theme.line.heroDesktop else theme.line.heroPhone, ink = ink)
            ink.canvas.restore()
        }

        // Each cycle is named where it starts.
        for (lap in live?.laps.orEmpty()) {
            val x = start + lap.offset * width
            if (x <= layout.waveLeft - 10 || x >= layout.waveRight + 10) continue
            ink.line(Offset(x, y - 84 * k), Offset(x, y + 84 * k), palette.etch2, theme.line.engraving, dash = lapDash)
            val style = theme.value(if (large) 13f else 11f)
            ink.text(lap.name, Offset(x + 5, y - 76 * k), style, opacity = edgeFade(x + 5, x + 5 + ink.width(lap.name, style), layout))
        }

        // The thresholds of the cycle under the hairline, on a rule below.
        val ruleY = y + 88 * k
        ink.line(Offset(layout.waveLeft, ruleY), Offset(layout.waveRight, ruleY), palette.etch2, theme.line.engraving)
        if (live != null) for (quarter in Quarter.entries) {
            val x = start + place(quarter) * width
            val isNext = live.next.quarter == quarter
            if (quarter == Quarter.Node) ink.circle(Offset(x, y), 2.4f, fill = palette.void, stroke = palette.etch3, width = 0.9f)
            ink.line(Offset(x, ruleY), Offset(x, ruleY + 5), if (isNext) palette.lumen else palette.etch3, 1f)
            val wordStyle = theme.engraved(if (large) 6.5f else 5.8f, if (isNext) palette.lumen else palette.between, tracking = 0.18f)
            val timeStyle = theme.earthText(if (large) 8.5f else 7.5f)
            val time = if (earth > 0) quarterTimes?.getOrNull(quarter.ordinal) else null
            // A word and its time leave the window together.
            val half = max(ink.width(quarter.name, wordStyle), time?.let { ink.width(it, timeStyle) } ?: 0f) / 2
            val visible = edgeFade(x - half, x + half, layout)
            ink.text(quarter.name, Offset(x, ruleY + 15), wordStyle, TextAnchor.Middle, opacity = visible)
            if (time != null) ink.text(time, Offset(x, ruleY + 26), timeStyle, TextAnchor.Middle, opacity = earth * visible)
        }

        // The present, while the cursor is away from it: the NOW mark's own sign, on the rule.
        if (present != null) {
            val at = Offset(layout.hairlineX + present.toFloat() * width, ruleY)
            ink.circle(at, 3.6f, fill = palette.void, stroke = palette.lumen, width = 0.9f)
            ink.circle(at, 1.2f, fill = palette.lumen)
        }
        return now
    }

    private val lapDash = listOf(1f, 3f)

    /**
     * Cuts what `body` draws to the window. Where the view is wider than the design (a tablet held upright, a wide window) the
     * design's edge is in the middle of the glass, and the wave dies away towards it instead of being cut there. The desktop's left
     * edge is the rail, a border of its own.
     */
    private fun Ink.pane(window: Rect, body: Ink.() -> Unit) {
        if (pixelOrigin.x <= 1) return clipped(window, body)
        val saved = canvas.saveLayer(window.left, window.top, window.right, window.bottom, null)
        body()
        val run = 18 / max(window.width, 1f)
        val ground = palette.void.toArgb()
        val clear = palette.void.copy(alpha = 0f).toArgb()
        val mask = Paint().apply {
            shader = LinearGradient(
                window.left, 0f, window.right, 0f, intArrayOf(if (layout == LayoutClass.Desktop) ground else clear, ground, ground, clear),
                floatArrayOf(0f, run, 1 - run, 1f), Shader.TileMode.CLAMP)
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        canvas.drawRect(window.left, window.top, window.right, window.bottom, mask)
        canvas.restoreToCount(saved)
    }

    /**
     * How visible a label that spans `from ... to` is: 1 inside the window, fading to 0 over the last points before an edge would cut
     * it. Text carried along by time is never shown clipped; it rises as it enters.
     */
    internal fun edgeFade(from: Float, to: Float, layout: WaveLayout): Float {
        val run = 12f
        val inset = 3f
        val nearest = min(from - layout.waveLeft - inset, layout.waveRight - inset - to)
        return (nearest / run).coerceIn(0f, 1f)
    }

    /** Where a half-cycle of the wave stands against the moment shown. */
    internal fun stage(half: Int, offset: Int, running: Cycle?): NestRenderer.Stage = when {
        running == null || offset > 0 -> NestRenderer.Stage.ToCome
        offset < 0 -> NestRenderer.Stage.Elapsed
        half == (if (running.isInSecondHalf) 1 else 0) -> NestRenderer.Stage.Current
        half == 0 -> NestRenderer.Stage.Elapsed
        else -> NestRenderer.Stage.ToCome
    }

    /**
     * Where a quarter ends along its cycle, 0...1: the quarter and the half of a cycle are the core's fractions (`FRC_FRAC_QUARTER`,
     * `FRC_FRAC_HALF`).
     */
    fun place(of: Quarter): Float = when (of) {
        Quarter.Peak -> Fraction.quarter.value.toFloat()
        Quarter.Node -> Fraction.half.value.toFloat()
        Quarter.Valley -> (Fraction.half.value + Fraction.quarter.value).toFloat()
        Quarter.End -> 1f
    }
}
