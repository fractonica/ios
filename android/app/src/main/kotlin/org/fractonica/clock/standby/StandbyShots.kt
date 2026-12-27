package org.fractonica.clock.standby

import org.fractonica.clock.alarms.HelionNode
import org.fractonica.clock.alarms.NodeAlarms
import org.fractonica.clock.alarms.NodeKind
import org.fractonica.clock.alarms.QuietHours
import org.fractonica.clock.alarms.thresholds
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.kit.Unit
import org.fractonica.kit.attempt
import java.time.ZoneId

/**
 * One event that standby films by itself (docs/design/standby.md, D3): when the countdown begins, when the film does and when it
 * ends. The event stands in the film's very middle.
 */
data class StandbyShot(
    val node: HelionNode,
    /** Two Flavons before it: the camera wakes, and the Blinks are counted. */
    val counts: Instant,
    /** A Flavon before it. */
    val films: Instant,
    /** A Flavon after it. */
    val ends: Instant,
)

/** Which events are filmed, and when. The core says when each is and steps the Flavons; nothing is computed here (AGENTS.md, rule 1). */
object StandbyShots {
    /** The film runs this many Flavons on either side of its event. */
    const val FILM_FLAVONS = 1

    /** The countdown takes this many before it. */
    const val COUNT_FLAVONS = 1

    fun of(clock: Catalogue, node: HelionNode): StandbyShot? = attempt {
        fun stepped(by: Int) = clock.instant(byStepping = Unit.Flavon, by = by, from = node.instant)
        StandbyShot(node, counts = stepped(-FILM_FLAVONS - COUNT_FLAVONS), films = stepped(-FILM_FLAVONS), ends = stepped(FILM_FLAVONS))
    }

    /** The next event of the kinds asked for that lies after `after`, but for those in the quiet hours and the one named `done`. */
    fun next(clock: Catalogue, after: Instant, events: Set<NodeKind>, quiet: QuietHours, zone: ZoneId, done: String? = null): StandbyShot? {
        if (events.isEmpty()) return null
        // Some weeks of a Helion's points: further than any quiet hours reach.
        return clock.thresholds(after).take(400).mapNotNull { (quarter, instant) ->
            NodeKind.of(quarter).takeIf { it in events }?.let { NodeAlarms.node(clock, it, instant) }
        }.filter { it.id != done && !quiet.holds(it.rings, zone) }.mapNotNull { of(clock, it) }.firstOrNull()
    }

    /** The Blinks still to come before `to`, the running one among them, as the core counts them: 65 at first and 1 at last; 0 from then on. */
    fun blinks(clock: Catalogue, to: Instant, from: Instant): Int =
        if (from >= to) 0 else attempt { clock.span(clock.cycle(Level.blink, from).start, to).blinks.toInt() } ?: 0

    /** Where each Blink of the countdown begins. */
    fun ticks(clock: Catalogue, of: StandbyShot): List<Instant> = generateSequence(of.counts) { at ->
        attempt { clock.instant(byStepping = Unit.Blink, by = 1, from = at) }?.takeIf { it > at }
    }.takeWhile { it < of.films }.toList()
}
