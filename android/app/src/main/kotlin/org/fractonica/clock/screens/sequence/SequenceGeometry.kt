package org.fractonica.clock.screens.sequence

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.fractonica.clock.screens.ladder.LadderGeometry
import org.fractonica.look.LayoutClass
import org.fractonica.look.polar
import org.fractonica.look.rect
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Where everything on the SEQUENCE screen is. The entries sit on the rim of the LADDER's own wheel ([wheel]: the same radius,
 * focused row, pitch and fading window), so the two screens turn alike; what differs is that this wheel has no ends: past the
 * last entry it goes on with the first.
 *
 * `position` is a place on the circle counted without end, fractional while the wheel turns; `SequenceReading.entryIndex(at)`
 * takes it round.
 */
data class SequenceGeometry(
    /** The ladder's wheel: rim, rows, title and spine places. */
    val wheel: LadderGeometry,
    /** From the rim: where an entry's term starts, and where its name does. */
    val termOffset: Float,
    val nameOffset: Float,
    /** The right edge of the column of group headings and Earth times. */
    val columnX: Float,
    /** The desktop's dial: the whole circle of entries in the room right of the wheel, in place of the phone's spine. */
    val dial: Dial?,
) {
    /** A circle of all the entries: a tick each on a ring of [radius], the names outside it, the seam between the last and the first at the top. */
    data class Dial(val center: Offset, val radius: Float) {
        /** The angle of an entry (fractional between entries), clockwise from the top; the seam between the last entry and the first is at the top. */
        fun angle(index: Double, count: Int): Float = (-PI / 2 + (index + 0.5) * 2 * PI / max(count, 1)).toFloat()

        /** The entry index (fractional, from 0 up to `count`) in the direction of `point`. */
        fun index(toward: Offset, count: Int): Double {
            val n = max(count, 1)
            val turned = atan2((toward.y - center.y).toDouble(), (toward.x - center.x).toDouble()) + PI / 2
            return (turned / (2 * PI) * n - 0.5).mod(n.toDouble())
        }

        /** The point at `radius` in the direction of `angle`. */
        fun point(angle: Float, radius: Float): Offset = center.polar(radius, angle)

        /** The square that turns the wheel when dragged: the dial and its names. */
        val hitFrame: Rect get() = Rect(center, radius + 100)
    }

    val layout: LayoutClass get() = wheel.layout

    /** One row of the window: the place on the circle, how far it is from the middle, and its height. */
    data class Row(val place: Int, val offset: Float, val y: Float)

    /** The rows in the window at `position`, nearest the top first. */
    fun rows(at: Double): List<Row> {
        val nearest = at.roundToInt()
        return (nearest - wheel.span - 1..nearest + wheel.span + 1).mapNotNull { place ->
            val offset = (place - at).toFloat()
            if (abs(offset) < wheel.span + 0.6f) Row(place, offset, wheel.rowY(offset)) else null
        }
    }

    /** The place whose row is at height `y`, at `position`. */
    fun place(atY: Float, position: Double): Int = (position + wheel.offset(atY)).roundToInt()

    // The spine

    /** The y of an entry on the spine (`count` entries from top to bottom). */
    fun spineY(index: Double, count: Int): Float = wheel.spineTop + (wheel.spineBottom - wheel.spineTop) * index.toFloat() / max(count - 1, 1)

    /** The entry index at height `y` of the spine. */
    fun spineIndex(atY: Float, count: Int): Double =
        ((atY - wheel.spineTop) / (wheel.spineBottom - wheel.spineTop) * max(count - 1, 1)).toDouble().coerceIn(0.0, max(count - 1, 0).toDouble())

    /** The part of the screen that turns the wheel by dragging its rows: the ladder's, stopped short of the dial where there is one. */
    val wheelHitFrame: Rect get() = wheel.wheelHitFrame.let { if (dial == null) it else it.copy(right = columnX + 24) }

    /** The enlarged entry, for its accessibility element. */
    val focusFrame: Rect get() = rect(wheel.rimX - 24, wheel.focusY - 62, columnX - wheel.rimX + 30, 136f)

    companion object {
        val phone = SequenceGeometry(LadderGeometry.phone, termOffset = 20f, nameOffset = 64f, columnX = 342f, dial = null)
        val desktop = SequenceGeometry(LadderGeometry.desktop, termOffset = 22f, nameOffset = 72f, columnX = 560f, dial = Dial(Offset(925f, 412f), 226f))

        fun standard(layout: LayoutClass): SequenceGeometry = if (layout == LayoutClass.Desktop) desktop else phone
    }
}
