package org.fractonica.kit

import kotlin.math.IEEErem
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The drawing primitives: glyph outlines against SPEC §9.1 and arcs against the `child()` formulas of
 * design/astrolabe/DESIGN.md §5, which are typed in here in double precision and compared with what the core returns.
 */
class GeometryTests {
    // Glyphs

    @Test
    fun glyphStatesOfSection4_1() {
        assertEquals(5, Glyph.maxStrokes)
        assertEquals(listOf(1, 4, 13, 40, 121), (1..5).map { Glyph.extreme(strokes = it) })
        assertEquals(listOf(4, 16, 52, 160, 484), (1..5).map { Glyph.stateCount(strokes = it) })
        assertEquals(0, Glyph.stateCount(strokes = 0))
        assertRefused<FractonicaException.InvalidArgument> { Glyph(index = 0, strokes = 6) }

        // The 16 states of a 2-stroke glyph: up to +4, down through 0 to −4, back up.
        val states = (0 until 16).map { Glyph(index = it, strokes = 2) }
        assertEquals(listOf(0, 1, 2, 3, 4, 3, 2, 1, 0, -1, -2, -3, -4, -3, -2, -1), states.map { it.value })
        assertEquals(listOf(1, 1, 1, 1, 0, -1, -1, -1, -1, -1, -1, -1, 0, 1, 1, 1), states.map { it.derivative })
        // Pitfall 5: the dot is on the falling branch only.
        assertEquals(states.map { it.derivative < 0 }, states.map { it.isDotted })
        for (glyph in states) {
            // Balanced ternary, least significant trit first: value = t0 + 3·t1.
            assertEquals(2, glyph.trits.size)
            assertTrue(glyph.trits.all { it in -1..1 })
            assertEquals(glyph.value, glyph.trits[0] + 3 * glyph.trits[1])
            assertEquals((glyph.index + 8) % 16, glyph.descending.index)
        }
        assertEquals(5, Glyph(index = 16 + 5, strokes = 2).index) // taken modulo 4M
        assertEquals(0, Glyph.ofPhase(phase = Fraction.zero).index)
        assertEquals(4, Glyph.ofPhase(phase = Fraction.quarter).index)
        assertEquals(8, Glyph.ofPhase(phase = Fraction.half).index)
        assertEquals(listOf(8, 0), Odometer(phase = Fraction.half, strokes = 2, digits = 2).digits)
        assertNull(Odometer(phase = Fraction.half).nextChange)
    }

    /**
     * SPEC §9.1, the table of paths, in hundredths of a design unit: the stem of every trit, then the stroke of every trit at
     * its junction `y = 3i` (least significant trit at the top), then the dot.
     */
    private fun specPath(trits: List<Int>, dotted: Boolean): List<GlyphPathElement> = buildList {
        fun p(x: Int, y: Int) = GlyphPoint(x, y)
        for (i in trits.indices) {
            // stem: M 0 3i L 0 3i+3
            add(GlyphPathElement.Move(p(0, 300 * i)))
            add(GlyphPathElement.Line(p(0, 300 * i + 300)))
        }
        for ((i, trit) in trits.withIndex()) {
            val y = 300 * i
            when (trit) {
                0 -> { // M -1 y L 1 y (horizontal bar)
                    add(GlyphPathElement.Move(p(-100, y)))
                    add(GlyphPathElement.Line(p(100, y)))
                }
                1 -> { // M 0 y C 0 y 0 y+1 1 y+1 C 2 y+1 2 y 2 y (curve down and right)
                    add(GlyphPathElement.Move(p(0, y)))
                    add(GlyphPathElement.Cubic(p(0, y), p(0, y + 100), p(100, y + 100)))
                    add(GlyphPathElement.Cubic(p(200, y + 100), p(200, y), p(200, y)))
                }
                else -> { // M 0 y C 0 y 0 y−1 −1 y−1 C −2 y−1 −2 y −2 y (curve up and left)
                    add(GlyphPathElement.Move(p(0, y)))
                    add(GlyphPathElement.Cubic(p(0, y), p(0, y - 100), p(-100, y - 100)))
                    add(GlyphPathElement.Cubic(p(-200, y - 100), p(-200, y), p(-200, y)))
                }
            }
        }
        // circle at (0, −1.75), radius 0.3, filled, only on dotted states
        if (dotted) add(GlyphPathElement.Dot(p(0, -175), radius = 30))
    }

    @Test
    fun glyphPath() {
        assertEquals(100, Glyph.unitsPerDesignUnit)
        assertEquals(30, Glyph.inkThickness) // "Ink thickness: 0.3"
        assertEquals(30, Glyph.dotRadius)

        for (strokes in 1..Glyph.maxStrokes) {
            // "x ∈ [−2.15, 2.15] and y ∈ [−2.2, 3d + 0.15]"
            val box = Glyph.bounds(strokes = strokes)
            assertEquals(GlyphBounds(minX = -215, minY = -220, maxX = 215, maxY = 300 * strokes + 15), box)
            val half = Glyph.inkThickness / 2

            for (index in 0 until Glyph.stateCount(strokes = strokes)) {
                val glyph = Glyph(index = index, strokes = strokes)
                val path = glyph.path
                assertEquals("$strokes strokes, state $index", specPath(trits = glyph.trits, dotted = glyph.isDotted), path)
                assertEquals(box, glyph.bounds)

                // The ink (every point, widened by half the thickness; the dot by its radius) stays inside the bounds.
                for (element in path) {
                    val (points, margin) = when (element) {
                        is GlyphPathElement.Move -> listOf(element.to) to half
                        is GlyphPathElement.Line -> listOf(element.to) to half
                        is GlyphPathElement.Cubic -> listOf(element.control1, element.control2, element.to) to half
                        is GlyphPathElement.Dot -> listOf(element.center) to element.radius
                    }
                    for (point in points) {
                        assertTrue("$point", point.x in box.minX + margin..box.maxX - margin)
                        assertTrue("$point", point.y in box.minY + margin..box.maxY - margin)
                    }
                }

                // The flattened form: the same stems, each curve cut into pieces, no dot.
                val segments = glyph.segments(curveSteps = 4)
                val curves = glyph.trits.count { it != 0 }
                val bars = glyph.trits.size - curves
                assertEquals(strokes + bars + curves * 2 * 4, segments.size)
                assertEquals(GlyphSegment(from = GlyphPoint(0, 0), to = GlyphPoint(0, 300)), segments.first())
            }
        }
        assertEquals(GlyphBounds(minX = 0, minY = 0, maxX = 0, maxY = 0), Glyph.bounds(strokes = 0))
    }

    // Arcs

    private class DesignArc(val cx: Double, val cy: Double, val radius: Double, val start: Double, val sweep: Double)

    /** DESIGN.md §5, `child(p, m, j, odd)`, in double precision. */
    private fun designChild(p: Arc, m: Int, j: Int, odd: Boolean): DesignArc {
        val delta = p.sweep.toDouble() / m
        val mid = p.start + (j + 0.5) * delta
        val reach = p.radius / cos(delta / 2)
        val sign = if (delta < 0) -1 else 1
        return DesignArc(
            cx = p.cx + reach * cos(mid),
            cy = p.cy + reach * sin(mid),
            radius = p.radius * tan(abs(delta) / 2),
            start = mid - sign * (PI / 2 + abs(delta) / 2),
            sweep = delta + if (odd) -PI else PI,
        )
    }

    private fun assertArc(message: String, expected: DesignArc, arc: Arc) {
        // Lengths are compared in points (rings are a few hundred points wide); angles modulo a full turn.
        assertEquals(message, expected.cx, arc.cx.toDouble(), 2e-3)
        assertEquals(message, expected.cy, arc.cy.toDouble(), 2e-3)
        assertEquals(message, expected.radius, arc.radius.toDouble(), 2e-3)
        assertEquals(message, expected.sweep, arc.sweep.toDouble(), 1e-5)
        assertEquals(message, 0.0, (arc.start - expected.start).IEEErem(2 * PI), 1e-5)
    }

    @Test
    fun heroRingAgainstTheDesignFormulas() {
        // The phone's hero ring focused on the Helion: carrier at (196.5, 277), R 102.
        val carrier = Arc.fullCircle(cx = 196.5f, cy = 277f, radius = 102f)
        assertEquals(-PI / 2, carrier.start.toDouble(), 1e-7)
        assertEquals(2 * PI, carrier.sweep.toDouble(), 2e-7)
        assertEquals(PI, Arc.pi.toDouble(), 1e-7)

        // 12 o'clock, clockwise = a quarter of the way round is 3 o'clock.
        assertEquals(196.5f, carrier.point(at = 0f).x, 1e-3f)
        assertEquals(277f - 102f, carrier.point(at = 0f).y, 1e-3f)
        assertEquals(196.5f + 102f, carrier.point(at = 0.25f).x, 1e-3f)
        assertEquals(277f, carrier.point(at = 0.25f).y, 1e-3f)
        assertEquals(277f + 102f, carrier.point(at = 0.5f).y, 1e-3f)

        for (focus in Level.all.take(14)) { // the focusable levels (ruling 9)
            val slots = 2 * focus.factor
            val inner = focus.child!!.factor
            for (j in 0 until slots) {
                val child = carrier.child(m = slots, local = j, odd = j % 2 == 1)
                assertArc("$focus child $j", designChild(carrier, m = slots, j = j, odd = j % 2 == 1), child)
                assertFalse(child.isEmpty)

                // A child stands on its slot: it starts and ends on the carrier, at the slot's two ends.
                val from = carrier.point(at = j.toFloat() / slots)
                val to = carrier.point(at = (j + 1).toFloat() / slots)
                assertEquals(from.x, child.point(at = 0f).x, 2e-2f)
                assertEquals(from.y, child.point(at = 0f).y, 2e-2f)
                assertEquals(to.x, child.point(at = 1f).x, 2e-2f)
                assertEquals(to.y, child.point(at = 1f).y, 2e-2f)

                // Even bulges outward, odd inward: the middle of the arc is outside / inside the carrier circle.
                val middle = child.point(at = 0.5f)
                val distance = hypot(middle.x - 196.5, middle.y - 277.0)
                if (j % 2 == 0) assertTrue(distance > 102) else assertTrue(distance < 102)

                for (k in 0 until inner) {
                    val odd = (j * inner + k) % 2 == 1
                    val grandchild = child.child(m = inner, local = k, odd = odd)
                    assertArc("$focus $j.$k", designChild(child, m = inner, j = k, odd = odd), grandchild)
                }
            }
        }
    }

    @Test
    fun childEdgeCases() {
        val carrier = Arc.fullCircle(cx = 0f, cy = 0f, radius = 10f)
        assertEquals(carrier, carrier.child(m = 1, local = 0, odd = false)) // m == 1: the parent unchanged
        assertTrue(carrier.child(m = 0, local = 0, odd = false).isEmpty)
        assertTrue(carrier.child(m = 2, local = 0, odd = false).isEmpty) // a slot of π
        assertFalse(carrier.child(m = 3, local = 0, odd = false).isEmpty)
        assertTrue(carrier.child(m = 300, local = 0, odd = false).isEmpty) // not a factor the core takes
    }

    @Test
    fun waveRoot() {
        // "half-cycle `half` is a unit semicircle centred at (2*half + 1, 0), alternating above / below the axis."
        for (half in 0 until 6) {
            val arc = Arc.waveRoot(half = half)
            assertEquals(2f * half + 1, arc.cx)
            assertEquals(0f, arc.cy)
            assertEquals(1f, arc.radius)
            assertEquals(Arc.pi, abs(arc.sweep))
            assertEquals(2f * half, arc.point(at = 0f).x, 1e-5f)
            assertEquals(0f, arc.point(at = 0f).y, 1e-5f)
            assertEquals(2f * half + 2, arc.point(at = 1f).x, 1e-5f)
            assertEquals(0f, arc.point(at = 1f).y, 1e-5f)
            assertEquals(1f, abs(arc.point(at = 0.5f).y), 1e-5f)
        }
        // Consecutive halves bulge to opposite sides (y down: negative is above).
        val first = Arc.waveRoot(half = 0).point(at = 0.5f).y
        val second = Arc.waveRoot(half = 1).point(at = 0.5f).y
        assertEquals(-second, first, 1e-5f)
        assertTrue("the first half-cycle rises: above the axis", first < 0)
    }

    // The ring is lit from the core's own half-cycles

    @Test
    fun halfCycleRecipes() {
        // At A the Helion ring (carrier = the running Helion) is lit through
        // the half-cycles of θ. θ's running cycle is local 7 of 9.
        val theta = clock.cycle(Level.of(7)!!, at = Vector.a)
        val helion = clock.cycle(Level.helion, at = Vector.a)
        assertEquals(7, theta.local)
        assertEquals(2 * 7 + (if (theta.isInSecondHalf) 1 else 0), theta.localHalfIndex)
        assertTrue(theta.localHalfIndex in 0 until 2 * Level.helion.factor)
        assertEquals(2 * theta.index + (if (theta.isInSecondHalf) 1 else 0), theta.halfIndex)
        // The local slot and the global half index agree through the parent's first child.
        val firstChild = helion.firstChildIndex!!
        assertEquals(theta.localHalfIndex.toLong(), theta.halfIndex - 2 * firstChild)
        assertEquals(helion.index, theta.parentIndex)
        // θ is in its Node quarter (next threshold: node), so in its first half, past a quarter.
        assertEquals(Quarter.Node, theta.quarter)
        assertFalse(theta.isInSecondHalf)
        assertTrue(theta.phase >= Fraction.quarter)
        assertEquals(2 * theta.phase.value, theta.halfProgress.value, 1e-9)
        // The lit fraction of the whole ring, from slots, agrees with the Helion's own phase.
        val lit = (theta.localHalfIndex + theta.halfProgress.value) / (2 * Level.helion.factor)
        assertEquals(helion.phase.value, lit, 1e-8)
    }

    @Test
    fun halfIndexInParentHalf() {
        // A half-cycle arc of level L carries the half-cycles of L + 1 that
        // fall in that half. The slot being lit on it is the child's local
        // half index counted from the start of the parent's running half.
        for (instant in listOf(Vector.a, Vector.b, Vector.c)) {
            for (index in 1..16) {
                val level = Level.of(index)!!
                val cycle = clock.cycle(level, at = instant)
                val parent = clock.cycle(level.parent!!, at = instant)
                val slot = cycle.halfIndexInParentHalf
                assertTrue("$level", slot in 0 until cycle.siblings)
                assertEquals("$level", cycle.localHalfIndex - if (parent.isInSecondHalf) cycle.siblings else 0, slot)
                // The lit fraction of the parent's half agrees with the parent's own half progress.
                val lit = (slot + cycle.halfProgress.value) / cycle.siblings
                assertEquals("$level", parent.halfProgress.value, lit, 1e-7)
            }
        }
    }
}
