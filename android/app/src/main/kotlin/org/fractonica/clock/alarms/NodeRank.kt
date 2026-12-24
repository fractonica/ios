package org.fractonica.clock.alarms

import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.kit.Quarter
import org.fractonica.kit.Unit
import org.fractonica.kit.attempt

/**
 * The longest period that begins at a Helion's start, or has its Node at a Helion's Node: what an entry's `capture.level`
 * says, and how rare the node is. The raw values are the old journal's words for the levels (`fractonica/clock`, hub/API.md).
 *
 * Every longer period holds one Helion more than a multiple of four, so each of its four points falls on a Helion's own of the
 * same kind: its start on a start, its Peak on a Peak.
 */
enum class NodeRank(val unit: Unit) {
    Helion(Unit.Helion), Nuclide(Unit.Nuclide), Delta(Unit.Delta), Gamma(Unit.Gamma), Beta(Unit.Beta), Alpha(Unit.Alpha);

    val rawValue: String get() = name.lowercase()

    /** The old journal's word for how rare such a node is. */
    val rarity: String
        get() = when (this) {
            Helion -> "rare"
            Nuclide, Delta -> "epic"
            Gamma -> "legendary"
            Beta -> "mythic"
            Alpha -> "cosmic"
        }

    companion object {
        /** What the core has at `at`: the longest period whose own point of that kind is this very moment. */
        fun of(clock: Catalogue, kind: NodeKind, at: Instant): NodeRank = of(clock, if (kind == NodeKind.Start) Quarter.End else Quarter.Node, at)

        /** The same for any of the four points; a period's End is where the next one starts. */
        fun of(clock: Catalogue, quarter: Quarter, at: Instant): NodeRank = entries.asReversed().first { rank ->
            rank == Helion || attempt {
                val cycle = clock.cycle(rank.unit.level, at)
                (if (quarter == Quarter.End) cycle.start else clock.points(cycle)[quarter]) == at
            } == true
        }
    }
}
