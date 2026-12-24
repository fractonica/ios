package org.fractonica.clock

import org.fractonica.clock.VectorA.a
import org.fractonica.clock.VectorA.clock
import org.fractonica.clock.VectorA.outside
import org.fractonica.clock.VectorA.utc
import org.fractonica.clock.instrument.EarthLayer
import org.fractonica.clock.instrument.InstrumentSpeech
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.EarthText
import org.fractonica.clock.model.ShimCoreGaps
import org.fractonica.clock.model.readings.InstrumentReading
import org.fractonica.clock.model.readings.NowReading
import org.fractonica.clock.screens.now.NowEarth
import org.fractonica.kit.DateForm
import org.fractonica.kit.Fraction
import org.fractonica.kit.Fractonica
import org.fractonica.kit.FractonicaException
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.kit.PentadForm
import org.fractonica.kit.Quarter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.fractonica.kit.Unit as ClockUnit

/** The readings the screens draw, held against SPEC test vector A (Unix 1791460800 s, stamp `α#6 β#4 γ#4 δ#2 ε#7 34η 29ι 8λ 8ν`). */
class ReadingTests {
    @Test
    fun helionInstrumentAtVectorA() {
        val reading = InstrumentReading.read(clock, at = a, focus = Level.helion, depth = 3)
        val live = reading.live!!
        assertEquals("34η", reading.title)
        // The centre: one two-stroke quinary glyph in place of the pair of ternary glyphs. The Helion is 0.8146 through: state 39 of
        // 48, value −9 (digits 1, −2), rising, no dot.
        assertEquals(39, live.glyph.state.index)
        assertEquals(-9, live.glyph.state.value)
        assertEquals(listOf(1, -2), live.glyph.digits)
        assertFalse(live.glyph.state.dotted)
        // θ is 8 of 9: eight beads lit on the Helion's carrier.
        assertEquals(9, reading.beadCount)
        assertEquals(8, reading.beadsLit)
        // 36 Preons graduate the bezel; 29 are complete (the 29ι of the reading).
        assertEquals(36, reading.graduationCount)
        assertEquals(4, reading.graduationsPerBead)
        assertEquals(29, live.graduationsLit)
        assertEquals(18, reading.slotCount)
        assertEquals(listOf(7, 8, 9), live.nested.map { it.level.index })
        assertEquals(Quarter.End, live.nextThreshold.quarter)
        assertEquals("6ι 16λ", live.nextSpan)
    }

    /**
     * The shim's quinary glyph of a level ([ShimCoreGaps.quinaryGlyph], until `frc_glyph5_at`): floor(48 × phase) from the core's
     * phase, the next state at the core's instant of its first phase, the last state's successor at the cycle's end; the states from
     * each threshold on.
     */
    @Test
    fun quinaryGlyphAndItsNextChange() {
        fun state(at: Instant, level: Level = Level.helion) = ShimCoreGaps.quinaryGlyph(clock, level, at = at).state.index
        val glyph = ShimCoreGaps.quinaryGlyph(clock, Level.helion, at = a)
        assertEquals(2, glyph.strokes)
        assertEquals(39, glyph.state.index)
        // The same count as the phase says, in integers.
        val cycle = clock.cycle(Level.helion, at = a)
        assertEquals((48 * cycle.phase.value).toInt(), glyph.state.index)
        assertEquals(15, state(a, Level.of(7)!!))

        // State 39 until its next change, 40 from it on.
        val next = glyph.nextChange!!
        assertTrue(next > a)
        assertTrue(next < cycle.end)
        assertEquals(39, state(next.advanced(byMicroseconds = -1)))
        val after = ShimCoreGaps.quinaryGlyph(clock, Level.helion, at = next)
        assertEquals(40, after.state.index)
        assertTrue(after.nextChange!! > next)

        // The last state (47) gives way at the cycle's end, to state 0 of the next.
        val phase47 = Fraction(raw = (((47L shl 32) + 47) / 48).toInt())
        val last = clock.instant(Level.helion, index = cycle.index, atPhase = phase47)!!
        val final = ShimCoreGaps.quinaryGlyph(clock, Level.helion, at = last)
        assertEquals(47, final.state.index)
        assertEquals(cycle.end, final.nextChange)
        assertEquals(0, state(cycle.end))
        assertEquals(47, state(cycle.end.advanced(byMicroseconds = -1)))

        // From each threshold on: M, 2M, 3M and 0 (M = 12), as Glyph(at) for the ternary glyphs.
        assertEquals(listOf(12, 24, 36, 0), Quarter.entries.map { ShimCoreGaps.quinaryState(at = it).index })
        // Outside the catalogue there is no glyph.
        assertThrows(FractonicaException::class.java) { state(outside) }
    }

    /**
     * The Sun's two quinary glyphs ([ShimCoreGaps.quinarySyncOdometer], until `frc_sync_glyph5_odometer`): floor(48 × 48 × the sync's
     * phase) in base 48, coarsest first, the next state at the core's instant of its first phase, the last state's successor at the
     * sync's end.
     */
    @Test
    fun sunQuinaryOdometerAndItsNextChange() {
        fun read(at: Instant) = ShimCoreGaps.quinarySyncOdometer(clock, at = at)
        val odometer = read(a)
        assertEquals(listOf(17, 10), odometer.digits)
        assertEquals(listOf(17, 10), odometer.states.map { it.index })
        val sync = clock.sync(at = a)
        assertEquals(17 * 48 + 10, (2304 * sync.phase.value).toInt())

        // 17 10 until its next change, 17 11 from it on: about 2.5 minutes a step.
        val next = odometer.nextChange!!
        assertTrue(next > a)
        assertEquals(listOf(17, 10), read(next.advanced(byMicroseconds = -1)).digits)
        val after = read(next)
        assertEquals(listOf(17, 11), after.digits)
        assertTrue(after.nextChange!!.microseconds(since = next) in 140_000_001..159_999_999)

        // B and C, and the carry at C: 36 47 becomes 37 0.
        assertEquals(listOf(43, 38), read(Instant.ofUnixSeconds(946_684_800L)!!).digits)
        val atC = read(Instant.ofUnixSeconds(2_886_085_800L)!!)
        assertEquals(listOf(36, 47), atC.digits)
        assertEquals(listOf(37, 0), read(atC.nextChange!!).digits)

        // The last state gives way at the sync's end, to 0 0 of the next.
        val final = read(sync.end.advanced(byMicroseconds = -1))
        assertEquals(listOf(47, 47), final.digits)
        assertEquals(sync.end, final.nextChange)
        assertEquals(listOf(0, 0), read(sync.end).digits)
        // Outside the catalogue there is no Sun.
        assertThrows(FractonicaException::class.java) { read(outside) }
    }

    @Test
    fun counterRingsAtVectorA() {
        val reading = InstrumentReading.read(clock, at = a, focus = Level.helion)
        // One ring per ancestor, nearest first: ζ ε δ γ β α.
        assertEquals(listOf("ζ", "ε", "δ", "γ", "β", "α"), reading.counters.map { it.level.name })
        val zeta = reading.counters.first()
        // ζ's ring is the Helion's sibling counter: 1 of 11 lit.
        assertEquals(11, zeta.slots)
        assertEquals(0, zeta.live?.child?.local)
        assertFalse(zeta.isMajor)
        assertEquals(4, reading.counters.count { it.isMajor })
    }

    @Test
    fun sunAtVectorA() {
        val sun = InstrumentReading.read(clock, at = a, focus = Level.helion).live!!.sun!!
        assertEquals(4820, sun.sync.number)
        // Two quinary glyphs (the shim's): state 826 of 2 304 = 17 × 48 + 10.
        assertEquals(listOf(17, 10), sun.odometer.digits)
        assertEquals(19, sun.slots)
        assertEquals(listOf(0, 5, 10, 15), sun.pentadStarts)
        // Pentad II, 2nd Helion: the seventh Helion of the sync.
        assertEquals(6, sun.currentSlot)
        // A focus coarser than the Helion has no Sun's ring.
        val nuclide = InstrumentReading.read(clock, at = a, focus = Level.nuclide)
        assertFalse(nuclide.showsSunRing)
        assertNull(nuclide.live!!.sun)
    }

    @Test
    fun nowReadingAtVectorA() {
        val reading = NowReading.read(clock, at = a, focus = Level.helion)
        val live = reading.live!!
        assertEquals(listOf("ε#7", "34η", "29ι", "8λ", "8ν"), live.terms)
        assertEquals(listOf("Alpha Hexafracton", "Beta Tetrafracton", "Gamma Tetrafracton", "Delta Difracton"), live.majors.map { it.name })
        assertEquals(listOf(Quarter.Valley, Quarter.Valley, Quarter.Node, Quarter.Node), live.majors.map { it.quarter })
        assertEquals(listOf(6, 7), live.countdowns.map { it.level.index })
        // The core counts spans, it does not round them: 16λ 56ν, not 17λ.
        assertEquals(listOf("6ι 16λ", "16λ 56ν"), live.countdowns.map { it.span })
        assertEquals(listOf(Quarter.End, Quarter.Node), live.countdowns.map { it.threshold.quarter })
        assertEquals(listOf(1, 8), live.countdowns.map { it.cycle.local + 1 })
        // Each countdown's quinary glyph (the desktop's period pair): η in state 39, θ (level 7) in state 15 (value 9, falling, dotted).
        assertEquals(listOf(39, 15), live.countdowns.map { it.glyph.state.index })
        assertEquals(listOf(-9, 9), live.countdowns.map { it.glyph.state.value })
        assertEquals(listOf(false, true), live.countdowns.map { it.glyph.state.dotted })
        assertEquals(listOf(11, 9), live.countdowns.map { it.cycle.siblings })
        val sun = live.sun!!
        assertEquals("4820", Fractonica.ascii(sun.number).filter { it.isDigit() })
        // The drift in whole Flavons, cut (frc_format_span_in_unit): −48 469.99 s is 2 398.4 Flavons of 20.21 s (the design's −6 236λ is
        // the same drift in the Flavons of SPEC 2.x, rounded); it was the two-part span "−2η 23ι" before the core had the form.
        assertEquals("−2\u202F398λ", sun.drift)
        assertEquals("2η 24ι", sun.nextSpan)
        assertEquals("Pentad II", reading.pentad?.name)
        assertEquals(2, reading.pentad?.helion)
        assertEquals("II", reading.pentadNumeral)
        // Next thresholds: the Sun and the four coarser levels, soonest first.
        assertEquals(listOf("ζ", "sun", "ε", "δ", "γ"), live.upcoming.map { it.level?.name ?: "sun" })
        assertEquals(listOf("1η 33ι", "2η 24ι", "4η 24ι", "4η 24ι", "1δ 4η"), live.upcoming.map { it.span })
        // δ's Node is ε's: A is in the seventh of the Delta's 13 Nuclides, whose middle is the Delta's (SPEC 3.0.0).
        assertEquals(listOf(Quarter.Peak, Quarter.Node, Quarter.Node, Quarter.Node, Quarter.Node), live.upcoming.map { it.threshold.quarter })
        assertEquals(live.upcoming[3].threshold.instant, live.upcoming[2].threshold.instant)
    }

    @Test
    fun nowReadingNamesTheHelion() {
        fun live(steps: Int) =
            NowReading.read(clock, at = clock.instant(byStepping = ClockUnit.Helion, by = steps, from = a), focus = Level.helion).live!!
        // SPEC §15.7: vector A is in 34η, Jesse.
        val atA = NowReading.read(clock, at = a, focus = Level.helion).live!!
        assertEquals("34η", atA.terms[1])
        assertEquals("Jesse", atA.helionName)
        // What it means, under it (the shim's table until the core has one).
        assertEquals("gift", atA.helionMeaning)
        // 42 Helions on, the same Nuclide's 76η: the third Joseph.
        val at76 = live(42)
        assertEquals(listOf("ε#7", "76η"), at76.terms.take(2))
        assertEquals("Joseph III", at76.helionName)
        assertEquals("he will add", at76.helionMeaning)
        // The last Helion of the Nuclide, which closes the circle of names: shown as YHWH, in place of the core's Jesus (as on SEQUENCE).
        val at77 = live(43)
        assertEquals("77η", at77.terms[1])
        assertEquals("Jesus", at77.date.helionName)
        assertEquals("YHWH", at77.helionName)
        assertEquals("he who is", at77.helionMeaning)
        // Then the first of the next.
        val first = live(44)
        assertEquals(listOf("ε#8", "1η"), first.terms.take(2))
        assertEquals("Adam", first.helionName)
        assertEquals("man, of the ground", first.helionMeaning)
        // Outside the catalogue there is no reading, so no name.
        assertNull(NowReading.read(clock, at = outside, focus = Level.helion).live)
    }

    @Test
    fun everyFocusLevelReads() {
        for (index in AppModel.focusRange) {
            val level = Level.of(index)!!
            val reading = InstrumentReading.read(clock, at = a, focus = level, depth = 3)
            val live = reading.live!!
            assertEquals("$level", 3, live.nested.size)
            assertEquals("$level", index, reading.counters.size)
            assertTrue("$level", reading.beadsLit in 1..reading.beadCount)
            assertTrue("$level", live.graduationsLit in 0 until reading.graduationCount)
            assertTrue(reading.title.isNotEmpty())
            assertNotNull("$level", NowReading.read(clock, at = a, focus = level).live)
        }
    }

    @Test
    fun outOfCatalogue() {
        assertFalse(outside in clock)
        val reading = InstrumentReading.read(clock, at = outside, focus = Level.helion)
        assertNull(reading.live)
        // The instrument stays engraved: the rings are there, nothing is lit.
        assertEquals(6, reading.counters.size)
        assertTrue(reading.counters.all { it.live == null })
        assertEquals(0, reading.beadsLit)
        val now = NowReading.read(clock, at = outside, focus = Level.helion)
        assertNull(now.live)
        assertEquals("OUT OF CATALOGUE · α#1 – α#18", now.outOfCatalogue)
    }

    @Test
    fun earthTexts() {
        assertTrue(EarthText.dateLine(a, zone = utc).startsWith("THU 8 OCT 2026 · 12:00:00"))
        val earth = NowEarth.read(NowReading.read(clock, at = a, focus = Level.helion), at = a, zone = utc)
        assertEquals(listOf("12:56:12", "12:05:41"), earth.countdownTimes)
        assertEquals(listOf("56 min 12 s", "5 min 41 s"), earth.countdownDurations)
        // The Octant began 2026-07-28T15:52:02.605733Z and ends 2027-07-29T01:47:16.949049Z (SPEC §18.4); its slip is 0.19 of it.
        assertEquals("28 JUL 15:52", earth.octantStart)
        assertEquals("29 JUL 01:47", earth.octantEnd)
        assertEquals(Fractonica.duration(microseconds = 6_042_202_851_180, maxParts = 2), earth.octantSlip)
        val layer = EarthLayer.read(InstrumentReading.read(clock, at = a, focus = Level.helion), clock, utc)
        // Four civil days hang on the Sun's ring: midnights of the 8th to the 11th.
        assertEquals(listOf("8", "9", "10", "11"), layer.sunTicks.mapNotNull { it.label })
    }
}

/** Pure mode says nothing Earthly, also to assistive technology. */
class PureSpeechTests {
    @Test
    fun pureSpeechCarriesNoEarthText() {
        for (index in AppModel.focusRange) {
            val level = Level.of(index)!!
            val reading = InstrumentReading.read(clock, at = a, focus = level)
            val now = NowReading.read(clock, at = a, focus = level)
            val spoken = listOf(
                InstrumentSpeech.heroLabel(reading),
                InstrumentSpeech.heroValue(reading, now.outOfCatalogue, zone = null),
                InstrumentSpeech.SUN_LABEL,
                InstrumentSpeech.sunValue(now, zone = null),
                now.live!!.date.text(DateForm.Full),
                now.pentad!!.text(PentadForm.Full, withHelion = true).orEmpty(),
            )
            val counters = reading.counters.flatMap {
                listOf(InstrumentSpeech.counterLabel(it), InstrumentSpeech.counterValue(it, now.outOfCatalogue))
            }
            PureText.assertPure(spoken + counters, where = "(focus $index)")
        }
    }

    @Test
    fun earthSpeechAddsTheTranslation() {
        val reading = InstrumentReading.read(clock, at = a, focus = Level.helion)
        val now = NowReading.read(clock, at = a, focus = Level.helion)
        assertEquals("Helion ring", InstrumentSpeech.heroLabel(reading))
        assertEquals("ε#7 34η, End in 6ι 16λ", InstrumentSpeech.heroValue(reading, outOfCatalogue = "", zone = null))
        assertEquals("ε#7 34η, End in 6ι 16λ, Earth 12:56:12", InstrumentSpeech.heroValue(reading, outOfCatalogue = "", zone = utc))
        assertTrue(InstrumentSpeech.sunValue(now, zone = null).endsWith("Pentad II, 2nd Helion, Node in 2η 24ι"))
        assertEquals("Nuclide ring", InstrumentSpeech.counterLabel(reading.counters[1]))
        assertEquals("Delta Difracton, Node", InstrumentSpeech.counterValue(reading.counters[2], outOfCatalogue = ""))
    }
}
