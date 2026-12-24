package org.fractonica.kit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows

// Shared by every test file: the instants of SPEC §12 and the way SPEC's rounded figures are compared with the core's exact ones.

/** The catalogue every vector is given on. */
val clock = Catalogue.saros141

/** The instants of SPEC.md §12, typed in as the SPEC prints them. */
object Vector {
    /** A: 2026-10-08T12:00:00Z. */
    val a = Instant.ofUnixSeconds(1_791_460_800L)!!

    /** B: 2000-01-01T00:00:00Z. */
    val b = Instant.ofUnixSeconds(946_684_800L)!!

    /** C: 2061-06-15T18:30:00Z. */
    val c = Instant.ofUnixSeconds(2_886_085_800L)!!

    /** "Anchor": Unix 125593320.816, one second after the anchor eclipse. */
    val anchorPlusOneSecond = Instant.ofUnixMilliseconds(125_593_320_816)!!
}

/**
 * Microseconds rounded to the nearest millisecond, a half away from zero.
 *
 * SPEC prints instants to the millisecond; the core returns the first microsecond at or after the exact instant. An instant matches
 * SPEC's when it rounds to SPEC's millisecond (the rule of core/tests/test_spec.c).
 */
fun nearestMillisecond(instant: Instant): Long {
    val us = instant.microseconds
    return if (us >= 0) (us + 500) / 1000 else -((-us + 500) / 1000)
}

/** Asserts that [instant] is the instant SPEC prints as `seconds.milliseconds`. */
fun assertInstant(unixMilliseconds: Long, instant: Instant?) {
    assertEquals(unixMilliseconds, instant?.let(::nearestMillisecond))
}

/** The ISO 8601 text (UTC) of an instant rounded to the millisecond, the way SPEC prints one: `"2026-10-07T01:34:09.826Z"`. */
fun isoUTC(instant: Instant): String? = Instant.ofUnixMilliseconds(nearestMillisecond(instant))?.let { CivilTime(it).isoText }

/** Asserts that [body] is refused with exactly the exception named. */
inline fun <reified E : FractonicaException> assertRefused(crossinline body: () -> Any?) {
    assertThrows(E::class.java) { body() }
}
