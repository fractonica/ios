package org.fractonica.clock

import org.fractonica.clock.VectorA.a
import org.fractonica.clock.VectorA.clock
import org.fractonica.clock.VectorA.outside
import org.fractonica.clock.VectorA.utc
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.ShimCoreGaps
import org.fractonica.clock.model.readings.LadderReading
import org.fractonica.clock.model.readings.LensReading
import org.fractonica.clock.model.readings.RungReading
import org.fractonica.clock.model.readings.edgeTexts
import org.fractonica.clock.model.readings.neighbours
import org.fractonica.kit.Band
import org.fractonica.kit.Level
import org.fractonica.kit.Quarter
import org.fractonica.kit.SarosInterval
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** LADDER and LENS: what they read from the core at SPEC vector A, and that pure mode says nothing Earthly. */
class LadderLensTests {
    /** The narrow no-break space the core groups digits with. */
    private val g = "\u202F"

    // The ladder

    @Test
    fun ladderRungsAtVectorA() {
        val ladder = LadderReading.read(clock, at = a, earth = false)
        assertEquals((0..62).toList(), ladder.rungs.map { it.level.index })
        // Pure mode builds no Earth value at all.
        assertTrue(ladder.rungs.all { it.earth == null })

        val helion = ladder[Level.helion]
        assertEquals("η", helion.name)
        assertEquals("Helion", helion.unitName)
        assertEquals("1η", helion.length)
        assertEquals("1 per 58${g}500 Blinks", helion.rate)
        assertEquals("36ι", helion.madeOf)
        assertEquals("11 in ζ", helion.inParent)
        assertEquals("unit · no band · 11 in ζ", helion.caption)
        assertEquals(listOf("1η"), helion.sizeWordings)
        assertTrue(helion.isFocusable)

        assertNull(ladder[Level.alpha].inParent)
        assertEquals("major · no band", ladder[Level.alpha].caption)
        assertEquals("7 ξ", ladder[Level.blink].madeOf)
        assertEquals("11η", ladder.rungs[5].length)
        assertEquals("7 pB", ladder.rungs[13].sizeWordings.first())
        assertNull(ladder.rungs[13].length)
        assertNull(ladder.rungs[62].madeOf)
        // The rungs the sequence of SPEC 3.0.0 moved: a Delta holds 13 Nuclides, a Flavon 65 Blinks, μ 13 (§15.1, §15.4, §15.5).
        assertEquals("13ε", ladder[Level.delta].madeOf)
        assertEquals("5 in γ", ladder[Level.delta].inParent)
        assertEquals("65ν", ladder[Level.flavon].madeOf)
        assertEquals("1 per 65 Blinks", ladder[Level.flavon].rate)
        assertEquals("13ν", ladder.rungs[11].length)
        assertEquals("1 per 13 Blinks", ladder.rungs[11].rate)
        // μ1 is X-ray now; the gamma-ray band begins at ν1 (§16.1).
        assertEquals(Band.Xray, ladder.rungs[35].band)
        assertEquals(Band.Gamma, ladder.rungs[36].band)

        // ζ1 is the one rung of visible light; its rate is the design's figure.
        assertEquals(listOf("ζ1"), ladder.rungs.filter { it.isVisibleLight }.map { it.name })
        val zeta1 = ladder.rungs[29]
        assertEquals("142${g}033${g}641${g}750${g}000 pB", zeta1.sizeWordings.first())
        // The kind is the core's word (ruling 4): "sub-Blink", no longer the app's own "sub".
        assertEquals("sub-Blink · visible · 7 in ε1", zeta1.caption)
        assertEquals("11 η1", zeta1.madeOf)
        assertFalse(zeta1.isFocusable)
        // Sixteen digits are written to four.
        assertEquals("1.562 × 10¹⁵ pB", ladder.rungs[30].sizeWordings.last())
    }

    @Test
    fun ladderEarthValuesAreTheDesigns() {
        val ladder = LadderReading.read(clock, at = a, earth = true)
        assertEquals(RungReading.Earth("2.189 fs", "456.8 THz", "656.3 nm"), ladder.rungs[29].earth)
        assertEquals(RungReading.Earth("5.052 h", "54.98 µHz", "5.453 Tm"), ladder[Level.helion].earth)
        // Two of the rungs SPEC 3.0.0 made 2.6 times longer, as §16.1 has them.
        assertEquals(RungReading.Earth("210.7 d", "54.92 nHz", "5.458 Pm"), ladder[Level.delta].earth)
        assertEquals(RungReading.Earth("20.21 s", "49.48 mHz", "6.059 Gm"), ladder[Level.flavon].earth)
        // Outside the catalogue the ladder is laid from the reference interval.
        assertEquals(SarosInterval.reference, LadderReading.interval(clock, at = outside))
    }

    @Test
    fun bandRule() {
        val interval = LadderReading.interval(clock, at = a)
        // SPEC §16.2's figures, every edge (the core's edges, two digits).
        assertEquals(
            listOf(
                "20 Hz – 20 kHz", "20 kHz – 300 MHz", "300 MHz – 300 GHz", "300 GHz – 400 THz", "400 THz – 790 THz",
                "790 THz – 30 PHz", "30 PHz – 30 EHz", "30 EHz – 3.4 × 10²⁹ Hz",
            ),
            Band.entries.mapNotNull { it.edgeTexts }.map { "${it.low} – ${it.high}" },
        )
        assertEquals(Band.Infrared, Band.Visible.neighbours?.below)
        assertEquals(Band.Ultraviolet, Band.Visible.neighbours?.above)
        assertEquals(Band.NoBand, Band.Audible.neighbours?.below)
        assertEquals(Band.NoBand, Band.Gamma.neighbours?.above)
        assertNull(Band.NoBand.neighbours)
        assertNull(Band.NoBand.edgeTexts)
        // ζ1, 456.8 THz, sits a fifth of the way up the visible band (log scale).
        assertEquals(0.195, ShimCoreGaps.placeInBand(Level.of(29)!!, interval)!!, 0.002)
        assertNull(ShimCoreGaps.placeInBand(Level.helion, interval))
        // Every banded rung lies inside its band.
        for (level in Level.all.filter { it.band(interval) != Band.NoBand }) {
            assertTrue("$level", ShimCoreGaps.placeInBand(level, interval)!! in 0.0..1.0)
        }
    }

    // The lens

    @Test
    fun lensOfTheHelionAtVectorA() {
        val lens = LensReading.read(clock, at = a, level = Level.helion, zone = null)
        assertEquals("rung 7 of 63", lens.ordinalLine)
        assertEquals("depth 7 · level 6 · unit", lens.kindLine)
        // The kind is the core's word for every rung (frc_format_level_kind), never the app's own.
        for (level in Level.all) {
            assertTrue("$level", LensReading.read(clock, at = a, level = level, zone = null).kindLine.endsWith(" · ${level.kind.text}"))
        }
        assertEquals("depth 1 · level 0 · major", LensReading.read(clock, at = a, level = Level.alpha, zone = null).kindLine)
        assertEquals(LensReading.Epithet.Tone.Sun, lens.epithet?.tone)
        assertEquals(listOf("α", "β", "γ", "δ", "ε", "ζ", "η"), lens.lineage.map { it.name })
        assertEquals("Exact P(6)", lens.prefixLabel)
        assertEquals(listOf("125${g}125 = 5 · 5 · 5 · 13 · 7 · 11", "125${g}125"), lens.prefix)
        assertEquals("One Helion of travel", lens.travelTitle)

        assertEquals(listOf("Made of", "Siblings", "Period", "Rate", "Band"), lens.rows.map { it.label })
        assertEquals(listOf("36ι · 9 θ", "36ι"), lens.rows[0].pure)
        assertEquals(listOf("11 in ζ · 77 in ε · now 1 of 11", "11 in ζ · now 1 of 11", "11 in ζ"), lens.rows[1].pure)
        assertEquals("36ι · 900λ · 58${g}500ν", lens.rows[2].pure.first())
        assertEquals("1 per 58${g}500 Blinks", lens.rows[3].pure.first())
        assertEquals(listOf("no band"), lens.rows[4].pure)
        assertTrue(lens.rows.all { it.earth.isEmpty() })

        // The four thresholds of the running Helion, signed, from the core's spans.
        val ring = lens.ring!!
        assertEquals(Quarter.entries, ring.thresholds.map { it.quarter })
        assertEquals(listOf("−20ι 8λ", "−11ι 8λ", "−2ι 8λ", "+6ι 16λ"), ring.thresholds.map { it.span })
        assertEquals(listOf(false, false, false, true), ring.thresholds.map { it.isNext })
        // The quinary states from each threshold on, as the centre's glyph counts them: M, 2M, 3M and 0 of 48 (M = 12).
        assertEquals(listOf(12, 24, 36, 0), ring.thresholds.map { it.glyph.index })
        assertEquals(listOf(12, 0, -12, 0), ring.thresholds.map { it.glyph.value })
        assertEquals(listOf(false, true, false, false), ring.thresholds.map { it.glyph.dotted })
        assertTrue(ring.thresholds.all { it.earth == null })
        assertEquals(39, ring.instrument.live?.glyph?.state?.index)
        assertEquals(8, ring.instrument.beadsLit)

        // The seven media as spans of light (design/README.md ruling 2).
        assertEquals(listOf("1η", "24ι 26ν", "3.5ν", "2.05ξ", "5.15ο", "1.80ο", "6.15χ"), lens.media.map { it.span })
        assertTrue(lens.media.all { it.word == "light" && it.earth == null })
        val places = lens.media.map { it.place }
        assertEquals(1.0, places.first(), 0.0)
        assertEquals(places.sortedDescending(), places)
    }

    @Test
    fun lensEarthTranslation() {
        val lens = LensReading.read(clock, at = a, level = Level.helion, zone = utc)
        assertEquals(listOf("09:08:51", "10:24:38", "11:40:25", "12:56:12"), lens.ring!!.thresholds.map { it.earth })
        assertEquals(listOf("5.052 h"), lens.rows[2].earth)
        assertEquals(listOf("54.98 µHz"), lens.rows[3].earth)
        assertEquals(
            listOf("5.453 Tm", "3.638 Tm", "327.4 Mm", "27.28 Mm", "6.239 Mm", "2.183 Mm", "18.19 m"),
            lens.media.map { it.earth },
        )
        // The Fractonica values are still there: Earth is set beside them.
        assertEquals("36ι · 900λ · 58${g}500ν", lens.rows[2].pure.first())

        // Under the Blink: the band's edges and a device that makes the rung.
        val xi = LensReading.read(clock, at = a, level = Level.of(13)!!, zone = utc)
        assertEquals(listOf("Made of", "Siblings", "Period", "Rate", "Band", "Device"), xi.rows.map { it.label })
        assertEquals(listOf("0.14ν"), xi.rows[2].pure)
        assertEquals(listOf("20 Hz – 20 kHz"), xi.rows[4].earth)
        assertTrue(xi.rows[5].pure.isEmpty())
        assertEquals("44${g}417 ticks at 1 MHz", xi.rows[5].earth.last())
        val zeta1 = LensReading.read(clock, at = a, level = Level.of(29)!!, zone = utc)
        assertEquals(LensReading.Epithet("visible light", LensReading.Epithet.Tone.VisibleLight), zeta1.epithet)
        assertEquals(listOf("Made of", "Siblings", "Rate", "Band"), zeta1.rows.map { it.label })
        assertEquals("2.189 fs · 456.8 THz", zeta1.rows[2].earth.first())
        assertEquals(listOf("400 THz – 790 THz"), zeta1.rows[3].earth)
    }

    @Test
    fun lensOfEveryRung() {
        for (level in Level.all) {
            val lens = LensReading.read(clock, at = a, level = level, zone = null)
            assertEquals(level.depth, lens.lineage.size)
            assertEquals(7, lens.media.size)
            assertTrue(lens.rows.isNotEmpty())
            assertTrue(lens.prefix.isNotEmpty())
            // A live ring for the levels the instrument can show, and no other.
            assertEquals("$level", level.index in AppModel.focusRange, lens.ring != null)
            lens.ring?.let { ring ->
                assertTrue(ring.instrument.live != null)
                assertTrue(ring.thresholds.all { it.span != null })
                assertEquals(listOf(12, 24, 36, 0), ring.thresholds.map { it.glyph.index })
                assertEquals(1, ring.thresholds.count { it.isNext })
            }
            // Outside the catalogue the ring is engraved: no spans, nothing running.
            val engraved = LensReading.read(clock, at = outside, level = level, zone = null)
            assertNull(engraved.ring?.instrument?.live)
            assertTrue(engraved.ring?.thresholds.orEmpty().all { it.span == null && !it.isNext })
            assertFalse(engraved.rows.any { row -> row.pure.any { "now" in it } })
        }
        assertEquals(listOf("now 6 of 18"), LensReading.read(clock, at = a, level = Level.alpha, zone = null).rows[1].pure)
    }

    // Pure mode

    @Test
    fun pureLadderAndLensCarryNoEarthText() {
        val rungs = LadderReading.read(clock, at = a, earth = false).rungs.flatMap {
            it.sizeWordings + listOfNotNull(it.caption, it.rate, it.rateRounded, it.madeOf, it.length)
        }
        val lenses = Level.all.map { LensReading.read(clock, at = a, level = it, zone = null) }.flatMap { lens ->
            lens.prefix + listOfNotNull(lens.ordinalLine, lens.kindLine, lens.epithet?.text, lens.travelTitle, lens.prefixLabel) +
                lens.rows.flatMap { it.pure + it.earth + it.label } +
                lens.media.flatMap { listOfNotNull(it.name, it.span, it.word, it.earth) } +
                lens.ring?.thresholds.orEmpty().flatMap { listOfNotNull(it.span, it.earth) }
        }
        assertTrue((rungs + lenses).size > 2000)
        PureText.assertPure(rungs + lenses)
    }
}
