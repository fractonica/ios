package org.fractonica.kit

import java.time.ZoneId

/**
 * The Gregorian translation of an instant at a fixed UTC offset (`frc_civil_t`): proleptic Gregorian, any year.
 *
 * **EARTH MODE ONLY.** Nothing of this type may reach the screen, an accessibility label or a notification in pure mode
 * (design/README.md, ruling 11).
 *
 * The zone is the device's (ruling 6). Its offset changes with the instant (daylight saving), so take it per instant: the
 * constructor with a zone asks `java.time` for the offset and the core for the fields.
 */
data class CivilTime(
    val year: Int,
    /** 1...12. */
    val month: Int,
    /** 1...31. */
    val day: Int,
    /** 0...23. */
    val hour: Int = 0,
    val minute: Int = 0,
    val second: Int = 0,
    val microsecond: Int = 0,
    /** The offset from UTC these fields are in, in seconds (0 = UTC). */
    val utcOffsetSeconds: Int = 0,
    /** 0 = Monday ... 6 = Sunday. Output only: [instant] ignores it. */
    val weekday: Int = 0,
) {
    private constructor(raw: IntArray, utcOffsetSeconds: Int) : this(
        year = raw[0], month = raw[1], day = raw[2], hour = raw[3], minute = raw[4], second = raw[5], microsecond = raw[7],
        utcOffsetSeconds = utcOffsetSeconds, weekday = raw[6],
    )

    /** The civil fields of [instant] at a fixed offset. */
    constructor(instant: Instant, utcOffsetSeconds: Int = 0) :
        this(Native.civilFromTime(instant.microseconds, utcOffsetSeconds), utcOffsetSeconds)

    /** The civil fields of [instant] in a time zone, at the offset in force at that instant. */
    constructor(instant: Instant, timeZone: ZoneId) : this(instant, timeZone.offset(instant))

    /**
     * The fields as the glue takes them. It refuses one that does not fit the core's struct (a month, day, hour, minute and second
     * of 0...255), so no field silently becomes another value.
     */
    private val raw: IntArray get() = intArrayOf(year, month, day, hour, minute, second, weekday, microsecond)

    /**
     * The instant these fields name at their offset. Fields may overflow upwards within what the core's struct holds (0...255: month
     * 13 is next January, hour 24 the next midnight, day 0 the day before the 1st). `null` for a negative field, a field above 255
     * or a year the core cannot hold.
     */
    val instant: Instant? get() = Instant.orNull(Native.timeFromCivil(raw, utcOffsetSeconds))

    /**
     * The instant these fields name as **wall-clock time in a time zone** (a typed Earth date, an Earth tumbler):
     * [utcOffsetSeconds] is ignored and the zone's offset is used instead. The offset in force depends on the instant that is being
     * looked for, so it is asked for twice: once at the fields read as UTC, once at the instant that first guess gives. A wall-clock
     * time that a daylight-saving change skips or repeats resolves to one of its neighbours. `null` for a year the core cannot
     * hold.
     */
    fun instant(timeZone: ZoneId): Instant? {
        val asUTC = copy(utcOffsetSeconds = 0).instant ?: return null
        val guess = copy(utcOffsetSeconds = timeZone.offset(asUTC)).instant ?: return null
        return copy(utcOffsetSeconds = timeZone.offset(guess)).instant
    }

    /**
     * ISO 8601 with milliseconds: `"2026-10-08T12:00:00.000Z"`, or `"…+02:00"` for a non-zero offset. `null` unless the fields are a
     * date and a time of day.
     */
    val isoText: String? get() = attempt { Native.formatCivil(raw, utcOffsetSeconds) }

    /**
     * Whether the fields name a real moment: `false` for a day the calendar does not have (`31 FEB`, 2026-02-29), a time of day that
     * does not exist (hour 24, second 60), a year outside ±290 000, or a field the core's struct cannot hold. The weekday is not
     * read.
     */
    val isValid: Boolean get() = Native.civilValid(raw)

    /**
     * The fields in one of the Earth forms: `DateTime` is `"THU 8 OCT 2026 · 12:00:00"`, `DayMonthTime` `"9 OCT 01:34"`. The fields are
     * said as they are, nothing is rounded; the weekday is computed from the date; a year outside 1...9999 has four digits at least
     * and a sign unless it is 0 (`"−0044"`, U+2212; `IsoDate` alone writes ISO 8601's hyphen-minus). `Offset` writes
     * [utcOffsetSeconds].
     *
     * `null` unless the fields name a real moment ([isValid]), and for `Offset` an offset of a day or more either way.
     */
    fun text(form: CivilForm): String? = attempt { Native.formatCivilText(raw, utcOffsetSeconds, form.ordinal) }

    companion object {
        /**
         * Reads an Earth date and time typed by a person, or written by the core: `"2026-10-08"`, `"2026-10-08 12:00"`,
         * `"2026-10-08T14:00:00+02:00"`, `"8 OCT 2026"`, `"THU 8 OCT 2026 · 12:00:00"`, with an optional zone after a time (`Z`, `UTC`,
         * `GMT`, `+02:00`, `+0200`, `+02`, `UTC+3`). Without a time: midnight.
         * @throws FractonicaException.Unparsable for text of another shape (a zone's name, a date without a year, a weekday that is
         *   not the date's).
         * @throws FractonicaException.OutOfRange for well-formed text that names no real moment (`31 FEB 2026`, hour 24).
         */
        fun parse(text: String): ParsedCivilTime {
            val raw = Native.parseCivil(text.encodeToByteArray())
            return ParsedCivilTime(CivilTime(raw, utcOffsetSeconds = raw[8]), namesOffset = raw[9] != 0)
        }

        /**
         * An offset from UTC alone: `"UTC+3"`, `"UTC−2:30"`, and `"UTC"` for zero (and for an offset under a minute). Cut toward zero to
         * whole minutes; at most `"UTC+23:59"`. `null` for an offset of a day or more either way, which the core refuses.
         */
        fun offsetText(seconds: Int): String? = attempt { Native.formatCivilText(null, seconds, CivilForm.Offset.ordinal) }
    }
}

/**
 * An Earth date read from a text. [time] has the offset the text names (0 when it names none). Without one the fields are a wall
 * clock: take their instant with [CivilTime.instant] of a zone.
 */
data class ParsedCivilTime(val time: CivilTime, val namesOffset: Boolean)

/** The forms of an Earth text (`frc_civil_form_t`), at vector A in UTC. EARTH MODE ONLY. */
enum class CivilForm {
    /** `THU 8 OCT 2026 · 12:00:00`: the date line. */
    DateTime,

    /** `THU 8 OCT 2026` */
    Date,

    /** `12:00:00`: a moment of the day shown. */
    Time,

    /** `12:00`: the bezel's `END 12:56`. */
    Minute,

    /** `8 OCT` */
    DayMonth,

    /** `9 OCT 01:34`: another day, to the minute. */
    DayMonthTime,

    /** `JAN 2028` */
    MonthYear,

    /** `UTC+3`, `UTC−2:30`, `UTC`: the offset alone ([CivilTime.offsetText]). */
    Offset,

    /** `3 FEB 2028`: a moment far away. */
    DayMonthYear,

    /** `9 OCT 01:34:05` */
    DayMonthSeconds,

    /** `2026-10-08` */
    IsoDate,

    /** `THU` */
    Weekday,

    /** `OCT` */
    Month,

    /** `2026` */
    Year,
}

/** The zone's offset from UTC at [instant], in seconds. */
private fun ZoneId.offset(instant: Instant): Int = rules.getOffset(
    java.time.Instant.ofEpochSecond(Math.floorDiv(instant.microseconds, 1_000_000L)),
).totalSeconds
