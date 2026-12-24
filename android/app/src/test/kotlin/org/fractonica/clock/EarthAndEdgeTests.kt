package org.fractonica.clock

import org.fractonica.clock.VectorA.a
import org.fractonica.clock.VectorA.clock
import org.fractonica.clock.VectorA.outside
import org.fractonica.clock.VectorA.paris
import org.fractonica.clock.VectorA.utc
import org.fractonica.clock.instrument.EarthLayer
import org.fractonica.clock.model.ClockSchedule
import org.fractonica.clock.model.EarthText
import org.fractonica.clock.model.ShimCoreGaps
import org.fractonica.clock.model.WaveTrack
import org.fractonica.clock.model.readings.InstrumentReading
import org.fractonica.clock.model.readings.NowReading
import org.fractonica.clock.model.readings.WaveReading
import org.fractonica.clock.screens.now.NowEarth
import org.fractonica.kit.CivilTime
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.kit.Sync
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Earth mode's texts and their timing, and the catalogue's edges: the places where the app once showed a stale second, a time of day
 * without its day, a label with no value, or a day tick in the wrong place.
 */
class EarthAndEdgeTests {
    // Timing (hard rule 5)

    /**
     * Follows the scheduler from [from] to [until]: what [shown] gives just before each wake must be what it gave at the last one.
     * Returns everything shown on the way, a wake at a time.
     */
    private fun <T> followWakes(
        from: Instant, until: Instant, focus: Level, earth: Boolean = false, cursor: Instant? = null, shown: (Instant) -> T,
    ): List<T> = buildList {
        var now = from
        while (now < until) {
            val next = ClockSchedule.nextChange(clock, after = now, focus = focus, nestDepth = 2, earth = earth, cursor = cursor)!!
            val at = shown(now)
            assertEquals("focus ${focus.index}: a change before the wake at $next", at, shown(next.advanced(byMicroseconds = -1)))
            add(at)
            now = next
        }
    }

    /**
     * In Earth mode every change of an Earth text on screen is a wake of the scheduler: from any instant, the text just before the next
     * wake is the text now. (Before, a second could be shown up to 0.3 s late.)
     */
    @Test
    fun everyEarthSecondIsAWake() {
        val from = a.advanced(byMicroseconds = 123_457)
        for (focus in listOf(Level.delta, Level.helion, Level.of(8)!!)) {
            val lines = followWakes(from, a.advanced(byMicroseconds = 30_000_000), focus, earth = true) { EarthText.dateLine(it, utc) }
            assertTrue(lines.size >= 30)
        }
        // Pure mode is not woken for Earth seconds.
        val justAfter = a.advanced(byMicroseconds = 1)
        val pure = ClockSchedule.nextChange(clock, after = justAfter, focus = Level.delta, nestDepth = 2)!!
        val earth = ClockSchedule.nextChange(clock, after = justAfter, focus = Level.delta, nestDepth = 2, earth = true)!!
        assertTrue(earth <= pure)
        assertEquals(a.advanced(byMicroseconds = 1_000_000), EarthText.nextEarthSecond(after = a))
        assertEquals(Instant(0), EarthText.nextEarthSecond(after = Instant(-1)))
    }

    /**
     * A countdown's text is never stale either: from a few seconds before the Helion's End at A (where the countdown keeps a decimal and
     * turns every tenth of a Blink), the text just before each wake is the text at the last one (`frc_span_next_change` among the
     * scheduler's candidates; the Blink's end alone was up to a Blink late).
     */
    @Test
    fun everyCountdownChangeIsAWake() {
        val end = clock.cycle(Level.helion, at = a).end
        val texts = followWakes(end.advanced(byMicroseconds = -2_000_000), end, Level.helion) { clock.span(from = it, to = end).text() }
        assertTrue(texts.toSet().size >= 60) // 6.4ν, 6.3ν … 0.1ν, then <0.001ν and the like
    }

    /**
     * The quinary glyphs are never stale: the centre's (the focus) and the desktop countdown's (the level under it) change at the shim's
     * next change, which is among the scheduler's candidates. At focus ι the level under it, κ, turns a state every two seconds or so,
     * mostly in the middle of a Blink.
     */
    @Test
    fun everyQuinaryGlyphChangeIsAWake() {
        val levels = listOf(Level.preon, Level.preon.child!!)
        val states = followWakes(a.advanced(byMicroseconds = 123_457), a.advanced(byMicroseconds = 30_000_000), Level.preon) { instant ->
            levels.map { ShimCoreGaps.quinaryGlyph(clock, it, at = instant).state }
        }
        assertTrue(states.map { it.last().index }.toSet().size >= 5)
    }

    /**
     * A signed span past its zero is never stale: the lens lists the Helion's Peak at A as an elapsed span (`−…`), which from the Peak on
     * grows; the scheduler wakes for each of its changes (`frc_span_next_change_since`).
     */
    @Test
    fun everyElapsedChangeIsAWake() {
        val peak = clock.points(of = clock.cycle(Level.helion, at = a)).peak!!
        val texts = followWakes(peak, peak.advanced(byMicroseconds = 2_000_000), Level.helion) { clock.span(from = it, to = peak).signedText() }
        assertTrue(texts.toSet().size >= 30) // 0ν, <0.001ν, 0.001ν … −6.4ν
    }

    /** The NOW mark's offset (the cursor from now) is never stale, on either side of the cursor: shrinking towards it, growing past it. */
    @Test
    fun theCursorOffsetChangeIsAWake() {
        val cursor = clock.points(of = clock.cycle(Level.helion, at = a)).peak!!
        val from = cursor.advanced(byMicroseconds = -1_500_000)
        val until = cursor.advanced(byMicroseconds = 1_500_000)
        val texts = followWakes(from, until, Level.alpha, cursor = cursor) { clock.span(from = it, to = cursor).signedText() }
        assertTrue(texts.toSet().size >= 40)
    }

    /** The clock starts at the catalogue's first instant and stops at its last; a sleep is kept between its two bounds. */
    @Test
    fun theScheduleOutsideTheCatalogueAndItsBounds() {
        fun next(after: Instant) = ClockSchedule.nextChange(clock, after = after, focus = Level.helion, nestDepth = 2)
        assertEquals(clock.first, next(clock.first.advanced(byMicroseconds = -86_400_000_000)))
        assertNull(next(outside))
        assertEquals(1.seconds, ClockSchedule.delay(from = a, until = null))
        assertEquals(1.seconds, ClockSchedule.delay(from = a, until = clock.last))
        assertEquals(33.milliseconds, ClockSchedule.delay(from = a, until = a.advanced(byMicroseconds = 1)))
        assertEquals(500.milliseconds, ClockSchedule.delay(from = a, until = a.advanced(byMicroseconds = 500_000)))
    }

    // The texts

    @Test
    fun durationsAreRoundedBeforeTheirWordingIsChosen() {
        fun duration(microseconds: Long) = EarthText.duration(from = a, to = a.advanced(byMicroseconds = microseconds))
        assertEquals("10 s", duration(9_996_000))
        assertEquals("9.99 s", duration(9_994_000))
        // The core's wording drops a zero part (was the shim's "1 min 0 s").
        assertEquals("1 min", duration(59_600_000))
        assertEquals("59 s", duration(59_400_000))
        assertEquals("56 min 12 s", duration(3_372_000_000))
        for (microseconds in 59_000_000L..60_999_999L step 37_000) assertNotEquals("60 s", duration(microseconds))
    }

    /**
     * The clock of the moment shown is never ahead of it: 23:59:59.6 is still the day before (the date line, the Earth tumblers). A
     * threshold, an instant the core computed, is said to its nearest second.
     */
    @Test
    fun theMomentIsCutToTheSecondAndAThresholdRounded() {
        val late = Instant.ofUnixMilliseconds(1_791_503_999_600)!! // 2026-10-08 23:59:59.6
        assertEquals("THU 8 OCT 2026 · 23:59:59 UTC", EarthText.dateLine(late, zone = utc))
        assertEquals("59", EarthText.earthFields(late, zone = utc).second)
        assertEquals("THU", EarthText.earthFields(late, zone = utc).weekday)
        assertEquals("THU 8 OCT 2026", EarthText.day(late, zone = utc))
        assertEquals("23:59", EarthText.minute(late, zone = utc))
        assertEquals("00:00:00", EarthText.clock(late, zone = utc, seconds = true))
        assertEquals("9 OCT 00:00:00", EarthText.dayClock(late, zone = utc, seconds = true))
    }

    /** The zone is named by its letters, summer and winter apart, by its distance where it has none, and every fixed zero zone is UTC. */
    @Test
    fun theZoneIsNamed() {
        val locale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.UK)
            val january = Instant.ofUnixSeconds(1_798_761_600L)!!
            assertEquals("CEST", EarthText.earthFields(a, zone = paris).zone)
            assertEquals("CET", EarthText.earthFields(january, zone = paris).zone)
            assertEquals("GMT+5:30", EarthText.earthFields(a, zone = ZoneOffset.ofHoursMinutes(5, 30)).zone)
            for (zero in listOf("UTC", "GMT", "Etc/UTC", "Z")) assertEquals("UTC", EarthText.earthFields(a, zone = ZoneId.of(zero)).zone)
        } finally {
            Locale.setDefault(locale)
        }
    }

    @Test
    fun impossibleEarthDatesAreRefused() {
        assertNull(EarthText.instant(parsing = "2026-02-31", zone = utc))
        assertNull(EarthText.instant(parsing = "31 FEB 2026", zone = utc))
        assertNull(EarthText.instant(parsing = "2025-02-29", zone = utc))
        assertEquals(Instant.ofUnixSeconds(1_835_395_200L), EarthText.instant(parsing = "2028-02-29", zone = utc))
        assertEquals(a, EarthText.instant(parsing = "8 OCT 2026 12:00:00", zone = utc))
        // The core's parser also reads the date line as the app writes it, and a zone.
        assertEquals(a, EarthText.instant(parsing = "THU 8 OCT 2026 · 12:00:00", zone = utc))
        assertEquals(a, EarthText.instant(parsing = "2026-10-08 14:00", zone = paris))
        assertEquals(a, EarthText.instant(parsing = "2026-10-08T12:00:00Z", zone = paris))
    }

    /**
     * A time of day alone only for a threshold on the day shown; a day and a time within the year; a date beyond: under the NOW
     * countdowns.
     */
    @Test
    fun farThresholdsCarryTheirDay() {
        val alpha = NowReading.read(clock, at = a, focus = Level.alpha)
        assertTrue(alpha.live!!.countdowns.first().threshold.instant!!.microseconds(since = a) > 300 * 86_400_000_000)
        assertFalse("a bare clock time for a far threshold", ":" in NowEarth.read(alpha, at = a, zone = utc).countdownTimes.first())
        // The Helion's End is the same day: a clock time alone.
        val helion = NowEarth.read(NowReading.read(clock, at = a, focus = Level.helion), at = a, zone = utc)
        assertEquals("12:56:12", helion.countdownTimes.first())
    }

    // Civil days on the Sun's ring

    /**
     * Whole hours and the first instant of each day come from the zone's own calendar: a half-hour change (Lord Howe, 4 October 2026) and
     * a change at midnight (Cairo, 24 April 2026, no 00:00 that day).
     */
    @Test
    fun civilHoursAcrossOddDaylightSavingChanges() {
        fun hours(from: Long, days: Int, zone: ZoneId) =
            ShimCoreGaps.civilHours(Instant.ofUnixSeconds(from)!!, Instant.ofUnixSeconds(from + days * 86_400L)!!, zone)

        val lordHowe = ZoneId.of("Australia/Lord_Howe")
        val hours = hours(from = 1_791_000_000, days = 4, lordHowe)
        assertTrue(hours.isNotEmpty())
        for (hour in hours) {
            val civil = CivilTime(hour.instant, timeZone = lordHowe)
            assertEquals("${hour.instant}", 0, civil.minute)
            assertEquals(hour.hour, civil.hour)
            assertEquals(civil.hour == 0, hour.startsDay)
        }
        assertEquals(4, hours.count { it.startsDay })

        val cairo = ZoneId.of("Africa/Cairo")
        // 22 April 2026 00:00 UTC, five days.
        val days = hours(from = 1_776_816_000, days = 5, cairo).filter { it.startsDay }.map { CivilTime(it.instant, timeZone = cairo) }
        assertEquals(listOf(23, 24, 25, 26, 27), days.map { it.day })
        assertEquals("the 24th starts at 01:00", listOf(0, 1, 0, 0, 0), days.map { it.hour })
    }

    /** The day ticks stand where the core puts their instants among the sync's Helions, in order, and the design's four days hang at A. */
    @Test
    fun dayTicksArePlacedByTheCore() {
        val layer = EarthLayer.read(InstrumentReading.read(clock, at = a, focus = Level.helion), clock, utc)
        assertEquals(listOf("8", "9", "10", "11"), layer.sunTicks.mapNotNull { it.label })
        val fractions = layer.sunTicks.map { it.fraction }
        assertEquals(fractions.sorted(), fractions)
        assertTrue(fractions.all { it in 0.0..1.0 })
        val midnight = Instant.ofUnixSeconds(1_791_417_600L)!! // 8 Oct 00:00 UTC
        // The core's place of that midnight: the running Helion's place in the sync (frc_sync_t.helion) and how far through it the instant
        // is.
        val place = clock.sync(at = midnight).helion + clock.cycle(Sync.level, at = midnight).phase.value
        assertEquals(place / Sync.helions, layer.sunTicks.first { it.label == "8" }.fraction, 1e-6)
    }

    // The catalogue's edges

    /** At the closing instant nothing comes later: no countdown, no row of "next thresholds", no Sun quarter is listed without a value. */
    @Test
    fun theClosingInstantListsNothingThatDoesNotExist() {
        val last = clock.last
        for (focus in listOf(Level.helion, Level.alpha, Level.of(12)!!)) {
            val now = NowReading.read(clock, at = last, focus = focus)
            val live = now.live
            assertNotNull("the closing instant is inside the catalogue", live)
            assertTrue(live!!.countdowns.all { it.threshold.instant != null && it.span.isNotEmpty() })
            assertTrue(live.upcoming.all { it.threshold.instant != null && it.span.isNotEmpty() })
            val wave = WaveReading.read(clock, at = last, focus = focus, reach = 2, depth = 2)
            assertTrue(wave.live!!.upcoming.all { it.threshold.instant != null && it.span.isNotEmpty() })
            assertFalse("" in NowEarth.read(now, at = last, zone = utc).countdownTimes)
        }
    }

    /**
     * In the partial syncs at both ends the core has no sync reading: the readings say so with `null` (and NOW draws no Sun block, never
     * a quarter word of its own).
     */
    @Test
    fun partialSyncsHaveNoSunReading() {
        for (instant in listOf(clock.first.advanced(byMicroseconds = 86_400_000_000), clock.last.advanced(byMicroseconds = -86_400_000_000))) {
            val now = NowReading.read(clock, at = instant, focus = Level.helion)
            assertNull(now.live!!.sun)
            assertNull(WaveReading.read(clock, at = instant, focus = Level.helion, reach = 2, depth = 2).live!!.sun)
            assertNotNull(now.pentad)
        }
    }

    // Moving along a wave

    /**
     * The track is linear in POSITION, as the core's phase is, not in time: across an eclipse inside an Alpha or a Beta cycle the two used
     * to part by minutes; now they agree to the phase's own resolution.
     */
    @Test
    fun theTrackAgreesWithTheCoresPhase() {
        for (index in 0..8) {
            val level = Level.of(index)!!
            val cycle = clock.cycle(level, at = a)
            assertEquals("level $index", cycle.phase.value, WaveTrack.cycles(clock, level, from = cycle.start, to = a)!!, 1e-9)
        }
    }
}
