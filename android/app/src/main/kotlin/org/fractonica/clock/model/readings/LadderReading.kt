package org.fractonica.clock.model.readings

import org.fractonica.clock.model.AppModel
import org.fractonica.kit.Band
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.kit.LevelKind
import org.fractonica.kit.SarosInterval
import org.fractonica.kit.attempt

/**
 * The static facts of one rung, as the ladder lists them and the lens repeats them (DESIGN.md §9, "Ladder"). Every text is the core's:
 * names, spans, rates and counts from its pure wording, Earth quantities from its ladder. Nothing here depends on the instant except
 * the Saros interval the Earth values and the band are laid from.
 */
data class RungReading(
    val level: Level,
    /** `ζ1`. */
    val name: String,
    /** `Helion` for a unit, else `null`. */
    val unitName: String?,
    val kind: LevelKind,
    val band: Band,
    /** `7 in ε1`: its cycles per parent cycle. `null` for the Alpha. */
    val inParent: String?,
    /** `36ι` (in the next finer unit) or, from the Blink down, `11 η1` (cycles of the next rung). `null` for the last rung. */
    val madeOf: String?,
    /** Its length as a span, down to the Blink: `1η`, `11η`. `null` finer. */
    val length: String?,
    /** Its exact rate: `1 per 58 500 Blinks`, `142 033 641 750 000 pB`. */
    val rate: String,
    /** The same to four digits where it is long: `1.420 × 10¹⁴ pB`. */
    val rateRounded: String,
    /** The Earth translation; `null` in pure mode (it is not even built). */
    val earth: Earth?,
) {
    /** EARTH MODE ONLY: period, frequency and light-in-vacuum length for the Saros interval at the cursor (`frc_format_period` …). */
    data class Earth(val period: String, val frequency: String, val length: String)

    /** The one rung that is visible light: ζ1, 656 nm (DESIGN.md §2, `h-alpha`). */
    val isVisibleLight: Boolean get() = band == Band.Visible

    /** Whether the instrument can be focused on it (design/README.md ruling 9). */
    val isFocusable: Boolean get() = level.index in AppModel.focusRange

    /**
     * What a list sets as the rung's size (design/README.md ruling 3), as wordings longest first: its span down to the Blink; below it,
     * its exact rate, then the core's rate to four digits. The renderer sets the first that fits its column (no wording is chosen by
     * picking the core's text apart).
     */
    val sizeWordings: List<String> get() = length?.let(::listOf) ?: rateWordings

    /** The rate alone, the same way: exact, then to four digits. */
    val rateWordings: List<String> get() = listOf(rate, rateRounded).distinct()

    /** `unit · no band · 11 in ζ`: the line under a rung's letter. */
    val caption: String get() = listOfNotNull(kind.text, band.name, inParent).joinToString(" · ")

    companion object {
        fun read(level: Level, interval: SarosInterval, earth: Boolean): RungReading = RungReading(
            level = level,
            name = level.name,
            unitName = level.unit?.name,
            kind = level.kind,
            band = level.band(interval),
            inParent = level.inParentText,
            madeOf = level.finerUnit?.let(level::countText) ?: level.childrenText,
            length = if (level <= Level.blink) level.span.text() else null,
            rate = level.rateText(),
            rateRounded = level.rateText(digits = 4),
            earth = if (earth) Earth(level.periodText(interval), level.frequencyText(interval), level.lengthText(interval)) else null,
        )
    }
}

/** The whole spectral ladder: 63 rungs for one Saros interval. */
data class LadderReading(val interval: SarosInterval, val rungs: List<RungReading>) {
    operator fun get(level: Level): RungReading = rungs[level.index]

    companion object {
        /**
         * The ladder for the Saros interval that holds [at] (the reference interval of SPEC §16 outside the catalogue).
         * @param earth build the Earth translations (Earth mode only).
         */
        fun read(clock: Catalogue, at: Instant, earth: Boolean): LadderReading = read(interval(clock, at), earth)

        fun read(interval: SarosInterval, earth: Boolean): LadderReading =
            LadderReading(interval, Level.all.map { RungReading.read(it, interval, earth) })

        /** The Saros interval the ladder is laid from at [at]. */
        fun interval(clock: Catalogue, at: Instant): SarosInterval = attempt { clock.interval(at = at) } ?: SarosInterval.reference
    }
}
