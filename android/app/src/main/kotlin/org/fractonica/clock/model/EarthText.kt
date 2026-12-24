package org.fractonica.clock.model

import org.fractonica.kit.CivilForm
import org.fractonica.kit.CivilTime
import org.fractonica.kit.Fractonica
import org.fractonica.kit.Instant
import org.fractonica.kit.attempt
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/**
 * Earth mode's texts (DESIGN.md §9): which of the core's Earth forms each line uses, at which instant, and the zone's abbreviation
 * the core cannot know (fractonica.h, "EARTH WORDING"; design/README.md ruling 6).
 *
 * EARTH MODE ONLY: nothing here may be called in pure mode. Every word and number is the core's (`CivilTime.text`,
 * `Fractonica.duration`, `CivilTime.parse`); this file chooses the form (the header's table maps each line of this app to one), the
 * instant (the moment shown cut to its second, a threshold rounded to its nearest), and appends the platform's zone abbreviation
 * after the date line. Calendar arithmetic the core does not have yet stays in [ShimCoreGaps] (`civilHours`, `step`).
 */
object EarthText {
    /**
     * `THU 8 OCT 2026 · 12:00:00 UTC`: the line under the reading ([CivilForm.DateTime], then the zone's abbreviation: the one place
     * it is shown).
     */
    fun dateLine(instant: Instant, zone: ZoneId): String =
        "${momentFields(instant, zone).text(CivilForm.DateTime).orEmpty()} ${zoneAbbreviation(zone, at = instant)}"

    /** `THU 8 OCT 2026`: the day a journal entry was written ([CivilForm.Date]). */
    fun day(instant: Instant, zone: ZoneId): String = momentFields(instant, zone).text(CivilForm.Date).orEmpty()

    /**
     * `12:00`: the minute a journal entry was written, as a wall clock showed it ([CivilForm.Minute] of the moment, never rounded
     * up).
     */
    fun minute(instant: Instant, zone: ZoneId): String = momentFields(instant, zone).text(CivilForm.Minute).orEmpty()

    /** `12:56` or `12:56:12`: the clock time of a threshold ([CivilForm.Minute], [CivilForm.Time]). */
    fun clock(instant: Instant, zone: ZoneId, seconds: Boolean): String =
        thresholdFields(instant, zone).text(if (seconds) CivilForm.Time else CivilForm.Minute).orEmpty()

    /** `9 OCT 01:34` or `9 OCT 01:34:05`: a moment on another day ([CivilForm.DayMonthTime], [CivilForm.DayMonthSeconds]). */
    fun dayClock(instant: Instant, zone: ZoneId, seconds: Boolean): String =
        thresholdFields(instant, zone).text(if (seconds) CivilForm.DayMonthSeconds else CivilForm.DayMonthTime).orEmpty()

    /**
     * When a threshold falls, as short as the distance from [from] (now) allows, so that a time of day is never shown without its
     * day when the day is another one: the clock time on the same civil day (`12:56:12`, or `12:56` without [seconds]), day and time
     * within 300 days (`9 OCT 01:34`), else the date (`3 FEB 2028`). Used by every screen for a threshold (the NOW countdowns, the
     * lens, the wave), so one threshold reads the same everywhere.
     */
    fun `when`(instant: Instant, from: Instant, zone: ZoneId, seconds: Boolean = true): String {
        val civil = thresholdFields(instant, zone)
        val form = when {
            isSameDay(civil, momentFields(from, zone)) -> if (seconds) CivilForm.Time else CivilForm.Minute
            isWithin300Days(instant, of = from) -> CivilForm.DayMonthTime
            else -> CivilForm.DayMonthYear
        }
        return civil.text(form).orEmpty()
    }

    /**
     * `56 min 12 s`, `5 h 3 min`, `4 d 2 h`, `41 s`, `9.27 s`: the time to a threshold, in two parts, worded by the core
     * (`frc_format_duration`, which rounds once and then words: `1 min`, never `60 s`).
     *
     * Under ten seconds it is the exact interval, to the hundredth. From ten seconds up it is the whole seconds between the two clock
     * readings as they are shown (the moment [from] cut to its second, the threshold [to] to its nearest second), so `12:00:00` and
     * `5 min 41 s` add up to the `12:05:41` printed beside them, and the text changes exactly when the clock's second does.
     */
    fun duration(from: Instant, to: Instant): String {
        val exact = abs(to.microseconds(since = from))
        if (exact < 9_995_000) return Fractonica.duration(microseconds = exact)
        // At least ten: the two readings can be a second short of the exact value just above it (9.996 s from 12:00:00.000 ends at
        // 12:00:09).
        val shownEnd = wholeSecond(to.advanced(byMicroseconds = 500_000))
        return Fractonica.duration(microseconds = abs(shownEnd - wholeSecond(from)).coerceAtLeast(10) * 1_000_000)
    }

    /**
     * The first instant after [after] at which an Earth text on screen can change: the next whole second of the clock (every zone is
     * a whole number of seconds from UTC, so the seconds of all zones turn together). What the scheduler adds in Earth mode, so the
     * seconds of the date line and the tumblers turn on time (hard rule 4).
     */
    fun nextEarthSecond(after: Instant): Instant = Instant((wholeSecond(after) + 1) * 1_000_000)

    /**
     * Reads a typed Earth date (`frc_parse_civil`): `2026-10-08`, `2026-10-08 12:00`, `2026-10-08T14:00:00+02:00`,
     * `8 OCT 2026 12:00:00`, `THU 8 OCT 2026 · 12:00:00`. A time without a zone is the wall clock of [zone]. `null` for anything else,
     * and for a day or time that does not exist (`31 FEB`).
     */
    fun instant(parsing: String, zone: ZoneId): Instant? {
        val parsed = attempt { CivilTime.parse(parsing) } ?: return null
        return if (parsed.namesOffset) parsed.time.instant else parsed.time.instant(zone)
    }

    // The Earth tumblers of the WAVE screen

    /**
     * The Earth date-time split into the pieces of the tumbler row: `THU` · `8` `OCT` `2026` · `12` `00` `00` · `UTC`. The words are
     * the core's ([CivilForm.Weekday], [CivilForm.Month], [CivilForm.Year]); the day, hours, minutes and seconds are plain numbers
     * (fractonica.h, the table under `frc_format_civil_text`), the clock's two digits wide.
     */
    data class EarthFields(
        val weekday: String,
        val day: String,
        val month: String,
        val year: String,
        val hour: String,
        val minute: String,
        val second: String,
        /** The zone's abbreviation at that instant. */
        val zone: String,
    ) {
        operator fun get(field: EarthField): String = when (field) {
            EarthField.Day -> day
            EarthField.Month -> month
            EarthField.Year -> year
            EarthField.Hour -> hour
            EarthField.Minute -> minute
            EarthField.Second -> second
        }
    }

    /** The fields of [dateLine], one by one. */
    fun earthFields(instant: Instant, zone: ZoneId): EarthFields {
        val civil = momentFields(instant, zone)
        fun twoDigits(value: Int) = value.toString().padStart(2, '0')
        return EarthFields(
            weekday = civil.text(CivilForm.Weekday).orEmpty(),
            day = civil.day.toString(),
            month = civil.text(CivilForm.Month).orEmpty(),
            year = civil.text(CivilForm.Year).orEmpty(),
            hour = twoDigits(civil.hour),
            minute = twoDigits(civil.minute),
            second = twoDigits(civil.second),
            zone = zoneAbbreviation(zone, at = instant),
        )
    }

    // Pieces

    /**
     * The zone's abbreviation at an instant (the platform's: the core cannot know one); the fixed zero zone is written UTC. Where the
     * platform has no letters for a zone it writes `GMT+02:00`: here `GMT+2`, as the iPhone does.
     */
    private fun zoneAbbreviation(zone: ZoneId, at: Instant): String {
        if (zone.normalized() == ZoneOffset.UTC) return "UTC"
        val moment = java.time.Instant.ofEpochSecond(wholeSecond(at))
        val summer = zone.rules.isDaylightSavings(moment)
        val name = TimeZone.getTimeZone(zone).getDisplayName(summer, TimeZone.SHORT, Locale.getDefault())
        return if (name.none { it.isDigit() }) name else shortOffset.format(moment.atZone(zone))
    }

    /** `GMT+2`, `GMT-3:30`. */
    private val shortOffset = DateTimeFormatter.ofPattern("O", Locale.ROOT)

    /**
     * The civil fields of THE MOMENT SHOWN, cut to the second as a wall clock shows it: never ahead of the device's own clock
     * (23:59:59.6 is still the day before). The fields are the core's; its text forms show seconds and never round.
     */
    private fun momentFields(instant: Instant, zone: ZoneId) = CivilTime(instant, timeZone = zone)

    /**
     * The civil fields of A THRESHOLD, to its nearest second: the core returns the first microsecond at or after an exact boundary,
     * which is rarely on a whole second (the Helion's Node at A falls at 10:24:37.6 and is said `10:24:38`, as the design prints it).
     * [duration] counts to the same second.
     */
    private fun thresholdFields(instant: Instant, zone: ZoneId) = CivilTime(instant.advanced(byMicroseconds = 500_000), timeZone = zone)

    private fun isSameDay(one: CivilTime, other: CivilTime) =
        one.year == other.year && one.month == other.month && one.day == other.day

    private fun isWithin300Days(instant: Instant, of: Instant) = abs(instant.microseconds(since = of)) / 86_400_000_000 < 300

    /** The Unix second an instant is in (floored, also before 1970). */
    private fun wholeSecond(instant: Instant): Long = Math.floorDiv(instant.microseconds, 1_000_000L)
}
