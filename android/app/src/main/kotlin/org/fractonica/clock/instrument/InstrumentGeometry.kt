package org.fractonica.clock.instrument

import androidx.compose.ui.geometry.Offset
import org.fractonica.clock.design.InstrumentMetrics
import org.fractonica.clock.drawing.inkBounds
import org.fractonica.clock.drawing.nestSlots
import org.fractonica.kit.Arc
import org.fractonica.kit.Glyph
import org.fractonica.kit.Level
import org.fractonica.kit.Sync
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Where the rings of the instrument are for one focus level: the counter rings of the ancestors, the Sun's ring, the
 * outermost radius (DESIGN.md §5, "Counter rings").
 *
 *     first ring at 1.37 R, then +g per ring; the Sun's ring sits after ζ at
 *     +g and is followed by +1.16 g; the rings from ε outwards step by gM.
 *
 * A Helion has seven rings and they fit as designed. A deeper focus has more ancestors than the design has room for: the
 * gaps are then compressed evenly so that the outermost ring stays at [InstrumentMetrics.maxOuterRadius].
 *
 * Without the orrery ([InstrumentMetrics.showsOrrery] off: NOW) there are no rings; with
 * [InstrumentMetrics.heroFillsOrrery] the hero is drawn as large as reaches [InstrumentMetrics.maxOuterRadius], and the
 * bezel and the Earth inside it grow with it.
 */
class InstrumentGeometry(val metrics: InstrumentMetrics, val focus: Level) {
    /** Radius of each ancestor's ring, by level index. */
    val ringRadii: Map<Int, Float>

    /** Radius of the Sun's ring; `null` when the focus is coarser than the Helion. */
    val sunRadius: Float?

    /** Radius of the outermost ring (the hero's reach when there is none). */
    val outerRadius: Float

    /**
     * Radius of the hero ring's carrier: R, or less for a level of few children on an instrument that has no room to move
     * its counter rings out of the way of such large arcs.
     */
    val heroRadius: Float

    /** Radius of the inner bezel: 0.71 R, or less when the hero's inward arcs come further in than that (levels of few children have large arcs). */
    val bezelRadius: Float

    /** Radius of the first counter ring: 1.37 R, or more when the hero's outward arcs, with everything nested on them, reach further out. */
    val firstRingRadius: Float

    /** Points per design unit of the centre: the metrics' unit (the pair's), shrunk with the bezel so that the glyph always fits inside it. */
    val glyphUnit: Float

    init {
        // How far the hero reaches inwards and outwards, in units of its carrier's radius, measured on the core's own
        // construction. For a Helion (18 slots) the arcs stay between 0.84 R and 1.23 R and the design's 0.71 R and 1.37 R
        // hold. A level of 4 or 5 children has arcs that would cross both.
        val reach = HeroReach.of(focus, metrics.nestDepth)
        val margin = metrics.radius * 0.03f

        val hasSun = focus >= Sync.level
        val sunAfter = Sync.level.parent // ζ: the Sun's ring follows it
        val majorFrom = Level.nuclide // ε and coarser step by gM

        // Offsets from the first ring, in the design's own gaps.
        val offsets = mutableMapOf<Int, Float>()
        var sunOffset: Float? = null
        var offset = 0f
        var last = 0f
        var level = if (metrics.showsOrrery) focus.parent else null
        while (level != null) {
            offsets[level.index] = offset
            last = offset
            if (hasSun && level == sunAfter) {
                offset += metrics.ringGap
                sunOffset = offset
                last = offset
                offset += metrics.ringGap * 1.16f
            } else {
                offset += if (level <= majorFrom) metrics.majorRingGap else metrics.ringGap
            }
            level = level.parent
        }
        // The first ring stands clear of the hero's outward reach. When that would press the rings closer than
        // `TIGHTEST_SQUEEZE` (or than the design's own gaps already are for this many ancestors), the rings stay there and the
        // hero ring is drawn smaller instead.
        var hero = metrics.radius
        if (metrics.heroFillsOrrery && !metrics.showsOrrery) hero = (metrics.maxOuterRadius - margin) / reach.outer
        var first = max(metrics.firstRingRadius, reach.outer * hero + margin)
        if (last > 0) {
            val designSqueeze = min(1f, max(metrics.maxOuterRadius - metrics.firstRingRadius, 0f) / last)
            val furthest = max(metrics.firstRingRadius, metrics.maxOuterRadius - last * min(designSqueeze, TIGHTEST_SQUEEZE))
            if (first > furthest) {
                first = furthest
                hero = (furthest - margin) / reach.outer
            }
        }
        heroRadius = hero
        firstRingRadius = first
        // The bezel stays inside the first-level arcs (what is nested on them is engraving fine enough to cross its
        // graduations). At the design's 0.71 R; with the hero filling the orrery's room, at 0.71 of its larger R.
        val designBezel = if (metrics.heroFillsOrrery) metrics.bezelRadius * hero / metrics.radius else metrics.bezelRadius
        bezelRadius = min(designBezel, reach.innerHero * hero - margin)
        glyphUnit = metrics.glyphUnit * bezelRadius / metrics.bezelRadius

        // Compress when the ancestors do not fit.
        val room = max(metrics.maxOuterRadius - first, 0f)
        val squeeze = if (last > room && last > 0) room / last else 1f
        ringRadii = offsets.mapValues { first + it.value * squeeze }
        sunRadius = sunOffset?.let { first + it * squeeze }
        outerRadius = if (offsets.isEmpty()) reach.outer * hero else first + last * squeeze
    }

    /**
     * Where the centre's picture stands: the instrument's centre, a little lower when the cycle's name is written above it
     * (where the row of the pair of ternary glyphs stood).
     */
    val centrePoint: Offset get() = metrics.center + Offset(0f, if (metrics.showsWords) glyphUnit * 0.4f else 0f)

    /**
     * The radius of the Earth at the centre. Under the cycle's name: half the height of the pair of two-stroke ternary
     * glyphs at [glyphUnit] (the core's ink bounds), as tall as the glyph it replaced. Without the name (NOW): the whole
     * bezel, less the threshold ticks and [EARTH_CLEARANCE] of it.
     */
    val earthRadius: Float
        get() = if (metrics.showsWords) Glyph.inkBounds(2, glyphUnit).height / 2
        else bezelRadius * (1 - EARTH_CLEARANCE) - metrics.thresholdTickLength

    /** The ancestor whose ring is nearest to `radius` (a tap on the orrery), if the tap is on the rings at all. */
    fun ring(atRadius: Float): Level? {
        if (atRadius <= firstRingRadius - 6 || atRadius >= outerRadius + 10) return null
        return ringRadii.minByOrNull { abs(it.value - atRadius) }?.let { Level.of(it.key) }
    }

    companion object {
        /**
         * The counter rings are never pressed closer together than this share of the design's gaps to make room for a hero of
         * large arcs; beyond that the hero ring itself is drawn smaller.
         */
        const val TIGHTEST_SQUEEZE = 0.45f

        /** The share of the bezel's radius left between the Earth and the threshold ticks. */
        const val EARTH_CLEARANCE = 0.06f
    }
}

/**
 * How far the hero ring reaches from the instrument's centre, in units of its carrier's radius: the first-level arcs
 * alone, and with the levels nested on them.
 *
 * Measured, not derived: the arcs are built with the core's construction ([Arc.child], in the order and parity
 * `NestRenderer` uses) on a carrier of radius 1 000 and sampled along their length ([Arc.point]).
 */
data class HeroReach(
    /** Furthest point of the nest from the centre. */
    val outer: Float,
    /** Nearest point of the first-level arcs to the centre. */
    val innerHero: Float,
) {
    companion object {
        /** `table[level][depth - 1]`, levels 0...13, depths 1...3. */
        private val table = Level.all.take(14).map { level -> lazy { (1..3).map { measure(level, it) } } }

        fun of(focus: Level, depth: Int): HeroReach = table[focus.index.coerceIn(table.indices)].value.let { it[depth.coerceIn(1, it.size) - 1] }

        private fun measure(focus: Level, depth: Int): HeroReach {
            val unit = 1_000f
            val slots = nestSlots(focus, 2 * focus.factor, depth)
            var outer = 1f
            var innerHero = 1f
            fun descend(arc: Arc, depth: Int, parentOdd: Boolean) {
                val m = slots[depth]
                // The ring repeats every two slots: one arc of each parity is enough.
                for (slot in 0 until if (depth == 0) min(2, m) else m) {
                    val odd = ((if (parentOdd) m else 0) + slot) % 2 == 1
                    val child = arc.child(m, slot, odd)
                    if (child.isEmpty) continue
                    for (step in 0..8) {
                        val point = child.point(step / 8f)
                        val distance = hypot(point.x, point.y) / unit
                        outer = max(outer, distance)
                        if (depth == 0) innerHero = min(innerHero, distance)
                    }
                    if (depth + 1 < slots.size) descend(child, depth + 1, odd)
                }
            }
            if (slots.isNotEmpty()) descend(Arc.fullCircle(0f, 0f, unit), 0, parentOdd = false)
            return HeroReach(outer, innerHero)
        }
    }
}
