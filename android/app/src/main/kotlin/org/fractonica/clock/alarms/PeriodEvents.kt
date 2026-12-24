package org.fractonica.clock.alarms

import org.fractonica.kit.Catalogue
import org.fractonica.kit.DateForm
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.kit.Quarter
import org.fractonica.kit.Unit
import org.fractonica.kit.attempt
import java.time.ZoneId

/**
 * One of the four points of a period, told of by a notification as it passes, without a call (the owner, 2026-12-22): where it
 * begins, its Peak, its Node and its Valley. Every Fractonica word in it is the core's.
 */
data class PeriodEvent(
    val instant: Instant,
    /** Which of the four; `End` stands for a start, as in the core's thresholds: one period's End is where the next begins. */
    val quarter: Quarter,
    /** The longest period that has it here. The shorter ones have theirs here too, and are not told of one by one. */
    val rank: NodeRank,
    /** The global index of the Helion it falls in. */
    val helion: Long,
    /** `Helion Peak`, `Nuclide begins`. */
    val title: String,
    /** `35η David`. */
    val subtitle: String,
    val stamp: String,
) {
    /** One name for one event, whenever it is asked for. */
    val id: String get() = "${PeriodEvents.ID_PREFIX}$helion.${if (quarter == Quarter.End) "start" else quarter.name.lowercase()}"
}

/** Which events are told of, and when. The core says when each is. */
object PeriodEvents {
    const val ID_PREFIX = "event."

    /** How many are queued: beside the nodes' ([NodeAlarms.BUDGET]), the days ahead that these hold. */
    const val BUDGET = 30

    /**
     * The next `count` events after `after`, soonest first: each Helion's Peak and Valley, and all four points of every longer
     * period. A Helion's own start and Node ring instead ([NodeAlarms]). None in the quiet hours.
     */
    fun upcoming(clock: Catalogue, after: Instant, count: Int, quiet: QuietHours, zone: ZoneId): List<PeriodEvent> =
        clock.thresholds(after).take(maxOf(count, 1) * 12)
            .mapNotNull { (quarter, instant) -> if (quiet.holds(instant, zone)) null else event(clock, quarter, instant) }
            .take(count).toList()

    /** The event at a Helion's point; `null` where the Helion itself rings and no longer period has a point there. */
    fun event(clock: Catalogue, quarter: Quarter, at: Instant): PeriodEvent? {
        val rank = NodeRank.of(clock, quarter, at)
        if (rank == NodeRank.Helion && (quarter == Quarter.End || quarter == Quarter.Node)) return null
        return attempt {
            val date = clock.date(at)
            PeriodEvent(
                at, quarter, rank, helion = clock.cycle(Level.helion, at).index,
                title = "${rank.unit.name} ${if (quarter == Quarter.End) "begins" else quarter.name}", subtitle = date.helionTitle,
                stamp = date.text(DateForm.ShortLetters, finest = Unit.Preon),
            )
        }
    }
}
