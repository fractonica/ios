package org.fractonica.kit

/**
 * The eclipse catalogue of one Saros series: the time base of the clock (SPEC §2.2, §14). Wraps `frc_catalogue_t`.
 *
 * **Everything that is read at an instant is a method of a catalogue**; the type it gives says what it means:
 *
 *     val clock = Catalogue.saros141
 *     val helion = clock.cycle(Level.helion, at = Instant.now)
 *     val pair = clock.odometer(Level.helion, at = Instant.now)
 *     val date = clock.date(at = Instant.now)
 *
 * The clock is defined on [first] ... [last] only. Outside it every reading throws [FractonicaException.OutOfRange]; nothing
 * is extrapolated.
 */
class Catalogue private constructor(
    /** The address of the descriptor the core functions take. Immutable, and there for the life of the process. */
    private val raw: Long,
) {
    /** The Saros series number (141), 0 if unnamed. */
    val series: Int

    /** Number of eclipses in the table. */
    val eclipseCount: Int

    /** Ordinal of the eclipse the solar sync is counted from (20 for Saros 141). */
    val anchorOrdinal: Int

    /** First instant of the clock's domain. */
    val first: Instant

    /** The closing instant (it belongs to the last cycle, sync and Pentad). */
    val last: Instant

    init {
        val facts = Native.catalogueFacts(raw)
        series = facts[0].toInt()
        eclipseCount = facts[1].toInt()
        anchorOrdinal = facts[2].toInt()
        first = Instant(facts[3])
        last = Instant(facts[4])
    }

    /**
     * A catalogue for another series; the core validates the table and chooses the solar-sync anchor by SPEC §7.2. Its table
     * is never freed: a catalogue is made once, if at all.
     * @param series the Saros series number, 0 if unnamed.
     * @param eclipseUnixMilliseconds the greatest-eclipse instants in Unix **milliseconds** (the published precision),
     *   strictly increasing, at least two.
     * @throws FractonicaException.InvalidArgument for a table the core refuses.
     */
    constructor(series: Int, eclipseUnixMilliseconds: LongArray) : this(Native.catalogueInit(eclipseUnixMilliseconds, series))

    /** The domain of the clock, `first..last`. */
    val range: ClosedRange<Instant> get() = first..last

    /** Whether the clock is defined at [instant]. */
    operator fun contains(instant: Instant): Boolean = Native.catalogueContains(raw, instant.microseconds)

    /**
     * [instant] if the clock is defined there, otherwise the nearer end of the catalogue: "time travel clamps to the
     * catalogue" (ruling 7).
     */
    fun clamped(instant: Instant): Instant = instant.coerceIn(first, last)

    /** Instant of eclipse [ordinal] (0-based); `null` beyond the table. */
    fun eclipse(ordinal: Int): Instant? = Instant.orNull(Native.catalogueInstant(raw, ordinal))

    // Position

    /** The position of an instant. The closing instant reads as one microsecond before it. */
    fun position(at: Instant): Position = Position(Native.positionAt(raw, at.microseconds))

    /**
     * The instant of the rational position [atPosition] / [over] Saros units: the first microsecond at or after it. `null`
     * beyond the catalogue or for a zero denominator.
     */
    fun instant(atPosition: Long, over: Long): Instant? = Instant.orNull(Native.timeAtPosition(raw, atPosition, over))

    // Cycles

    /**
     * The cycle of [level] running at an instant.
     * @throws FractonicaException.InvalidArgument for a level above [Level.clockMax].
     */
    fun cycle(level: Level, at: Instant): Cycle = Cycle(Native.cycleAt(raw, at.microseconds, level.index))

    /**
     * The cycle with global index [index]; its phase is zero and its quarter `Peak`.
     * @throws FractonicaException.OutOfRange when `index >= cycleCount(level)`.
     */
    fun cycle(level: Level, index: Long): Cycle = Cycle(Native.cycleByIndex(raw, level.index, index))

    /**
     * Number of cycles of [level] in the catalogue, the last partial one included; 0 for a level the clock does not read. For
     * Alpha on Saros 141 this is 18: the catalogue is α#1 – α#18.
     */
    fun cycleCount(level: Level): Long = Native.cycleCount(raw, level.index)

    /** The five quarter points of a cycle. */
    fun points(of: Cycle): CyclePoints = points(of.level, of.index)

    /** The five quarter points of cycle [index] of [level]. */
    fun points(level: Level, index: Long): CyclePoints = CyclePoints(Native.cyclePoints(raw, level.index, index))

    /**
     * The first quarter boundary of [level] strictly after an instant. Schedule the next redraw of a threshold mark at its
     * instant; the reading taken there already shows the new quarter.
     */
    fun nextThreshold(level: Level, after: Instant): Threshold =
        Native.nextThreshold(raw, after.microseconds, level.index).let { Threshold(it[0], it[1]) }

    /**
     * The instant at which cycle [index] of [level] reaches a phase: the first microsecond at or after it, the phase being
     * linear in position as [Cycle.phase] is. Phase zero is the cycle's start, [Fraction.quarter] its Peak, [Fraction.half] its
     * Node: the inverse of the phase, for a scrub. `null` for a level the clock does not read, an index beyond the catalogue, or
     * a phase of the last (clipped) cycle after the closing instant.
     */
    fun instant(level: Level, index: Long, atPhase: Fraction): Instant? =
        Instant.orNull(Native.timeAtPhase(raw, level.index, index, atPhase.raw))

    /** The parent cycle (one level coarser); `null` for an Alpha. */
    fun parent(of: Cycle): Cycle? {
        val level = of.level.parent ?: return null
        return cycle(level, of.parentIndex ?: return null)
    }

    /**
     * The child cycles (one level finer), in order: [Level.factor] of them, fewer when the catalogue ends inside this cycle.
     * Empty for a cycle of the deepest clock level.
     */
    fun children(of: Cycle): List<Cycle> {
        val level = of.level.child?.takeIf { it.isClockLevel } ?: return emptyList()
        val first = of.firstChildIndex ?: return emptyList()
        val past = minOf(first.toULong() + of.level.factor.toULong(), cycleCount(level).toULong())
        return (first.toULong() until past).map { cycle(level, it.toLong()) }
    }

    // Glyphs and odometers

    /** The glyph of [level] at an instant, ascending family. It equals the first digit of [odometer]. */
    fun glyph(level: Level, at: Instant, strokes: Int = 2): Glyph =
        Glyph(Native.glyphAt(raw, at.microseconds, level.index, strokes))

    /**
     * The odometer of [level] at an instant.
     * @param strokes strokes per glyph, 1...5 (the reference reading uses 2).
     * @param digits number of glyphs, 1...4 (the reference reading uses 2).
     * @throws FractonicaException.InvalidArgument for a bad stroke or digit count or a level above [Level.clockMax] (checked
     *   before the instant).
     */
    fun odometer(level: Level, at: Instant, strokes: Int = 2, digits: Int = 2): Odometer =
        Odometer(Native.odometerAt(raw, at.microseconds, level.index, strokes, digits))

    // The solar sync and its Pentads

    /**
     * The solar sync running at an instant.
     * @throws FractonicaException.OutOfRange outside the catalogue **and inside its first and last partial sync** ([pentad]
     *   still answers there).
     */
    fun sync(at: Instant): Sync = Sync(Native.syncAt(raw, at.microseconds))

    /**
     * Sync number [number].
     * @throws FractonicaException.OutOfRange if it is not whole in the catalogue.
     */
    fun sync(number: Int): Sync = Sync(Native.syncByNumber(raw, number))

    /** The sync's phase as an odometer (SPEC §7.3). The reference display is 3 glyphs of 2 strokes; the alternative 2 of 3. */
    fun syncOdometer(at: Instant, strokes: Int = 2, digits: Int = 3): Odometer =
        Odometer(Native.syncOdometer(raw, at.microseconds, strokes, digits))

    /**
     * The instant at which sync number [sync] reaches a phase: the first microsecond at or after it (a sync's phase is linear
     * in time). Phase zero is the sync's start, [Fraction.quarter] the end of its first quarter, [Fraction.half] its Node. A
     * place on the Sun's ring as an instant. `null` for a sync that is not whole in the catalogue.
     */
    fun instant(sync: Int, atPhase: Fraction): Instant? = Instant.orNull(Native.timeAtSyncPhase(raw, sync, atPhase.raw))

    /** The Pentad running at an instant. Defined in the partial syncs at the catalogue's edges too. */
    fun pentad(at: Instant): Pentad = Pentad(Native.pentadAt(raw, at.microseconds))

    /**
     * Pentad [index] (0...3) of sync [sync]; its [Pentad.helion] is 0.
     * @throws FractonicaException.OutOfRange when wholly outside the catalogue.
     * @throws FractonicaException.InvalidArgument for an index above 3.
     */
    fun pentad(sync: Int, index: Int): Pentad = Pentad(Native.pentadByNumber(raw, sync, index))

    /** The Octant running at an instant. The closing instant of the catalogue is read one microsecond early. */
    fun octant(at: Instant): Octant = Octant(Native.octantAt(raw, at.microseconds))

    /**
     * Octant [index]: its value is 0 and its slip the slip at its start.
     * @throws FractonicaException.OutOfRange when it does not begin inside the catalogue.
     */
    fun octant(index: Int): Octant = Octant(Native.octantByIndex(raw, index))

    // Dates and spans

    /** The date at an instant. */
    fun date(at: Instant): FractonicaDate = FractonicaDate(Native.dateAt(raw, at.microseconds))

    /**
     * The first microsecond of the Blink a date names: the inverse of [date] down to the Blink.
     * @throws FractonicaException.InvalidArgument for a field outside its fixed range.
     * @throws FractonicaException.OutOfRange for a well-formed date that is not in the catalogue.
     */
    fun instant(of: FractonicaDate): Instant = Instant(Native.dateToTime(raw, of.raw))

    /**
     * The instant reached by moving [from] a whole number of cycles of [byStepping] while keeping every finer term of the
     * stamp as it is: stepping the Helion of `ε#7 34η 29ι 8λ 8ν` by +1 gives `ε#7 35η 29ι 8λ 8ν`, and stepping it from `77η`
     * rolls into the next Nuclide.
     *
     * No arithmetic happens here. The neighbouring cycle is found by its global index, its date is read at its start, the finer
     * fields are copied over from the date at [from], and the core turns the result back into an instant (the first microsecond
     * of that Blink).
     * @throws FractonicaException.OutOfRange when the step leaves the catalogue (clamp with [clamped] or keep the old instant).
     */
    fun instant(byStepping: Unit, by: Int, from: Instant): Instant {
        val here = cycle(byStepping.level, from).index
        // An index of a unit is far below 2^63, so the sum neither wraps nor passes for a real one when negative.
        val target = here + by
        if (target < 0) throw FractonicaException.OutOfRange()
        val current = date(from)
        val stepped = date(cycle(byStepping.level, target).start)
        return instant(generateSequence(byStepping.finer) { it.finer }.fold(stepped) { date, unit -> date.with(unit, current[unit]) })
    }

    /**
     * The span between two instants, negative when [to] is earlier. Between two boundaries the core returned (cycle starts,
     * thresholds, syncs, Pentads, dates) it is the exact count of units: a Preon's start to its end is `1ι`.
     */
    fun span(from: Instant, to: Instant): Span = Span(Native.spanBetween(raw, from.microseconds, to.microseconds))

    /**
     * When a countdown's text next changes: the first instant after [from] at which `span(now, to).text(maxParts)` differs from
     * its text at [from]; [to] at the latest. Sleep until it, then write the countdown again. `null` when [from] is not before
     * [to], or either is outside the catalogue.
     */
    fun spanNextChange(from: Instant, to: Instant, maxParts: Int? = null): Instant? =
        Instant.orNull(Native.spanNextChange(raw, from.microseconds, to.microseconds, maxParts ?: 0))

    /**
     * The same for a span that GROWS: the first instant after [at] at which `span(since, now).text(maxParts)` differs from its
     * text at [at]. It schedules an elapsed time, and a signed span to a boundary once the boundary has passed (the span then has
     * the same length, with a minus). At [since] the text is `"0ν"` and the answer is one microsecond later (`"<0.001ν"`).
     *
     * A signed display uses [spanNextChange] before its boundary and this from the boundary on. `null` when [at] is before
     * [since], when the text does not change again before the catalogue ends, or either is outside the catalogue.
     */
    fun spanNextChangeSince(since: Instant, at: Instant, maxParts: Int? = null): Instant? =
        Instant.orNull(Native.spanNextChangeSince(raw, since.microseconds, at.microseconds, maxParts ?: 0))

    // The ladder's scale

    /** The Saros interval that holds an instant; the closing instant belongs to the last interval. */
    fun interval(at: Instant): SarosInterval = SarosInterval(Native.intervalAt(raw, at.microseconds))

    /** The series' mean interval, not reduced to lowest terms (Saros 141: 39 259 007 522 784 / 69 ms). */
    val meanInterval: SarosInterval get() = SarosInterval(Native.intervalMean(raw))

    companion object {
        /** Solar Saros 141: 70 eclipses, the series every client runs on (design/README.md, ruling 8). */
        val saros141 = Catalogue(Native.catalogueSaros141())

        /**
         * SPEC §2.3, for building a table only: reinterpret the proleptic Gregorian fields of a Unix-millisecond value as a
         * Julian-calendar date. Apply it to values before [gregorianReformUnixMilliseconds] from a source that lists Julian dates.
         */
        fun julianFieldsToUnixMilliseconds(unixMilliseconds: Long): Long = Native.julianFieldsToUnixMs(unixMilliseconds)

        /** 1582-10-15T00:00:00Z in Unix milliseconds (`FRC_GREGORIAN_REFORM_MS`). */
        const val gregorianReformUnixMilliseconds = -12_219_292_800_000L
    }
}
