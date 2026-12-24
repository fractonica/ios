package org.fractonica.clock.model.readings

import org.fractonica.clock.model.EarthText
import org.fractonica.clock.model.ShimCoreGaps
import org.fractonica.clock.model.StampField
import org.fractonica.clock.model.readings.NowReading.Companion.soonestFirst
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Cycle
import org.fractonica.kit.CyclePoints
import org.fractonica.kit.Fractonica
import org.fractonica.kit.FractonicaDate
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.kit.Pentad
import org.fractonica.kit.Sync
import org.fractonica.kit.Threshold
import org.fractonica.kit.attempt
import java.time.ZoneId
import org.fractonica.kit.Unit as ClockUnit

/**
 * Everything the WAVE screen shows at one instant for one focus level, read from the core: the nine terms of the stamp, the cycles of
 * the focused level around the moment (the wave), the Sun's lane, and the next thresholds. Every string is the core's text. The Earth
 * translations are made separately, and only in Earth mode ([WaveEarth]).
 */
data class WaveReading(
    val focus: Level,
    /** `Helion wave`: the unit's name, or the letter's word for a level that is not a unit. */
    val title: String,
    /**
     * `9 θ · 36ι`: what one cycle of the focus is made of (its children, and their count in the next finer unit when that is a different
     * level).
     */
    val madeOf: String,
    /**
     * `null` outside the catalogue: the wave is then engraved, nothing lit, and [outOfCatalogue] replaces the stamp (design/README.md
     * ruling 7).
     */
    val live: Live?,
    /** `OUT OF CATALOGUE · α#1 – α#18`. */
    val outOfCatalogue: String,
) {
    data class Live(
        /** The date, for speech (`date.text(DateForm.Full)`). */
        val date: FractonicaDate,
        /** The nine terms of the stamp, Alpha first. */
        val terms: List<Term>,
        /** The cycle of the focus under the hairline. */
        val cycle: Cycle,
        /**
         * The cycles drawn, earliest first: the one under the hairline (`offset` 0) and its neighbours as far as the catalogue has them.
         */
        val laps: List<Lap>,
        /** The running cycles of the levels nested on the wave, coarsest first. */
        val nested: List<Cycle>,
        /** The thresholds of the cycle under the hairline. */
        val points: CyclePoints,
        val next: Threshold,
        /** The span to it: `6ι 16λ`. */
        val nextSpan: String,
        /** `null` in the partial syncs at the catalogue's edges. */
        val sun: SunLane?,
        /** What comes next across the levels around the focus and the Sun, soonest first. */
        val upcoming: List<NowReading.Upcoming>,
    )

    /** One term of the stamp: `34η` of the Helion. */
    data class Term(val unit: ClockUnit, val text: String)

    /** One cycle of the focus on the wave. */
    data class Lap(
        /** Cycles from the one under the hairline: −1 is the one before it. */
        val offset: Int,
        val cycle: Cycle,
    ) {
        /** What is written where it starts: `34η`, `δ#2`. */
        val name: String get() = cycle.shortName
    }

    /** The Sun's lane: one solar sync as its 19 Helions, in four Pentads. */
    data class SunLane(
        val sync: Sync,
        /** `4 820`. */
        val number: String,
        /** The drift against civil days in whole Flavons: `−2 398λ`. */
        val drift: String,
        /** The Pentads of the sync, in order. */
        val pentads: List<PentadMark>,
        /** The Pentad that is running: an index into [pentads]. */
        val currentPentad: Int?,
        /** The running Helion: its slot in the sync and the cycle itself (which half it is in, and how far). */
        val slot: Int,
        val helion: Cycle,
        /** The span to the sync's next quarter: `2η 24ι`. */
        val nextSpan: String,
    )

    data class PentadMark(
        /** The Helion slot it starts at, and how many it has (5, or 4). */
        val start: Int,
        val helions: Int,
        /** `I`, `II`, `III`; empty for the Hypopentad, whose sign is the square. */
        val numeral: String,
        /** `Pentad II`, for speech. */
        val name: String,
    )

    companion object {
        /**
         * @param reach how many cycles to read on each side of the one under the hairline (what fits the window: 2 on the phone).
         * @param depth how many nested levels to read.
         */
        fun read(clock: Catalogue, at: Instant, focus: Level, reach: Int, depth: Int): WaveReading = WaveReading(
            focus = focus,
            title = "${focus.title} wave",
            madeOf = madeOf(focus),
            live = attempt { readLive(clock, at, focus, reach, depth) },
            outOfCatalogue = NowReading.outOfCatalogueText(clock),
        )

        private fun madeOf(focus: Level): String {
            val children = focus.childrenText ?: return ""
            val counted = focus.finerUnit?.takeIf { it.level != focus.child }?.let(focus::countText)
            return listOfNotNull(children, counted).joinToString(" · ")
        }

        private fun readLive(clock: Catalogue, at: Instant, focus: Level, reach: Int, depth: Int): Live {
            val date = clock.date(at = at)
            val cycle = clock.cycle(focus, at = at)
            // The neighbours by index (the header's recipe: the next cycle is index + 1).
            val count = clock.cycleCount(focus)
            val laps = (-reach..reach).filter { cycle.index + it in 0 until count }.map { offset ->
                Lap(offset, if (offset == 0) cycle else clock.cycle(focus, index = cycle.index + offset))
            }
            val next = clock.nextThreshold(focus, after = at)
            val sun = readSun(clock, at)
            return Live(
                date = date,
                terms = ClockUnit.entries.map { Term(it, date.term(it)) },
                cycle = cycle,
                laps = laps,
                nested = InstrumentReading.readNested(clock, at, focus, depth),
                points = clock.points(of = cycle),
                next = next,
                nextSpan = NowReading.spanText(clock, from = at, to = next.instant),
                sun = sun,
                upcoming = readUpcoming(clock, at, focus, sun),
            )
        }

        private fun readSun(clock: Catalogue, at: Instant): SunLane? {
            val sync = attempt { clock.sync(at = at) } ?: return null
            val helion = attempt { clock.cycle(Sync.level, at = at) } ?: return null
            return SunLane(
                sync = sync,
                number = Fractonica.countSigned(sync.number.toLong()),
                drift = NowReading.driftText(clock, sync),
                pentads = (0 until Pentad.perSync).mapNotNull { index ->
                    attempt { clock.pentad(sync = sync.number, index = index) }?.let { PentadMark(it.first, it.helions, it.numeral, it.name) }
                },
                currentPentad = attempt { clock.pentad(at = at) }?.index,
                slot = sync.helion,
                helion = helion,
                nextSpan = attempt { NowReading.spanText(clock, from = at, to = sync.next.instant) }.orEmpty(),
            )
        }

        /**
         * The next thresholds of the two levels finer than the focus, of the focus, of the four coarser ones, and of the Sun, soonest
         * first.
         */
        private fun readUpcoming(clock: Catalogue, at: Instant, focus: Level, sun: SunLane?): List<NowReading.Upcoming> {
            val levels = (2 downTo -4).mapNotNull { focus.offset(by = it) }.filter { it.isClockLevel }
            val rows = levels.mapNotNull { level ->
                val threshold = clock.nextThreshold(level, after = at)
                // Nothing comes later (the catalogue's closing instant): no row.
                threshold.instant?.let { NowReading.Upcoming(level, threshold, clock.span(from = at, to = it).text()) }
            }
            val sunRow = sun?.takeIf { it.sync.next.instant != null }?.let { NowReading.Upcoming(level = null, it.sync.next, it.nextSpan) }
            return (rows + listOfNotNull(sunRow)).soonestFirst()
        }
    }
}

// The tumblers' neighbours

/** The values a tumbler shows ghosted above and below the one it is on: the term as it would read one step earlier and one step later. */
data class StampGhosts(val above: String? = null, val below: String? = null) {
    companion object {
        /** @param zone Earth mode's zone. An Earth field is read only when it is given, so pure mode builds no Earth text. */
        fun read(clock: Catalogue, at: Instant, field: StampField, zone: ZoneId?): StampGhosts =
            StampGhosts(above = text(clock, at, field, steps = -1, zone), below = text(clock, at, field, steps = 1, zone))

        private fun text(clock: Catalogue, at: Instant, field: StampField, steps: Int, zone: ZoneId?): String? {
            val stepped = WaveStepping.instant(clock, from = at, field, by = steps, zone) ?: return null
            return when (field) {
                is StampField.Unit -> attempt { clock.date(at = stepped) }?.term(field.unit)
                is StampField.Earth -> zone?.let { EarthText.earthFields(stepped, zone = it)[field.field] }
            }
        }
    }
}

/** Stepping one term of the moment by whole units (the tumblers, the keys). */
object WaveStepping {
    /**
     * The instant [by] units of [field] from [from]; `null` when the step would leave the catalogue (the tumbler then stays where it is:
     * time travel never leaves the catalogue, design/README.md ruling 7). A term of the stamp is stepped by the core (`frc_date_at` /
     * `frc_date_to_time` through [Catalogue.instant] by stepping), an Earth field by the calendar, and only when a zone is given.
     */
    fun instant(clock: Catalogue, from: Instant, field: StampField, by: Int, zone: ZoneId?): Instant? = when (field) {
        is StampField.Unit -> attempt { clock.instant(byStepping = field.unit, by = by, from = from) }
        is StampField.Earth -> zone?.let { ShimCoreGaps.step(from, field.field, by = by, zone = it) }?.takeIf { it in clock }
    }
}
