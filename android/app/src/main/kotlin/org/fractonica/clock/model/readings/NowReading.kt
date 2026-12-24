package org.fractonica.clock.model.readings

import org.fractonica.clock.model.ShimCoreGaps
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Cycle
import org.fractonica.kit.Fractonica
import org.fractonica.kit.FractonicaDate
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.kit.Octant
import org.fractonica.kit.Pentad
import org.fractonica.kit.Quarter
import org.fractonica.kit.Sync
import org.fractonica.kit.Threshold
import org.fractonica.kit.attempt
import org.fractonica.kit.Unit as ClockUnit

/**
 * The words and numbers of the NOW screen around the instrument, read from the core at one instant. Every string here is the core's
 * text; the Earth translations are made separately, from the instants kept beside them (`NowEarth`), and only in Earth mode.
 */
data class NowReading(
    /** The Pentad leads the date as a weekday leads a civil one. `null` only outside the catalogue. */
    val pentad: Pentad?,
    /** `null` outside the catalogue; then [outOfCatalogue] is shown instead. */
    val live: Live?,
    /** `OUT OF CATALOGUE · α#1 – α#18` (design/README.md ruling 7). */
    val outOfCatalogue: String,
) {
    data class Live(
        /** The date; `date.text(DateForm.Full)` is what a screen reader says. */
        val date: FractonicaDate,
        /** The four major periods, Alpha first. */
        val majors: List<Major>,
        /** The minor terms of the stamp: `ε#7`, `34η`, `29ι`, `8λ`, `8ν`. */
        val terms: List<String>,
        /**
         * The running Helion's name (SPEC §15.7), set large at the top of NOW: `Jesse` in `34η`; in `77η`, which closes the circle of
         * names, `YHWH` in place of the core's `Jesus` (as SEQUENCE).
         */
        val helionName: String,
        /** What the name means in Hebrew, under it: `gift`, `he who is` for `YHWH` (the shim's, until the core writes it). */
        val helionMeaning: String,
        /** The next thresholds of the focus and of the level under it. */
        val countdowns: List<Countdown>,
        /** The Sun's numbers (said by the Sun's ring); `null` in a partial sync at the catalogue's edges. */
        val sun: SunFigures?,
        /** The Octant's (SPEC §18), at the foot of NOW where the Sun's block was (the owner, 2026-12-15). */
        val octant: OctantFigures?,
        /** What comes next across the coarser levels and the Sun, soonest first. */
        val upcoming: List<Upcoming>,
    )

    /** A major period as the date says it: `Delta Difracton`, `Node`. */
    data class Major(val level: Level, val name: String, val quarter: Quarter)

    /** The next threshold of one level, with its sibling counter. */
    data class Countdown(
        val level: Level,
        val cycle: Cycle,
        /**
         * The level's two-stroke quinary glyph (48 states; the desktop draws it beside the countdown), which replaced the pair of ternary
         * glyphs.
         */
        val glyph: ShimCoreGaps.QuinaryGlyph,
        val threshold: Threshold,
        /** `6ι 16λ`. */
        val span: String,
    )

    data class SunFigures(
        val sync: Sync,
        /** The Sun's two quinary glyphs (the shim's), which replaced the core's three ternary ones. */
        val odometer: ShimCoreGaps.QuinaryOdometer,
        /** The sync's number in digit groups: `4 820`. */
        val number: String,
        /**
         * The drift against civil days in whole Flavons, cut: `−2 398λ` (the design's `−6 236λ` is in the Flavons of SPEC 2.x, rounded).
         */
        val drift: String,
        /** The span to the sync's next quarter: `2η 24ι`. */
        val nextSpan: String,
    )

    /**
     * The Octant at the instant: its first four digits as one-stroke glyphs, its ordinal, the first six digits of its phase and of its
     * slip (the core's digits and texts, cut by the shim).
     */
    data class OctantFigures(
        val octant: Octant,
        /** The glyphs' states, coarsest first ([ShimCoreGaps.octantGlyphs]). */
        val glyphs: List<ShimCoreGaps.QuinaryState>,
        /** `414`. */
        val ordinal: String,
        /** `144 520`. */
        val phase: String,
        /** `142 020`. */
        val slip: String,
    ) {
        constructor(octant: Octant) : this(
            octant = octant,
            glyphs = (1..ShimCoreGaps.octantGlyphs).map { ShimCoreGaps.octalGlyph(octant.digit(it)) },
            ordinal = ShimCoreGaps.octantOrdinal(octant),
            phase = ShimCoreGaps.octalLeading(octant.value, digits = ShimCoreGaps.octantDigitsWritten),
            slip = ShimCoreGaps.octalLeading(octant.slip, digits = ShimCoreGaps.octantDigitsWritten),
        )
    }

    /** One row of "next thresholds". */
    data class Upcoming(
        /** `null` is the Sun. */
        val level: Level?,
        val threshold: Threshold,
        val span: String,
    )

    /**
     * The numeral inside the Pentad mark (`II`), the core's numeral form. Empty for the Hypopentad, whose sign is the square alone.
     */
    val pentadNumeral: String get() = pentad?.numeral.orEmpty()

    companion object {
        fun read(clock: Catalogue, at: Instant, focus: Level): NowReading = NowReading(
            pentad = attempt { clock.pentad(at = at) },
            live = attempt { readLive(clock, at, focus) },
            outOfCatalogue = outOfCatalogueText(clock),
        )

        private fun readLive(clock: Catalogue, at: Instant, focus: Level): Live {
            val date = clock.date(at = at)
            val majors = listOf(Level.alpha, Level.beta, Level.gamma, Level.delta).map { level ->
                val cycle = clock.cycle(level, at = at)
                Major(level, cycle.name, cycle.quarter)
            }
            // A threshold the core has no instant for (nothing comes later: the catalogue's closing instant) is not listed: a label with
            // no value would announce something that does not exist.
            val countdowns = listOfNotNull(focus, focus.child).filter { it.isClockLevel }.mapNotNull { level ->
                val threshold = clock.nextThreshold(level, after = at)
                val falls = threshold.instant ?: return@mapNotNull null
                Countdown(
                    level = level,
                    cycle = clock.cycle(level, at = at),
                    glyph = ShimCoreGaps.quinaryGlyph(clock, level, at = at),
                    threshold = threshold,
                    span = clock.span(from = at, to = falls).text(),
                )
            }
            val sun = readSun(clock, at)
            return Live(
                date = date,
                majors = majors,
                // The stamp is nine terms, Alpha first; the reading is the minor five.
                terms = date.terms.drop(majors.size),
                helionName = if (ShimCoreGaps.isClosing(date.eta)) ShimCoreGaps.closingName else date.helionName.orEmpty(),
                helionMeaning = ShimCoreGaps.shownMeaning(date.eta).orEmpty(),
                countdowns = countdowns,
                sun = sun,
                octant = attempt { OctantFigures(clock.octant(at = at)) },
                upcoming = readUpcoming(clock, at, focus, sun),
            )
        }

        private fun readSun(clock: Catalogue, at: Instant): SunFigures? {
            val sync = attempt { clock.sync(at = at) } ?: return null
            val odometer = attempt { ShimCoreGaps.quinarySyncOdometer(clock, at = at) } ?: return null
            return SunFigures(
                sync = sync,
                odometer = odometer,
                number = Fractonica.countSigned(sync.number.toLong()),
                drift = driftText(clock, sync),
                nextSpan = spanText(clock, from = at, to = sync.next.instant),
            )
        }

        /** The four levels just coarser than the focus (fewer near Alpha) and the Sun, soonest first. */
        private fun readUpcoming(clock: Catalogue, at: Instant, focus: Level, sun: SunFigures?): List<Upcoming> {
            val coarser = generateSequence(focus.parent) { it.parent }.take(4).toList().mapNotNull { level ->
                val threshold = clock.nextThreshold(level, after = at)
                threshold.instant?.let { Upcoming(level, threshold, clock.span(from = at, to = it).text()) }
            }
            val sunRow = sun?.takeIf { it.sync.next.instant != null }?.let { Upcoming(level = null, it.sync.next, it.nextSpan) }
            return (listOfNotNull(sunRow) + coarser).soonestFirst()
        }

        /** Upcoming rows in the order they fall. */
        internal fun List<Upcoming>.soonestFirst(): List<Upcoming> = sortedBy { it.threshold.instant?.microseconds ?: Long.MAX_VALUE }

        /** The span to a boundary the core returned; empty at the catalogue's end. */
        internal fun spanText(clock: Catalogue, from: Instant, to: Instant?): String =
            to?.let { clock.span(from = from, to = it).text() }.orEmpty()

        /** A sync's drift against civil days in whole Flavons, cut: `−2 398λ`. */
        internal fun driftText(clock: Catalogue, sync: Sync): String =
            attempt { clock.span(from = sync.nominal, to = sync.start).text(ClockUnit.Flavon) }.orEmpty()

        /** `OUT OF CATALOGUE · α#1 – α#18`. */
        internal fun outOfCatalogueText(clock: Catalogue): String {
            fun name(index: Long) = attempt { Level.alpha.cycleName(index, short = true) }.orEmpty()
            return "OUT OF CATALOGUE · ${name(0)} – ${name(clock.cycleCount(Level.alpha) - 1)}"
        }
    }
}
