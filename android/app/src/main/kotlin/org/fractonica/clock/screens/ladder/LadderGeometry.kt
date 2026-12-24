package org.fractonica.clock.screens.ladder

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.fractonica.kit.Level
import org.fractonica.look.LayoutClass
import org.fractonica.look.rect
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Where everything on the LADDER screen is (DESIGN.md §7, "Ladder"): the rim of the great wheel, the rows on it, the columns of
 * values, the spine.
 *
 * The ladder is the limb at full length. The 63 rungs sit on the rim of a wheel whose centre is far to the right; the rung at
 * the wheel's fixed middle is enlarged, its neighbours follow at a regular pitch and fade towards the ends. `position` is the
 * scale position at the middle, as a level index that is fractional while the wheel is turning.
 *
 * Phone numbers are the design's own (wheel radius 1150, rows at pitch 47, the focused row 2 × 92 tall at y 452, values
 * right-aligned at x 342, the spine at x 375 from y 128 to 742). The desktop arrangement is the same wheel with more rows and
 * one column per value.
 */
data class LadderGeometry(
    val layout: LayoutClass,
    /** Radius of the wheel, and the x of its rim at the middle row. */
    val wheelRadius: Float,
    val rimX: Float,
    /** The y of the focused row. */
    val focusY: Float,
    /** Distance from the focused row to its neighbours, and between the others. */
    val focusGap: Float,
    val pitch: Float,
    /** Rows drawn on each side of the focused one. */
    val span: Int,
    /** Half the height of the rim that is drawn. */
    val rimReach: Float,
    /** Left margin of the title, and the title's baseline. */
    val titleX: Float,
    val titleY: Float,
    /** Baseline of the first of the two lines of column headings. */
    val headingY: Float,
    /** The spine: its x, and the y of the first and the last rung. */
    val spineX: Float,
    val spineTop: Float,
    val spineBottom: Float,
    /** Right edges of the value columns. */
    val columns: Columns,
) {
    /**
     * The right edge of each column of values. On the phone one column carries either the pure or the Earth values ([primary]);
     * the desktop has one column per value and shows both in Earth mode.
     */
    data class Columns(
        /** Phone: the one value column. Desktop: unused. */
        val primary: Float = 0f,
        /**
         * Phone: the widest a list row's size may be (screen3.png: an exact rate up to ε1's, `20 290 520 250 000 pB`; finer rungs
         * take the core's four-digit form, `1.562 × 10¹⁵ pB`).
         */
        val listValueWidth: Float = Float.POSITIVE_INFINITY,
        /** Desktop, pure: length, rate, made of. */
        val length: Float = 0f,
        val rate: Float = 0f,
        val madeOf: Float = 0f,
        /** Desktop, Earth: period, frequency, light in vacuum. */
        val period: Float = 0f,
        val frequency: Float = 0f,
        val light: Float = 0f,
        /** Where the focused row's band rule ends. */
        val ruleEnd: Float = 0f,
        /** What stands elsewhere in pure mode; `null` where nothing does. */
        val pure: PureColumns? = null,
    ) {
        /** The columns at a blend of the modes (0 pure ... 1 Earth). */
        fun blended(earth: Float): Columns {
            if (pure == null) return this
            val part = earth.coerceIn(0f, 1f)
            fun mix(from: Float, to: Float) = from + (to - from) * part
            return copy(
                length = mix(pure.length, length), rate = mix(pure.rate, rate), madeOf = mix(pure.madeOf, madeOf),
                ruleEnd = mix(pure.ruleEnd, ruleEnd))
        }
    }

    /**
     * Desktop: where the three pure columns and the rule's end stand in pure mode, when the Earth columns are absent. They spread
     * over the whole width instead of leaving its right half bare, and slide back to their Earth places as the Earth columns fade in.
     */
    data class PureColumns(val length: Float, val rate: Float, val madeOf: Float, val ruleEnd: Float)

    /** The geometry with its columns at a blend of the modes. */
    fun blended(earth: Float): LadderGeometry = if (columns.pure == null) this else copy(columns = columns.blended(earth))

    // The wheel

    /** Centre of the wheel. */
    val wheelCenter: Offset get() = Offset(rimX + wheelRadius, focusY)

    /** The x of the rim at height `y`. */
    fun rimX(atY: Float): Float {
        val dy = min(abs(atY - focusY), wheelRadius)
        return wheelCenter.x - sqrt(wheelRadius * wheelRadius - dy * dy)
    }

    /** The y of a row `offset` rungs from the middle (fractional while turning). */
    fun rowY(offset: Float): Float {
        val distance = abs(offset)
        val dy = if (distance <= 1) distance * focusGap else focusGap + (distance - 1) * pitch
        return focusY + if (offset < 0) -dy else dy
    }

    /** The inverse of [rowY]: how many rungs from the middle the height `y` is (a tap on a row). */
    fun offset(atY: Float): Float {
        val dy = abs(atY - focusY)
        val distance = if (dy <= focusGap) dy / focusGap else 1 + (dy - focusGap) / pitch
        return if (atY < focusY) -distance else distance
    }

    /** How much a row `offset` rungs away is the focused one: 1 at the middle, 0 from one rung away. */
    fun focus(offset: Float): Float = max(0f, 1 - abs(offset))

    /** Half the height a row takes on the band rail: 17 for a list row, 62 for the focused one. */
    fun halfHeight(offset: Float): Float = 17 + 45 * focus(offset)

    /** Opacity of a list row: the rows dim towards the ends of the window and leave it within the last half rung. */
    fun rowOpacity(offset: Float): Float {
        val distance = abs(offset)
        val dim = 1 - min(0.62f, max(0f, distance - 1) * 0.15f)
        val leaving = ((span + 0.6f - distance) / 0.6f).coerceIn(0f, 1f)
        return dim * leaving
    }

    /** The rungs in the window at `position`, nearest the top first. */
    fun visibleLevels(at: Double): List<Level> {
        val nearest = at.roundToInt()
        return (nearest - span - 1..nearest + span + 1).mapNotNull { index -> Level.of(index)?.takeIf { abs(index - at) < span + 0.6 } }
    }

    /** The level whose row is at height `y`, at `position`. */
    fun level(atY: Float, position: Double): Level? = Level.of((position + offset(atY)).roundToInt())

    // The spine

    /** The y of a rung on the spine (fractional positions lie between ticks). */
    fun spineY(level: Double): Float = spineTop + (spineBottom - spineTop) * level.toFloat() / (Level.count - 1)

    /** The scale position at height `y` of the spine, kept on the ladder. */
    fun spinePosition(atY: Float): Double {
        val last = Level.count - 1.0
        return ((atY - spineTop) / (spineBottom - spineTop) * last).coerceIn(0.0, last)
    }

    /** The strip that scrubs: the spine with its letters and its bracket. */
    val spineHitFrame: Rect get() = rect(spineX - 30, spineTop - 12, 48f, spineBottom - spineTop + 24)

    /** The part of the screen that turns the wheel: the rows, left of the spine. */
    val wheelHitFrame: Rect
        get() = Rect(
            if (layout == LayoutClass.Desktop) 100f else 0f, rowY(-span.toFloat()) - 24, spineHitFrame.left, rowY(span.toFloat()) + 24)

    /** The focused row, for its accessibility element. */
    val focusFrame: Rect get() = rect(rimX - 24, focusY - 62, columns.ruleEnd - rimX + 30, 136f)

    companion object {
        val phone = LadderGeometry(
            LayoutClass.Phone, wheelRadius = 1150f, rimX = 46f, focusY = 452f, focusGap = 92f, pitch = 47f, span = 5, rimReach = 360f,
            titleX = 20f, titleY = 85f, headingY = 127f, spineX = 375f, spineTop = 128f, spineBottom = 742f,
            columns = Columns(primary = 342f, listValueWidth = 140f, ruleEnd = 342f),
        )
        val desktop = LadderGeometry(
            LayoutClass.Desktop, wheelRadius = 1500f, rimX = 156f, focusY = 420f, focusGap = 88f, pitch = 45f, span = 6, rimReach = 372f,
            titleX = 132f, titleY = 58f, headingY = 66f, spineX = 1240f, spineTop = 110f, spineBottom = 730f,
            columns = Columns(
                length = 520f, rate = 730f, madeOf = 822f, period = 950f, frequency = 1066f, light = 1190f, ruleEnd = 822f,
                pure = PureColumns(length = 700f, rate = 1010f, madeOf = 1190f, ruleEnd = 1190f)),
        )

        fun standard(layout: LayoutClass): LadderGeometry = if (layout == LayoutClass.Desktop) desktop else phone
    }
}
