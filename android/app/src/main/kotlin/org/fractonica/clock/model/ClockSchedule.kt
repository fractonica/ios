package org.fractonica.clock.model

import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.kit.Quarter
import org.fractonica.kit.attempt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * When the screen next has to be redrawn (hard rule 5: scheduled from the instants the core returns, never polled).
 *
 * What is visible and changes on its own:
 * - the reading's finest term, the Blink count: the running Blink's end;
 * - the quinary glyphs of the focus and of the level under it (the desktop's period pair, the lens): their next change
 *   ([ShimCoreGaps.quinaryGlyph], the core's instant of the next state's phase);
 * - the Sun's two quinary glyphs (WAVE): their `nextChange` ([ShimCoreGaps.quinarySyncOdometer]);
 * - the Octant's digits at the foot of NOW (its glyphs and the six digits written): their next change
 *   ([ShimCoreGaps.octantNextChange]);
 * - the Earth at NOW's centre, drawn once a Flavon (`GlobeRenderer`): a Flavon ends on a Blink's end, below;
 * - the countdowns to the next thresholds (NOW, the lens, WAVE's list) and to the Sun's next quarter: when each text next changes,
 *   from the core (`frc_span_next_change`), for the levels around the focus that the screens list;
 * - the signed spans that cross zero: the four thresholds of the moving level's running cycle (the lens lists them, the past ones as
 *   elapsed spans, `−20ι 8λ`) and the cursor's offset from now (the NOW mark, `+3η 12ι`). Before its instant such a span shrinks
 *   (`frc_span_next_change`); from it on it grows (`frc_span_next_change_since`);
 * - the fill of the arcs and the point of now, which move continuously: a modest cadence taken from the deepest arc drawn, a 48th of
 *   its cycle, so the point advances in steps too small to see;
 * - in Earth mode only: the clock's second (the date line, the tumblers, the durations under the countdowns), and, while a countdown
 *   is under ten seconds, its hundredths (at the 30 frames a second floor).
 *
 * Thresholds, beads and counters all change on a boundary of one of these.
 */
object ClockSchedule {
    /**
     * The fastest the screen is ever redrawn for time alone (DESIGN.md §10: at most 30 frames a second while the focus is finer than
     * ι).
     */
    val minimumInterval: Duration = 33.milliseconds

    /**
     * The longest the scheduler sleeps, so that a change of the device clock (or of the time zone) is picked up without a
     * notification.
     */
    val maximumInterval: Duration = 1.seconds

    /**
     * The first instant strictly after [after] (now) at which something on screen changes; `null` when nothing will (outside the
     * catalogue, or at its end).
     * @param cursor the scrubbed moment, whose offset from now the NOW mark shows; `null` at the present.
     */
    fun nextChange(
        clock: Catalogue, after: Instant, focus: Level, nestDepth: Int, earth: Boolean = false, cursor: Instant? = null,
    ): Instant? {
        val now = after
        // Before the catalogue the clock starts at its first instant.
        if (now !in clock) return clock.first.takeIf { now < it }
        val candidates = buildList {
            add(attempt { clock.cycle(Level.blink, at = now).end })
            add(attempt { ShimCoreGaps.quinaryGlyph(clock, focus, at = now).nextChange })
            add(attempt { ShimCoreGaps.quinarySyncOdometer(clock, at = now).nextChange })
            add(ShimCoreGaps.octantNextChange(clock, at = now, digits = ShimCoreGaps.octantDigitsWritten))
            focus.child?.let { child -> add(attempt { ShimCoreGaps.quinaryGlyph(clock, child, at = now).nextChange }) }

            // The countdowns: the levels WAVE lists (two finer, the focus, four coarser; NOW's are among them) and the Sun's next
            // quarter.
            val boundaries = (-4..2).mapNotNull { focus.offset(by = it) }.filter { it.isClockLevel }
                .mapNotNull { level -> attempt { clock.nextThreshold(level, after = now).instant } } +
                listOfNotNull(attempt { clock.sync(at = now).next.instant })
            boundaries.mapTo(this) { clock.spanNextChange(from = now, to = it) }

            // The signed spans: shrinking before their instant, growing after it.
            val points = if (focus.isClockLevel) attempt { clock.points(of = clock.cycle(focus, at = now)) } else null
            val signed = Quarter.entries.mapNotNull { points?.get(it) } + listOfNotNull(cursor)
            signed.mapTo(this) {
                if (it > now) clock.spanNextChange(from = now, to = it) else clock.spanNextChangeSince(since = it, at = now)
            }

            focus.offset(by = nestDepth)?.takeIf { it.isClockLevel }?.let { deepest -> attempt { clock.cycle(deepest, at = now) } }?.let {
                // Scheduling only: a length of real time, never shown.
                add(now.advanced(byMicroseconds = (it.end.microseconds(since = it.start) / 48).coerceAtLeast(1)))
            }

            if (earth) {
                add(EarthText.nextEarthSecond(after = now))
                // An Earth duration under ten seconds is written to the hundredth.
                val runsOut = listOfNotNull(focus, focus.child).filter { it.isClockLevel }.any { level ->
                    val threshold = attempt { clock.nextThreshold(level, after = now).instant }
                    threshold != null && threshold.microseconds(since = now) < 10_000_000
                }
                if (runsOut) add(now.advanced(byMicroseconds = 10_000))
            }
        }
        return candidates.filterNotNull().filter { it > now }.minOrNull()
    }

    /** How long to sleep from [from] (now) until [until], kept between the two bounds. */
    fun delay(from: Instant, until: Instant?): Duration {
        if (until == null) return maximumInterval
        return until.microseconds(since = from).microseconds.coerceIn(minimumInterval, maximumInterval)
    }
}
