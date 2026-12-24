package org.fractonica.kit

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The Gregorian translation (Earth mode): fields and ISO text for a UTC offset, and the offset of a time zone taken per
 * instant.
 */
class CivilTimeTests {
    @Test
    fun vectorAInUTC() {
        // A: 2026-10-08T12:00:00Z, a Thursday.
        val civil = CivilTime(Vector.a)
        assertEquals(2026, civil.year)
        assertEquals(10, civil.month)
        assertEquals(8, civil.day)
        assertEquals(12, civil.hour)
        assertEquals(0, civil.minute)
        assertEquals(0, civil.second)
        assertEquals(0, civil.microsecond)
        assertEquals(3, civil.weekday) // 0 = Monday
        assertEquals(0, civil.utcOffsetSeconds)
        assertEquals("2026-10-08T12:00:00.000Z", civil.isoText)
        assertEquals(Vector.a, civil.instant)
        assertEquals("2000-01-01T00:00:00.000Z", CivilTime(Vector.b).isoText)
        assertEquals(5, CivilTime(Vector.b).weekday) // a Saturday
        assertEquals("2061-06-15T18:30:00.000Z", CivilTime(Vector.c).isoText)
    }

    @Test
    fun fixedOffset() {
        val civil = CivilTime(Vector.a, utcOffsetSeconds = 2 * 3600)
        assertEquals(14, civil.hour)
        assertEquals("2026-10-08T14:00:00.000+02:00", civil.isoText)
        assertEquals(Vector.a, civil.instant)
        val west = CivilTime(Vector.b, utcOffsetSeconds = -5 * 3600)
        assertEquals(1999, west.year)
        assertEquals(12, west.month)
        assertEquals(31, west.day)
        assertEquals(19, west.hour)
        assertEquals(4, west.weekday) // Friday
        assertEquals("1999-12-31T19:00:00.000-05:00", west.isoText)
    }

    @Test
    fun timeZoneOffsetIsTakenPerInstant() {
        // Berlin: UTC+2 on 8 October 2026 (summer time), UTC+1 on 1 January 2000.
        val berlin = ZoneId.of("Europe/Berlin")
        val summer = CivilTime(Vector.a, timeZone = berlin)
        assertEquals(7200, summer.utcOffsetSeconds)
        assertEquals(14, summer.hour)
        assertEquals(Vector.a, summer.instant)
        val winter = CivilTime(Vector.b, timeZone = berlin)
        assertEquals(3600, winter.utcOffsetSeconds)
        assertEquals(1, winter.hour)
        assertEquals("2000-01-01T01:00:00.000+01:00", winter.isoText)
        // The core's fields agree with java.time's own calendar.
        for (instant in listOf(Vector.a, Vector.b, Vector.c, Vector.anchorPlusOneSecond)) {
            val civil = CivilTime(instant, timeZone = berlin)
            val local = java.time.Instant.ofEpochMilli(instant.microseconds / 1000).atZone(berlin)
            assertEquals(local.toLocalDate(), LocalDate.of(civil.year, civil.month, civil.day))
            assertEquals(local.toLocalTime(), LocalTime.of(civil.hour, civil.minute, civil.second, civil.microsecond * 1000))
            assertEquals(local.dayOfWeek.ordinal, civil.weekday)
        }
    }

    @Test
    fun fieldsToInstant() {
        // The sync end of vector A, as SPEC prints it: 2026-10-11T01:33:59.745Z.
        val fields = CivilTime(year = 2026, month = 10, day = 11, hour = 1, minute = 33, second = 59, microsecond = 745_000)
        assertEquals("2026-10-11T01:33:59.745Z", fields.isoText)
        assertEquals(1_791_682_439_745, fields.instant?.let(::nearestMillisecond))
        // Fields may overflow: month 13 is next January, day 0 the day before the 1st.
        assertEquals(CivilTime(year = 2027, month = 1, day = 1).instant, CivilTime(year = 2026, month = 13, day = 1).instant)
        assertEquals(CivilTime(year = 2026, month = 2, day = 28).instant, CivilTime(year = 2026, month = 3, day = 0).instant)
        // But an overflowing field is not a date to write, and a year too far has no instant.
        assertNull(CivilTime(year = 2026, month = 13, day = 1).isoText)
        assertNull(CivilTime(year = 400_000, month = 1, day = 1).instant)
        assertEquals(Instant(0), CivilTime(year = 1970, month = 1, day = 1).instant)
    }

    @Test
    fun wallClockFieldsInATimeZone() {
        // Vector A is 14:00 in Paris (summer time, +2) and 12:00 in UTC.
        val paris = ZoneId.of("Europe/Paris")
        val utc = ZoneId.of("UTC")
        val a = Instant.ofUnixSeconds(1_791_460_800)!!
        assertEquals(a, CivilTime(year = 2026, month = 10, day = 8, hour = 14).instant(paris))
        assertEquals(a, CivilTime(year = 2026, month = 10, day = 8, hour = 12).instant(utc))
        // The offset already in the fields is ignored: the zone decides.
        assertEquals(a, CivilTime(year = 2026, month = 10, day = 8, hour = 14, utcOffsetSeconds = -3600).instant(paris))
        // Winter time (+1): the round trip holds on both sides of the change.
        for (seconds in listOf(1_791_460_800L, 1_798_761_600L, 1_774_000_000L)) {
            val instant = Instant.ofUnixSeconds(seconds)!!
            assertEquals(instant, CivilTime(instant, timeZone = paris).instant(paris))
        }
        assertNull(CivilTime(year = 400_000, month = 1, day = 1).instant(paris))
    }

    /**
     * The wall clock right beside a daylight-saving change, on both sides and at both changes of the year: the fields read as
     * UTC fall on the other side of the change from the answer, so the zone's offset must be asked again at the first guess
     * (the second look-up of [CivilTime.instant]).
     */
    @Test
    fun wallClockAcrossDaylightSavingChanges() {
        val paris = ZoneId.of("Europe/Paris")
        fun wall(month: Int, day: Int, hour: Int, minute: Int) =
            CivilTime(year = 2026, month = month, day = day, hour = hour, minute = minute).instant(paris)
        // Spring, 29 March 2026: at 01:00 UTC the clock jumps 02:00 -> 03:00.
        assertEquals(utc("2026-03-29T00:30:00Z"), wall(3, 29, 1, 30)) // winter time, +1
        assertEquals(utc("2026-03-29T01:30:00Z"), wall(3, 29, 3, 30)) // summer time, +2
        // Autumn, 25 October 2026: at 01:00 UTC the clock goes back 03:00 -> 02:00.
        assertEquals(utc("2026-10-24T23:30:00Z"), wall(10, 25, 1, 30)) // summer time, +2
        assertEquals(utc("2026-10-25T02:30:00Z"), wall(10, 25, 3, 30)) // winter time, +1
        // And back: each of those instants reads as the wall clock it came from.
        for ((month, day, hour) in listOf(Triple(3, 29, 1), Triple(3, 29, 3), Triple(10, 25, 1), Triple(10, 25, 3))) {
            val fields = CivilTime(wall(month, day, hour, 30)!!, timeZone = paris)
            assertEquals(listOf(month, day, hour, 30), listOf(fields.month, fields.day, fields.hour, fields.minute))
        }
    }

    /**
     * Fields the core's struct cannot hold are refused, never clamped into another value; overflow upwards within it stays
     * linear.
     */
    @Test
    fun fieldsOutsideTheStructAreRefused() {
        assertEquals(utc("2026-02-28T00:00:00Z"), CivilTime(year = 2026, month = 3, day = 0).instant)
        assertEquals(utc("2027-01-01T00:00:00Z"), CivilTime(year = 2026, month = 13, day = 1).instant)
        assertEquals(utc("2026-03-02T00:00:00Z"), CivilTime(year = 2026, month = 3, day = 1, hour = 24).instant)
        assertNull(CivilTime(year = 2026, month = 3, day = -1).instant)
        assertNull(CivilTime(year = 2026, month = 3, day = 1, hour = -1).instant)
        assertNull(CivilTime(year = 2026, month = 300, day = 1).instant)
        assertNull(CivilTime(year = 2026, month = 3, day = 1, minute = 256).instant)
        assertNull(CivilTime(year = 2026, month = 3, day = -1).isoText)
    }

    private fun utc(iso: String): Instant? = Instant.ofUnixSeconds(java.time.Instant.parse(iso).epochSecond)

    @Test
    fun julianRepair() {
        // SPEC §2.3: the reform. 1582-10-15 Gregorian is the day after 1582-10-04 Julian.
        val reform = Catalogue.gregorianReformUnixMilliseconds
        assertEquals(-12_219_292_800_000, reform)
        assertEquals("1582-10-15T00:00:00.000Z", CivilTime(Instant.ofUnixMilliseconds(reform)!!).isoText)
        val julianOct5 = CivilTime(year = 1582, month = 10, day = 5).instant!!
        // Fields "1582-10-05" read as a Julian date are the Gregorian 1582-10-15.
        assertEquals(reform, Catalogue.julianFieldsToUnixMilliseconds(julianOct5.microseconds / 1000))
    }
}
