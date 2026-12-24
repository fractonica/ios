package org.fractonica.clock.design

import androidx.compose.ui.geometry.Offset
import org.fractonica.look.LayoutClass

/**
 * The measures of the instrument in design points (DESIGN.md §5–7), for one arrangement. All of the instrument's and
 * the limb's drawing reads its numbers from here, so a smaller instrument (the lens's inspector ring) is another value
 * of this type, not another renderer.
 */
data class InstrumentMetrics(
    /** Centre of the instrument. */
    val center: Offset,
    /** Radius R of the carrier of the hero ring. */
    val radius: Float,
    /** Nested levels drawn on the carrier: 2 on the phone, 3 on the desktop. */
    val nestDepth: Int,
    /** Gap between minor counter rings (g) and between major ones (gM). */
    val ringGap: Float,
    val majorRingGap: Float,
    /** The outermost counter ring never passes this radius; the gaps are compressed when a deep focus has more ancestors than fit. */
    val maxOuterRadius: Float,
    /** Whether this is the large (desktop) instrument: heavier hero line, larger beads, ticks and letters. */
    val isLarge: Boolean,
    /**
     * Points per glyph design unit of the centre: the design's unit of the pair of ternary glyphs; the quinary glyph that
     * replaced the pair is drawn at this times `GlyphRenderer.quinaryScale`, as tall as the pair.
     */
    val glyphUnit: Float,
    /** The limb: radius of the letters, degrees per letter, letters each side. */
    val limbRadius: Float,
    val limbStepDegrees: Float,
    val limbSpan: Int,
    /**
     * Whether the counter rings, the Sun's ring and the alidade are drawn (the orrery of DESIGN.md §5), and the cycle's
     * name above the centre. NOW draws neither: the outer rings were hard to read, and the name took the Earth's room.
     */
    val showsOrrery: Boolean = true,
    val showsWords: Boolean = true,
    /**
     * Whether the hero takes the orrery's room when there is no orrery: its nest reaches out to [maxOuterRadius] for
     * every focus, and the bezel and the centre grow with it (NOW).
     */
    val heroFillsOrrery: Boolean = false,
) {
    /** The same instrument with the design's orrery and words (DESIGN.md §5), its hero at R. */
    val withOrrery: InstrumentMetrics get() = copy(showsOrrery = true, showsWords = true, heroFillsOrrery = false)

    // Derived measures (the `big ? a : b` pairs of the design)

    /** The inner bezel sits at 0.71 R. */
    val bezelRadius: Float get() = radius * 0.71f

    /** The first counter ring sits at 1.37 R. */
    val firstRingRadius: Float get() = radius * 1.37f
    val beadRadius: Float get() = if (isLarge) 2.4f else 1.8f
    val nowPointRadius: Float get() = if (isLarge) 3.2f else 2.6f
    val graduationLength: Float get() = if (isLarge) 3.6f else 2.4f
    val longGraduationLength: Float get() = if (isLarge) 7f else 4.6f
    val thresholdTickLength: Float get() = if (isLarge) 9f else 6f
    val titleSize: Float get() = if (isLarge) 19f else 12.5f
    val ringLetterSize: Float get() = if (isLarge) 10f else 8f
    val ringLetterOffset: Float get() = if (isLarge) 12f else 9.5f
    val limbLetterSize: Float get() = if (isLarge) 16f else 13f
    val limbFocusLetterSize: Float get() = if (isLarge) 26f else 20f

    /** The limb's scale line runs this far inside the letters. */
    val limbRuleInset: Float get() = if (isLarge) 20f else 14f

    /** The index notch sits this far outside the letters. */
    val limbNotchOffset: Float get() = if (isLarge) 22f else 17f

    companion object {
        /** Phone: centre (196.5, 277), R 102, the limb on r 209 (DESIGN.md §7). NOW draws it without the orrery, its hero out to r 186.3. */
        val phone = InstrumentMetrics(
            center = Offset(196.5f, 277f), radius = 102f, nestDepth = 2, ringGap = 9.5f, majorRingGap = 6.5f, maxOuterRadius = 186.3f,
            isLarge = false, glyphUnit = 8.8f, limbRadius = 209f, limbStepDegrees = 8.2f, limbSpan = 5, showsOrrery = false,
            showsWords = false, heroFillsOrrery = true,
        )

        /** Desktop: centre (452, 384), R 172, the limb on r 352; on NOW without the orrery, its hero out to r 305.7. */
        val desktop = InstrumentMetrics(
            center = Offset(452f, 384f), radius = 172f, nestDepth = 3, ringGap = 13f, majorRingGap = 10.5f, maxOuterRadius = 305.7f,
            isLarge = true, glyphUnit = 12.7f, limbRadius = 352f, limbStepDegrees = 5.6f, limbSpan = 7, showsOrrery = false,
            showsWords = false, heroFillsOrrery = true,
        )

        /** The NOW screen's instrument for an arrangement. */
        fun standard(layout: LayoutClass): InstrumentMetrics = if (layout == LayoutClass.Desktop) desktop else phone

        /**
         * A bare ring of radius `radius` at `center`: the hero ring, its beads, bezel and glyphs, with two nested levels
         * and no orrery or words (the lens's inspector ring, R 54).
         */
        fun inspector(center: Offset, radius: Float): InstrumentMetrics = InstrumentMetrics(
            center, radius, nestDepth = 2, ringGap = 0f, majorRingGap = 0f, maxOuterRadius = radius * 1.37f, isLarge = false,
            glyphUnit = radius * 0.086f, limbRadius = 0f, limbStepDegrees = 8.2f, limbSpan = 0, showsOrrery = false, showsWords = false,
        )
    }
}
