package org.fractonica.kit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every public String API returns text wherever it is defined: across all 63 levels, all units, quarters, media, bands,
 * forms, and the 22 clock levels at the vectors. A wrapper that passed a wrong argument, or a buffer that was too small,
 * would show up here as an empty string.
 */
class TextCoverageTests {
    private fun assertText(text: String?, what: String) {
        assertNotNull("$what: no text", text)
        assertNotEquals("$what: empty", "", text)
        assertFalse("$what: a NUL inside", '\u0000' in text!!)
        assertFalse("$what: broken UTF-8", '\uFFFD' in text)
    }

    @Test
    fun staticTextsOfAll63Levels() {
        val intervals = listOf(SarosInterval.reference, clock.meanInterval, clock.interval(at = Vector.b))
        for (level in Level.all) {
            assertText(level.name, "${level.index} name")
            assertText(level.word, "${level.index} word")
            assertText(level.prefixText, "${level.index} prefixText")
            assertText(level.toString(), "${level.index} toString")
            assertText(level.span.text(), "${level.index} span")
            assertText(level.span.text(maxParts = 9), "${level.index} span, all parts")

            // Pure wording.
            assertText(level.rateText(), "${level.index} rateText")
            for (digits in 2..9) {
                assertText(level.rateText(digits = digits), "${level.index} rateText($digits)")
            }
            for (medium in Medium.entries) {
                assertText(level.lightSpanText(medium), "${level.index} lightSpanText($medium)")
                assertText(level.lightSpanText(medium, withWord = false), "${level.index} lightSpanText($medium)")
                assertTrue(level.lightSpanText(medium).endsWith(" light"))
                assertFalse(level.lightSpanText(medium, withWord = false).contains("light"))
            }
            assertText(level.prefixFactorsText, "${level.index} prefixFactorsText")
            if (level.child != null) {
                assertText(level.childrenText, "${level.index} childrenText")
            } else {
                assertNull(level.childrenText)
            }
            if (level.parent != null) {
                assertText(level.inParentText, "${level.index} inParentText")
            } else {
                assertNull(level.inParentText)
            }
            // A cycle counted in a unit is defined down to the Blink, for units no coarser than the level.
            for (unit in Unit.entries) {
                val defined = level.index <= Level.blink.index && unit.level >= level
                if (defined) {
                    assertText(level.countText(unit), "${level.index} countText($unit)")
                } else {
                    assertNull("${level.index} countText($unit)", level.countText(unit))
                }
            }
            // The exact per-Blink ratio fits 64 bits to level 35.
            if (level.index <= 35) {
                assertText(level.cyclesPerBlink().text, "${level.index} cyclesPerBlink")
            } else {
                assertRefused<FractonicaException.Overflow> { level.cyclesPerBlink() }
            }

            // The ladder in Earth units, on three intervals and at every precision.
            for (interval in intervals) {
                for (digits in 1..9) {
                    assertText(level.periodText(interval, digits = digits), "${level.index} periodText")
                    assertText(level.frequencyText(interval, digits = digits), "${level.index} frequencyText")
                    for (medium in Medium.entries) {
                        assertText(
                            level.lengthText(interval, speed = medium.speed, digits = digits),
                            "${level.index} lengthText($medium)"
                        )
                    }
                }
                assertText(level.period(interval).text(QuantityKind.Time), "${level.index} period quantity")
                assertText(level.frequency(interval).text(QuantityKind.Frequency), "${level.index} frequency quantity")
                assertText(level.length(interval).text(QuantityKind.Length), "${level.index} length quantity")
                assertText(level.band(interval).name, "${level.index} band")
                assertTrue(level.periodSeconds(interval) > 0)
                assertTrue(level.frequencyHertz(interval) > 0)
                assertTrue(level.lengthMetres(interval) > 0)
                // Period × frequency = 1, in doubles and in the 17-digit values.
                assertEquals(1.0, level.periodSeconds(interval) * level.frequencyHertz(interval), 1e-12)
                assertEquals(1.0, level.period(interval).value * level.frequency(interval).value, 1e-12)
            }
            // The default precision is four digits.
            assertEquals(level.periodText(digits = 4), level.periodText())
            assertEquals(level.periodText(), level.period().text(QuantityKind.Time))
            assertEquals(level.frequencyText(), level.frequency().text(QuantityKind.Frequency))
            assertEquals(level.lengthText(), level.length().text(QuantityKind.Length))
        }
    }

    @Test
    fun cycleTextsOfEveryClockLevel() {
        for (instant in listOf(Vector.a, Vector.b, Vector.c, Vector.anchorPlusOneSecond, clock.first, clock.last)) {
            for (level in Level.clockLevels) {
                val cycle = clock.cycle(level, at = instant)
                assertText(cycle.name, "${level.index} cycle name")
                assertText(cycle.shortName, "${level.index} cycle short name")
                assertText(level.cycleName(index = cycle.index), "${level.index} cycleName")
                assertText(level.cycleName(index = cycle.index, short = true), "${level.index} cycleName short")
                assertEquals(cycle.name, level.cycleName(index = cycle.index))
                assertText(cycle.quarter.name, "${level.index} quarter")
                val next = clock.nextThreshold(level, after = instant)
                assertText(next.quarter.name, "${level.index} next threshold")
                next.instant?.let { assertText(clock.span(from = instant, to = it).text(), "${level.index} span to next") }
                assertText(clock.span(from = cycle.start, to = cycle.end).text(), "${level.index} cycle length")
            }
            for (level in Level.all.filter { !it.isClockLevel }) {
                assertRefused<FractonicaException.InvalidArgument> { level.cycleName(index = 0) }
            }
        }
    }

    @Test
    fun dateAndPentadTextsInEveryForm() {
        for (instant in listOf(Vector.a, Vector.b, Vector.c, Vector.anchorPlusOneSecond, clock.first, clock.last)) {
            val date = clock.date(at = instant)
            for (form in DateForm.entries) {
                for (finest in Unit.entries) {
                    assertText(date.text(form, finest = finest), "date $form to $finest")
                }
                // A finest unit coarser than Delta is treated as Delta.
                assertEquals(date.text(form, finest = Unit.Delta), date.text(form, finest = Unit.Alpha))
            }
            assertText(date.stamp, "stamp")
            assertText(Fractonica.ascii(date.text(DateForm.Full)), "ascii date")

            val pentad = clock.pentad(at = instant)
            for (form in PentadForm.entries) {
                // The numeral of the Hypopentad is empty: its square is the whole mark.
                if (form == PentadForm.Numeral && pentad.isHypopentad) {
                    assertEquals("", pentad.text(form))
                    continue
                }
                assertText(pentad.text(form), "pentad $form")
                assertText(pentad.text(form, withHelion = true), "pentad $form with helion")
            }
            assertText(pentad.name, "pentad name")
            assertText(pentad.mark, "pentad mark")
            assertText(CivilTime(instant).isoText, "ISO text")
            assertText(instant.toString(), "instant as text")
        }
    }

    @Test
    fun tablesOfWords() {
        for (unit in Unit.entries) {
            assertText(unit.symbol, "$unit symbol")
            assertText(unit.name, "$unit name")
            assertText(unit.name(plural = true), "$unit plural")
        }
        for (quarter in Quarter.entries) {
            assertText(quarter.name, "$quarter")
            assertText(quarter.name(lowercase = true), "$quarter lowercase")
        }
        for (medium in Medium.entries) {
            assertText(medium.id, "$medium id")
            assertText(medium.name, "$medium name")
            assertText(medium.phase, "$medium phase")
        }
        for (band in Band.entries) {
            assertText(band.name, "$band")
        }
        for (rate in TimeLapseRate.presets) {
            assertText(rate.text, "rate $rate")
        }
        for (n in 0..30) {
            assertText(Fractonica.ordinal(n), "ordinal $n")
        }
        for (n in listOf(0L, 1L, 999L, 1000L, 4820L, 58500L, Long.MAX_VALUE, -1L)) {
            assertText(Fractonica.count(n), "count $n")
        }
        for (n in listOf(Long.MIN_VALUE, -1L, 0L, 1L, Long.MAX_VALUE)) {
            assertText(Fractonica.countSigned(n), "signed count $n")
        }
        for (kind in LevelKind.entries) {
            assertText(kind.text, "$kind")
        }
        for (unit in Unit.entries.filter { it != Unit.Alpha }) {
            assertText(unit.inParentText, "$unit inParentText")
        }
        assertText(Fractonica.lightWord, "the word light")
        assertText(BlinkRate(numerator = 0, denominator = 0).text, "an undefined rate") // "—"
        assertText(Span.zero.text(), "the zero span")
        assertText(FractonicaException.OutOfRange().message, "error description")
        assertText(Fractonica.coreVersion, "core version")
        assertEquals("", Fractonica.ascii(""))
        // A long text comes out whole (the buffer grows with the input).
        val long = "ε#7 34η 29ι 8λ 8ν · ".repeat(400)
        assertEquals("e#7 34h 29i 8l 8n . ".repeat(400), Fractonica.ascii(long))
    }

    /**
     * Pure mode shows no Earth unit (design/README.md, ruling 11). The pure wordings of every level are made of digits, Greek
     * letters and the words "pB", "per", "Blink(s)", "light" only.
     */
    @Test
    fun pureWordingsCarryNoEarthUnit() {
        val allowedWords = setOf("pB", "per", "Blinks", "Blink", "light", "in", "of", "major", "unit", "between", "subBlink")
        fun assertPure(text: String) {
            for (word in text.split(' ', '\u202F', '\u00A0')) {
                val latin = word.filter { it in 'a'..'z' || it in 'A'..'Z' }
                assertTrue("\"$text\" says \"$latin\"", latin.isEmpty() || latin in allowedWords)
            }
        }
        for (level in Level.all) {
            assertPure(level.name)
            assertPure(level.span.text())
            assertPure(level.rateText())
            assertPure(level.rateText(digits = 4))
            for (medium in Medium.entries) {
                assertPure(level.lightSpanText(medium))
            }
            for (unit in Unit.entries) {
                level.countText(unit)?.let(::assertPure)
            }
            assertPure(level.kind.text)
            assertPure(level.prefixFactorsText)
            level.childrenText?.let(::assertPure)
            level.inParentText?.let(::assertPure)
        }
        for (unit in Unit.entries) {
            unit.inParentText?.let(::assertPure)
        }
        assertPure(Fractonica.count(58500))
        assertPure(Fractonica.countSigned(-4820))
        assertPure(Fractonica.lightWord)
    }
}
