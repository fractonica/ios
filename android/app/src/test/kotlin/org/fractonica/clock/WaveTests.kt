package org.fractonica.clock

import org.fractonica.clock.VectorA.a
import org.fractonica.clock.VectorA.clock
import org.fractonica.clock.VectorA.outside
import org.fractonica.clock.VectorA.paris
import org.fractonica.clock.VectorA.utc
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.EarthField
import org.fractonica.clock.model.GoTo
import org.fractonica.clock.model.StampField
import org.fractonica.clock.model.WaveTrack
import org.fractonica.clock.model.readings.StampGhosts
import org.fractonica.clock.model.readings.WaveEarth
import org.fractonica.clock.model.readings.WaveReading
import org.fractonica.clock.model.readings.WaveStepping
import org.fractonica.kit.CivilTime
import org.fractonica.kit.DateForm
import org.fractonica.kit.FractonicaDate
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.kit.Quarter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import kotlin.math.abs
import org.fractonica.kit.Unit as ClockUnit

/**
 * WAVE and time travel: what the timeline reads from the core at SPEC vector A, how a drag becomes an instant, how the tumblers step,
 * what the "go to" field reads, and that pure mode says nothing Earthly.
 */
class WaveTests {
    /** The narrow no-break space the core groups digits with. */
    private val g = "\u202F"

    private fun reading(at: Instant = a) = WaveReading.read(clock, at = at, focus = Level.helion, reach = 1, depth = 2)

    // The reading

    @Test
    fun waveReadingAtVectorA() {
        val wave = reading()
        assertEquals("Helion wave", wave.title)
        assertEquals("9 θ · 36ι", wave.madeOf)
        val live = wave.live!!
        assertEquals(listOf("α#6", "β#4", "γ#4", "δ#2", "ε#7", "34η", "29ι", "8λ", "8ν"), live.terms.map { it.text })
        assertEquals(ClockUnit.entries, live.terms.map { it.unit })
        // The Helion under the hairline and its neighbours, named by the core.
        assertEquals(listOf(-1, 0, 1), live.laps.map { it.offset })
        assertEquals(listOf("33η", "34η", "35η"), live.laps.map { it.name })
        assertEquals(listOf(7, 8), live.nested.map { it.level.index })
        assertEquals(Quarter.End, live.next.quarter)
        assertEquals("6ι 16λ", live.nextSpan)
        assertEquals(live.next.instant, live.points.end)

        // The Sun's lane: sync 4820, the 7th Helion of 19, Pentad II.
        val sun = live.sun!!
        assertEquals("4${g}820", sun.number)
        assertEquals("−2${g}398λ", sun.drift) // whole Flavons, as NOW (was "−2η 23ι")
        assertEquals(6, sun.slot)
        assertEquals(listOf(0, 5, 10, 15), sun.pentads.map { it.start })
        assertEquals(listOf(5, 5, 5, 4), sun.pentads.map { it.helions })
        assertEquals(listOf("I", "II", "III", ""), sun.pentads.map { it.numeral })
        assertEquals(1, sun.currentPentad)
        assertEquals(Quarter.Node, sun.sync.next.quarter)
        assertEquals("2η 24ι", sun.nextSpan)

        // The list: two finer levels, the focus, four coarser, the Sun; soonest first.
        assertEquals(listOf("ι", "θ", "η", "ζ", "sun", "ε", "δ", "γ"), live.upcoming.map { it.level?.name ?: "sun" })
        assertEquals(
            listOf("4λ 24ν", "16λ 56ν", "6ι 16λ", "1η 33ι", "2η 24ι", "4η 24ι", "4η 24ι", "1δ 4η"),
            live.upcoming.map { it.span },
        )
        // δ's Node is ε's: A is in the seventh of the Delta's 13 Nuclides, whose middle is the Delta's (SPEC 3.0.0).
        assertEquals(
            listOf(Quarter.Node, Quarter.Node, Quarter.End, Quarter.Peak, Quarter.Node, Quarter.Node, Quarter.Node, Quarter.Node),
            live.upcoming.map { it.threshold.quarter },
        )
        assertEquals(live.upcoming[6].threshold.instant, live.upcoming[5].threshold.instant)
    }

    @Test
    fun waveForEveryFocusAndOutsideTheCatalogue() {
        for (index in AppModel.focusRange) {
            val focus = Level.of(index)!!
            val wave = WaveReading.read(clock, at = a, focus = focus, reach = 3, depth = 3)
            val live = wave.live!!
            assertEquals(focus, live.cycle.level)
            assertTrue(wave.madeOf.isNotEmpty())
            assertTrue(live.laps.any { it.offset == 0 })
            assertTrue(live.laps.all { it.name.isNotEmpty() })
            assertTrue(live.upcoming.isNotEmpty())
            // The neighbours tile: each ends where the next begins.
            for ((earlier, later) in live.laps.zipWithNext()) assertEquals(later.cycle.start, earlier.cycle.end)
        }
        val far = reading(at = outside)
        assertNull(far.live)
        assertEquals("OUT OF CATALOGUE · α#1 – α#18", far.outOfCatalogue)
        // At the catalogue's first instant there is no cycle before.
        assertEquals(listOf(0, 1), reading(at = clock.first).live!!.laps.map { it.offset })
    }

    @Test
    fun earthTranslationAtVectorA() {
        val earth = WaveEarth.read(reading(), clock, at = a, zone = utc)
        val fields = earth.fields!!
        assertEquals(
            listOf("THU", "8", "OCT", "2026", "12", "00", "00", "UTC"),
            listOf(fields.weekday) + EarthField.entries.map { fields[it] } + fields.zone,
        )
        assertEquals("THU 8 OCT 2026 · 12:00:00 UTC", earth.dateLine)
        // The design's figures (screen5_greg.png), but for the list's last two: δ and γ moved with SPEC 3.0.0 (the design has
        // `17 OCT 14:11` and `17 DEC 09:05`); δ's Node is now ε's, γ's is the next May.
        assertEquals(listOf("8 OCT 01:34", "9 OCT 01:34", "10 OCT 01:34", "11 OCT 01:34"), earth.sunQuarters)
        assertEquals(listOf("09:08:51", "10:24:38", "11:40:25", "12:56:12"), earth.waveQuarters)
        assertEquals(
            listOf("12:01:28", "12:05:41", "12:56:12", "21:46:43", "9 OCT 01:34", "9 OCT 11:40", "9 OCT 11:40", "8 MAY 05:12"),
            earth.upcoming,
        )
        // In another zone the fields move and the zone is named once.
        val local = WaveEarth.read(reading(), clock, at = a, zone = paris).fields!!
        assertEquals("14", local.hour)
        assertNotEquals("UTC", local.zone)
    }

    // The wave as a line

    @Test
    fun waveTrackIsItsOwnInverse() {
        fun cycles(to: Instant, level: Level = Level.helion) = WaveTrack.cycles(clock, level, from = a, to = to)
        fun moved(by: Double, level: Level = Level.helion) = WaveTrack.instant(clock, level, from = a, movedBy = by)
        val helion = clock.cycle(Level.helion, at = a)
        // Not moving is exact.
        assertEquals(a, moved(by = 0.0))
        assertEquals(0.0, cycles(to = a)!!, 0.0)
        // One whole cycle on is the same place in the next Helion.
        val next = moved(by = 1.0)
        assertEquals(helion.index + 1, clock.cycle(Level.helion, at = next).index)
        assertEquals(1.0, cycles(to = next)!!, 1e-9)
        assertEquals(35, clock.date(at = next).eta)
        // The track agrees with the core's phase.
        assertEquals(1 - helion.phase.value, cycles(to = helion.end)!!, 1e-6)
        assertEquals(-helion.phase.value, cycles(to = helion.start)!!, 1e-6)
        // There and back, at every focus level, across cycle boundaries.
        for (index in AppModel.focusRange) {
            val level = Level.of(index)!!
            for (distance in listOf(-2.75, -0.4, 0.3, 1.6)) {
                val there = moved(by = distance, level)
                assertEquals("level $index", distance, cycles(to = there, level)!!, 1e-4)
                val back = WaveTrack.instant(clock, level, from = there, movedBy = -distance)
                // Back within two grains of the core's phase (2⁻³² of a cycle: 4 µs of a Helion, half a second of an Alpha), and 2 ms at
                // least.
                val cycle = clock.cycle(level, at = a)
                val grain = cycle.end.microseconds(since = cycle.start) / 2_147_483_648 + 2
                assertTrue("level $index", abs(back.microseconds(since = a)) <= maxOf(2_000, grain))
            }
        }
        // Time travel clamps to the catalogue.
        assertEquals(clock.last, moved(by = 1e12))
        assertEquals(clock.first, moved(by = -1e12))
        assertEquals(clock.last, moved(by = 1e300))
        assertEquals(clock.first, moved(by = -1e300))
        assertEquals(clock.last, moved(by = 40.0, Level.alpha))
        assertEquals(a, moved(by = Double.NaN))
        assertNull(cycles(to = outside))
    }

    // Tumblers

    @Test
    fun steppingTheStamp() {
        fun step(unit: ClockUnit, by: Int, from: Instant = a) = WaveStepping.instant(clock, from, StampField.Unit(unit), by, zone = null)
        fun stamp(instant: Instant?) = clock.date(at = instant!!).stamp
        assertEquals("α#6 β#4 γ#4 δ#2 ε#7 35η 29ι 8λ 8ν", stamp(step(ClockUnit.Helion, 1)))
        assertEquals("α#6 β#4 γ#4 δ#2 ε#7 34η 28ι 8λ 8ν", stamp(step(ClockUnit.Preon, -1)))
        // 57 Blinks from 8ν fill the Flavon's 65: the next Flavon's first.
        assertEquals("α#6 β#4 γ#4 δ#2 ε#7 34η 29ι 9λ 0ν", stamp(step(ClockUnit.Blink, 57)))
        // Beyond the catalogue a tumbler does not move.
        assertNull(step(ClockUnit.Alpha, 40))
        assertNull(step(ClockUnit.Blink, -1, from = clock.first))

        // The ghosts are the term one step either way.
        fun ghosts(field: StampField, zone: ZoneId? = null, at: Instant = a) = StampGhosts.read(clock, at, field, zone)
        assertEquals(StampGhosts(above = "28ι", below = "30ι"), ghosts(StampField.Unit(ClockUnit.Preon)))
        assertEquals(StampGhosts(above = "ε#6", below = "ε#8"), ghosts(StampField.Unit(ClockUnit.Nuclide)))
        assertNull(ghosts(StampField.Unit(ClockUnit.Alpha), at = clock.first).above)

        // Earth fields step by the calendar, and only with a zone.
        fun earth(field: EarthField, by: Int, zone: ZoneId? = utc) = WaveStepping.instant(clock, a, StampField.Earth(field), by, zone)
        assertEquals("2026-11-08T12:00:00.000Z", CivilTime(earth(EarthField.Month, 1)!!).isoText)
        assertEquals("2026-10-07T23:00:00.000Z", CivilTime(earth(EarthField.Hour, -13)!!).isoText)
        assertNull(earth(EarthField.Month, 1, zone = null))
        assertNull(earth(EarthField.Year, 4000))
        assertEquals(StampGhosts(above = "SEP", below = "NOV"), ghosts(StampField.Earth(EarthField.Month), zone = utc))
        assertEquals(StampGhosts(), ghosts(StampField.Earth(EarthField.Month)))
    }

    // Go to

    @Test
    fun goToReadsWhatTheCoreReads() {
        val blink = clock.instant(of = clock.date(at = a))
        fun go(text: String, zone: ZoneId? = null) = GoTo.resolve(text, clock, at = a, earthZone = zone)
        // Everything the core writes, and its ASCII shorthand.
        assertEquals(GoTo.Outcome.Moment(blink), go("α#6 β#4 γ#4 δ#2 ε#7 34η 29ι 8λ 8ν"))
        assertEquals(GoTo.Outcome.Moment(blink), go("  a#6 b#4 g#4 d#2 e#7 34h 29i 8l 8n \n"))
        // A stamp of SPEC 2.x (γ#9 of 13, 21λ of 65) is no date of SPEC 3.0.0.
        assertEquals(GoTo.Outcome.Unreadable, go("α#6 β#4 γ#9 δ#3 ε#5 34η 29ι 21λ 3ν"))
        assertEquals(GoTo.Outcome.Moment(blink), go(clock.date(at = a).text(DateForm.Full)))
        // A short form takes its coarse parts from the moment shown; parts left out at the fine end are the start.
        val helion35 = clock.instant(of = FractonicaDate(alpha = 6, beta = 4, gamma = 4, delta = 2, epsilon = 7, eta = 35))
        assertEquals(GoTo.Outcome.Moment(helion35), go("ε#7 35η"))
        assertEquals(GoTo.Outcome.Moment(helion35), go("δ#2 ε#7 35η"))
        // Beyond the catalogue it clamps and says so.
        assertEquals(GoTo.Outcome.OutOfCatalogue(clock.last), go("α#19 β#1 γ#1 δ#1 ε#1"))
        assertEquals(GoTo.Outcome.Unreadable, go("not a moment"))
        assertEquals(GoTo.Outcome.Unreadable, go(""))

        // An Earth date is read in Earth mode only.
        assertEquals(GoTo.Outcome.Moment(a), go("2026-10-08 12:00", zone = utc))
        assertEquals(GoTo.Outcome.Moment(a), go("2026-10-08T12:00:00Z", zone = utc))
        assertEquals(GoTo.Outcome.Moment(a), go("thu 8 oct 2026 · 12:00:00 UTC", zone = utc))
        assertEquals(GoTo.Outcome.Moment(a.advanced(byMicroseconds = -43_200_000_000)), go("2026-10-08", zone = utc))
        assertEquals(GoTo.Outcome.Moment(a), go("2026-10-08 14:00", zone = paris))
        assertEquals(GoTo.Outcome.OutOfCatalogue(clock.first), go("1500-01-01", zone = utc))
        assertEquals(GoTo.Outcome.Unreadable, go("2026-13-08", zone = utc))
        assertEquals(GoTo.Outcome.Unreadable, go("2026-10-08 12:00"))
        // A stamp still reads in Earth mode.
        val preon = clock.instant(of = clock.date(at = a).copy(lambda = 0, nu = 0))
        assertEquals(GoTo.Outcome.Moment(preon), go("34h 29i", zone = utc))
    }

    // Pure mode

    @Test
    fun pureWaveCarriesNoEarthText() {
        val texts = AppModel.focusRange.flatMap { index ->
            val wave = WaveReading.read(clock, at = a, focus = Level.of(index)!!, reach = 3, depth = 3)
            val live = wave.live!!
            val ghosts = ClockUnit.entries.map { StampGhosts.read(clock, at = a, field = StampField.Unit(it), zone = null) }
            listOf(wave.title, wave.madeOf, wave.outOfCatalogue, live.nextSpan) +
                live.terms.flatMap { listOf(it.text, it.unit.name) } + live.laps.map { it.name } + live.upcoming.map { it.span } +
                live.sun!!.let { listOf(it.number, it.drift, it.nextSpan) + it.pentads.flatMap { pentad -> listOf(pentad.numeral, pentad.name) } } +
                ghosts.flatMap { listOfNotNull(it.above, it.below) }
        }
        // The offset on the NOW mark.
        val offsets = listOf(60_630_000_000, -60_630_000_000).map { clock.span(from = a, to = a.advanced(byMicroseconds = it)).signedText() }
        assertTrue(texts.size > 500)
        PureText.assertPure(texts + offsets)
    }
}
