package org.fractonica.clock.drawing

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import org.fractonica.clock.design.InstrumentMetrics
import org.fractonica.kit.Arc
import org.fractonica.kit.Level
import org.fractonica.look.Ink
import org.fractonica.look.TextAnchor
import org.fractonica.look.letter
import org.fractonica.look.polar
import org.fractonica.look.radians
import org.fractonica.look.text
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The limb (DESIGN.md §8): the scale of level letters. Curved under the instrument on NOW, laid straight on the other
 * screens; the level under the fixed index is the selection. This file only draws; the control that binds it to a level
 * and takes the gestures is `instrument/LimbControl.kt`.
 */
object LimbRenderer {
    /**
     * Draws the curved limb, concentric with the instrument.
     *
     * @param position the scale position under the index, as a level index that may be fractional while the limb is turning.
     * @param selectable the levels the control can stop on; letters outside are engraved but dark.
     */
    fun drawCurved(metrics: InstrumentMetrics, position: Float, selectable: IntRange, ink: Ink) {
        val palette = ink.palette
        val center = metrics.center
        val step = metrics.limbStepDegrees
        val span = metrics.limbSpan
        val ruleRadius = metrics.limbRadius - metrics.limbRuleInset

        // The scale line, fading out towards both ends.
        val halfSweep = span * step + 5
        val rule = Arc(center.x, center.y, ruleRadius, start = (90 + halfSweep).radians, sweep = (-2 * halfSweep).radians)
        ink.stroke(
            rule.path(), fade(palette.etch3, shoulder = 0.3f), Offset(center.polar(ruleRadius, (90 + halfSweep).radians).x, 0f),
            Offset(center.polar(ruleRadius, (90 - halfSweep).radians).x, 0f), ink.theme.line.engraving)

        letters(position, span) { level, offset ->
            val angle = (90 - offset * step).radians
            val style = letterStyle(level, offset, selectable, metrics, ink)
            val at = center.polar(metrics.limbRadius + 2 * style.focus, angle)
            ink.text(
                level.name, Offset(at.x, at.y + style.size * 0.3f), ink.theme.letter(style.size, style.color), TextAnchor.Middle,
                rotation = angle - PI_F / 2, opacity = style.opacity)
            val isUnit = level.unit != null
            ink.line(
                center.polar(ruleRadius, angle), center.polar(ruleRadius + if (isUnit) 5f else 2.5f, angle),
                if (style.focus > 0.5f) palette.lumen else if (isUnit) palette.etch3 else palette.etch2,
                if (style.focus > 0.5f) 1.2f else ink.theme.line.tick)
        }
        // The fixed index notch under 6 o'clock.
        notch(Offset(center.x, center.y + metrics.limbRadius + metrics.limbNotchOffset), ink)
    }

    /** Draws the limb laid straight, centred on `center` (the baseline of its letters), `pitch` points per letter. */
    fun drawStraight(center: Offset, position: Float, selectable: IntRange, span: Int = 4, pitch: Float = 34f, ink: Ink) {
        val palette = ink.palette
        letters(position, span) { level, offset ->
            val x = center.x + offset * pitch
            val focus = max(0f, 1 - abs(offset))
            val isUnit = level.unit != null
            val color = when {
                focus > 0.5f -> palette.bone
                level.index !in selectable -> palette.etch3
                isUnit -> palette.ash
                else -> palette.between
            }
            ink.text(
                level.name, Offset(x, center.y + 2 * focus), ink.theme.letter(13 + 7 * focus, color), TextAnchor.Middle,
                opacity = if (focus > 0.5f) 1f else max(0f, 1 - abs(offset) * 0.14f))
            ink.line(
                Offset(x, center.y - 20), Offset(x, center.y - if (isUnit) 25f else 22.5f),
                if (focus > 0.5f) palette.lumen else if (isUnit) palette.etch3 else palette.etch2, if (focus > 0.5f) 1.2f else ink.theme.line.tick)
        }
        Marks.fadingRule(Offset(center.x - 160, center.y - 20), Offset(center.x + 160, center.y - 20), ink)
        notch(Offset(center.x, center.y + 10), ink)
    }

    // Pieces

    /** The levels on the scale and how many letters each stands from the index. */
    private inline fun letters(position: Float, span: Int, draw: (Level, Float) -> kotlin.Unit) {
        val nearest = position.roundToInt()
        for (index in nearest - span - 1..nearest + span + 1) {
            val level = Level.of(index) ?: continue
            val offset = index - position
            if (abs(offset) <= span + 0.5f) draw(level, offset)
        }
    }

    /** The index: a small caret pointing up at the selected letter. */
    private fun notch(tip: Offset, ink: Ink) =
        ink.stroke(polyline(listOf(Offset(tip.x - 4.5f, tip.y + 5), tip, Offset(tip.x + 4.5f, tip.y + 5))), ink.palette.lumen, 1.1f)

    private class LetterStyle(
        val size: Float,
        val color: Color,
        val opacity: Float,
        /** 1 under the index, falling to 0 one letter away. */
        val focus: Float,
    )

    /**
     * Unit levels are ash, levels between units darker, the letter under the index bone and larger; letters fade towards the
     * ends of the scale.
     */
    private fun letterStyle(level: Level, offset: Float, selectable: IntRange, metrics: InstrumentMetrics, ink: Ink): LetterStyle {
        val palette = ink.palette
        val focus = max(0f, 1 - abs(offset))
        val rest = if (level.index !in selectable) palette.etch3 else if (level.unit != null) palette.ash else palette.between
        return LetterStyle(
            size = metrics.limbLetterSize + (metrics.limbFocusLetterSize - metrics.limbLetterSize) * focus,
            color = if (focus > 0.5f) palette.bone else rest,
            opacity = if (focus > 0.5f) 1f else max(0.4f, 1 - abs(offset) / (metrics.limbSpan + 3.5f)),
            focus = focus,
        )
    }

    private fun fade(color: Color, shoulder: Float): List<Pair<Float, Color>> {
        val clear = color.copy(alpha = 0f)
        return listOf(0f to clear, shoulder to color, 1 - shoulder to color, 1f to clear)
    }
}
