package org.fractonica.clock.stories

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import org.fractonica.clock.drawing.GlobeRenderer
import org.fractonica.clock.model.CentreEarth
import org.fractonica.kit.Catalogue
import org.fractonica.kit.DateForm
import org.fractonica.kit.Instant
import org.fractonica.kit.Unit
import org.fractonica.kit.attempt
import org.fractonica.look.Ink
import org.fractonica.look.InkTextStyle
import org.fractonica.look.LayoutClass
import org.fractonica.look.LocalTheme
import org.fractonica.look.TextAnchor
import org.fractonica.look.Theme
import org.fractonica.look.letter
import org.fractonica.look.spoken
import org.fractonica.look.text
import org.fractonica.look.textWidth
import org.fractonica.look.value
import java.util.concurrent.CompletableFuture
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * What a story's picture says of its moment: the Helion's name and two lines of the core's (docs/design/tabs-alarms-stories.md,
 * D26). Fractonica only, in both modes: a file leaves the app.
 */
data class StoryReading(
    /** `Jesse`: the running Helion's name; empty where it has none. */
    val name: String,
    /** `δ#2 ε#7` */
    val date: String,
    /** `34η 29ι 8λ 41ν`: the moment to the Blink. */
    val time: String,
) {
    /** The three as one text, for assistive technology. */
    val spoken: String get() = listOf(name, date, time).filter(String::isNotEmpty).joinToString(", ")

    companion object {
        /** The lines at `at`; `null` outside the catalogue. */
        fun read(clock: Catalogue, at: Instant): StoryReading? {
            val date = attempt { clock.date(at) } ?: return null
            return StoryReading(
                name = date.helionName.orEmpty(),
                date = date.text(DateForm.ShortLetters, finest = Unit.Nuclide),
                time = listOf(Unit.Helion, Unit.Preon, Unit.Flavon, Unit.Blink).joinToString(" ", transform = date::term),
            )
        }
    }
}

/**
 * The frame of a story, in points, 360 across: a black strip with the mirrored Earth and the moment, and under it two squares,
 * the front camera's and the back one's (the owner, 2026-12-23). The same on every device: the cameras can be turned while a
 * story runs, and its shape is one.
 */
object StoryFrame {
    const val WIDTH = 360f

    /** The strip's height. */
    const val STRIP = 84f
    val size = Size(WIDTH, STRIP + 2 * WIDTH)

    /** The pixels a story is filmed at: three to a point, each square 1080 a side, as a camera gives it. */
    const val PIXELS_WIDTH = 1080
    const val PIXELS_HEIGHT = 2412

    /** The radius of each disc of the mirrored Earth. */
    const val EARTH = 32f

    /** How far the two discs stand from the picture's edges. */
    const val MARGIN = 12f

    /** How much of a picture `height` tall is the strip. */
    fun strip(of: Int): Int = (of * STRIP / size.height).roundToInt()

    /**
     * Where a picture of shape `picture` lies on a display whose front camera takes the uppermost `top` of it. A story of this
     * shape lies whole under the camera. Any other (the first ones had the shape of a screen) lies whole and in the middle, or
     * over all of the display where next to nothing of it is lost.
     */
    fun place(picture: Size, on: Size, top: Float = 0f): Rect {
        if (picture.width <= 0 || picture.height <= 0 || on.width <= 0 || on.height <= top) return Rect(Offset.Zero, on)
        val hasStrip = abs(picture.height / picture.width - size.height / size.width) < 0.01f
        val free = if (hasStrip) Rect(0f, top, on.width, on.height) else Rect(Offset.Zero, on)
        val across = free.width / picture.width
        val down = free.height / picture.height
        val covers = !hasStrip && max(across, down) / min(across, down) < 1.03f
        val scale = if (covers) max(across, down) else min(across, down)
        val shown = Size(picture.width * scale, picture.height * scale)
        return Rect(Offset(free.center.x - shown.width / 2, free.center.y - shown.height / 2), shown)
    }

    /**
     * A moment `after` seconds into a story that began at `start`: the same timeline in the system's unit, not Fractonica
     * arithmetic.
     */
    fun moment(start: Instant, after: Double): Instant = start.advanced((after * 1_000_000).roundToLong())
}

/** The Earth seen from the Moon as the core's mirror pair: its left half beside its own mirror image, and its right half beside its own. */
class StoryEarths(val left: Bitmap?, val right: Bitmap?)

/**
 * The strip at a story's top, on a canvas of [StoryFrame]'s points: the mirrored Earth at the moment shown, one disc at each
 * side, and between them the Helion's name, the date and the running time, on black (D25, D26, D27; the pair and the name are
 * the owner's, 2026-12-21, the strip 2026-12-23). The camera's live picture and the file are drawn by it, so both show the same.
 */
fun Ink.storyBand(reading: StoryReading, earths: StoryEarths) {
    canvas.save()
    canvas.clipRect(0f, 0f, StoryFrame.WIDTH, StoryFrame.STRIP)
    canvas.drawColor(palette.void.toArgb())
    val side = GlobeRenderer.BOX * StoryFrame.EARTH
    val middle = StoryFrame.STRIP / 2
    earths.left?.let { GlobeRenderer.draw(it, Offset(StoryFrame.MARGIN + side / 2, middle), StoryFrame.EARTH, ink = this) }
    earths.right?.let { GlobeRenderer.draw(it, Offset(StoryFrame.WIDTH - StoryFrame.MARGIN - side / 2, middle), StoryFrame.EARTH, ink = this) }
    // Where the core has no view the discs' places are kept, so that the lines stay in the middle.
    val room = StoryFrame.WIDTH - 2 * (StoryFrame.MARGIN + side)
    fun fitted(text: String, y: Float, least: Float, style: (Float) -> InkTextStyle) {
        val scale = (room / max(textWidth(text, style(1f)), 1f)).coerceIn(least, 1f)
        text(text, Offset(StoryFrame.WIDTH / 2, y), style(scale), TextAnchor.Middle)
    }
    // Without a name the two lines stand in the middle.
    val lift = if (reading.name.isEmpty()) 13.5f else 0f
    fitted(reading.name, 31.4f, 0.6f) { theme.letter(21f * it, palette.bone, theme.type.readingWeight) }
    fitted(reading.date, 49.4f - lift, 0.8f) { theme.value(11.5f * it, digits = palette.bone, letters = palette.ash) }
    fitted(reading.time, 68.9f - lift, 0.8f) { theme.value(15.5f * it, digits = palette.bone, letters = palette.ash) }
    canvas.restore()
}

/** The strip over the camera's live picture; as wide as it is made, and [StoryFrame.STRIP] tall at that scale. */
@Composable
fun StoryBand(reading: StoryReading, earths: StoryEarths, modifier: Modifier = Modifier) {
    val theme = LocalTheme.current
    Box(
        modifier.spoken("Moment", "story.moment") { reading.spoken }.drawBehind {
            drawIntoCanvas { StoryOverlay.draw(it.nativeCanvas, reading, earths, theme, size.width) }
        },
    )
}

/** The strip as a picture. */
object StoryOverlay {
    private const val PIXELS_PER_POINT = 6f

    /** What the Earth's two pictures are kept by: one pair for each Flavon, in which it turns a twelfth of a degree. */
    internal fun key(clock: Catalogue, at: Instant, theme: Theme, next: Boolean = false): GlobeRenderer.Key? =
        GlobeRenderer.key(clock, at, CentreEarth.LeftHalf, StoryFrame.EARTH, PIXELS_PER_POINT, theme, next)

    /** The mirrored Earth at a moment. It takes a while where it is not kept yet: never on the main thread. */
    fun earths(clock: Catalogue, at: Instant, theme: Theme): StoryEarths = earths(key(clock, at, theme), theme)

    internal fun earths(key: GlobeRenderer.Key?, theme: Theme): StoryEarths {
        fun disc(picture: CentreEarth): Bitmap? = key?.let { GlobeRenderer.image(it.copy(picture = picture), theme.globe) }
        return StoryEarths(disc(CentreEarth.LeftHalf), disc(CentreEarth.RightHalf))
    }

    /** The strip for a picture `width` pixels wide, by the strip's height at that scale. */
    fun image(reading: StoryReading, earths: StoryEarths, theme: Theme, width: Int): Bitmap {
        val image = Bitmap.createBitmap(width, StoryFrame.strip(width * StoryFrame.PIXELS_HEIGHT / StoryFrame.PIXELS_WIDTH), Bitmap.Config.ARGB_8888)
        draw(Canvas(image), reading, earths, theme, width.toFloat())
        return image
    }

    internal fun draw(canvas: Canvas, reading: StoryReading, earths: StoryEarths, theme: Theme, width: Float) {
        val scale = width / StoryFrame.WIDTH
        canvas.save()
        canvas.scale(scale, scale)
        Ink(canvas, theme, LayoutClass.Phone, scale, Offset.Zero).storyBand(reading, earths)
        canvas.restore()
    }
}

/**
 * The strip of a film that runs: each frame bears its own moment, read by the core. A new one is drawn when the reading changes,
 * each Blink (about nine frames), and the next Flavon's Earth is made beforehand and beside, so that no frame waits. On one
 * thread only.
 */
class StoryStrip(
    private val clock: Catalogue,
    private val theme: Theme,
    /** The moment a film's strip begins at, told that of its first frame: a pinned launch films at its own, not at the device's. */
    val onClock: (Instant) -> Instant = { it },
) {
    private var reading: StoryReading? = null
    private var shown: StoryEarths? = null
    private val made = HashMap<GlobeRenderer.Key, CompletableFuture<StoryEarths>>()

    /** The strip as it was last drawn; `null` before the first and outside the catalogue. */
    var picture: Bitmap? = null
        private set

    init {
        make(StoryOverlay.key(clock, onClock(Instant.now), theme))
    }

    /** Draws the strip of `at` for a film `width` pixels wide. Answers whether [picture] has changed. */
    fun follow(at: Instant, width: Int): Boolean {
        val now = StoryReading.read(clock, at) ?: return false
        if (now == reading && picture?.width == width) return false
        reading = now
        picture = StoryOverlay.image(now, earths(at), theme, width)
        return true
    }

    private fun earths(at: Instant): StoryEarths {
        val key = StoryOverlay.key(clock, at, theme) ?: return StoryEarths(null, null)
        val here = make(key)
        val next = StoryOverlay.key(clock, at, theme, next = true).also(::make)
        made.keys.retainAll { it == key || it == next }
        val last = shown
        // The one before is a twelfth of a degree off, which is better than a film that waits.
        return if (last != null && here?.isDone != true) last else (here?.join() ?: StoryEarths(null, null)).also { shown = it }
    }

    private fun make(key: GlobeRenderer.Key?): CompletableFuture<StoryEarths>? =
        key?.let { made.getOrPut(it) { CompletableFuture.supplyAsync { StoryOverlay.earths(it, theme) } } }
}
