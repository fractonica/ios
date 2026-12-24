package org.fractonica.kit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** SPEC.md §15.6 typed in literally, the examples of §15.2 – §15.5, and the round trips date <-> instant <-> text. */
class SpecNotationVectorTests {
    private class NotationVector(val name: String, val instant: Instant, val full: String, val short: String, val helionPair: List<Int>)

    /** The table of §15.6. */
    private val vectors = listOf(
        NotationVector(
            name = "A", instant = Vector.a,
            full = "Alpha Hexafracton Valley, Beta Tetrafracton Valley, Gamma Tetrafracton Node, " +
                "Delta Difracton Node, ε#7 34η 29ι 8λ 8ν",
            short = "Delta Difracton Node ε#7 34η 29ι", helionPair = listOf(13, 0),
        ),
        NotationVector(
            name = "B", instant = Vector.b,
            full = "Alpha Hexafracton Node, Beta Difracton End, Gamma Pentafracton Peak, " +
                "Delta Monofracton Peak, ε#2 21η 12ι 2λ 25ν",
            short = "Delta Monofracton Peak ε#2 21η 12ι", helionPair = listOf(5, 6),
        ),
        NotationVector(
            name = "C", instant = Vector.c,
            full = "Alpha Heptafracton Peak, Beta Difracton Peak, Gamma Monofracton Node, " +
                "Delta Difracton Valley, ε#9 1η 23ι 0λ 46ν",
            short = "Delta Difracton Valley ε#9 1η 23ι", helionPair = listOf(10, 3),
        ),
        NotationVector(
            name = "Anchor + 1 s", instant = Vector.anchorPlusOneSecond,
            full = "Alpha Hexafracton Peak, Beta Monofracton Peak, Gamma Monofracton Peak, " +
                "Delta Monofracton Peak, ε#1 1η 0ι 0λ 3ν",
            short = "Delta Monofracton Peak ε#1 1η 0ι", helionPair = listOf(0, 0),
        ),
    )

    @Test
    fun section15_6Table() {
        for (vector in vectors) {
            val date = clock.date(at = vector.instant)
            assertEquals(vector.name, vector.full, date.text(DateForm.Full, finest = Unit.Blink))
            assertEquals(vector.name, vector.short, date.text(DateForm.Short, finest = Unit.Preon))
            assertEquals(vector.name, vector.helionPair, clock.odometer(Level.helion, at = vector.instant).digits)
        }
    }

    @Test
    fun stampAndFieldsAtA() {
        val date = clock.date(at = Vector.a)
        // "The stamp at A is α#6 β#4 γ#4 δ#2 ε#7 34η 29ι 8λ 8ν."
        assertEquals("α#6 β#4 γ#4 δ#2 ε#7 34η 29ι 8λ 8ν", date.stamp)
        assertEquals("α#6 β#4 γ#4 δ#2 ε#7 34η 29ι", date.text(DateForm.Letters, finest = Unit.Preon))
        assertEquals("δ#2 ε#7 34η 29ι", date.text(DateForm.ShortLetters, finest = Unit.Preon))
        assertEquals("δ#2 ε#7 34η 29ι 8λ 8ν", date.text(DateForm.ShortLetters, finest = Unit.Blink))

        assertEquals(listOf(6, 4, 4, 2, 7, 34, 29, 8, 8), Unit.entries.map { date[it] })
        // "Alpha Hexafracton Valley, Beta Tetrafracton Valley, Gamma Tetrafracton Node, Delta Difracton Node"
        assertEquals(
            listOf(Quarter.Valley, Quarter.Valley, Quarter.Node, Quarter.Node),
            listOf(Unit.Alpha, Unit.Beta, Unit.Gamma, Unit.Delta).map { date.quarter(of = it) },
        )
        assertEquals(Quarter.Node, date.quarter(of = Unit.Delta))
        assertNull(date.quarter(of = Unit.Helion))
    }

    /** The table of §15.7, one ζ cycle (11 Helions) per line, 1η first. */
    private val helionNames = listOf(
        "Adam", "Seth", "Enos", "Cainan I", "Mahalaleel", "Jared", "Enoch", "Methuselah", "Lamech", "Noah", "Shem",
        "Arphaxad", "Cainan II", "Shelah", "Eber", "Peleg", "Reu", "Serug", "Nahor", "Terah", "Abraham", "Isaac",
        "Jacob", "Judah I", "Perez", "Hezron", "Arni", "Admin", "Amminadab", "Nahshon", "Sala", "Boaz", "Obed",
        "Jesse", "David", "Nathan", "Mattatha", "Menna", "Melea", "Eliakim", "Jonam", "Joseph I", "Judah II", "Simeon",
        "Levi I", "Matthat I", "Jorim", "Eliezer", "Joshua", "Er", "Elmadam", "Cosam", "Addi", "Melchi I", "Neri",
        "Shealtiel", "Zerubbabel", "Rhesa", "Joanan", "Joda", "Josech", "Semein", "Mattathias I", "Maath", "Naggai", "Esli",
        "Nahum", "Amos", "Mattathias II", "Joseph II", "Jannai", "Melchi II", "Levi II", "Matthat II", "Heli", "Joseph III", "Jesus",
    )

    @Test
    fun section15_7HelionNames() {
        assertEquals(77, helionNames.size)
        assertEquals(helionNames, (1..77).map { Fractonica.helionName(it) })
        // "At the vectors of §15.6: A is in 34η Jesse, B in 21η Abraham, C and
        // the anchor in 1η Adam."
        assertEquals("Jesse", clock.date(at = Vector.a).helionName)
        assertEquals("Abraham", clock.date(at = Vector.b).helionName)
        assertEquals("Adam", clock.date(at = Vector.c).helionName)
        assertEquals("Adam", clock.date(at = Vector.anchorPlusOneSecond).helionName)
        // Repeated names carry a numeral counted from Adam.
        assertEquals("Joseph III", Fractonica.helionName(76))
        assertEquals(listOf("Joseph I", "Joseph II", "Joseph III"), listOf(42, 70, 76).map { Fractonica.helionName(it) })
        // Every name different, the longest 13 characters, plain ASCII.
        assertEquals(77, helionNames.toSet().size)
        assertEquals(13, helionNames.maxOf { it.encodeToByteArray().size })
        // Only 1...77 has a name.
        for (number in listOf(0, 78, 255, 256, -1)) {
            assertNull("$number", Fractonica.helionName(number))
        }
        val date = clock.date(at = Vector.a)
        assertEquals("Joseph III", date.copy(eta = 76).helionName)
        assertNull(date.copy(eta = 0).helionName)
    }

    @Test
    fun spansAtA() {
        // "At A the depth-7 end is 3,372.428 s away (§12), which is the span 6ι 16λ."
        val helionEnd = clock.nextThreshold(Level.helion, after = Vector.a).instant!!
        val toEnd = clock.span(from = Vector.a, to = helionEnd)
        assertEquals("6ι 16λ", toEnd.text())
        assertFalse(toEnd.isNegative)
        assertEquals(listOf(Unit.Preon, Unit.Flavon), toEnd.parts(maxParts = 2).map { it.unit })
        assertEquals(listOf(6L, 16L), toEnd.parts(maxParts = 2).map { it.count })

        // The depth-8 node is 340.937 s away (§12): 16.87 Flavons of 20.21 s.
        // A span is counted, not rounded (§15.4), so the core says "16λ 56ν",
        // and "16λ" in one part, never "17λ". (The design brief's "44λ" is the
        // same 340.937 s in the Flavons of SPEC 2.x, 7.773 s, rounded.)
        val level7 = Level.of(7)!!
        val node = clock.nextThreshold(level7, after = Vector.a).instant!!
        val toNode = clock.span(from = Vector.a, to = node)
        assertEquals("16λ 56ν", toNode.text())
        assertEquals("16λ", toNode.text(maxParts = 1))

        // DESIGN.md §9: the Sun's "NODE IN 2η 24ι".
        val sync = clock.sync(at = Vector.a)
        val syncNode = sync.next.instant!!
        assertEquals("2η 24ι", clock.span(from = Vector.a, to = syncNode).text())

        // The sync's drift (−48 469.9899 s, §12) said as a span: from where
        // the sync would nominally start to where it does. 2 398.4 Flavons.
        val drift = clock.span(from = sync.nominal, to = sync.start)
        assertTrue(drift.isNegative)
        assertEquals("−2η 23ι", drift.text())
        assertEquals(2398, drift.blinks / Unit.Flavon.blinks)

        // A span backwards is the same span with the minus (U+2212).
        assertEquals("−6ι 16λ", clock.span(from = helionEnd, to = Vector.a).text())
        assertTrue(clock.span(from = Vector.a, to = Vector.a).isZero)

        // A cycle's start to its end is its length exactly (fractonica.h, "THE TIME GRAIN").
        val preon = clock.cycle(Level.preon, at = Vector.a)
        assertEquals("1ι", clock.span(from = preon.start, to = preon.end).text())
        assertEquals(Level.preon.span, clock.span(from = preon.start, to = preon.end))
    }

    @Test
    fun section15_4LevelLengths() {
        // "ζ = 11η, θ = 4ι, κ = 5λ, μ = 13ν, and ξ = 0.14ν"
        val expected = listOf(
            0 to "1α", 1 to "1β", 2 to "1γ", 3 to "1δ", 4 to "1ε", 5 to "11η", 6 to "1η", 7 to "4ι",
            8 to "1ι", 9 to "5λ", 10 to "1λ", 11 to "13ν", 12 to "1ν", 13 to "0.14ν",
        )
        for ((index, text) in expected) {
            assertEquals("level $index", text, Level.of(index)!!.span.text())
        }
        assertEquals(58_500, Level.helion.span.blinks)
        assertEquals(Unit.Helion.blinks, Level.helion.span.blinks)
        // "Units with a zero count are skipped": 3η 5λ, never 3η 0ι 5λ.
        val span = Span(blinks = 3 * Unit.Helion.blinks + 5 * Unit.Flavon.blinks)
        assertEquals("3η 5λ", span.text())
        assertEquals(listOf(3L, 0L, 5L), span.parts(maxParts = 3, keepZeros = true).map { it.count })
        assertEquals("−2ε 5η", Span(isNegative = true, blinks = 2 * Unit.Nuclide.blinks + 5 * Unit.Helion.blinks).text())
    }

    @Test
    fun section15_2Ordinals() {
        assertEquals("Monofracton", Fractonica.ordinal(1))
        assertEquals("Trifracton", Fractonica.ordinal(3))
        assertEquals("Didecafracton", Fractonica.ordinal(11))
        assertEquals("Octadecafracton", Fractonica.ordinal(18))
        assertEquals("#25", Fractonica.ordinal(25))
        assertEquals(listOf("Peak", "Node", "Valley", "End"), Quarter.entries.map { it.name })
        assertEquals("node", Quarter.Node.name(lowercase = true))
    }

    @Test
    fun section15_3CycleNames() {
        // The cycles running at A, named by where they start in their Nuclide.
        assertEquals("Delta Difracton", clock.cycle(Level.delta, at = Vector.a).name)
        assertEquals("δ#2", clock.cycle(Level.delta, at = Vector.a).shortName)
        assertEquals("ε#7", clock.cycle(Level.nuclide, at = Vector.a).name)
        assertEquals("ε#7 34η", clock.cycle(Level.helion, at = Vector.a).name)
        assertEquals("34η", clock.cycle(Level.helion, at = Vector.a).shortName)
        assertEquals("ε#7 34η 29ι", clock.cycle(Level.preon, at = Vector.a).name)
        // "a depth-8 cycle … (θ starts on multiples of 4ι)": 29ι is inside the θ that starts at 28ι.
        assertEquals("ε#7 34η 28ι", clock.cycle(Level.of(7)!!, at = Vector.a).name)
        // The catalogue is α#1 – α#18 (design/README.md, ruling 7).
        assertEquals(18, clock.cycleCount(Level.alpha))
        assertEquals("α#1", Level.alpha.cycleName(index = 0, short = true))
        assertEquals("α#18", Level.alpha.cycleName(index = clock.cycleCount(Level.alpha) - 1, short = true))
        assertRefused<FractonicaException.InvalidArgument> { Level.of(22)!!.cycleName(index = 0) }
    }

    @Test
    fun section15_5RatesAndPerBlink() {
        // "13ν (13×), λ (65×), 5λ (325×), ι (1,625×), 4ι (6,500×), η (58,500×), 11η (643,500×), then ε, δ, γ"
        val presets = TimeLapseRate.presets
        assertEquals(11, presets.size)
        assertEquals(listOf(1L, 13L, 65L, 325L, 1625L, 6500L, 58500L, 643_500L), presets.take(8).map { it.factor })
        assertEquals(listOf(Unit.Nuclide.blinks, Unit.Delta.blinks, Unit.Gamma.blinks), presets.takeLast(3).map { it.factor })
        assertEquals(listOf(
            Unit.Blink, Unit.Blink, Unit.Flavon, Unit.Flavon, Unit.Preon, Unit.Preon, Unit.Helion, Unit.Helion,
            Unit.Nuclide, Unit.Delta, Unit.Gamma,
        ), presets.map { it.unit })
        assertEquals(listOf(0, 13, 1, 5, 1, 4, 1, 11, 1, 1, 1), presets.map { it.count })
        assertEquals("real time", TimeLapseRate.realTime.text)
        assertTrue(TimeLapseRate.realTime.isRealTime)
        assertEquals("4ι per Blink", presets[5].text)

        // "ξ 7, ο 77, π 693 and ρ 2,772 pB."
        val expected = listOf(13 to 7L, 14 to 77L, 15 to 693L, 16 to 2772L)
        for ((index, rate) in expected) {
            val perBlink = Level.of(index)!!.cyclesPerBlink()
            assertEquals(rate, perBlink.numerator)
            assertEquals(1, perBlink.denominator)
        }
        assertEquals("7 pB", Level.of(13)!!.cyclesPerBlink().text)
        assertEquals("2\u202F772 pB", Level.of(16)!!.cyclesPerBlink().text)
        assertEquals(BlinkRate(numerator = 1, denominator = 58500), Level.helion.cyclesPerBlink())
        assertEquals("1 per 58\u202F500 Blinks", Level.helion.cyclesPerBlink().text)
        // "A 110 Hz tone is 34.2 pB" (T(ν) on the mean interval, §16.5).
        assertEquals("34.2 pB", BlinkRate(numerator = 110 * 77_894_856_196, denominator = 250_529_296_875).text)
        assertRefused<FractonicaException.Overflow> { Level.of(36)!!.cyclesPerBlink() }
    }

    // Pure wording (fractonica.h "Pure wording"; design/README.md rulings 2 and 3)

    @Test
    fun pureWording() {
        assertEquals("999", Fractonica.count(999))
        assertEquals("58\u202F500", Fractonica.count(58500))
        assertEquals("4\u202F820", Fractonica.count(4820))

        // "The Helion (level 6) is 58 500ν in Blinks, 900λ in Flavons, 36ι in Preons and 1η in Helions"
        assertEquals("58\u202F500ν", Level.helion.countText(Unit.Blink))
        assertEquals("900λ", Level.helion.countText(Unit.Flavon))
        assertEquals("36ι", Level.helion.countText(Unit.Preon))
        assertEquals("1η", Level.helion.countText(Unit.Helion))
        assertEquals("11η", Level.of(5)!!.countText(Unit.Helion))
        assertNull(Level.helion.countText(Unit.Nuclide))
        assertNull(Level.of(13)!!.countText(Unit.Blink))

        // Rates: "1 per 58 500 Blinks", "2 772 pB", "1.420 × 10¹⁴ pB".
        assertEquals("1 per 58\u202F500 Blinks", Level.helion.rateText())
        assertEquals("1 pB", Level.blink.rateText())
        assertEquals("7 pB", Level.of(13)!!.rateText())
        assertEquals("2\u202F772 pB", Level.of(16)!!.rateText())
        val zeta1 = Level.of(29)!!
        assertEquals("142\u202F033\u202F641\u202F750\u202F000 pB", zeta1.rateText())
        assertEquals("1.420 × 10¹⁴ pB", zeta1.rateText(digits = 4))

        // "One Helion in each medium of S16.3 reads 1η, 24ι 26ν, 3.5ν, 2.05ξ, 5.15ο, 1.80ο, 6.15χ."
        assertEquals(
            listOf("1η", "24ι 26ν", "3.5ν", "2.05ξ", "5.15ο", "1.80ο", "6.15χ"),
            Medium.entries.map { Level.helion.lightSpanText(it, withWord = false) },
        )
        assertEquals("1η light", Level.helion.lightSpanText())
        assertEquals("24ι 26ν light", Level.helion.lightSpanText(Medium.Bounded))
        assertEquals("1η", Level.helion.lightSpanText(speed = Speed.light, withWord = false))
        assertRefused<FractonicaException.InvalidArgument> { Level.helion.lightSpanText(speed = Speed(numerator = 0)) }
    }

    // Round trips

    @Test
    fun fullDateReadsBack() {
        for (vector in vectors) {
            val date = clock.date(at = vector.instant)
            for (form in listOf(DateForm.Full, DateForm.Letters)) {
                val text = date.text(form, finest = Unit.Blink)
                val parsed = FractonicaDate.parse(text)
                assertEquals(Unit.Blink, parsed.finest)
                // The Blink the text names holds the instant: it starts at or
                // before it, and the date read at its start is the same date.
                val blinkStart = clock.instant(of = parsed.date)
                assertTrue(vector.name, blinkStart <= vector.instant)
                assertEquals(vector.name, date, clock.date(at = blinkStart))
                assertEquals(vector.name, blinkStart, clock.cycle(Level.blink, at = vector.instant).start)
            }
            // The ASCII of a stamp reads back too.
            val ascii = Fractonica.ascii(date.stamp)
            assertTrue(ascii.all { it < '\u0080' })
            assertEquals(clock.instant(of = date), clock.instant(of = FractonicaDate.parse(ascii).date))
        }
        assertEquals("a#6 b#4 g#4 d#2 e#7 34h 29i 8l 8n", Fractonica.ascii("α#6 β#4 γ#4 δ#2 ε#7 34η 29ι 8λ 8ν"))
    }

    @Test
    fun shortFormsNeedContext() {
        val date = clock.date(at = Vector.a)
        val short = date.text(DateForm.ShortLetters, finest = Unit.Preon) // "δ#2 ε#7 34η 29ι"
        assertRefused<FractonicaException.Unparsable> { FractonicaDate.parse(short).date }
        val parsed = FractonicaDate.parse(short, context = date)
        assertEquals(Unit.Preon, parsed.finest)
        assertEquals(6, parsed.date.alpha)
        assertEquals(4, parsed.date.gamma)
        assertEquals(0, parsed.date.lambda) // parts missing at the fine end are the start
        assertEquals(clock.cycle(Level.preon, at = Vector.a).start, clock.instant(of = parsed.date))

        // A leading Pentad is skipped (SPEC §15.3).
        val withPentad = FractonicaDate.parse("⬠II δ#2 ε#7 34η 29ι", context = date).date
        assertEquals(parsed.date, withPentad)
        assertRefused<FractonicaException.Unparsable> { FractonicaDate.parse("not a date").date }
    }

    @Test
    fun dateRoundTripsAcrossTheCatalogue() {
        // An instant -> its date -> the start of its Blink -> the same date,
        // at every eclipse and at instants spread between them.
        val samples = mutableListOf<Instant>()
        for (ordinal in 0 until clock.eclipseCount - 1) {
            val start = clock.eclipse(ordinal)!!
            val end = clock.eclipse(ordinal + 1)!!
            val length = end.microseconds(since = start)
            samples += listOf(start, start.advanced(byMicroseconds = length / 3), start.advanced(byMicroseconds = length - 1))
        }
        assertEquals(3 * 69, samples.size)
        for (instant in samples) {
            val date = clock.date(at = instant)
            val blinkStart = clock.instant(of = date)
            assertTrue(blinkStart <= instant)
            assertEquals(date, clock.date(at = blinkStart))
            assertEquals(date.stamp, FractonicaDate.parse(date.stamp).date.stamp)
        }
    }

    @Test
    fun invalidDates() {
        val date = clock.date(at = Vector.a)
        // A Nuclide has 77 Helions.
        assertRefused<FractonicaException.InvalidArgument> { clock.instant(of = date.copy(eta = 78)) }
        // Saros 141 has 18 Alphas.
        assertRefused<FractonicaException.OutOfRange> { clock.instant(of = date.copy(alpha = 19)) }
        assertRefused<FractonicaException.InvalidArgument> { clock.instant(of = date.copy(alpha = 0)) }
        // The ranges of SPEC 3.0.0 (§15.3): a Beta has 5 Gammas, a Preon 25 Flavons; but a Delta has 13 Nuclides and a Flavon
        // 65 Blinks.
        assertRefused<FractonicaException.InvalidArgument> { clock.instant(of = date.copy(gamma = 6)) }
        assertRefused<FractonicaException.InvalidArgument> { clock.instant(of = date.copy(lambda = 25)) }
        assertEquals("α#6 β#4 γ#4 δ#2 ε#13 34η 29ι 8λ 64ν", clock.date(at = clock.instant(of = date.copy(epsilon = 13, nu = 64))).stamp)
    }

    // Stepping one term of the stamp

    @Test
    fun steppingAUnitKeepsTheFinerTerms() {
        fun stamp(instant: Instant) = clock.date(at = instant).stamp
        // α#6 β#4 γ#4 δ#2 ε#7 34η 29ι 8λ 8ν
        assertEquals("α#6 β#4 γ#4 δ#2 ε#7 35η 29ι 8λ 8ν", stamp(clock.instant(byStepping = Unit.Helion, by = 1, from = Vector.a)))
        assertEquals("α#6 β#4 γ#4 δ#2 ε#7 33η 29ι 8λ 8ν", stamp(clock.instant(byStepping = Unit.Helion, by = -1, from = Vector.a)))
        assertEquals("α#6 β#4 γ#4 δ#2 ε#7 34η 30ι 8λ 8ν", stamp(clock.instant(byStepping = Unit.Preon, by = 1, from = Vector.a)))
        assertEquals("α#6 β#4 γ#4 δ#2 ε#7 34η 29ι 8λ 5ν", stamp(clock.instant(byStepping = Unit.Blink, by = -3, from = Vector.a)))
        // 44 Helions on, the 77 of this Nuclide are used up: the next Nuclide.
        assertEquals("α#6 β#4 γ#4 δ#2 ε#8 1η 29ι 8λ 8ν", stamp(clock.instant(byStepping = Unit.Helion, by = 44, from = Vector.a)))
        // Six Nuclides more (6 × 77 Helions), the 13 of this Delta are used
        // up: the next Nuclide is the first of the next Delta.
        assertEquals("α#6 β#4 γ#4 δ#3 ε#1 1η 29ι 8λ 8ν", stamp(clock.instant(byStepping = Unit.Helion, by = 44 + 6 * 77, from = Vector.a)))
        assertEquals("α#7 β#4 γ#4 δ#2 ε#7 34η 29ι 8λ 8ν", stamp(clock.instant(byStepping = Unit.Alpha, by = 1, from = Vector.a)))
        // A zero step lands on the start of the Blink that holds the instant.
        assertEquals(clock.cycle(Level.blink, at = Vector.a).start, clock.instant(byStepping = Unit.Flavon, by = 0, from = Vector.a))
        assertRefused<FractonicaException.OutOfRange> { clock.instant(byStepping = Unit.Alpha, by = -6, from = Vector.a) }
        assertRefused<FractonicaException.OutOfRange> { clock.instant(byStepping = Unit.Alpha, by = 13, from = Vector.a) }
    }
}
