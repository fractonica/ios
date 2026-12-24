package org.fractonica.look

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * THE token table: every colour, typeface, line weight and glow of the apps.
 *
 * No colour or font is written anywhere else. A composable takes the theme from [LocalTheme], a renderer from
 * [Ink.theme]. The names are those of design/astrolabe/DESIGN.md §2-4; a second theme (Basalt) is another value of this
 * same type, chosen with `--theme basalt`.
 */
data class Theme(
    val name: String,
    val palette: Palette,
    val type: Typography,
    val line: LineWeights,
    val glow: Glow,
    /** The Earth seen from the Moon at the instrument's centre (SPEC §19). */
    val globe: Globe,
    /**
     * The smallest engraved size, in design points, that [engraved] sets: 0 at the design's own scale. A canvas raises
     * it where the phone design is drawn smaller than designed ([DesignSpace.engravedFloor]).
     */
    val engravedFloor: Float = 0f,
) {
    companion object {
        val astrolabe = astrolabeTheme()
        val basalt = basaltTheme()

        /** The theme a `--theme` argument names; Astrolabe for anything else. */
        fun named(name: String?): Theme = if (name == basalt.name) basalt else astrolabe
    }
}

/** Colour tokens (DESIGN.md §2). Light means elapsed; engraving means not yet. */
data class Palette(
    /** The screen. */
    val void: Color,
    /** Centre of the radial vignette behind the instrument. */
    val plate: Color,
    /** Machining marks, list leaders. */
    val etch1: Color,
    /** Engraved hairline: nested arcs to come, carriers, rules, empty slots. */
    val etch2: Color,
    /** Strong engraving: first-level arcs to come, ticks, inactive sigils. */
    val etch3: Color,
    /** Secondary text and the unit letters inside a reading. */
    val ash: Color,
    /** Numerals and names; beads of completed children. */
    val bone: Color,
    /** The one cold light: elapsed first-level arcs, focus marks. */
    val lumen: Color,
    /** Lumen at rest: elapsed nested arcs, the lit part of a counter slot. */
    val lumenMid: Color,
    /** Elapsed part of a carrier; completed slots on minor counter rings. */
    val lumenDim: Color,
    /** Completed slots on major counter rings. */
    val lumenEtch: Color,
    /** The lit part of the current slot on a major counter ring. */
    val lumenMajor: Color,
    /** The point of now and the next threshold. */
    val now: Color,
    /** The core of the point of now. */
    val nowCore: Color,
    /** The Sun: sync odometer, sync ring, Pentad mark. Nothing else. */
    val sol: Color,
    /** The Sun, completed or inactive. */
    val solDim: Color,
    /** Engraved labels of the Sun's block. */
    val solLabel: Color,
    /** Empty slots of the Sun's ring. */
    val solEmpty: Color,
    /** Rung ζ1 (656 nm) only. */
    val hAlpha: Color,
    /** Every Earth translation. */
    val earth: Color,
    /** Limb letters of levels that are not units. */
    val between: Color,
    /** Letters on the major counter rings. */
    val majorLabel: Color,
    /** Major names that are not the finest one, in the desktop column. */
    val majorName: Color,
    /** A level's seal where levels are listed (ladder rows, the lens's lineage). */
    val seal: Color,
    /** Names in a list that are not the leading one (the lens's media). */
    val listText: Color,
)

/** The weights the design uses (CSS numbers). */
object Weight {
    const val THIN = 100
    const val LIGHT = 300
    const val REGULAR = 400
    const val MEDIUM = 500
    const val SEMIBOLD = 600
    const val BOLD = 700
}

/**
 * The faces (DESIGN.md §3): a reading face for numerals and Greek, an engraved face for capitals, and the face of the
 * Earth translations.
 */
data class Typography(
    val reading: Face,
    val engraved: Face,
    val earth: Face,
    /** Weight of the big reading: thin. */
    val readingWeight: Int,
    /** Weight of values, countdowns and the reading's trailing terms. */
    val valueWeight: Int,
    /** Weight of Earth translations. */
    val earthWeight: Int,
    /** Weight of engraved words. */
    val engravedWeight: Int,
    /** Tracking of engraved words, in em (0.24), and of the date line (0.30). */
    val engravedTracking: Float,
    val dateTracking: Float,
    /** Whether the engraved face has Greek letters. When it has not, a level letter inside an engraved run is set in the reading face. */
    val engravedHasGreek: Boolean,
)

/** Line weights in points (DESIGN.md §4). All caps and joins are round. */
data class LineWeights(
    /** Machining marks, the alidade. */
    val hairline: Float,
    /** Carriers, rules, nested arcs, engraving. */
    val engraving: Float,
    /** The elapsed part of a carrier. */
    val carrierLit: Float,
    /** Counter rings of the major periods / of the minor ones. */
    val counterMajor: Float,
    val counterMinor: Float,
    /** The lit part of the current slot is this much heavier. */
    val currentSlotFactor: Float,
    /** Ticks and graduations. */
    val tick: Float,
    /** Sigils and marks of the interface. */
    val sigil: Float,
    /** The hero line: first-level arcs of the focused ring. */
    val heroPhone: Float,
    val heroDesktop: Float,
    /** First-level arcs still to come. */
    val heroToCome: Float,
    /** Nested arcs by depth below the hero: grandchildren, great-grandchildren, deeper. */
    val nested: List<Float>,
    /** Opacity of elapsed nested arcs, same order. */
    val nestedOpacity: List<Float>,
)

/** The glow (DESIGN.md §2): one Gaussian blur of the same path under the crisp stroke. An opacity of 0 switches that glow off. */
data class Glow(
    /** Blur sigma in points. */
    val radiusPhone: Float,
    val radiusDesktop: Float,
    /** First-level elapsed arcs. */
    val arc: Float,
    /** Phase glyphs. */
    val glyph: Float,
    /** The point of now. */
    val now: Float,
    /** Planets on the counter rings. */
    val planet: Float,
)

/**
 * The colours of the Earth seen from the Moon (the core's rasters, SPEC §19: one ink a pixel) in two colours. **Night
 * does not darken, it inverts**: by day the land is light and the ocean dark, by night the land is dark and the ocean
 * light, and the terminator is where the two change places. The Moon's shadow is a night too: it takes the face towards
 * the inverted colours, in part in the penumbra and wholly in the umbra. Tokens are `0xRRGGBB`: the picture is painted
 * pixel by pixel (`GlobeRenderer`), not through [Color].
 */
data class Globe(
    /** The day's land and the night's ocean. */
    val light: Int,
    /** The day's ocean and the night's land. */
    val dark: Int,
    /** How far the Moon's shadow inverts the face, 0..1: the penumbra, and the umbra (or antumbra). */
    val penumbra: Double,
    val umbra: Double,
    /** The disc's edge. */
    val limb: Int,
    /** The mirror pair's middle line. */
    val mirror: Int,
    /** Any other mark the core draws (the axis, a pole). */
    val mark: Int,
)

/** The token table in force. Set once at the root. */
val LocalTheme = staticCompositionLocalOf { Theme.astrolabe }

/** A colour from a design token written as `0xRRGGBB` (sRGB). Used only by the theme files. */
internal fun token(hex: Int): Color = Color(0xFF000000.toInt() or hex)
