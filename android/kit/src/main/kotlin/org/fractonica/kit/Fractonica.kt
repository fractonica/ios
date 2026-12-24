package org.fractonica.kit

/** Facts about the library itself, and the texts that belong to no type. */
object Fractonica {
    /** Version of the C core this kit is linked with, e.g. `"0.2.0"`. */
    val coreVersion: String by lazy { Native.coreVersion() }

    /** Version of SPEC.md the core implements, e.g. `"3.0.0"`. */
    val specVersion: String by lazy { Native.specVersion() }

    /** Fracton ordinal (SPEC §15.2): `"Monofracton"` (1) ... `"Icosafracton"` (20); beyond that `"#25"`. */
    fun ordinal(n: Int): String = Native.formatOrdinal(n)

    /**
     * Any text of this library as plain ASCII, for logs and for places that cannot show Greek: `α β γ δ ε ζ η …` become
     * `a b g d e z h …`, `−` becomes `-`, `⬠` becomes `P`. [FractonicaDate.parse] reads the result back.
     */
    fun ascii(text: String): String = Native.toAscii(text.encodeToByteArray())

    /**
     * The name of the Helion numbered [number] in its Nuclide (SPEC §15.7): `"Adam"` (1), `"Abraham"` (21), `"Jesse"` (34),
     * `"Joseph III"` (76), `"Jesus"` (77). It goes beside the Helion's number, never instead of it. Plain ASCII, at most 13
     * characters; a display may set it in capitals. `null` for a number outside 1...77.
     */
    fun helionName(number: Int): String? = attempt { Native.formatHelionName(number) }

    /**
     * A whole number with its digits in groups of three, separated by U+202F NARROW NO-BREAK SPACE, as every grouped number
     * of the core is written: `"999"`, `"1 000"`, `"58 500"`. Use it for every bare count on screen.
     */
    fun count(n: Long): String = Native.formatCount(n)

    /**
     * A signed whole number grouped the same way, U+2212 before a negative one: `"4 820"`, `"−3"`, `"0"` (never `"−0"`).
     * Sync numbers before the anchor are negative.
     */
    fun countSigned(signed: Long): String = Native.formatCountSigned(signed)

    /**
     * The word `"light"` alone: what [Level.lightSpanText] appends after a space, for a view that sets it in a style of its
     * own (design/README.md ruling 2).
     */
    val lightWord: String by lazy { Native.formatLightWord() }

    /**
     * A number in octal, at least [digits] digits (1...22, zero-padded on the left), U+2212 before a negative one; [grouped]
     * separates groups of three from the right with U+202F (SPEC §18.2): `302 421 515 004 700`.
     * @throws FractonicaException.InvalidArgument for digits outside 1...22.
     */
    fun octal(value: Long, digits: Int, grouped: Boolean = true): String = Native.formatOctal(value, digits, grouped)

    /**
     * An Earth duration: `"23 min 53 s"`, `"1 h 2 min"`, `"3 d 4 h"`, `"0.4 s"`, `"9.27 s"`.
     *
     * Rounded ONCE, then worded: below 9.995 s to the hundredth (trailing zeros dropped); from there the leading unit is the
     * largest that fits (d, h, min, s) and the duration is rounded, a half going up, to the finest of [maxParts] consecutive
     * units, zero parts not written. So 59.6 s is `"1 min"`, never `"60 s"`. **Earth mode only.**
     * @param maxParts 1...4 (`null`: 2).
     */
    fun duration(microseconds: Long, maxParts: Int? = null): String = Native.formatDuration(microseconds, maxParts ?: 0)
}
