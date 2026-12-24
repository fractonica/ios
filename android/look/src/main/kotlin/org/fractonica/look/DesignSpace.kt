package org.fractonica.look

import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min

/**
 * The two arrangements of DESIGN.md §7. Every screen is drawn in the design space of its class and scaled as a whole.
 */
enum class LayoutClass(
    /** The size the design was drawn at, in points. */
    val designSize: Size,
    /**
     * The safe bands the design itself keeps at its top and bottom: the phone design is an iPhone 16 Pro's screen,
     * status bar and home indicator included; the desktop design has none.
     */
    val bandTop: Float,
    val bandBottom: Float,
) {
    /** 393 × 852, safe areas included (59 top, 34 bottom). */
    Phone(Size(393f, 852f), 59f, 34f),

    /** 1280 × 800: left rail, instrument, right column. A tablet, a wide window. */
    Desktop(Size(1280f, 800f), 0f, 0f);

    /** The word a launch argument uses. */
    val word: String get() = name.lowercase()

    companion object {
        /** The arrangement for a view of `size` dp: 700 wide or more is the desktop's, anything narrower the phone's. */
        fun fitting(size: Size): LayoutClass = if (size.width >= 700f) Desktop else Phone
    }
}

/** The view's insets that must stay clear (a camera's hole, the gesture bar), in dp. */
data class SafeArea(val top: Float = 0f, val bottom: Float = 0f)

/**
 * The mapping between the design's coordinates and the view's. **A view point is a dp.**
 *
 * Every screen is drawn in the fixed coordinates of DESIGN.md §7 and the whole drawing is scaled uniformly to fit the
 * view and centred. The root computes one of these from its size and provides it in [LocalDesignSpace]; nothing else
 * measures the screen.
 *
 * - Drawing: `DesignCanvas { … }` hands you an [Ink] already in design coordinates.
 * - Hit areas and accessibility: `Modifier.designFrame(rect)` places any composable on a rectangle in design coordinates.
 * - Gestures: [designPoint] converts a location in the full-size view back to design coordinates.
 */
data class DesignSpace(
    val layout: LayoutClass,
    /** The size of the view the design is fitted into, in dp. */
    val viewSize: Size,
    /** Dp per design point. */
    val scale: Float,
    /** Where the design's (0, 0) falls in the view, in dp. */
    val origin: Offset,
) {
    /** The design's own size (393 × 852 or 1280 × 800). */
    val designSize: Size get() = layout.designSize

    /**
     * The engraved size, in design points, under which no engraved word is set: where the phone design is drawn smaller
     * than designed, its smallest words grow back to 6.2 view points instead of shrinking with it. 0 where nothing needs it.
     */
    val engravedFloor: Float get() = if (layout == LayoutClass.Phone && scale < 1f) PHONE_ENGRAVED_MINIMUM / scale else 0f

    /** A design rectangle in view coordinates (dp). */
    fun viewRect(rect: Rect): Rect = Rect(
        origin.x + rect.left * scale, origin.y + rect.top * scale, origin.x + rect.right * scale, origin.y + rect.bottom * scale)

    /** A view location (dp) in design coordinates. */
    fun designPoint(point: Offset): Offset = Offset((point.x - origin.x) / scale, (point.y - origin.y) / scale)

    /** A location given in pixels, as pointer input gives it, in design coordinates. */
    fun designPoint(pixels: Offset, density: Float): Offset = designPoint(Offset(pixels.x / density, pixels.y / density))

    /** A design length in dp. */
    fun length(design: Float): Dp = (design * scale).dp

    companion object {
        /** The smallest engraved word on a phone, in dp (DESIGN.md §3: "never smaller than 6.2 pt on phone"). */
        const val PHONE_ENGRAVED_MINIMUM = 6.2f

        /**
         * Fits the design of `layout` (or of the class that suits `viewSize`) into a view.
         *
         * The desktop design is scaled uniformly to fit and centred. The phone design carries its own safe bands, with
         * nothing drawn in them. When the whole design fits the view at the scale its content needs, it is centred
         * whole; when it does not, the bands the device does not need are given back: the content between them is fitted
         * into the view's own safe area and the bands run off its edges.
         */
        fun fitting(viewSize: Size, layout: LayoutClass? = null, safeArea: SafeArea = SafeArea()): DesignSpace {
            val chosen = layout ?: LayoutClass.fitting(viewSize)
            val design = chosen.designSize
            val content = design.height - chosen.bandTop - chosen.bandBottom
            val available = viewSize.height - safeArea.top - safeArea.bottom
            val whole = min(viewSize.width / design.width, viewSize.height / design.height)
            val byContent = min(viewSize.width / design.width, available / content)
            var scale = if (chosen == LayoutClass.Phone) max(whole, byContent) else whole
            if (!scale.isFinite() || scale <= 0f) scale = 1f
            val x = (viewSize.width - design.width * scale) / 2
            val y = if (design.height * scale <= viewSize.height + 0.5f) {
                (viewSize.height - design.height * scale) / 2
            } else {
                // The content centred in the safe area; the bands overflow.
                safeArea.top + (available - content * scale) / 2 - chosen.bandTop * scale
            }
            return DesignSpace(chosen, viewSize, scale, Offset(x, y))
        }
    }
}

/** The design-to-view mapping of the screen being shown. */
val LocalDesignSpace = compositionLocalOf { DesignSpace.fitting(LayoutClass.Phone.designSize, LayoutClass.Phone) }

/**
 * Places a composable on a rectangle given in design coordinates. The parent must be a `Box` that fills the screen, with
 * its content at the top left (`contentAlignment = Alignment.TopStart`, the default).
 *
 * **Order matters, and it is the other way round than in SwiftUI**: this comes FIRST in the chain, then `clickable`,
 * `semantics` and the rest, which then cover the rectangle and nothing more.
 */
@Composable
@ReadOnlyComposable
fun Modifier.designFrame(rect: Rect): Modifier {
    val frame = LocalDesignSpace.current.viewRect(rect)
    return absoluteOffset(frame.left.dp, frame.top.dp).size(max(frame.width, 0f).dp, max(frame.height, 0f).dp)
}

/** The same for a square of side `2 × radius` centred on a design point. */
@Composable
@ReadOnlyComposable
fun Modifier.designFrame(center: Offset, radius: Float): Modifier =
    designFrame(Rect(center.x - radius, center.y - radius, center.x + radius, center.y + radius))

/** A rectangle from its corner and size, as the design writes one. */
fun rect(x: Float, y: Float, width: Float, height: Float): Rect = Rect(x, y, x + width, y + height)
