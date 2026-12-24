package org.fractonica.clock

import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.junit.Assert.assertFalse
import java.time.ZoneId

/** What the tests of the readings are held against: SPEC test vector A, `α#6 β#4 γ#4 δ#2 ε#7 34η 29ι 8λ 8ν`. */
internal object VectorA {
    val clock = Catalogue.saros141

    /** 2026-10-08T12:00:00Z. */
    val a = Instant.ofUnixSeconds(1_791_460_800L)!!

    /** Long after the catalogue's last eclipse. */
    val outside = Instant.ofUnixSeconds(40_000_000_000L)!!

    val utc: ZoneId = ZoneId.of("UTC")
    val paris: ZoneId = ZoneId.of("Europe/Paris")
}

/** Pure mode says nothing Earthly, also to assistive technology. */
internal object PureText {
    /** Fragments that only an Earth translation would contain. */
    private val earthly = listOf(":", "UTC", "GMT", "OCT", "THU", "2026", "Earth", "⊕", "%", "Hz", "ticks")

    /** A number followed by an Earth unit: `12 s`, `5 min`, `4 h`. */
    private val earthUnit = Regex("""[0-9] ?(s|ms|min|h|d|y|m|nm|µm|mm|km|Mm|Gm|Tm|Pm|Hz)\b""")

    fun assertPure(texts: List<String>, where: String = "") {
        for (text in texts) {
            for (fragment in earthly) assertFalse("\"$text\" contains \"$fragment\" $where", fragment in text)
            assertFalse("\"$text\" names an Earth unit $where", earthUnit.containsMatchIn(text))
        }
    }
}
