package org.fractonica.clock.model.readings

import org.fractonica.clock.model.ShimCoreGaps
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Cycle
import org.fractonica.kit.CyclePoints
import org.fractonica.kit.FractonicaException
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.kit.LevelKind
import org.fractonica.kit.Sync
import org.fractonica.kit.Threshold
import org.fractonica.kit.attempt

/**
 * Everything the instrument draws for one focus level at one instant, read from the core once per redraw.
 *
 * No arithmetic of its own: cycles, phases and counters are the core's; the only operations here are the header's navigation recipes (a
 * descendant's index minus the first descendant's, a count of children). The centre's quinary glyph is the shim's count from the core's
 * phase ([ShimCoreGaps.quinaryGlyph], until `frc_glyph5_at`).
 */
data class InstrumentReading(
    val focus: Level,
    /** `null` outside the catalogue: the instrument is then drawn engraved, nothing lit (design/README.md ruling 7). */
    val live: Live?,
    /** One ring per ancestor of the focus, nearest first (ζ, ε, δ … for a Helion). Present, unlit, outside the catalogue too. */
    val counters: List<CounterReading>,
) {
    /** Whether the Sun's ring belongs on the instrument: the focus is the Helion or finer (DESIGN.md §5). */
    val showsSunRing: Boolean get() = focus >= Sync.level

    data class Live(
        /** The focused cycle: the carrier of the hero ring. */
        val cycle: Cycle,
        /**
         * The running cycles of the levels nested on it, coarsest first: child (F+1), grandchild (F+2), great-grandchild (F+3).
         */
        val nested: List<Cycle>,
        /** The centre: the focus level's two-stroke quinary glyph (48 states), which replaced the pair of ternary glyphs. */
        val glyph: ShimCoreGaps.QuinaryGlyph,
        /** Start, peak, node, valley, end of the focused cycle (Earth mode writes their clock times on the bezel). */
        val points: CyclePoints,
        /** The next threshold of the focused cycle and how far it is. */
        val nextThreshold: Threshold,
        val nextSpan: String,
        /** Completed grandchild cycles in the focused cycle: `29` of `29ι`. The bezel lights graduations `0 ... graduationsLit`. */
        val graduationsLit: Int,
        /** The Sun, when the instant is inside a whole solar sync. */
        val sun: SunReading?,
    )

    // What the drawing asks

    /** Half-cycle slots on the carrier: two per child cycle. */
    val slotCount: Int get() = 2 * focus.factor

    /** Beads on the carrier: one per whole child cycle. */
    val beadCount: Int get() = focus.factor

    /** Beads lit: through the running child (its sibling counter, SPEC §6.1). */
    val beadsLit: Int get() = live?.nested?.firstOrNull()?.let { it.local + 1 } ?: 0

    /** Grandchild cycles per child cycle: every such graduation is a long one. */
    val graduationsPerBead: Int get() = focus.child?.factor ?: 1

    /** Graduations of the inner bezel: one per grandchild cycle. */
    val graduationCount: Int get() = beadCount * graduationsPerBead

    /**
     * The words above the centre glyph: the cycle's own short name for a unit or a major period (`34η`, `δ#2`); for a level between
     * units, whose name only says where it starts, the level's letter.
     */
    val title: String
        get() = when (focus.kind) {
            LevelKind.Major, LevelKind.Unit -> live?.cycle?.shortName ?: focus.name
            LevelKind.Between, LevelKind.SubBlink -> focus.name
        }

    /** What the ring is called aloud: the unit's word, or the letter's. */
    val spokenName: String get() = focus.unit?.name ?: focus.word

    companion object {
        /**
         * Reads the instrument for [focus] at [at].
         * @param depth how many nested levels to read (2 phone, 3 desktop).
         */
        fun read(clock: Catalogue, at: Instant, focus: Level, depth: Int = 3): InstrumentReading {
            val ancestors = Level.all.take(focus.index).reversed()
            return attempt {
                InstrumentReading(focus, readLive(clock, at, focus, depth), ancestors.map { CounterReading.read(clock, at, level = it) })
            } ?: InstrumentReading(focus, live = null, counters = ancestors.map(CounterReading::engraved))
        }

        private fun readLive(clock: Catalogue, at: Instant, focus: Level, depth: Int): Live {
            val cycle = clock.cycle(focus, at = at)
            val nested = readNested(clock, at, focus, depth)
            val next = clock.nextThreshold(focus, after = at)
            return Live(
                cycle = cycle,
                nested = nested,
                glyph = ShimCoreGaps.quinaryGlyph(clock, focus, at = at),
                points = clock.points(of = cycle),
                nextThreshold = next,
                nextSpan = next.instant?.let { clock.span(from = at, to = it).text() }.orEmpty(),
                graduationsLit = nested.getOrNull(1)?.let { grandchild ->
                    cycle.firstDescendantIndex(at = grandchild.level)?.let { (grandchild.index - it).toInt() }
                } ?: 0,
                sun = if (focus >= Sync.level) SunReading.read(clock, at) else null,
            )
        }

        /** The running cycles of the [depth] levels under [focus] (as many as the clock reads), coarsest first. */
        internal fun readNested(clock: Catalogue, at: Instant, focus: Level, depth: Int): List<Cycle> =
            generateSequence(focus.child) { it.child }.take(depth).takeWhile { it.isClockLevel }.map { clock.cycle(it, at = at) }.toList()
    }
}

/** One counter ring of the orrery: an ancestor level, its children as slots, its phase as a planet (DESIGN.md §5, "Counter rings"). */
data class CounterReading(
    val level: Level,
    /** Slots: the level's children per cycle. */
    val slots: Int,
    val live: Live?,
) {
    data class Live(
        /** The running cycle of the ring's own level: its phase places the planet. */
        val cycle: Cycle,
        /**
         * The running child cycle: `local` is the slot being lit (slots before it are complete), `phase` how far it is lit.
         */
        val child: Cycle,
    )

    /** The four major periods are engraved more faintly (DESIGN.md §13). */
    val isMajor: Boolean get() = level.kind == LevelKind.Major

    companion object {
        /** @throws FractonicaException outside the catalogue, and for a level the clock does not read or with nothing under it. */
        fun read(clock: Catalogue, at: Instant, level: Level): CounterReading {
            val childLevel = level.child ?: throw FractonicaException.InvalidArgument()
            return CounterReading(level, slots = level.factor, Live(clock.cycle(level, at = at), child = clock.cycle(childLevel, at = at)))
        }

        /** The ring with nothing lit: outside the catalogue. */
        fun engraved(level: Level): CounterReading = CounterReading(level, slots = level.factor, live = null)
    }
}
