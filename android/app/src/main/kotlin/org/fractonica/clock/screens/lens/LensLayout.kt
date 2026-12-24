package org.fractonica.clock.screens.lens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.fractonica.look.LayoutClass
import org.fractonica.look.rect

/**
 * Where everything on the LENS is (DESIGN.md §7, "Lens").
 *
 * Phone, as designed: title block left (x 20), ring centre (268, 188) R 54, lineage strip y 356, data rows from y 414 at pitch 25,
 * media rows from y 573 at pitch 21.5, straight limb y 742. The desktop arrangement puts the title, a larger ring, the lineage and
 * the limb in the left half and the rows and the media in a column on the right.
 */
data class LensLayout(
    val layout: LayoutClass,

    // The title block.
    val titleX: Float,
    val titleY: Float,
    /** Baseline and size of the level's letter. */
    val letter: Offset,
    val letterSize: Float,
    /** Baselines of the name, the kind line and the epithet. */
    val nameY: Float,
    val nameSize: Float,
    val kindY: Float,
    val epithetY: Float,

    // The ring.
    val ringCenter: Offset,
    val ringRadius: Float,
    /** Sizes around the ring: the threshold glyphs' unit, the words, the values. */
    val thresholdGlyphUnit: Float,
    val thresholdWordSize: Float,
    val thresholdValueSize: Float,

    // The lineage: the row of the exact prefix, then the strip of seals.
    val lineageLeft: Float,
    val lineageRight: Float,
    val prefixY: Float,
    val lineageY: Float,
    /** x of the first seal, distance between seals, how many fit. */
    val sealX: Float,
    val sealPitch: Float,
    val sealCount: Int,

    // The data rows and the media.
    val rowsLeft: Float,
    val rowsRight: Float,
    val rowsY: Float,
    val rowPitch: Float,
    /** Rows that fit above the media. */
    val maxRows: Int,
    val mediaY: Float,
    val mediaRowsY: Float,
    val mediaPitch: Float,
    /** The logarithmic rule of the media: from x to x. */
    val ruleStart: Float,
    val ruleEnd: Float,

    // The straight limb.
    val limb: Offset,
    val limbSpan: Int,
    /** The first machining mark of the plate, outside the ring's labels. */
    val plateRadius: Float,
) {
    /** The ring's scale against the design's R 54: its offsets grow with it. */
    val ringScale: Float get() = ringRadius / 54

    // Frames (accessibility elements, the swipe-down area)

    val titleFrame: Rect get() = rect(titleX, titleY - 12, if (layout == LayoutClass.Desktop) 230f else 150f, epithetY - titleY + 22)

    val ringFrame: Rect get() = Rect(ringCenter, ringRadius * 2)

    val lineageFrame: Rect get() = rect(lineageLeft, prefixY - 12, lineageRight - lineageLeft, lineageY - prefixY + 44)

    fun rowFrame(index: Int): Rect = rect(rowsLeft, rowsY + index * rowPitch - rowPitch + 10, rowsRight - rowsLeft, rowPitch)

    val mediaFrame: Rect get() = rect(rowsLeft, mediaY - 12, rowsRight - rowsLeft, mediaRowsY - mediaY + 7 * mediaPitch)

    /** Everything above the limb: a swipe down anywhere here closes the lens. */
    val swipeFrame: Rect
        get() {
            val left = if (layout == LayoutClass.Desktop) 100f else 0f
            return rect(left, 110f, layout.designSize.width - left, limb.y - 150)
        }

    companion object {
        val phone = LensLayout(
            LayoutClass.Phone,
            titleX = 20f, titleY = 85f, letter = Offset(17f, 180f), letterSize = 78f, nameY = 214f, nameSize = 15f, kindY = 232f, epithetY = 244f,
            ringCenter = Offset(268f, 188f), ringRadius = 54f, thresholdGlyphUnit = 2.3f, thresholdWordSize = 6.8f, thresholdValueSize = 9.5f,
            lineageLeft = 20f, lineageRight = 373f, prefixY = 322f, lineageY = 356f, sealX = 34f, sealPitch = 325f / 6, sealCount = 7,
            rowsLeft = 20f, rowsRight = 373f, rowsY = 414f, rowPitch = 25f, maxRows = 5,
            mediaY = 551f, mediaRowsY = 573f, mediaPitch = 21.5f, ruleStart = 176f, ruleEnd = 284f,
            limb = Offset(196.5f, 742f), limbSpan = 4, plateRadius = 112f,
        )
        val desktop = LensLayout(
            LayoutClass.Desktop,
            titleX = 132f, titleY = 58f, letter = Offset(128f, 198f), letterSize = 104f, nameY = 238f, nameSize = 17f, kindY = 258f, epithetY = 271f,
            ringCenter = Offset(476f, 232f), ringRadius = 78f, thresholdGlyphUnit = 3.1f, thresholdWordSize = 7.5f, thresholdValueSize = 11f,
            lineageLeft = 132f, lineageRight = 650f, prefixY = 432f, lineageY = 474f, sealX = 148f, sealPitch = 54f, sealCount = 10,
            rowsLeft = 720f, rowsRight = 1210f, rowsY = 150f, rowPitch = 29f, maxRows = 7,
            mediaY = 400f, mediaRowsY = 428f, mediaPitch = 26f, ruleStart = 906f, ruleEnd = 1036f,
            limb = Offset(391f, 690f), limbSpan = 5, plateRadius = 160f,
        )

        fun standard(layout: LayoutClass): LensLayout = if (layout == LayoutClass.Desktop) desktop else phone
    }
}
