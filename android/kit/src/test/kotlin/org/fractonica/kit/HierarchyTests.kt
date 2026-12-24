package org.fractonica.kit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Levels and units against the tables of SPEC §3.1, §3.4, §15.1 and §16.4. */
class HierarchyTests {
    @Test
    fun levels() {
        assertEquals(63, Level.count)
        assertEquals(63, Level.all.size)
        assertEquals((0..62).toList(), Level.all.map { it.index })
        assertEquals(21, Level.clockMax.index)
        assertEquals(22, Level.clockLevels.size)
        assertNull(Level.of(-1))
        assertNull(Level.of(63))
        assertEquals(Level.helion, Level.of(6))
        assertEquals(7, Level.helion.depth) // "depth 7" is level 6 (pitfall 6)
        assertEquals((0..21).toList(), Level.all.filter { it.isClockLevel }.map { it.index })
        assertNull(Level.alpha.parent)
        assertEquals(5, Level.helion.parent?.index)
        assertEquals(7, Level.helion.child?.index)
        assertNull(Level.of(62)?.child)
        assertEquals(Level.alpha, Level.helion.offset(by = -6))
        assertNull(Level.helion.offset(by = 57))
        assertTrue(Level.alpha < Level.blink)
    }

    @Test
    fun factorsAndPrefixes() {
        // S = [5, 5, 5, 13, 7, 11, 9, 4] (SPEC 3.0.0), repeating; siblings(L) = S[(L − 1) mod 8].
        val sequence = listOf(5, 5, 5, 13, 7, 11, 9, 4)
        for (level in Level.all) {
            assertEquals("$level", sequence[level.index % 8], level.factor)
            assertEquals("$level", if (level.index == 0) 0 else sequence[(level.index - 1) % 8], level.siblings)
            assertEquals(level.parent?.factor ?: 0, level.siblings)
        }
        // P(L) and the siblings of depths 1 to 14, the table of §3.3.
        assertEquals(listOf(
            1L, 5L, 25L, 125L, 1625L, 11375L, 125_125L, 1_126_125L, 4_504_500L, 22_522_500L, 112_612_500L, 563_062_500L,
            7_319_812_500L, 51_238_687_500L,
        ), Level.all.take(14).map { it.prefix })
        assertEquals(listOf(0, 5, 5, 5, 13, 7, 11, 9, 4, 5, 5, 5, 13, 7), Level.all.take(14).map { it.siblings })
        // P(L), from the list of §16.4.
        assertEquals(1L, Level.alpha.prefix)
        assertEquals(125_125L, Level.helion.prefix)
        assertEquals(7_319_812_500L, Level.blink.prefix)
        assertEquals(507_263_006_250_000L, Level.of(18)?.prefix)
        assertEquals(2_536_315_031_250_000L, Level.of(19)?.prefix)
        assertEquals(230_804_667_843_750_000L, Level.of(21)?.prefix)
        assertEquals(2_538_851_346_281_250_000L, Level.of(22)?.prefix)
        assertNull(Level.of(23)!!.prefix) // does not fit 64 bits
        assertEquals("125125", Level.helion.prefixText)
        assertEquals("22849662116531250000", Level.of(23)?.prefixText)
        assertEquals("4708366155579433408423242709930664062500000000000000", Level.of(62)?.prefixText)
        // Each prefix is the previous one times the factor, where both fit.
        for (level in Level.all.take(22)) {
            assertEquals(level.prefix!! * level.factor, level.child?.prefix)
        }
    }

    @Test
    fun names() {
        // §3.4: α … ω, then α1 … ο2.
        assertEquals("αβγδεζηθικλμνξοπρστυφχψω", Level.all.take(24).joinToString("") { it.name })
        assertEquals("α1", Level.of(24)?.name)
        assertEquals("ζ1", Level.of(29)?.name)
        assertEquals("α2", Level.of(48)?.name)
        assertEquals("ο2", Level.of(62)?.name)
        assertEquals(listOf(
            "Alpha", "Beta", "Gamma", "Delta", "Epsilon", "Zeta", "Eta", "Theta", "Iota", "Kappa", "Lambda",
            "Mu", "Nu",
        ), Level.all.take(13).map { it.word })
        assertEquals("Omega", Level.of(23)?.word)
        assertEquals("Alpha1", Level.of(24)?.word)
        assertEquals("every rung has its own name", 63, Level.all.map { it.name }.toSet().size)
    }

    @Test
    fun kinds() {
        assertEquals(listOf(
            LevelKind.Major, LevelKind.Major, LevelKind.Major, LevelKind.Major, // α β γ δ
            LevelKind.Unit, LevelKind.Between, LevelKind.Unit, LevelKind.Between, LevelKind.Unit, // ε ζ η θ ι
            LevelKind.Between, LevelKind.Unit, LevelKind.Between, LevelKind.Unit, // κ λ μ ν
            LevelKind.SubBlink, // ξ
        ), Level.all.take(14).map { it.kind })
        assertTrue(Level.all.drop(13).all { it.kind == LevelKind.SubBlink })
    }

    @Test
    fun unitsOfSection15_1() {
        assertEquals(9, Unit.entries.size)
        assertEquals(listOf("α", "β", "γ", "δ", "ε", "η", "ι", "λ", "ν"), Unit.entries.map { it.symbol })
        assertEquals(listOf(
            "Alpha", "Beta", "Gamma", "Delta", "Nuclide", "Helion", "Preon", "Flavon", "Blink",
        ), Unit.entries.map { it.name })
        assertEquals("Helions", Unit.Helion.name(plural = true))
        // Depths 1 2 3 4 5 7 9 11 13.
        assertEquals(listOf(1, 2, 3, 4, 5, 7, 9, 11, 13), Unit.entries.map { it.level.depth })
        // "Made of": 5 Beta, 5 Gamma, 5 Delta, 13 Nuclide, 77 Helion, 36 Preon, 25 Flavon, 65 Blink.
        assertEquals(listOf(5, 5, 5, 13, 77, 36, 25, 65, 0), Unit.entries.map { it.parts })
        assertEquals(1, Unit.Blink.blinks)
        assertEquals(65, Unit.Flavon.blinks)
        assertEquals(1625, Unit.Preon.blinks)
        assertEquals(58500, Unit.Helion.blinks)
        assertEquals(4_504_500, Unit.Nuclide.blinks)
        assertEquals(58_558_500, Unit.Delta.blinks)
        assertEquals(292_792_500, Unit.Gamma.blinks)
        assertEquals(7_319_812_500, Unit.Alpha.blinks)
        for (unit in Unit.entries) {
            assertEquals(unit, unit.level.unit)
            val finer = unit.finer ?: continue
            assertEquals(finer.blinks * unit.parts, unit.blinks)
            assertEquals(unit, finer.coarser)
            assertTrue(unit < finer)
        }
        assertNull(Unit.Blink.finer)
        assertNull(Unit.Alpha.coarser)
        assertEquals(Unit.entries, Level.all.mapNotNull { it.unit })
        assertEquals(4, Level.nuclide.index)
        assertEquals(8, Level.preon.index)
        assertEquals(10, Level.flavon.index)
        assertEquals(12, Level.blink.index)
    }
}
