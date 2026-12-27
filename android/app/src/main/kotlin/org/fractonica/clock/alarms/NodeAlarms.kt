package org.fractonica.clock.alarms

import org.fractonica.kit.Catalogue
import org.fractonica.kit.CivilTime
import org.fractonica.kit.DateForm
import org.fractonica.kit.FractonicaDate
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.kit.Quarter
import org.fractonica.kit.Unit
import org.fractonica.kit.attempt
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.jsonOf
import java.time.ZoneId

/**
 * Which point of a Helion: its start, where its wave rises through zero, or its Node (the core's [Quarter.Node]), where it falls
 * through zero. These two ring. Its Peak and its Valley, between them, are told of ([PeriodEvents]) and can be captured in standby
 * (`StandbyShots`). The raw value is what an entry's `capture.boundary` says.
 *
 * @param quarter the core's: one Helion's End is where the next one starts.
 */
enum class NodeKind(val quarter: Quarter) {
    Start(Quarter.End), Peak(Quarter.Peak), Node(Quarter.Node), Valley(Quarter.Valley);

    val rawValue: String get() = name.lowercase()

    /** Whether it rings, or is only told of. */
    val rings: Boolean get() = this == Start || this == Node

    /** `Begins`, or the core's word for the quarter. */
    val what: String get() = if (this == Start) "Begins" else quarter.name

    /** How STANDBY names them, by the way the wave goes there (the owner, 2026-12-25). */
    val way: String
        get() = when (this) {
            Start -> "Ascent"
            Peak -> "Peak"
            Node -> "Descent"
            Valley -> "Valley"
        }

    companion object {
        fun of(rawValue: String?): NodeKind? = entries.find { it.rawValue == rawValue }

        fun of(quarter: Quarter): NodeKind = entries.first { it.quarter == quarter }
    }
}

/**
 * One point of a Helion: when it is, when it rings (its start and its Node do), and what is said of it. Every Fractonica word in
 * it is the core's.
 */
data class HelionNode(
    val kind: NodeKind,
    /** The node itself. */
    val instant: Instant,
    /** When it rings: the lead before the node. */
    val rings: Instant,
    /** When it has rung out ([NodeAlarms.RING_FLAVONS] after [rings]). */
    val ends: Instant,
    /** Until when an alarm's Answer still films: it may have rung late on a phone that slept. */
    val closes: Instant,
    /** The longest period that has its start, or its Node, here too. */
    val rank: NodeRank,
    /** The global index of the Helion: the one that begins, for a start. */
    val helion: Long,
    /** Which ζ of its Nuclide that Helion is in, from 0: what it sounds like. */
    val group: Int,
    /** `35η Obed`. */
    val title: String,
    /** `Begins in 3λ`, `Node in 3λ`. */
    val subtitle: String,
    /** The node's own stamp, `δ#2 ε#7 35η 0ι`. */
    val stamp: String,
    /** Rung by hand to try it (ALARMS, `Ring once`): its moment is made up. */
    val isTest: Boolean = false,
) {
    /** One name for one node, whenever it is asked for: a queue is compared by it. */
    val id: String get() = if (isTest) NodeAlarms.TEST_ID else "${NodeAlarms.ID_PREFIX}$helion.${kind.rawValue}"

    /** What it rings with: the sound of its ζ. */
    val tone: RingTone get() = RingTone.of(group)

    /** `Begins`, or the core's `Node`, `Peak`, `Valley`: which it is, as a word. */
    val what: String get() = if (isTest) "A test" else kind.what

    /** The same of the longest period here: `Delta begins`, `Nuclide Node`; `Begins`, `Node` where it is the Helion alone. */
    val whatOfRank: String
        get() = when {
            rank == NodeRank.Helion || isTest -> what
            kind == NodeKind.Start -> "${rank.unit.name} begins"
            else -> "${rank.unit.name} ${kind.what}"
        }

    /** Whether it rings at `at`. */
    fun isRinging(at: Instant): Boolean = at >= rings && at < ends
}

/**
 * The hours of the Earth day in which nothing rings. They are Earth hours by nature (sleep follows the Sun), in the zone the
 * device is in.
 *
 * @param from the hour it begins, 0 ... 23.
 * @param to the hour it ends (the first hour that rings again), 0 ... 23.
 */
data class QuietHours(val isOn: Boolean = true, val from: Int = 23, val to: Int = 7) {
    /** Whether `instant` falls in the quiet hours. They may pass midnight (23 to 7) or not (1 to 5); the same hour twice means none. */
    fun holds(instant: Instant, zone: ZoneId): Boolean {
        if (!isOn || from == to) return false
        val hour = CivilTime(instant, zone).hour
        return if (from < to) hour in from until to else hour >= from || hour < to
    }

    companion object {
        /** `23:00`: an hour of the Earth's day, as a clock shows it. */
        fun text(hour: Int): String = "${if (hour < 10) "0" else ""}$hour:00"

        /** `hour` moved by `by` hours, round the day. */
        fun stepped(hour: Int, by: Int): Int = (hour + by).mod(24)
    }
}

/**
 * What the person has set about the alarms; kept on the device.
 *
 * @param isOn off until the person switches them on.
 * @param tellsEvents whether the events that do not ring are told of ([PeriodEvents]).
 */
data class AlarmSettings(val isOn: Boolean = false, val quiet: QuietHours = QuietHours(), val tellsEvents: Boolean = true) {
    val text: String
        get() = jsonOf(
            "isOn" to isOn, "quiet" to jsonOf("isOn" to quiet.isOn, "from" to quiet.from, "to" to quiet.to), "tellsEvents" to tellsEvents,
        ).text

    companion object {
        /** What another version kept still holds: what it did not know is as at first. */
        fun parse(text: String): AlarmSettings? = attempt {
            val kept = JSONValue.parse(text)
            val quiet = kept["quiet"]
            val first = QuietHours()
            fun hour(key: String, otherwise: Int) = quiet?.get(key)?.integer?.toInt()?.takeIf { it in 0..23 } ?: otherwise
            AlarmSettings(
                isOn = kept["isOn"]?.bool ?: false,
                quiet = QuietHours(quiet?.get("isOn")?.bool ?: first.isOn, hour("from", first.from), hour("to", first.to)),
                tellsEvents = kept["tellsEvents"]?.bool ?: true,
            )
        }
    }
}

/**
 * The alarms at Helion nodes (docs/design/tabs-alarms-stories.md, stage B): which nodes ring, and when. The core says when a
 * node is ([Catalogue.nextThreshold]) and steps back the lead; nothing is computed here (AGENTS.md, rule 1).
 */
object NodeAlarms {
    /**
     * It rings this many Flavons before the node: the time to take the phone. It is filmed from the pick-up on, so the node
     * comes soon after (the owner, 2026-12-23: three were too early).
     */
    const val LEAD_FLAVONS = 1

    /** It rings on for this many Flavons in all, then it was missed. */
    const val RING_FLAVONS = 4

    /** One rung by hand comes this many Flavons later. */
    const val TEST_FLAVONS = 1

    /** How many are queued: more than three days of nodes, nearly five with quiet hours. */
    const val BUDGET = 32
    const val ID_PREFIX = "node."

    /** The one rung by hand from ALARMS, to hear it. */
    const val TEST_ID = "node.test"

    /**
     * The next `count` nodes that ring after `after`, soonest first: the start and the Node of every Helion (the owner,
     * 2026-12-21), but for those in the quiet hours. Fewer where the catalogue ends.
     */
    fun upcoming(clock: Catalogue, after: Instant, count: Int, quiet: QuietHours, zone: ZoneId): List<HelionNode> =
        // No more thresholds are read than a queue of `count` can need with sixteen hours of every day quiet.
        clock.thresholds(after).take(maxOf(count, 1) * 12)
            .mapNotNull { (quarter, instant) -> ringing(clock, quarter, instant) }
            .filter { it.rings > after && !quiet.holds(it.rings, zone) }
            .take(count).toList()

    /** A Helion's End is the next one's start; its Peak and Valley do not ring. */
    private fun ringing(clock: Catalogue, quarter: Quarter, at: Instant): HelionNode? =
        NodeKind.of(quarter).takeIf { it.rings }?.let { node(clock, it, at) }

    /** The node at `at`, read by the core; `null` where the catalogue has none. */
    fun node(clock: Catalogue, kind: NodeKind, at: Instant): HelionNode? = attempt {
        val date = clock.date(at)
        val rings = clock.instant(byStepping = Unit.Flavon, by = -LEAD_FLAVONS, from = at)
        HelionNode(
            kind, instant = at, rings = rings,
            ends = clock.instant(byStepping = Unit.Flavon, by = RING_FLAVONS, from = rings),
            closes = clock.instant(byStepping = Unit.Preon, by = 1, from = at),
            rank = NodeRank.of(clock, kind, at), helion = clock.cycle(Level.helion, at).index, group = RingGroup.of(clock, at),
            title = date.helionTitle,
            subtitle = "${kind.what} in ${clock.span(rings, at).text()}",
            stamp = date.text(DateForm.ShortLetters, finest = Unit.Preon),
        )
    }

    /** The node that rings at `at`, if one does. */
    fun ringing(clock: Catalogue, at: Instant, quiet: QuietHours, zone: ZoneId): HelionNode? {
        val before = attempt { clock.instant(byStepping = Unit.Flavon, by = -RING_FLAVONS, from = at) } ?: return null
        return upcoming(clock, before, count = 1, quiet, zone).firstOrNull { it.isRinging(at) }
    }

    /** The node that passes between two moments, if one does. */
    fun passing(clock: Catalogue, from: Instant, to: Instant): HelionNode? =
        clock.thresholds(from).takeWhile { (_, instant) -> instant < to }
            .firstOrNull { (quarter, _) -> NodeKind.of(quarter).rings }
            ?.let { (quarter, instant) -> ringing(clock, quarter, instant) }

    /** The nodes that have rung out between two moments, soonest first. */
    fun rungOut(clock: Catalogue, from: Instant, to: Instant, quiet: QuietHours, zone: ZoneId): List<HelionNode> =
        generateSequence(upcoming(clock, from, 1, quiet, zone).firstOrNull()) { upcoming(clock, it.instant, 1, quiet, zone).firstOrNull() }
            .takeWhile { it.ends <= to }.toList()

    /**
     * A made-up node that rings at `ringing`, to try a call: it stands as far after its ring as a real one, bears the running
     * Helion's name, and is no node of the clock.
     */
    fun madeUp(clock: Catalogue, ringing: Instant): HelionNode? = attempt {
        val instant = clock.instant(byStepping = Unit.Flavon, by = LEAD_FLAVONS, from = ringing)
        node(clock, NodeKind.Node, instant)?.copy(
            rings = ringing, ends = clock.instant(byStepping = Unit.Flavon, by = RING_FLAVONS, from = ringing), rank = NodeRank.Helion,
            subtitle = "A test: so a node rings", isTest = true,
        )
    }

    /** How long an alarm leads its node, in the core's words (`3λ`), read at `at`; empty where the catalogue ends. */
    fun lead(clock: Catalogue, at: Instant, flavons: Int = LEAD_FLAVONS): String =
        attempt { clock.span(clock.instant(byStepping = Unit.Flavon, by = -flavons, from = at), at).text() }.orEmpty()
}

/** The points of the Helions after `after`, one after another; they end where the catalogue does. */
internal fun Catalogue.thresholds(after: Instant): Sequence<Pair<Quarter, Instant>> = generateSequence(Quarter.End to after) { (_, at) ->
    attempt { nextThreshold(Level.helion, at) }?.let { next -> next.instant?.takeIf { it > at }?.let { next.quarter to it } }
}.drop(1)

/** `35η Obed`: the Helion of a date, by its number and its name. */
internal val FractonicaDate.helionTitle: String get() = listOfNotNull(term(Unit.Helion), helionName?.ifEmpty { null }).joinToString(" ")
