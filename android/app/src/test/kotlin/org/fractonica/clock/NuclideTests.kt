package org.fractonica.clock

import org.fractonica.clock.VectorA.a
import org.fractonica.clock.VectorA.clock
import org.fractonica.clock.model.ShimCoreGaps
import org.fractonica.clock.model.readings.NuclideReading
import org.fractonica.clock.model.readings.NuclideSky
import org.fractonica.kit.Level
import org.fractonica.kit.MoonCell
import org.fractonica.kit.MoonView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * NUCLIDE: the flower's reading from the core's cycles (its 13 stops the Nuclides of the core's Delta, SPEC 3.0.0; the anchor, filling or
 * clearing and the running bin the shim's), the balanced quinary states, and the Earth's path over the Nuclide. Vector A is
 * `… δ#2 ε#7 34η 29ι 8λ 8ν`, the seventh Nuclide of its Delta, the fourth ζ's first Helion.
 */
class NuclideTests {
    // The reading

    @Test
    fun theReadingAtVectorA() {
        val reading = NuclideReading.read(clock, at = a)
        val delta = clock.cycle(Level.delta, at = a)
        val nuclide = clock.cycle(Level.nuclide, at = a)
        // ε#7 is the seventh of the Delta's 13 Nuclides (stop 6); 34η is the first Helion of the fourth ζ; 29ι is the eighth θ's second
        // Preon.
        assertEquals(13, reading.stops)
        assertEquals(nuclide.siblings, reading.stops)
        assertEquals(6, reading.stop)
        assertEquals(nuclide.local, reading.stop)
        assertEquals(3, reading.step)
        assertEquals(7, reading.steps)
        assertEquals(0, reading.region)
        assertEquals(11, reading.regions)
        assertEquals(29, reading.bin)
        assertEquals(36, reading.bins)
        // The fourth ζ clears (the second, fourth and sixth do), from the far end back.
        assertTrue(reading.clearing)
        assertEquals(6, reading.runningBin)
        assertEquals(1 until 11, reading.wholeRegions)
        // The fourth ζ (step 3): the anchor three times two stops on, round 13.
        assertEquals(12, reading.anchor)
        assertTrue(reading.fraction in 0.0..<1.0)
        assertEquals(1 - reading.fraction, reading.runningLevel, 0.0)

        assertEquals(NuclideReading.periodCount, reading.periods.size)
        assertEquals(listOf("ε", "ζ", "η", "θ", "ι"), reading.periods.map { it.letter })
        assertEquals(listOf("Epsilon", "Zeta", "Eta", "Theta", "Iota"), reading.periods.map { it.word })
        assertEquals(listOf(13, 7, 11, 9, 4), reading.periods.map { it.count })
        assertEquals(listOf("7 of 13", "4 of 7", "1 of 11", "8 of 9", "2 of 4"), reading.periods.map { it.place })
        assertEquals(nuclide.placeText, reading.periods[0].place)
        // Each period's phase is its cycle's: the Delta, the Nuclide, the ζ, the Helion, the θ.
        val cycles = listOf(delta, nuclide) +
            listOf(Level.nuclide.child!!, Level.helion, Level.helion.child!!).map { clock.cycle(it, at = a) }
        assertEquals(cycles.map { it.phase.value }, reading.periods.map { it.phase })
        // The Delta's phase is the Nuclides before this one and the running one's phase, of 13.
        assertEquals((6 + nuclide.phase.value) / 13, reading.periods[0].phase, 1e-9)
        // The Nuclide is 3/7 and a little through: the ζ glyph is in state 20 or 21 of 48.
        assertEquals((48 * nuclide.phase.value).toInt(), reading.glyphState(period = 1, states = 48))
        assertEquals(0, reading.glyphState(period = 5, states = 48))
    }

    @Test
    fun theReadingThroughANuclide() {
        // Every ζ step: the anchor moves two stops, odd steps clear, the reading follows the core.
        val nuclide = clock.cycle(Level.nuclide, at = a)
        val zetas = clock.children(of = nuclide)
        assertEquals(7, zetas.size)
        val first = NuclideReading.read(clock, at = zetas[0].start)
        for ((step, zeta) in zetas.withIndex()) {
            val reading = NuclideReading.read(clock, at = zeta.start)
            assertEquals(step, reading.step)
            assertEquals(first.stop, reading.stop)
            assertEquals((first.stop + 2 * step) % 13, reading.anchor)
            assertEquals(step % 2 == 1, reading.clearing)
            assertEquals(0, reading.region)
            assertEquals(0, reading.bin)
            // A step begins empty when it fills, full when it clears.
            assertEquals(if (reading.clearing) 1 until 11 else 0 until 0, reading.wholeRegions)
            assertEquals(if (reading.clearing) 35 else 0, reading.runningBin)
        }
        // The next Nuclide is the next stop.
        val next = NuclideReading.read(clock, at = nuclide.end)
        assertEquals((first.stop + 1) % 13, next.stop)
        assertEquals(next.stop, next.anchor)
        assertEquals("8 of 13", next.periods.first().place)
    }

    @Test
    fun theStopsAreTheDeltasNuclides() {
        // SPEC 3.0.0: a Delta holds 13 Nuclides. The flower's stops are the core's: each Delta's first Nuclide is stop 0, `1 of 13`, at the
        // Delta's start; its last is stop 12, `13 of 13`, ending with it.
        assertEquals(13, Level.delta.factor)
        assertEquals(13, Level.nuclide.siblings)
        val delta = clock.cycle(Level.delta, at = a)
        for (index in listOf(delta.index, delta.index + 1)) {
            val cycle = clock.cycle(Level.delta, index = index)
            val firstNuclide = cycle.firstDescendantIndex(at = Level.nuclide)!!
            val first = clock.cycle(Level.nuclide, index = firstNuclide)
            val last = clock.cycle(Level.nuclide, index = firstNuclide + 12)
            assertEquals(cycle.start, first.start)
            assertEquals(cycle.end, last.end)
            val atFirst = NuclideReading.read(clock, at = first.start)
            assertEquals(0, atFirst.stop)
            assertEquals("1 of 13", atFirst.periods.first().place)
            assertEquals(0.0, atFirst.periods.first().phase, 1e-9)
            val atLast = NuclideReading.read(clock, at = last.start)
            assertEquals(12, atLast.stop)
            assertEquals("13 of 13", atLast.periods.first().place)
            assertEquals(12.0 / 13, atLast.periods.first().phase, 1e-9)
        }
        // The figure's rule, still the shim's: the anchor two stops on per ζ, round 13.
        assertEquals(listOf(9, 11, 0, 2, 4, 6, 8), (0 until 7).map { ShimCoreGaps.anchorStop(stop = 9, step = it, of = 13) })
        assertEquals(0, ShimCoreGaps.runningBin(0, of = 36, clearing = false))
        assertEquals(35, ShimCoreGaps.runningBin(0, of = 36, clearing = true))
        assertEquals(0, ShimCoreGaps.glyphState(phase = 0.0, states = 48))
        assertEquals(24, ShimCoreGaps.glyphState(phase = 0.5, states = 48))
        assertEquals(47, ShimCoreGaps.glyphState(phase = 0.999_999, states = 48))
        assertEquals(47, ShimCoreGaps.glyphState(phase = 1.0, states = 48))
    }

    // The quinary glyphs

    @Test
    fun quinaryStatesAndDigits() {
        assertEquals(listOf(2, 12, 62), (1..3).map { ShimCoreGaps.quinaryExtreme(strokes = it) })
        assertEquals(listOf(8, 48, 248), (1..3).map { ShimCoreGaps.quinaryStateCount(strokes = it) })
        val states = (0 until 48).map { ShimCoreGaps.quinaryState(index = it, strokes = 2) }
        // Up from 0 to 12, down to −12 (dotted on the way down), up to 0.
        assertEquals((0..12) + (11 downTo -12) + (-11..-1), states.map { it.value })
        assertEquals((13 until 36).toList(), states.filter { it.dotted }.map { it.index })
        assertEquals(0, states[12].derivative)
        assertEquals(0, states[36].derivative)
        assertEquals(-12, states[36].value)
        assertEquals(states[0], ShimCoreGaps.quinaryState(index = 48, strokes = 2))
        assertEquals(states[47], ShimCoreGaps.quinaryState(index = -1, strokes = 2))
        // Balanced quinary, least significant first.
        assertEquals(listOf(2, 2), ShimCoreGaps.quinaryDigits(12, strokes = 2))
        assertEquals(listOf(-2, -2), ShimCoreGaps.quinaryDigits(-12, strokes = 2))
        assertEquals(listOf(2, 1), ShimCoreGaps.quinaryDigits(7, strokes = 2))
        assertEquals(listOf(-2, 1), ShimCoreGaps.quinaryDigits(3, strokes = 2))
        assertEquals(listOf(-1), ShimCoreGaps.quinaryDigits(-1, strokes = 1))
        for (value in -12..12) {
            val digits = ShimCoreGaps.quinaryDigits(value, strokes = 2)
            assertEquals(value, digits[0] + 5 * digits[1])
        }
    }

    // The other figure: the Earth's path in the Moon's frame

    /**
     * At A the path is the core's over ε#7, four points a Helion, half run (ζ 4 of 7, its first Helion), and the Earth is in cell 21 (SPEC
     * §19.3).
     */
    @Test
    fun theEarthsPathOverTheNuclide() {
        val sky = NuclideSky.read(clock, at = a)!!
        val nuclide = clock.cycle(Level.nuclide, at = a)
        assertEquals(4 * 77 + 1, sky.path.size)
        assertEquals(4, sky.pointsPerHelion)
        assertEquals(44, sky.pointsPerStep)
        assertEquals(MoonView.path(from = nuclide.start, to = nuclide.end, steps = 308), sky.path)
        assertEquals(nuclide.phase.value, sky.elapsed, 0.0)
        // 33 of 77 Helions done: points 0 ... 132 passed, 133 to come.
        assertEquals((nuclide.phase.value * 308).toInt(), sky.lastPassed)
        assertEquals(33, sky.lastPassed / 4)
        assertEquals(MoonView(at = a).point, sky.now)
        assertEquals(MoonCell(column = 1, row = 2, index = 17), sky.cell)
        // At the Nuclide's first instant nothing is passed but its start.
        assertEquals(0, NuclideSky.read(clock, at = nuclide.start)!!.lastPassed)
    }
}
