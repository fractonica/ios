package org.fractonica.kit

/**
 * The Earth seen from an observatory on the Moon at one instant (`frc_moon_view_t`, SPEC §19): where it stands in the Moon's frame
 * of 8 × 8 cells, how much of it is lit, the Moon's shadow on it. The view looks from the site to the Earth's centre with lunar
 * north up and the site's east on the left. The astronomy is the core's (float, no ephemeris files); this type only carries it.
 *
 * The pictures are the core's too: [rasterEarth] and [rasterMirror] return one [EarthInk] byte a pixel, never a colour, so a
 * client maps inks to its own palette.
 */
class MoonView private constructor(
    /** The instant seen. */
    val instant: Instant,
    private val raw: ByteArray,
) {
    /**
     * The view from the site at [siteLatitude], [siteLongitude] on the Moon (selenographic degrees, east positive; 0, 0 is Sinus
     * Medii, the centre of the near side).
     * @throws FractonicaException.OutOfRange outside 1000-01-01 ... 3000-01-01 (SPEC §19.2).
     * @throws FractonicaException.InvalidArgument for a latitude beyond 90 or a longitude beyond 360.
     */
    constructor(at: Instant, siteLatitude: Float = 0f, siteLongitude: Float = 0f) :
        this(at, Native.moonView(at.microseconds, siteLatitude, siteLongitude))

    private val facts = Native.moonViewFacts(raw)

    /**
     * The optical libration in degrees: where the Earth is in the frame (SPEC §19.1). Positive `l` is the Moon's east, drawn on the
     * left.
     */
    val libration = Libration(l = facts[0], b = facts[1])

    /** The same: where the Earth is in the frame. */
    val point: Libration get() = libration

    /** The cell the Earth is in: column 0 (east) ... 7, row 0 (north) ... 7, and `8 row + col`, two octal digits. */
    val column: Int get() = facts[2].toInt()
    val row: Int get() = facts[3].toInt()
    val cell: Int get() = facts[4].toInt()

    /** The Moon's shadow on the Earth. */
    val shadow: MoonShadow get() = MoonShadow.entries[facts[5].toInt()]

    /** Whether the lit part grows (from new Earth to full Earth). */
    val isWaxing: Boolean get() = facts[6] != 0f

    /** The share of the disc in daylight, 0 ... 1. */
    val lit: Float get() = facts[7]

    /** The Earth's angular radius from the site, degrees. */
    val angularRadius: Float get() = facts[8]

    // Pictures

    /**
     * The Earth as the observatory sees it, centred: the inks of the band [rows] of a [width] × [height] image, row by row ([width]
     * bytes a row). A band gets exactly the pixels the whole picture has there.
     * @throws FractonicaException.InvalidArgument for a band outside the image, a size beyond 65 535 or a style the core refuses.
     */
    fun rasterEarth(width: Int, height: Int, rows: IntRange = 0 until height, style: EarthStyle): ByteArray =
        raster(mirrored = false, width, height, rows, style)

    /**
     * The mirror pair (a symbol of the time of day): the upper disc is the Earth's left half beside its mirror image, the lower disc
     * its right half beside its own. A disc's centre is 1.12 radii above or below the middle of the image; with the radius
     * `width / 2.24` and `height = 2 width`, each disc fills one square half of the image, the upper rows `0 ..< width`, the lower
     * `width ..< 2 width`. Bands and errors as [rasterEarth].
     */
    fun rasterMirror(width: Int, height: Int, rows: IntRange = 0 until height, style: EarthStyle): ByteArray =
        raster(mirrored = true, width, height, rows, style)

    private fun raster(mirrored: Boolean, width: Int, height: Int, rows: IntRange, style: EarthStyle): ByteArray = Native.raster(
        raw, mirrored, width, height, y0 = rows.first, rows = rows.last - rows.first + 1,
        style.draw.rawValue, style.mirror.ordinal, style.radius, style.line, style.anchorLatitude, style.anchorLongitude,
    )

    companion object {
        /**
         * The libration at `steps + 1` instants, evenly spaced, both ends included. For a cycle's path, the ends are its own: within
         * one Saros interval its sub-cycles are evenly spaced too, so point `k * steps / m` starts sub-cycle `k` of `m` (a Nuclide: 308
         * steps, 4 a Helion).
         * @throws FractonicaException.InvalidArgument for no steps, more than 65 535, or [to] before [from].
         * @throws FractonicaException.OutOfRange outside 1000-01-01 ... 3000-01-01.
         */
        fun path(from: Instant, to: Instant, steps: Int): List<Libration> {
            val raw = Native.moonPath(from.microseconds, to.microseconds, steps)
            return List(raw.size / 2) { Libration(raw[2 * it], raw[2 * it + 1]) }
        }
    }
}

/**
 * Where the Earth stands in the Moon's frame: the optical libration in degrees (SPEC §19.1). Positive [l] is the Moon's east,
 * drawn on the left; positive [b] its north, drawn up.
 */
data class Libration(val l: Float, val b: Float) {
    /** The cell it is in. A point outside the frame is in the nearest edge cell. */
    val cell: MoonCell get() = Native.moonCell(l, b).let { MoonCell(column = it[0], row = it[1], index = it[2]) }
}

/**
 * A cell of the Moon's frame: column 0 (east) ... 7, row 0 (north) ... 7, and its index `8 row + column` (two octal digits, row
 * first).
 */
data class MoonCell(val column: Int, val row: Int, val index: Int)

/**
 * The Moon's frame (SPEC §19.1): `|l|`, `|b|` up to [half] degrees, in [cells] × [cells] cells of [cellDegrees], each wider than
 * the Earth ever is from the Moon.
 */
object MoonFrame {
    /** Cells a side: 8 (`FRC_FRAME_CELLS`). */
    const val cells = 8

    /** Its half width, degrees: 8.25 (`FRC_FRAME_HALF`). */
    const val half = 8.25f

    /** A cell's side, degrees: 2.0625 (`FRC_FRAME_CELL`). */
    const val cellDegrees = 2.0625f
}

/** The Moon's shadow on the Earth (`frc_shadow_kind_t`). */
enum class MoonShadow {
    None,

    /** The penumbra only: the axis misses the Earth. */
    Partial,

    /** The antumbra on the ground. */
    Annular,

    /** The umbra on the ground. */
    Total,
}

/** What a picture of the Earth draws (`FRC_DRAW_*`): a set, `EarthDraw.land + EarthDraw.night`. */
@JvmInline
value class EarthDraw(val rawValue: Int) {
    operator fun plus(other: EarthDraw): EarthDraw = EarthDraw(rawValue or other.rawValue)

    operator fun minus(other: EarthDraw): EarthDraw = EarthDraw(rawValue and other.rawValue.inv())

    /** Whether everything of [other] is in this. */
    operator fun contains(other: EarthDraw): Boolean = rawValue and other.rawValue == other.rawValue

    companion object {
        val land = EarthDraw(0x0001)
        val night = EarthDraw(0x0002)

        /** The equator, the tropics, the polar circles. */
        val grid = EarthDraw(0x0004)
        val terminator = EarthDraw(0x0008)
        val shadow = EarthDraw(0x0010)
        val subsolar = EarthDraw(0x0020)
        val anchor = EarthDraw(0x0040)

        /** The axis and the visible pole; the mirror pair's middle line. */
        val axis = EarthDraw(0x0080)
        val limb = EarthDraw(0x0100)
        val all = EarthDraw(0x01FF)
    }
}

/** How the mirror pair is cut (`FRC_MIRROR_*`). */
enum class EarthMirror {
    /** Along the view's vertical, lunar north (the default). */
    View,

    /** Along the Earth's axis, turned upright. */
    Axis,
}

/** How to draw the Earth (`frc_earth_style_t`). */
data class EarthStyle(
    val draw: EarthDraw,
    val mirror: EarthMirror = EarthMirror.View,
    /** The disc's radius in pixels; 0 fits it to the image. */
    val radius: Float = 0f,
    /** Line width in pixels, 1...255. */
    val line: Int = 1,
    /** Degrees, for [EarthDraw.anchor]. */
    val anchorLatitude: Float = 0f,
    val anchorLongitude: Float = 0f,
)

/**
 * What a pixel of a picture of the Earth shows (`frc_ink_t`). Below [firstMark] the Earth's surface, a combination of the five
 * flags (0 is empty space); from it, marks drawn over it, one value each. Every ink is below [count], so a table of 64 colours
 * covers them all: `table[pixel.toInt()]`.
 */
object EarthInk {
    const val space = 0x00

    /** On the disc. */
    const val earth = 0x01

    /** Land (else ocean). */
    const val land = 0x02

    /** The Sun below the horizon. */
    const val night = 0x04

    /** In the Moon's penumbra. */
    const val penumbra = 0x08

    /** In its umbra or antumbra. */
    const val umbra = 0x10

    /** The first mark: inks from here on are not the surface. */
    const val firstMark = 0x20
    const val limb = 0x20
    const val terminator = 0x21
    const val equator = 0x22
    const val tropic = 0x23
    const val polar = 0x24

    /** The axis beyond the poles. */
    const val axis = 0x25

    /** The pole that faces the Moon. */
    const val pole = 0x26
    const val subsolar = 0x27
    const val anchor = 0x28
    const val anchorFar = 0x29

    /** The mirror pair's middle line. */
    const val mirror = 0x2A

    /** Inks there are: every one is below this. */
    const val count = 0x40
}
