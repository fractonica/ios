package org.fractonica.clock.drawing

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import org.fractonica.kit.Arc
import org.fractonica.kit.Cycle
import org.fractonica.kit.Level
import org.fractonica.look.Ink
import kotlin.math.min

/**
 * The nested alternating arcs of a ring (DESIGN.md §5): the half-cycles of level F+1 standing on the carrier, those of F+2
 * standing on each of them, and so on, split into what has elapsed, what is to come, and the path of arcs that leads to
 * now.
 *
 * All geometry is the core's ([Arc.child], [Arc.point]); which arc is being lit and how far comes from the running cycles
 * the core returned ([Cycle.localHalfIndex], [Cycle.halfIndexInParentHalf], [Cycle.halfProgress]): never from a multiplied
 * phase.
 *
 * What is built here is a list of arcs; the path a canvas strokes is made of them when it is first painted.
 */
object NestRenderer {
    /** A part of an arc. */
    data class Part(val arc: Arc, val from: Float = 0f, val to: Float = 1f)

    /** Arcs painted in one stroke. */
    class Strand internal constructor(val parts: List<Part> = emptyList()) {
        val isEmpty: Boolean get() = parts.isEmpty()
        val path: Path by lazy { Path().also { path -> for (part in parts) part.arc.addPath(path, part.from, part.to) } }
    }

    /** The arcs of one nesting depth, grouped by how they are painted. */
    data class Layer(
        /** Fully elapsed / still to come. */
        val elapsed: Strand,
        val toCome: Strand,
        /** In the child cycle that contains now, but not on the path itself. */
        val nearElapsed: Strand,
        val nearToCome: Strand,
        /** The arc on the path to now, split at now. */
        val pathElapsed: Strand = Strand(),
        val pathToCome: Strand = Strand(),
    )

    /** An arc that holds now, with how far it is lit. */
    internal data class Current(val depth: Int, val arc: Arc, val progress: Float)

    /** A built nest: one [Layer] per depth (children first) and the point of now on the deepest arc drawn. */
    class Nest internal constructor(
        val layers: List<Layer> = emptyList(),
        val nowPoint: Offset? = null,
        /** The arcs that hold now, one per depth at most: the only part of a nest that changes from frame to frame. */
        internal val current: List<Current> = emptyList(),
    )

    /** Nesting stops when the arcs of a depth fall under this radius (ruling 9). */
    const val MINIMUM_RADIUS = 3f

    // Building

    /**
     * Builds the nest on `carrier` for the focus level.
     *
     * @param focus the level of the carrier's cycle.
     * @param running the running cycles of F+1, F+2 … (as many as were read); `null` draws everything as "to come" (outside
     *   the catalogue, seals).
     * @param depth how many nested levels are wanted; fewer are drawn when an arc's radius would fall under [MINIMUM_RADIUS].
     */
    fun build(carrier: Arc, focus: Level, running: List<Cycle>?, depth: Int): Nest =
        // A whole cycle closed into a ring carries twice its factor of half-cycles; the path to now starts on the ring itself.
        build(carrier, focus, 2 * focus.factor, secondHalf = false, if (running == null) Stage.ToCome else Stage.Current, running, depth)

    /** Where a carrier stands against the moment shown. */
    enum class Stage {
        /** Wholly in the past: everything on it is lit. */
        Elapsed,

        /** Wholly ahead: everything on it is engraved. */
        ToCome,

        /** The moment shown is on it: lit up to there. */
        Current,
    }

    /**
     * Builds the nest standing on ONE HALF-CYCLE of `level` laid as an arc: the unit of the wave (WAVE screen), where the
     * cycles of the focused level follow one another along a line, each half a semicircle from [Arc.waveRoot].
     *
     * @param carrier the half-cycle's arc.
     * @param secondHalf whether it is the second half of its cycle (its children then continue the count and the alternation
     *   of the first).
     * @param stage where the half stands against the moment shown.
     * @param running the running cycles of L+1, L+2 …; used for the cycle that holds the moment (both of its halves, so that
     *   the child cycle that straddles the middle is lit as one), `null` for any other cycle.
     */
    fun buildHalf(carrier: Arc, level: Level, secondHalf: Boolean, stage: Stage, running: List<Cycle>?, depth: Int): Nest =
        build(carrier, level, level.factor, secondHalf, stage, running, depth)

    /**
     * The nest from the cache when only the lit part of the arcs on the path to now has moved since it was built (DESIGN.md:
     * precompute per focus, redraw only the arcs whose fill changed). Everything else (the hundreds of elapsed and engraved
     * arcs, and their paths) is built once per state of the running cycles' indices, and only the path's arcs are split at
     * now each frame.
     */
    private fun build(
        carrier: Arc, level: Level, rootSlots: Int, secondHalf: Boolean, stage: Stage, running: List<Cycle>?, depth: Int,
    ): Nest {
        val key = NestKey.of(carrier, level, rootSlots, secondHalf, stage, running, depth)
        val nest = NestCache.nest(key) ?: buildStatic(carrier, level, rootSlots, secondHalf, stage, running, depth).also { NestCache.store(it, key) }
        if (nest.current.isEmpty()) return nest
        // The path to now, split at the progress the core gave this frame (the cached arcs carry the progress they were built
        // with; take the live one from the running cycles).
        val layers = nest.layers.toMutableList()
        var nowPoint: Offset? = null
        for (entry in nest.current) {
            val progress = running?.getOrNull(entry.depth)?.halfProgress?.value?.toFloat() ?: entry.progress
            layers[entry.depth] = layers[entry.depth].copy(
                pathElapsed = Strand(listOf(Part(entry.arc, 0f, progress))), pathToCome = Strand(listOf(Part(entry.arc, progress, 1f))))
            nowPoint = entry.arc.offset(progress)
        }
        return Nest(layers, nowPoint, nest.current)
    }

    private class Building {
        val elapsed = mutableListOf<Part>()
        val toCome = mutableListOf<Part>()
        val nearElapsed = mutableListOf<Part>()
        val nearToCome = mutableListOf<Part>()

        fun layer() = Layer(Strand(elapsed), Strand(toCome), Strand(nearElapsed), Strand(nearToCome))
    }

    private fun buildStatic(
        carrier: Arc, level: Level, rootSlots: Int, secondHalf: Boolean, stage: Stage, running: List<Cycle>?, depth: Int,
    ): Nest {
        // Slots per carrier at each depth: the root's own count, then each level's factor on a half-cycle arc.
        var slots = nestSlots(level, rootSlots, depth)
        if (running != null) slots = slots.take(running.size)
        slots = slots.take(fittingDepth(carrier, slots))
        if (slots.isEmpty()) return Nest()

        val layers = List(slots.size) { Building() }
        val current = mutableListOf<Current>()

        fun descend(arc: Arc, depth: Int, parentOdd: Boolean, stage: Stage, near: Boolean, nearChild: Int?) {
            val m = slots[depth]
            // On the second half of a cycle the slots continue the first half's.
            val base = if (parentOdd) m else 0
            // The slot being lit on this arc, when now is on it.
            var currentSlot = -1
            var progress = 0f
            if (stage == Stage.Current && running != null && depth < running.size) {
                val cycle = running[depth]
                // Depth 0 counts in the root's cycle (the ring: all of it; a half-cycle of the wave: from the half's own first slot).
                currentSlot = if (depth == 0) cycle.localHalfIndex - base else cycle.halfIndexInParentHalf
                progress = cycle.halfProgress.value.toFloat()
            }
            for (slot in 0 until m) {
                // Parity of the child's global half-cycle index: even bulges outward.
                val odd = (base + slot) % 2 == 1
                val child = arc.child(m, slot, odd)
                if (child.isEmpty) continue
                val childStage = when {
                    stage != Stage.Current -> stage
                    slot < currentSlot -> Stage.Elapsed
                    slot == currentSlot -> Stage.Current
                    else -> Stage.ToCome
                }
                // "Near": the two half-arcs of the child cycle that contains now, and everything nested on them.
                val isNear = if (depth == 0) (base + slot) / 2 == nearChild else near
                val layer = layers[depth]
                when (childStage) {
                    // Split at now by `build`, every frame.
                    Stage.Current -> current += Current(depth, child, progress)
                    Stage.Elapsed -> (if (isNear && depth > 0) layer.nearElapsed else layer.elapsed) += Part(child)
                    Stage.ToCome -> (if (isNear && depth > 0) layer.nearToCome else layer.toCome) += Part(child)
                }
                if (depth + 1 < slots.size) descend(child, depth + 1, odd, childStage, isNear, null)
            }
        }
        descend(carrier, 0, secondHalf, stage, near = false, nearChild = running?.firstOrNull()?.local)
        return Nest(layers.map(Building::layer), current = current)
    }

    /**
     * How many of the wanted depths are drawn: a depth is kept while its arcs are, on average, at least [MINIMUM_RADIUS]. A
     * child's radius depends on its carrier's radius and sweep only, and a carrier's sweep on its parity, so one arc of each
     * parity per depth tells the radii of the whole depth.
     *
     * The average, not the smallest: the design's own desktop Helion (R 172, three levels) has one family of
     * great-grandchildren at 2.7 pt among others of 3.3 to 6 pt, and draws them all. Dropping a depth for its smallest family
     * would drop that lace.
     */
    private fun fittingDepth(carrier: Arc, slots: List<Int>): Int {
        var carriers = listOf(carrier to false)
        slots.forEachIndexed { depth, m ->
            val next = carriers.flatMap { (parent, parentOdd) ->
                List(min(2, m)) { slot ->
                    val odd = ((if (parentOdd) m else 0) + slot) % 2 == 1
                    parent.child(m, slot, odd) to odd
                }
            }
            if (next.isEmpty() || next.sumOf { it.first.radius.toDouble() } / next.size < MINIMUM_RADIUS) return depth
            carriers = next
        }
        return slots.size
    }

    // Painting

    /**
     * Paints a nest with the styles of the table in DESIGN.md §5, deepest layer first so that the hero line lies on top.
     *
     * @param heroWidth the first-level line (1.4 phone, 1.7 desktop).
     */
    fun paint(nest: Nest, heroWidth: Float, ink: Ink) {
        val palette = ink.palette
        val line = ink.theme.line
        val glow = ink.theme.glow
        for (depth in nest.layers.indices.reversed()) {
            val layer = nest.layers[depth]
            val isHero = depth == 0
            val tier = min(depth - 1, line.nested.size - 1)
            val width = if (isHero) heroWidth else line.nested[tier]
            val restOpacity = if (isHero) 1f else line.nestedOpacity[tier]
            fun stroke(strand: Strand, color: androidx.compose.ui.graphics.Color, width: Float, opacity: Float = 1f, glow: Float? = null) {
                if (!strand.isEmpty) ink.stroke(strand.path, color, width, opacity, glow)
            }

            // To come: engraving.
            for (strand in listOf(layer.toCome, layer.nearToCome, layer.pathToCome)) {
                stroke(strand, if (isHero) palette.etch3 else palette.etch2, if (isHero) line.heroToCome else width)
            }
            // Elapsed: the cold light, at rest below the hero.
            stroke(layer.elapsed, if (isHero) palette.lumen else palette.lumenMid, width, restOpacity, if (isHero) glow.arc else null)
            // Elapsed inside the child cycle that holds now: brighter.
            stroke(layer.nearElapsed, if (depth == 1) palette.lumen else palette.lumenMid, width, min(1f, restOpacity + 0.25f))
            // The path to now.
            stroke(layer.pathElapsed, palette.lumen, if (isHero) width else width * 1.2f, glow = glow.arc)
        }
    }
}

/** Slots per carrier at each nesting depth of `level`: the root's own count, then each level's factor on a half-cycle arc. */
internal fun nestSlots(level: Level, rootSlots: Int, depth: Int): List<Int> {
    val slots = mutableListOf<Int>()
    var carrier = level
    while (slots.size < depth) {
        val child = carrier.child?.takeIf { it.isClockLevel } ?: break
        slots += if (slots.isEmpty()) rootSlots else carrier.factor
        carrier = child
    }
    return slots
}

// The cache of built nests

/**
 * What a nest's static part depends on: the carrier, the level and slots, and, for each running cycle, which cycle it is
 * and which half-cycle slots are lit (never how far: that is split in per frame).
 */
private data class NestKey(
    val carrier: Arc, val level: Int, val rootSlots: Int, val secondHalf: Boolean, val stage: NestRenderer.Stage, val depth: Int,
    val running: List<Long>?,
) {
    companion object {
        fun of(
            carrier: Arc, level: Level, rootSlots: Int, secondHalf: Boolean, stage: NestRenderer.Stage, running: List<Cycle>?, depth: Int,
        ) = NestKey(
            carrier, level.index, rootSlots, secondHalf, stage, depth,
            running?.flatMap {
                listOf(it.level.index.toLong(), it.index, it.local.toLong(), it.localHalfIndex.toLong(), it.halfIndexInParentHalf.toLong())
            },
        )
    }
}

/**
 * A small store of built nests, the oldest dropped first. The instrument asks for one nest a frame and WAVE for about a
 * dozen (its laps' halves); a few dozen entries hold every nest on screen.
 */
private object NestCache {
    private const val CAPACITY = 48
    private val entries = LinkedHashMap<NestKey, NestRenderer.Nest>()

    @Synchronized
    fun nest(key: NestKey): NestRenderer.Nest? = entries[key]

    @Synchronized
    fun store(nest: NestRenderer.Nest, key: NestKey) {
        entries[key] = nest
        if (entries.size > CAPACITY) entries.remove(entries.keys.first())
    }
}
