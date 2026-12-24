package org.fractonica.clock.drawing

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.fractonica.clock.model.CentreEarth
import org.fractonica.kit.Catalogue
import org.fractonica.kit.EarthDraw
import org.fractonica.kit.EarthInk
import org.fractonica.kit.EarthMirror
import org.fractonica.kit.EarthStyle
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.kit.MoonView
import org.fractonica.kit.attempt
import org.fractonica.look.Globe
import org.fractonica.look.Ink
import org.fractonica.look.LocalDesignSpace
import org.fractonica.look.LocalTheme
import org.fractonica.look.Theme
import java.nio.ByteBuffer
import java.util.stream.IntStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The Earth seen from the Moon (SPEC §19) as NOW shows it at the instrument's centre: whole, or one disc of the mirror
 * pair. The picture is the core's raster of inks ([MoonView.rasterEarth], [MoonView.rasterMirror]: the astronomy, the land,
 * night and the Moon's shadow are all the core's); this file only paints the inks in the theme's [Globe] colours and places
 * the image.
 *
 * The core's inks have hard edges, so the raster is made at [SAMPLES] pixels for each of the picture's and averaged: black
 * against white, a coast or a terminator would show its steps. It is made in bands, side by side on the processor's cores
 * (the core draws any band by itself). It is drawn at the start of the running Flavon (about 20 s, in which the Earth turns
 * a sixth of a pixel at the centre of the phone's disc) and kept: a new picture is made when the Flavon, the view, the size
 * or the theme changes, not at every redraw. While time runs, the next Flavon's is made beforehand, so that no frame waits.
 *
 * Unlike the iPhone's, no picture is made on the main thread: [rememberGlobe] shows the one before until the new one is there.
 */
object GlobeRenderer {
    /** What the face shows: land, night and the Moon's shadow, and the limb. No axis: the mirror pair's discs come without their middle line. */
    val face: EarthDraw = EarthDraw.land + EarthDraw.night + EarthDraw.shadow + EarthDraw.limb

    /**
     * The square a disc is drawn in, in radii: the core lays each disc of the mirror pair in a box 2.24 radii wide
     * (`frc_raster_mirror`), and the whole Earth is given the same box.
     */
    const val BOX = 2.24f

    /** The picture's pixels per design point, at least. */
    const val MINIMUM_PIXELS_PER_POINT = 2f

    /** The largest side of a picture, in pixels. */
    const val MAXIMUM_SIDE = 960

    /** Raster pixels for each pixel of the picture, along a side. */
    const val SAMPLES = 2

    /** Bands the raster is made in. */
    private const val BANDS = 12

    /** What a picture shows, and how large. */
    data class Key(val instant: Instant, val picture: CentreEarth, val side: Int, val line: Int, val theme: String)

    /** The picture of `picture` at `instant` for a disc of `radius` design points: one for the whole of the running Flavon. */
    fun key(
        clock: Catalogue, at: Instant, picture: CentreEarth, radius: Float, pixelsPerPoint: Float, theme: Theme, next: Boolean = false,
    ): Key? {
        val density = max(pixelsPerPoint, MINIMUM_PIXELS_PER_POINT)
        val side = (BOX * radius * density).roundToInt().coerceIn(16, MAXIMUM_SIDE)
        val line = max(1, (theme.line.engraving * side / (BOX * radius)).roundToInt())
        val flavon = attempt { clock.cycle(Level.flavon, at) }
        if (next && flavon == null) return null
        return Key((if (next) flavon?.end else flavon?.start) ?: at, picture, side, line, theme.name)
    }

    /**
     * The picture, made now unless it is kept; `null` where the core has no view (outside 1000 ... 3000). It takes a while:
     * never on the main thread.
     */
    fun image(clock: Catalogue, at: Instant, picture: CentreEarth, radius: Float, pixelsPerPoint: Float, theme: Theme): Bitmap? =
        key(clock, at, picture, radius, pixelsPerPoint, theme)?.let { image(it, theme.globe) }

    /** The same for what [key] names. */
    fun image(key: Key, globe: Globe): Bitmap? {
        GlobeCache.image(key)?.let { return it }
        val pixels = pixels(key, globe) ?: return null
        val image = Bitmap.createBitmap(key.side, key.side, Bitmap.Config.ARGB_8888)
        image.copyPixelsFromBuffer(ByteBuffer.wrap(pixels))
        GlobeCache.keep(image, key)
        return image
    }

    /** Draws the picture with its disc of `radius` centred on `center`. */
    fun draw(image: Bitmap, center: Offset, radius: Float, opacity: Float = 1f, ink: Ink) =
        ink.image(image, Rect(center, BOX * radius / 2), opacity)

    // The core's raster

    /**
     * Rows `rows` of the raster `side` × `side` inks: the whole Earth, or the upper (left half) or lower (right half) disc of
     * the mirror pair, which the core lays in the two square halves of a picture twice as tall when the radius is the width
     * over 2.24.
     */
    private fun raster(view: MoonView, picture: CentreEarth, side: Int, rows: IntRange, line: Int): ByteArray {
        val style = EarthStyle(face, EarthMirror.View, radius = side / BOX, line = line)
        if (picture == CentreEarth.Whole) return view.rasterEarth(side, side, rows, style)
        val first = if (picture == CentreEarth.LeftHalf) 0 else side
        return view.rasterMirror(side, 2 * side, first + rows.first..first + rows.last, style)
    }

    // Painting

    /**
     * The picture, premultiplied RGBA, a byte a channel: each pixel the mean of its samples' colours, empty space clear.
     * `null` where the core has no view.
     */
    fun pixels(key: Key, globe: Globe): ByteArray? {
        val view = attempt { MoonView(key.instant) } ?: return null
        val side = key.side
        val table = colours(globe)
        val count = min(BANDS, side)
        val out = ByteArray(4 * side * side)
        attempt {
            IntStream.range(0, count).parallel().forEach { band ->
                val rows = band * side / count until (band + 1) * side / count
                val inks = raster(view, key.picture, side * SAMPLES, rows.first * SAMPLES until (rows.last + 1) * SAMPLES, key.line * SAMPLES)
                average(inks, table, out, 4 * side * rows.first, side, rows.count())
            }
        } ?: return null
        return out
    }

    /** One band's inks as `rows` rows of the picture. */
    private fun average(inks: ByteArray, table: IntArray, out: ByteArray, from: Int, side: Int, rows: Int) {
        val fine = side * SAMPLES
        val whole = SAMPLES * SAMPLES
        val mask = EarthInk.count - 1
        var pixel = from
        for (row in 0 until rows) {
            for (column in 0 until side) {
                // Two channels at a time, 16 bits each: the sums of a few bytes fit.
                var high = 0
                var low = 0
                for (y in 0 until SAMPLES) {
                    val start = (row * SAMPLES + y) * fine + column * SAMPLES
                    for (x in 0 until SAMPLES) {
                        val colour = table[inks[start + x].toInt() and mask]
                        high += (colour ushr 8) and 0x00FF00FF
                        low += colour and 0x00FF00FF
                    }
                }
                out[pixel++] = ((high ushr 16) / whole).toByte()
                out[pixel++] = ((low ushr 16) / whole).toByte()
                out[pixel++] = ((high and 0xFFFF) / whole).toByte()
                out[pixel++] = ((low and 0xFFFF) / whole).toByte()
            }
        }
    }

    /**
     * The colour of every ink as `0xRRGGBBAA`: the surface by its flags, the marks by what they are, empty space clear. Land
     * is light by day and dark by night, the ocean the other way round; the Moon's shadow takes the face towards those
     * inverted colours ([Globe]).
     */
    fun colours(globe: Globe): IntArray {
        val table = IntArray(EarthInk.count)
        for (ink in 1 until EarthInk.firstMark) {
            if (ink and EarthInk.earth == 0) continue
            val land = ink and EarthInk.land != 0
            val night = ink and EarthInk.night != 0
            // Night inverts the two, so land by night is as the ocean by day.
            val colour = if (land != night) globe.light else globe.dark
            val inverted = if (land != night) globe.dark else globe.light
            // The shadow falls on the day side; where it is night already it changes nothing.
            val shown = when {
                night -> colour
                ink and EarthInk.umbra != 0 -> mix(colour, inverted, globe.umbra)
                ink and EarthInk.penumbra != 0 -> mix(colour, inverted, globe.penumbra)
                else -> colour
            }
            table[ink] = opaque(shown)
        }
        for (ink in EarthInk.firstMark until EarthInk.count) table[ink] = opaque(globe.mark)
        table[EarthInk.limb] = opaque(globe.limb)
        table[EarthInk.mirror] = opaque(globe.mirror)
        return table
    }

    private fun opaque(colour: Int): Int = colour shl 8 or 0xFF

    /** `over` laid on `base` with opacity `amount`, channel by channel. */
    private fun mix(base: Int, over: Int, amount: Double): Int {
        var out = 0
        for (shift in intArrayOf(16, 8, 0)) {
            val a = (base shr shift) and 0xFF
            val b = (over shr shift) and 0xFF
            out = out or ((a + (b - a) * amount).roundToInt() shl shift)
        }
        return out
    }
}

/** The last few pictures of the Earth, by what they show. */
private object GlobeCache {
    /** The three views of one Flavon and of the next. */
    private const val CAPACITY = 6
    private val images = LinkedHashMap<GlobeRenderer.Key, Bitmap>()

    @Synchronized
    fun image(key: GlobeRenderer.Key): Bitmap? = images[key]

    @Synchronized
    fun keep(image: Bitmap, key: GlobeRenderer.Key) {
        images.remove(key)
        images[key] = image
        if (images.size > CAPACITY) images.remove(images.keys.first())
    }
}

/**
 * The Earth for a disc of `radius` design points, for a canvas to draw: `null` until the first picture is made and where
 * there is none; then always the last one made, while the next is on its way.
 *
 * @param instant read in a derived state: the clock's tick composes nothing, only a new Flavon does.
 * @param ahead whether to make the next Flavon's picture too: where time runs.
 */
@Composable
fun rememberGlobe(clock: Catalogue, picture: CentreEarth, radius: Float, ahead: Boolean, instant: () -> Instant): State<Bitmap?> {
    val theme = LocalTheme.current
    val pixelsPerPoint = LocalDesignSpace.current.scale * LocalDensity.current.density
    val moment by rememberUpdatedState(instant)
    val key by remember(clock, picture, radius, pixelsPerPoint, theme) {
        derivedStateOf { GlobeRenderer.key(clock, moment(), picture, radius, pixelsPerPoint, theme) }
    }
    val shown = remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(key, ahead) {
        val wanted = key
        shown.value = wanted?.let { withContext(Dispatchers.Default) { GlobeRenderer.image(it, theme.globe) } }
        if (ahead) withContext(Dispatchers.Default) {
            GlobeRenderer.key(clock, moment(), picture, radius, pixelsPerPoint, theme, next = true)?.let { GlobeRenderer.image(it, theme.globe) }
        }
    }
    return shown
}
