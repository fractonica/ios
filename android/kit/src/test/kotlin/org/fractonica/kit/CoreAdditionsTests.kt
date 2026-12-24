package org.fractonica.kit

import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The functions the core gained for its clients (the iOS shim's requests among them): one test each, held against the
 * examples fractonica.h gives and against vector A. The expected texts are typed in literally.
 */
class CoreAdditionsTests {
    private val g = "\u202F" // the core's digit-group space

    // Pure wording

    @Test
    fun lightWord() {
        // frc_format_light_word: the one definition of the word light-spans append.
        assertEquals("light", Fractonica.lightWord)
        for (level in listOf(Level.helion, Level.blink, Level.of(29)!!, Level.of(62)!!)) {
            for (medium in Medium.entries) {
                assertEquals(level.lightSpanText(medium, withWord = false) + " " + Fractonica.lightWord, level.lightSpanText(medium))
            }
        }
    }

    @Test
    fun levelKindText() {
        // frc_format_level_kind: design ruling 4's words.
        assertEquals(listOf("major", "unit", "between", "sub-Blink"), LevelKind.entries.map { it.text })
        assertEquals("unit", Level.helion.kind.text)
        assertEquals("between", Level.of(5)!!.kind.text)
        assertEquals("sub-Blink", Level.of(13)!!.kind.text)
    }

    @Test
    fun signedCount() {
        // frc_format_count_signed
        assertEquals("4${g}820", Fractonica.countSigned(4820))
        assertEquals("−3", Fractonica.countSigned(-3))
        assertEquals("0", Fractonica.countSigned(0))
        assertEquals("−9${g}223${g}372${g}036${g}854${g}775${g}808", Fractonica.countSigned(Long.MIN_VALUE))
        assertEquals(40, Fractonica.countSigned(Long.MIN_VALUE).encodeToByteArray().size)
    }

    @Test
    fun cyclePlace() {
        // frc_format_cycle_place: counted from one. At A θ is 8 of 9, the
        // Helion 1 of 11 in its ζ, the Alpha 6 of the catalogue's 18.
        assertEquals("8 of 9", clock.cycle(Level.of(7)!!, at = Vector.a).placeText)
        assertEquals("1 of 11", clock.cycle(Level.helion, at = Vector.a).placeText)
        assertEquals("6 of 18", clock.cycle(Level.alpha, at = Vector.a).placeText)
    }

    @Test
    fun levelChildren() {
        // frc_format_level_children: counted in levels.
        assertEquals("9 θ", Level.helion.childrenText)
        assertEquals("5 β", Level.alpha.childrenText)
        assertEquals("11 η1", Level.of(29)!!.childrenText)
        assertNull(Level.of(62)!!.childrenText)
    }

    @Test
    fun levelInParent() {
        // frc_format_level_in_parent
        assertEquals("11 in ζ", Level.helion.inParentText)
        assertEquals("5 in α", Level.beta.inParentText)
        assertNull(Level.alpha.inParentText)
    }

    @Test
    fun unitInParent() {
        // frc_format_unit_in_parent: the parent UNIT, not the parent level.
        assertEquals("77 in ε", Unit.Helion.inParentText)
        assertEquals("65 in λ", Unit.Blink.inParentText)
        assertEquals("13 in δ", Unit.Nuclide.inParentText)
        assertEquals("5 in β", Unit.Gamma.inParentText)
        assertEquals("5 in α", Unit.Beta.inParentText)
        assertNull(Unit.Alpha.inParentText)
    }

    @Test
    fun prefixFactors() {
        // frc_format_prefix_factors: every level in full.
        assertEquals("125${g}125 = 5 · 5 · 5 · 13 · 7 · 11", Level.helion.prefixFactorsText)
        assertEquals("5 = 5", Level.beta.prefixFactorsText)
        assertEquals("1", Level.alpha.prefixFactorsText)
        assertEquals(428, Level.of(62)!!.prefixFactorsText.encodeToByteArray().size)
    }

    // Notation

    @Test
    fun dateTerms() {
        // frc_format_date_term: the terms joined by spaces are the stamp.
        val date = clock.date(at = Vector.a)
        assertEquals(listOf("α#6", "β#4", "γ#4", "δ#2", "ε#7", "34η", "29ι", "8λ", "8ν"), date.terms)
        assertEquals("34η", date.term(Unit.Helion))
        assertEquals(date.stamp, date.terms.joinToString(" "))
    }

    @Test
    fun signedSpan() {
        // frc_format_span_signed: the Helion's thresholds around A.
        val helion = clock.cycle(Level.helion, at = Vector.a)
        val points = clock.points(of = helion)
        assertEquals("+6ι 16λ", clock.span(from = Vector.a, to = points.end!!).signedText())
        assertEquals("−20ι 8λ", clock.span(from = Vector.a, to = points.peak!!).signedText())
        assertEquals("0ν", Span.zero.signedText())
        // A non-zero span below a thousandth of a Blink: no sign, never "0ν".
        val tiny = Span(isNegative = true, blinks = 0, fraction = Fraction(raw = 1))
        assertEquals("<0.001ν", tiny.signedText())
        assertEquals("<0.001ν", tiny.text())
    }

    @Test
    fun spanInUnit() {
        // frc_format_span_in_unit: cut toward zero. The Sun's drift at A,
        // −48 469.99 s, is 2 398.4 Flavons of 20.21 s: "−2 398λ". (The
        // design's "−6 236λ" is the same drift in the Flavons of SPEC 2.x.)
        val sync = clock.sync(at = Vector.a)
        assertEquals("−2${g}398λ", clock.span(from = sync.nominal, to = sync.start).text(Unit.Flavon))
        // Just under one Flavon of 65 Blinks is none, and never "−0λ".
        assertEquals("0λ", Span(blinks = 64, fraction = Fraction.half).text(Unit.Flavon))
        assertEquals("0λ", Span(isNegative = true, blinks = 64).text(Unit.Flavon))
        assertEquals("1λ", Span(blinks = 65).text(Unit.Flavon))
        assertEquals("1η", Span(blinks = 58_500).text(Unit.Helion))
    }

    @Test
    fun spanNextChange() {
        // frc_span_next_change: the countdown to the Helion's end at A.
        val end = clock.cycle(Level.helion, at = Vector.a).end
        val next = clock.spanNextChange(from = Vector.a, to = end)!!
        assertTrue(next > Vector.a)
        assertTrue(next <= end)
        val before = next.advanced(byMicroseconds = -1)
        assertEquals(clock.span(from = Vector.a, to = end).text(), clock.span(from = before, to = end).text())
        assertNotEquals(clock.span(from = Vector.a, to = end).text(), clock.span(from = next, to = end).text())
        assertNull(clock.spanNextChange(from = end, to = end))
        assertNull(clock.spanNextChange(from = end, to = Vector.a))
    }

    @Test
    fun spanNextChangeSince() {
        // frc_span_next_change_since: the time elapsed since the Helion's
        // start at A, which grows; and a signed span past its boundary.
        val start = clock.cycle(Level.helion, at = Vector.a).start
        val next = clock.spanNextChangeSince(since = start, at = Vector.a)!!
        assertTrue(next > Vector.a)
        val text = clock.span(from = start, to = Vector.a).text()
        assertEquals(text, clock.span(from = start, to = next.advanced(byMicroseconds = -1)).text())
        assertNotEquals(text, clock.span(from = start, to = next).text())
        // The signed span to the start, read after it, changes at the same instants.
        val signed = clock.span(from = Vector.a, to = start).signedText()
        assertEquals(signed, clock.span(from = next.advanced(byMicroseconds = -1), to = start).signedText())
        assertNotEquals(signed, clock.span(from = next, to = start).signedText())
        // At the origin "0ν", then "<0.001ν" from the next microsecond.
        assertEquals(start.advanced(byMicroseconds = 1), clock.spanNextChangeSince(since = start, at = start))
        assertEquals("0ν", clock.span(from = start, to = start).text())
        assertEquals("<0.001ν", clock.span(from = start, to = start.advanced(byMicroseconds = 1)).text())
        // Before the origin it is the countdown's function that answers.
        assertNull(clock.spanNextChangeSince(since = Vector.a, at = start))
        assertNull(clock.spanNextChangeSince(since = start, at = clock.last))
        // From a few Blinks after an origin, with its decimal, every wake is
        // a change and no change comes between two wakes.
        var now = start.advanced(byMicroseconds = 1)
        val texts = mutableListOf<String>()
        while (texts.size < 40) {
            val wake = clock.spanNextChangeSince(since = start, at = now) ?: break
            val before = clock.span(from = start, to = wake.advanced(byMicroseconds = -1)).text()
            assertEquals(clock.span(from = start, to = now).text(), before)
            texts += before
            now = wake
        }
        assertEquals("<0.001ν", texts.first())
        assertEquals(texts.size, texts.toSet().size)
    }

    @Test
    fun pentadNumeral() {
        // FRC_PENTAD_NUMERAL: the numeral alone; empty for the Hypopentad.
        assertEquals("II", clock.pentad(at = Vector.a).numeral)
        val parts = (0 until Pentad.perSync).map { clock.pentad(sync = 4820, index = it) }
        assertEquals(listOf("I", "II", "III", ""), parts.map { it.numeral })
        assertEquals(listOf("I", "II", "III", ""), parts.map { it.text(PentadForm.Numeral) })
    }

    // The new struct fields

    @Test
    fun syncHelionAndPentadFirst() {
        // frc_sync_t.helion and frc_pentad_t.first. At A: Pentad II, its 2nd
        // Helion, the seventh of the sync (place 6).
        val pentad = clock.pentad(at = Vector.a)
        assertEquals(5, pentad.first)
        val sync = clock.sync(at = Vector.a)
        assertEquals(6, sync.helion)
        assertEquals(pentad.first + pentad.helion - 1, sync.helion)
        assertEquals(0, clock.sync(number = 4820).helion)
        val parts = (0 until Pentad.perSync).map { clock.pentad(sync = 4820, index = it) }
        assertEquals(listOf(0, 5, 10, 15), parts.map { it.first })
        // The place agrees with the Helion count from the sync's start.
        val first = clock.cycle(Sync.level, at = sync.start).index
        assertEquals(clock.cycle(Sync.level, at = Vector.a).index - first, sync.helion.toLong())
    }

    // Glyphs and time

    @Test
    fun glyphAtQuarter() {
        // frc_glyph_at_quarter: Peak 4, Node 8, Valley 12, End 0 at 2 strokes.
        assertEquals(listOf(4, 8, 12, 0), Quarter.entries.map { Glyph(at = it).index })
        assertEquals(4, Glyph(at = Quarter.Peak).value)
        assertTrue(Glyph(at = Quarter.Node).isDotted)
        assertEquals(13, Glyph(at = Quarter.Peak, strokes = 3).index)
        assertRefused<FractonicaException.InvalidArgument> { Glyph(at = Quarter.Peak, strokes = 0) }
    }

    @Test
    fun timeAtPhase() {
        // frc_time_at_phase: phase 0 the start, a quarter the Peak, a half the Node.
        val helion = clock.cycle(Level.helion, at = Vector.a)
        val points = clock.points(of = helion)
        assertEquals(helion.start, clock.instant(Level.helion, index = helion.index, atPhase = Fraction.zero))
        assertEquals(points.peak, clock.instant(Level.helion, index = helion.index, atPhase = Fraction.quarter))
        assertEquals(points.node, clock.instant(Level.helion, index = helion.index, atPhase = Fraction.half))
        // The inverse of the phase: the reading there has reached it, one microsecond earlier not.
        val at = clock.instant(Level.helion, index = helion.index, atPhase = helion.phase)!!
        assertTrue(clock.cycle(Level.helion, at = at).phase >= helion.phase)
        assertTrue(clock.cycle(Level.helion, at = at.advanced(byMicroseconds = -1)).phase < helion.phase)
        assertNull(clock.instant(Level.helion, index = clock.cycleCount(Level.helion), atPhase = Fraction.zero))
    }

    @Test
    fun timeAtSyncPhase() {
        // frc_time_at_sync_phase: on the exact start and end of the sync.
        val sync = clock.sync(at = Vector.a)
        assertEquals(sync.start, clock.instant(sync = sync.number, atPhase = Fraction.zero))
        val at = clock.instant(sync = sync.number, atPhase = sync.phase)!!
        assertTrue(at <= Vector.a)
        assertEquals(sync.number, clock.sync(at = at).number)
        assertTrue(clock.sync(at = at).phase >= sync.phase)
        assertTrue(clock.sync(at = at.advanced(byMicroseconds = -1)).phase < sync.phase)
        // The Node of the sync is the next quarter boundary after its Peak.
        val peak = clock.instant(sync = sync.number, atPhase = Fraction.quarter)!!
        assertEquals(clock.instant(sync = sync.number, atPhase = Fraction.half), clock.sync(at = peak).next.instant)
        assertNull(clock.instant(sync = 1_000_000, atPhase = Fraction.zero))
    }

    // Ladder

    @Test
    fun bandEdges() {
        // frc_band_edges: SPEC §16.2, written with two digits.
        val visible = Band.Visible.edges!!
        assertEquals("400 THz", visible.low.text(QuantityKind.Frequency, digits = 2))
        assertEquals("790 THz", visible.high.text(QuantityKind.Frequency, digits = 2))
        val audible = Band.Audible.edges!!
        assertEquals(20_000_000_000_000_000, audible.low.mantissa)
        assertEquals(-15, audible.low.exponent)
        assertEquals("3.4 × 10²⁹ Hz", Band.Gamma.edges!!.high.text(QuantityKind.Frequency, digits = 2))
        assertNull(Band.NoBand.edges)
        // The bands join: each starts where the one before it ends.
        val bands = Band.entries.filter { it != Band.NoBand }
        for ((lower, upper) in bands.zipWithNext()) {
            assertEquals("$lower", upper.edges!!.low, lower.edges!!.high)
        }
    }

    // Earth

    @Test
    fun civilText() {
        // frc_format_civil_text, at vector A in UTC.
        val a = CivilTime(Vector.a)
        val expected = mapOf(
            CivilForm.DateTime to "THU 8 OCT 2026 · 12:00:00", CivilForm.Date to "THU 8 OCT 2026", CivilForm.Time to "12:00:00",
            CivilForm.Minute to "12:00", CivilForm.DayMonth to "8 OCT", CivilForm.DayMonthTime to "8 OCT 12:00", CivilForm.MonthYear to "OCT 2026",
            CivilForm.Offset to "UTC", CivilForm.DayMonthYear to "8 OCT 2026", CivilForm.DayMonthSeconds to "8 OCT 12:00:00",
            CivilForm.IsoDate to "2026-10-08", CivilForm.Weekday to "THU", CivilForm.Month to "OCT", CivilForm.Year to "2026",
        )
        for (form in CivilForm.entries) {
            assertEquals("$form", expected[form], a.text(form))
        }
        // Another day an hour and a half later, at UTC+3.
        val later = CivilTime(Vector.a.advanced(byMicroseconds = 49_000_000_000), utcOffsetSeconds = 10_800)
        assertEquals("9 OCT 04:36:40", later.text(CivilForm.DayMonthSeconds))
        assertEquals("UTC+3", later.text(CivilForm.Offset))
        assertEquals("UTC−2:30", CivilTime.offsetText(seconds = -9000))
        assertEquals("UTC", CivilTime.offsetText(seconds = 0))
        // Under a day either way; a day or more is refused (it was "UTC+24").
        assertEquals("UTC+23:59", CivilTime.offsetText(seconds = 86_399))
        assertEquals("UTC−23:59", CivilTime.offsetText(seconds = -86_399))
        assertNull(CivilTime.offsetText(seconds = 86_400))
        assertNull(CivilTime.offsetText(seconds = -86_400))
        assertNull(CivilTime.offsetText(seconds = Int.MIN_VALUE))
        // A year before 1 with U+2212 in every form but the ISO date.
        val ides = CivilTime(year = -44, month = 3, day = 15, hour = 9, minute = 5, second = 7)
        assertEquals("−0044", ides.text(CivilForm.Year))
        assertEquals("15 MAR −0044", ides.text(CivilForm.DayMonthYear))
        assertEquals("THU 15 MAR −0044 · 09:05:07", ides.text(CivilForm.DateTime))
        assertEquals("-0044-03-15", ides.text(CivilForm.IsoDate))
        assertNull(CivilTime(year = 2026, month = 2, day = 31).text(CivilForm.Date))
    }

    @Test
    fun duration() {
        // frc_format_duration: rounded once, then worded.
        assertEquals("23 min 53 s", Fractonica.duration(microseconds = 1_433_000_000))
        assertEquals("1 h 2 min", Fractonica.duration(microseconds = 3_720_000_000))
        assertEquals("3 d 4 h", Fractonica.duration(microseconds = 273_600_000_000))
        assertEquals("0.4 s", Fractonica.duration(microseconds = 400_000))
        assertEquals("9.27 s", Fractonica.duration(microseconds = 9_271_000))
        assertEquals("10 s", Fractonica.duration(microseconds = 9_995_000))
        assertEquals("1 min", Fractonica.duration(microseconds = 59_600_000))
        assertEquals("1 h 2 min 40 s", Fractonica.duration(microseconds = 3_760_000_000, maxParts = 3))
        assertEquals("−0.4 s", Fractonica.duration(microseconds = -400_000))
    }

    @Test
    fun civilValidate() {
        // frc_civil_validate
        assertTrue(CivilTime(year = 2024, month = 2, day = 29).isValid)
        assertFalse(CivilTime(year = 2026, month = 2, day = 29).isValid)
        assertFalse(CivilTime(year = 2026, month = 2, day = 31).isValid)
        assertFalse(CivilTime(year = 1900, month = 2, day = 29).isValid)
        assertFalse(CivilTime(year = 2026, month = 10, day = 8, hour = 24).isValid)
        assertFalse(CivilTime(year = 2026, month = 10, day = -1).isValid)
        assertTrue(CivilTime(Vector.a).isValid)
    }

    @Test
    fun parseCivil() {
        // frc_parse_civil
        val zoned = CivilTime.parse("2026-10-08T14:00:00+02:00")
        assertTrue(zoned.namesOffset)
        assertEquals(7200, zoned.time.utcOffsetSeconds)
        assertEquals(14, zoned.time.hour)
        assertEquals(Vector.a, zoned.time.instant)
        val wall = CivilTime.parse("8 OCT 2026 12:00")
        assertFalse(wall.namesOffset)
        assertEquals(3, wall.time.weekday) // Thursday
        assertEquals(Vector.a, wall.time.instant(ZoneOffset.UTC))
        assertEquals(Vector.a, CivilTime.parse("THU 8 OCT 2026 · 12:00:00").time.instant)
        assertEquals(Vector.a, CivilTime.parse("2026-10-08T12:00:00.000Z").time.instant)
        assertRefused<FractonicaException.OutOfRange> { CivilTime.parse("31 FEB 2026") }
        assertRefused<FractonicaException.OutOfRange> { CivilTime.parse("2026-10-08 24:00") }
        assertRefused<FractonicaException.Unparsable> { CivilTime.parse("8 OCT 2026 12:00 CEST") }
        assertRefused<FractonicaException.Unparsable> { CivilTime.parse("FRI 8 OCT 2026") }
        // Spaces only: no tab, newline or carriage return between the parts.
        assertRefused<FractonicaException.Unparsable> { CivilTime.parse("8\tOCT 2026") }
        assertRefused<FractonicaException.Unparsable> { CivilTime.parse("8 OCT 2026\n12:00") }
        assertRefused<FractonicaException.Unparsable> { CivilTime.parse("8 OCT\r2026") }
        // A separator after the weekday; 'T' only after an ISO date.
        assertRefused<FractonicaException.Unparsable> { CivilTime.parse("THU8 OCT 2026") }
        assertRefused<FractonicaException.Unparsable> { CivilTime.parse("8 OCT 2026T12:00") }
        // Spaces on either side of the weekday's comma.
        val utc = ZoneOffset.UTC
        val dayStart = Instant.ofUnixSeconds(1_791_417_600)!! // 2026-10-08 00:00 UTC
        assertEquals(dayStart, CivilTime.parse("THU , 8 OCT 2026").time.instant(utc))
        assertEquals(dayStart, CivilTime.parse("thu ,8 oct 2026").time.instant(utc))
        // Shape first, then range, then weekday.
        assertRefused<FractonicaException.OutOfRange> { CivilTime.parse("FRI 8 OCT 2026 24:00") }
        assertRefused<FractonicaException.Unparsable> { CivilTime.parse("SAT 29 FEB 2024") }
    }
}
