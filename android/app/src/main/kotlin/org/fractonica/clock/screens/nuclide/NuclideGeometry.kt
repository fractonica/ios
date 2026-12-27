package org.fractonica.clock.screens.nuclide

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.fractonica.kit.Libration
import org.fractonica.kit.MoonFrame
import org.fractonica.look.LayoutClass
import org.fractonica.look.rect
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Where everything on the NUCLIDE screen is: the flower and its ring of stops, the reading (a line per period, then filling or
 * clearing) and the phase glyph of the period picked. The phone stacks them in its column; the desktop puts the flower right of the
 * rail and the glyph and the reading in a column of their own.
 */
data class NuclideGeometry(
    val layout: LayoutClass,
    /** The title's left edge and baseline. */
    val titleX: Float,
    val titleY: Float,
    /** The flower's centre, and the ring of stops round its petals. */
    val center: Offset,
    val ring: Float,
    /** The marks' scale: 1 at the lab's base size. */
    val unit: Float,
    /** The reading: the letters' centre, where the places start, the first line's baseline and the pitch. */
    val letterX: Float,
    val placeX: Float,
    val readingY: Float,
    val pitch: Float,
    /** The tappable band of a line: its left edge and width. */
    val rowX: Float,
    val rowWidth: Float,
    /** The phase glyph: the middle of its stem's top end, design points per glyph unit, and its caption's baseline. */
    val glyphTop: Offset,
    val glyphUnit: Float,
    val captionY: Float,
) {
    // The ring of stops

    /** The point of stop `k` of `stops` (0 at the top, then clockwise), `distance` out from the ring. */
    fun stop(k: Int, of: Int, distance: Float = 0f): Offset {
        val angle = 2 * PI * k / max(of, 1)
        return Offset(center.x + sin(angle).toFloat() * (ring + distance), center.y - cos(angle).toFloat() * (ring + distance))
    }

    /** The tick marks (others, the running one) and the numerals, out from the ring. */
    val tick: ClosedFloatingPointRange<Float> get() = 10 * unit..20 * unit
    val nowTick: ClosedFloatingPointRange<Float> get() = 8 * unit..32 * unit
    val numeralDistance: Float get() = 48 * unit

    /** Design points per glyph unit of the numerals (22 points tall at the base size). */
    val numeralUnit: Float get() = 4.4f * unit

    /** How far the flower, said with its anchor at the top, is turned for its anchor to stand at stop `anchor`, in degrees clockwise. */
    fun flowerTurn(anchor: Int, of: Int): Float = 360f * anchor / max(of, 1)

    /** The flower's scale, design points per flower unit: its petals' tips reach the ring. */
    fun flowerScale(flowerRadius: Double): Float = (ring / flowerRadius).toFloat()

    // The Earth's path (the other figure)

    /**
     * Half the side of the Moon's frame of 8 × 8 cells, centred where the flower is: the ring of stops' radius, so the frame stands as
     * wide as the flower's petals reach.
     */
    val skyHalf: Float get() = ring

    /** The frame's square. */
    val skyFrame: Rect get() = Rect(center, skyHalf)

    /** A cell's side. */
    val skyCell: Float get() = 2 * skyHalf / MoonFrame.cells

    /** A libration on the screen, as the Moon's sky is drawn (SPEC §19.1): lunar north up, the Moon's east (positive `l`) on the left. */
    fun skyPoint(point: Libration): Offset {
        val scale = skyHalf / MoonFrame.half
        return Offset(center.x - point.l * scale, center.y - point.b * scale)
    }

    /** The square of a cell: column 0 (east) at the left, row 0 (north) at the top. */
    fun skyCellRect(column: Int, row: Int): Rect = skyFrame.let { rect(it.left + column * skyCell, it.top + row * skyCell, skyCell, skyCell) }

    /** An angle of the sky in design points (the Earth's radius). */
    fun skyLength(degrees: Float): Float = degrees * skyHalf / MoonFrame.half

    /** The digits' baseline under the frame, and their left edge right of it. */
    val columnDigitsY: Float get() = skyFrame.bottom + 14 * unit
    val rowDigitsX: Float get() = skyFrame.right + 8 * unit

    // The reading

    /** The baseline of reading line `index` (the periods, then filling or clearing). */
    fun lineY(index: Int): Float = readingY + index * pitch

    /** The tappable band of line `index`. */
    fun rowFrame(index: Int): Rect = rect(rowX, lineY(index) - pitch * 0.72f, rowWidth, pitch)

    /** The flower and its stops, for its accessibility element. */
    val flowerFrame: Rect get() = Rect(center, ring + numeralDistance + 12)

    /** The glyph and its caption, for their accessibility element. */
    val glyphFrame: Rect get() = Rect(glyphTop.x - 70, glyphTop.y - 3 * glyphUnit, glyphTop.x + 70, captionY + 8)

    companion object {
        val phone = NuclideGeometry(
            LayoutClass.Phone, titleX = 20f, titleY = 85f, center = Offset(196.5f, 318f), ring = 132f, unit = 0.72f,
            letterX = 46f, placeX = 64f, readingY = 552f, pitch = 24f, rowX = 24f, rowWidth = 190f,
            glyphTop = Offset(300f, 562f), glyphUnit = 10f, captionY = 642f,
        )
        val desktop = NuclideGeometry(
            LayoutClass.Desktop, titleX = 132f, titleY = 58f, center = Offset(560f, 410f), ring = 262f, unit = 1f,
            letterX = 996f, placeX = 1018f, readingY = 452f, pitch = 30f, rowX = 966f, rowWidth = 240f,
            glyphTop = Offset(1080f, 296f), glyphUnit = 13f, captionY = 400f,
        )

        /** The figure alone, centred on (0, 0): the screen saver's. */
        fun figure(layout: LayoutClass): NuclideGeometry = standard(layout).copy(center = Offset.Zero)

        fun standard(layout: LayoutClass): NuclideGeometry = if (layout == LayoutClass.Desktop) desktop else phone
    }
}
