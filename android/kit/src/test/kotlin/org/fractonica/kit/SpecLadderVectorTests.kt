package org.fractonica.kit

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** SPEC.md §16.5 typed in literally, plus the tables of §16.1, §16.2 and §16.3. */
class SpecLadderVectorTests {
    private val blink = Level.blink // level 12, ν
    private val xi = Level.of(13)!!
    private val zeta1 = Level.of(29)!! // depth 30
    private val omicron2 = Level.of(62)!!

    /** A double must agree with an exact fraction to the last bits. */
    private fun assertClose(value: Double, numerator: Double, denominator: Double) {
        val expected = numerator / denominator
        assertEquals(expected, value, abs(expected) * 1e-14)
    }

    private class Rung(
        val level: Int, val name: String, val siblings: Int, val period: String, val frequency: String, val band: Band, val light: String,
    )

    /**
     * The table of §16.1 typed in literally (SPEC 3.0.0): level, name, siblings, period, frequency, band and light in vacuum,
     * four digits, on the 2010–2028 interval. The rungs the sequence of 3.0.0 moved (L mod 8 = 2 or 3: γ 2.885 y, δ 210.7 d,
     * λ 20.21 s, μ 4.042 s …) are in it, and μ1 (level 35) is X-ray now: the gamma-ray band begins at ν1.
     */
    private val section16_1 = listOf(
        Rung(0, "α", 0, "72.12 y", "439.4 pHz", Band.NoBand, "682.3 Pm"),
        Rung(1, "β", 5, "14.42 y", "2.197 nHz", Band.NoBand, "136.5 Pm"),
        Rung(2, "γ", 5, "2.885 y", "10.98 nHz", Band.NoBand, "27.29 Pm"),
        Rung(3, "δ", 5, "210.7 d", "54.92 nHz", Band.NoBand, "5.458 Pm"),
        Rung(4, "ε", 13, "16.21 d", "714.0 nHz", Band.NoBand, "419.9 Tm"),
        Rung(5, "ζ", 7, "2.316 d", "4.998 µHz", Band.NoBand, "59.98 Tm"),
        Rung(6, "η", 11, "5.052 h", "54.98 µHz", Band.NoBand, "5.453 Tm"),
        Rung(7, "θ", 9, "33.68 min", "494.8 µHz", Band.NoBand, "605.9 Gm"),
        Rung(8, "ι", 4, "8.421 min", "1.979 mHz", Band.NoBand, "151.5 Gm"),
        Rung(9, "κ", 5, "1.684 min", "9.896 mHz", Band.NoBand, "30.29 Gm"),
        Rung(10, "λ", 5, "20.21 s", "49.48 mHz", Band.NoBand, "6.059 Gm"),
        Rung(11, "μ", 5, "4.042 s", "247.4 mHz", Band.NoBand, "1.212 Gm"),
        Rung(12, "ν", 13, "310.9 ms", "3.216 Hz", Band.NoBand, "93.21 Mm"),
        Rung(13, "ξ", 7, "44.42 ms", "22.51 Hz", Band.Audible, "13.32 Mm"),
        Rung(14, "ο", 11, "4.038 ms", "247.7 Hz", Band.Audible, "1.211 Mm"),
        Rung(15, "π", 9, "448.7 µs", "2.229 kHz", Band.Audible, "134.5 km"),
        Rung(16, "ρ", 4, "112.2 µs", "8.915 kHz", Band.Audible, "33.63 km"),
        Rung(17, "σ", 5, "22.43 µs", "44.58 kHz", Band.Radio, "6.725 km"),
        Rung(18, "τ", 5, "4.487 µs", "222.9 kHz", Band.Radio, "1.345 km"),
        Rung(19, "υ", 5, "897.3 ns", "1.114 MHz", Band.Radio, "269.0 m"),
        Rung(20, "φ", 13, "69.02 ns", "14.49 MHz", Band.Radio, "20.69 m"),
        Rung(21, "χ", 7, "9.861 ns", "101.4 MHz", Band.Radio, "2.956 m"),
        Rung(22, "ψ", 11, "896.4 ps", "1.116 GHz", Band.Microwave, "268.7 mm"),
        Rung(23, "ω", 9, "99.60 ps", "10.04 GHz", Band.Microwave, "29.86 mm"),
        Rung(24, "α1", 4, "24.90 ps", "40.16 GHz", Band.Microwave, "7.465 mm"),
        Rung(25, "β1", 5, "4.980 ps", "200.8 GHz", Band.Microwave, "1.493 mm"),
        Rung(26, "γ1", 5, "996.0 fs", "1.004 THz", Band.Infrared, "298.6 µm"),
        Rung(27, "δ1", 5, "199.2 fs", "5.020 THz", Band.Infrared, "59.72 µm"),
        Rung(28, "ε1", 13, "15.32 fs", "65.26 THz", Band.Infrared, "4.594 µm"),
        Rung(29, "ζ1", 7, "2.189 fs", "456.8 THz", Band.Visible, "656.3 nm"),
        Rung(30, "η1", 11, "199.0 as", "5.025 PHz", Band.Ultraviolet, "59.66 nm"),
        Rung(31, "θ1", 9, "22.11 as", "45.22 PHz", Band.Xray, "6.629 nm"),
        Rung(32, "ι1", 4, "5.528 as", "180.9 PHz", Band.Xray, "1.657 nm"),
        Rung(33, "κ1", 5, "1.106 as", "904.5 PHz", Band.Xray, "331.4 pm"),
        Rung(34, "λ1", 5, "221.1 zs", "4.522 EHz", Band.Xray, "66.29 pm"),
        Rung(35, "μ1", 5, "44.22 zs", "22.61 EHz", Band.Xray, "13.26 pm"),
        Rung(36, "ν1", 13, "3.402 zs", "294.0 EHz", Band.Gamma, "1.020 pm"),
        Rung(37, "ξ1", 7, "486.0 ys", "2.058 ZHz", Band.Gamma, "145.7 fm"),
        Rung(38, "ο1", 11, "44.18 ys", "22.63 ZHz", Band.Gamma, "13.24 fm"),
        Rung(39, "π1", 9, "4.909 ys", "203.7 ZHz", Band.Gamma, "1.472 fm"),
        Rung(40, "ρ1", 4, "1.227 ys", "814.9 ZHz", Band.Gamma, "367.9 am"),
        Rung(41, "σ1", 5, "2.454 × 10⁻²⁵ s", "4.074 YHz", Band.Gamma, "73.58 am"),
        Rung(42, "τ1", 5, "4.909 × 10⁻²⁶ s", "20.37 YHz", Band.Gamma, "14.72 am"),
        Rung(43, "υ1", 5, "9.818 × 10⁻²⁷ s", "101.9 YHz", Band.Gamma, "2.943 am"),
        Rung(44, "φ1", 13, "7.552 × 10⁻²⁸ s", "1.324 × 10²⁷ Hz", Band.Gamma, "226.4 zm"),
        Rung(45, "χ1", 7, "1.079 × 10⁻²⁸ s", "9.269 × 10²⁷ Hz", Band.Gamma, "32.34 zm"),
        Rung(46, "ψ1", 11, "9.808 × 10⁻³⁰ s", "1.020 × 10²⁹ Hz", Band.Gamma, "2.940 zm"),
        Rung(47, "ω1", 9, "1.090 × 10⁻³⁰ s", "9.176 × 10²⁹ Hz", Band.NoBand, "326.7 ym"),
        Rung(48, "α2", 4, "2.724 × 10⁻³¹ s", "3.671 × 10³⁰ Hz", Band.NoBand, "81.68 ym"),
        Rung(49, "β2", 5, "5.449 × 10⁻³² s", "1.835 × 10³¹ Hz", Band.NoBand, "16.34 ym"),
        Rung(50, "γ2", 5, "1.090 × 10⁻³² s", "9.176 × 10³¹ Hz", Band.NoBand, "3.267 ym"),
        Rung(51, "δ2", 5, "2.180 × 10⁻³³ s", "4.588 × 10³² Hz", Band.NoBand, "6.534 × 10⁻²⁵ m"),
        Rung(52, "ε2", 13, "1.677 × 10⁻³⁴ s", "5.965 × 10³³ Hz", Band.NoBand, "5.026 × 10⁻²⁶ m"),
        Rung(53, "ζ2", 7, "2.395 × 10⁻³⁵ s", "4.175 × 10³⁴ Hz", Band.NoBand, "7.180 × 10⁻²⁷ m"),
        Rung(54, "η2", 11, "2.177 × 10⁻³⁶ s", "4.593 × 10³⁵ Hz", Band.NoBand, "6.528 × 10⁻²⁸ m"),
        Rung(55, "θ2", 9, "2.419 × 10⁻³⁷ s", "4.133 × 10³⁶ Hz", Band.NoBand, "7.253 × 10⁻²⁹ m"),
        Rung(56, "ι2", 4, "6.048 × 10⁻³⁸ s", "1.653 × 10³⁷ Hz", Band.NoBand, "1.813 × 10⁻²⁹ m"),
        Rung(57, "κ2", 5, "1.210 × 10⁻³⁸ s", "8.267 × 10³⁷ Hz", Band.NoBand, "3.626 × 10⁻³⁰ m"),
        Rung(58, "λ2", 5, "2.419 × 10⁻³⁹ s", "4.133 × 10³⁸ Hz", Band.NoBand, "7.253 × 10⁻³¹ m"),
        Rung(59, "μ2", 5, "4.839 × 10⁻⁴⁰ s", "2.067 × 10³⁹ Hz", Band.NoBand, "1.451 × 10⁻³¹ m"),
        Rung(60, "ν2", 13, "3.722 × 10⁻⁴¹ s", "2.687 × 10⁴⁰ Hz", Band.NoBand, "1.116 × 10⁻³² m"),
        Rung(61, "ξ2", 7, "5.317 × 10⁻⁴² s", "1.881 × 10⁴¹ Hz", Band.NoBand, "1.594 × 10⁻³³ m"),
        Rung(62, "ο2", 11, "4.834 × 10⁻⁴³ s", "2.069 × 10⁴² Hz", Band.NoBand, "1.449 × 10⁻³⁴ m"),
    )

    @Test
    fun section16_1Table() {
        assertEquals(Level.count, section16_1.size)
        for (row in section16_1) {
            val level = Level.of(row.level)!!
            assertEquals("${row.level}", row.name, level.name)
            assertEquals("${row.level}", row.siblings, level.siblings)
            assertEquals("${row.level}", row.period, level.periodText())
            assertEquals("${row.level}", row.frequency, level.frequencyText())
            assertEquals("${row.level}", row.band, level.band())
            assertEquals("${row.level}", row.light, level.lengthText())
        }
    }

    @Test
    fun referenceInterval() {
        // "In the reference interval, I = 568,972,877,000 ms"
        assertEquals(568_972_877_000L, SarosInterval.reference.numerator)
        assertEquals(1, SarosInterval.reference.denominator)
    }

    @Test
    fun periodsAndFrequencies() {
        // T(12), the Blink: 51724807/166359375 s = 310.922 ms
        assertClose(blink.periodSeconds(), 51_724_807.0, 166_359_375.0)
        assertClose(blink.period().value, 51_724_807.0, 166_359_375.0)
        assertEquals("310.922 ms", blink.periodText(digits = 6))
        assertEquals("310.922 ms", blink.period().text(QuantityKind.Time, digits = 6))

        // f(13), ξ: 1164515625/51724807 Hz = 22.5137 Hz
        assertClose(xi.frequencyHertz(), 1_164_515_625.0, 51_724_807.0)
        assertClose(xi.frequency().value, 1_164_515_625.0, 51_724_807.0)
        assertEquals("22.5137 Hz", xi.frequencyText(digits = 6))

        // f(62), ο2: 107008321717714395645982788862060546875000000000000/51724807 Hz = 2.0688 × 10⁴² Hz
        assertClose(omicron2.frequencyHertz(), 1.07008321717714395645982788862060546875e50, 51_724_807.0)
        assertEquals("2.0688 × 10⁴² Hz", omicron2.frequencyText(digits = 5))
        assertEquals("ο2", omicron2.name)

        // The 17 exact digits of T(12): 0.31092208058758…
        val period = blink.period()
        assertTrue((10_000_000_000_000_000 until 100_000_000_000_000_000).contains(period.mantissa))
        assertEquals(-17, period.exponent)
    }

    @Test
    fun lengths() {
        // length(12), light in vacuum: 2215243861443658/23765625 m = 93,212.1 km
        assertClose(blink.lengthMetres(), 2_215_243_861_443_658.0, 23_765_625.0)
        assertClose(blink.length().value, 2_215_243_861_443_658.0, 23_765_625.0)
        assertEquals("93.2121 Mm", blink.lengthText(digits = 6))
        assertEquals("93.21 Mm", blink.lengthText())

        // length(12, air): 2534515543/23765625 m = 106.646 m
        assertClose(blink.lengthMetres(speed = Medium.Air.speed), 2_534_515_543.0, 23_765_625.0)
        assertEquals("106.646 m", blink.lengthText(speed = Medium.Air.speed, digits = 6))

        // length(12, nerve): 413798456/11090625 m = 37.3107 m
        assertClose(blink.lengthMetres(speed = Medium.Nerve.speed), 413_798_456.0, 11_090_625.0)
        assertEquals("37.3107 m", blink.lengthText(speed = Medium.Nerve.speed, digits = 6))

        // length(12, chemical): 51724807/166359375000 m = 310.922 µm
        assertClose(blink.lengthMetres(speed = Medium.Chemical.speed), 51_724_807.0, 166_359_375_000.0)
        assertEquals("310.922 µm", blink.lengthText(speed = Medium.Chemical.speed, digits = 6))

        // length(29), ζ1, light in vacuum: 1107621930721829/1687759133607421875000 m = 656.268 nm
        assertClose(zeta1.lengthMetres(), 1_107_621_930_721_829.0, 1.687759133607421875e21)
        assertEquals("656.268 nm", zeta1.lengthText(digits = 6))
        assertEquals("ζ1", zeta1.name)
        assertEquals(30, zeta1.depth)
    }

    @Test
    fun meanInterval() {
        // "On the mean interval of Saros 141, 39,259,007,522,784 / 69 ms:
        //  f(12) = 250529296875/77894856196 Hz, which is 3.21625 Hz, and T(12) is 310.921 ms"
        val mean = clock.meanInterval
        assertEquals(39_259_007_522_784L, mean.numerator)
        assertEquals(69, mean.denominator)
        assertClose(blink.frequencyHertz(mean), 250_529_296_875.0, 77_894_856_196.0)
        assertEquals("3.21625 Hz", blink.frequencyText(mean, digits = 6))
        assertEquals("310.921 ms", blink.periodText(mean, digits = 6))

        // The interval that holds A is the 2010 – 2028 one: the reference.
        val held = clock.interval(at = Vector.a)
        assertEquals("310.922 ms", blink.periodText(held, digits = 6))
        assertClose(blink.periodSeconds(held), 51_724_807.0, 166_359_375.0)
    }

    @Test
    fun section16_3Media() {
        assertEquals(listOf(
            "vacuum", "bounded", "diamond", "water", "air", "nerve", "chemical",
        ), Medium.entries.map { it.id })
        assertEquals(listOf(
            "Light in vacuum", "Light in bounded medium", "Diamond sound", "Water sound", "Air sound",
            "Nerve conduction", "Chemical transport",
        ), Medium.entries.map { it.name })
        assertEquals(listOf(
            "Vacuum", "Vacuum + solid", "Solid", "Liquid", "Gas", "Solid + liquid", "Liquid + gas + solid",
        ), Medium.entries.map { it.phase })
        assertEquals(Speed(numerator = 299_792_458), Medium.Vacuum.speed)
        assertEquals(Speed(numerator = 200_000_000), Medium.Bounded.speed)
        assertEquals(Speed(numerator = 343), Medium.Air.speed)
        assertEquals(Speed(numerator = 1, denominator = 1000), Medium.Chemical.speed)
        assertEquals(Medium.Vacuum.speed, Speed.light)
    }

    @Test
    fun section16_2Bands() {
        // "Depth 30 (ζ1) is red light, 656.3 nm."
        assertEquals(Band.Visible, zeta1.band())
        assertEquals("656.3 nm", zeta1.lengthText())
        // The Blink is 3.2 Hz: below 20 Hz, no band. ξ is 22.5 Hz: audible.
        assertEquals(Band.NoBand, blink.band())
        assertEquals(Band.Audible, xi.band())
        assertEquals(listOf(
            // The core said "—" for no band until it took design ruling 4's words.
            "no band", "audible", "radio", "microwave", "infrared", "visible", "ultraviolet", "X-ray", "gamma ray",
        ), Band.entries.map { it.name })
        // Going down the ladder the bands never go back.
        val order = Band.entries
        var last = 0
        val seen = mutableSetOf<Band>()
        for (level in Level.all) {
            val band = level.band()
            seen += band
            if (band == Band.NoBand) continue
            val rank = order.indexOf(band)
            assertTrue("$level", rank >= last)
            last = rank
        }
        assertEquals(Band.entries.toSet(), seen)
    }

    @Test
    fun section16_4Devices() {
        // One Blink on a 1 MHz timer: round(T(12) × 10⁶) = round(310922.08…) ticks.
        assertEquals(310_922, blink.deviceTicks(rate = 1_000_000))
        // ξ (22.5 Hz) on a 48 kHz, 32-bit oscillator: round(f × 2³² / 48000).
        val step = xi.deviceStep(rate = 48000, bits = 32)
        assertEquals((1_164_515_625.0 / 51_724_807.0) * 4_294_967_296.0 / 48000.0, step.toDouble(), 0.5)
        // "A period of less than half a tick cannot be counted. A frequency
        //  above half the sample rate cannot be made": refused, not rounded.
        assertRefused<FractonicaException.Refused> { zeta1.deviceTicks(rate = 1_000_000) }
        assertRefused<FractonicaException.Refused> { zeta1.deviceStep(rate = 48000, bits = 32) }
        assertRefused<FractonicaException.InvalidArgument> { blink.deviceTicks(rate = 0) }
        assertRefused<FractonicaException.InvalidArgument> { blink.deviceStep(rate = 48000, bits = 65) }
    }

    @Test
    fun zeroIntervalIsRefused() {
        val zero = SarosInterval(numerator = 0)
        assertRefused<FractonicaException.InvalidArgument> { blink.period(zero) }
        assertRefused<FractonicaException.InvalidArgument> { blink.frequency(zero) }
        assertRefused<FractonicaException.InvalidArgument> { blink.length(zero) }
        assertEquals("", blink.periodText(zero))
        assertEquals(0.0, blink.periodSeconds(zero), 0.0)
        assertEquals(Band.NoBand, blink.band(zero))
    }

    @Test
    fun alphaInterval() {
        // interval = alpha / 4: an Alpha of four reference intervals is the reference scale.
        val nominal = SarosInterval.ofAlpha(4 * 568_972_877_000)
        assertEquals("310.922 ms", blink.periodText(nominal, digits = 6))
    }

    @Test
    fun callerQuantityIsWrittenByTheCore() {
        // A value of the caller's own goes through frc_format_quantity: the
        // edges of SPEC §16.2 and a device's rate.
        assertEquals("400 THz", Quantity.of(digits = 4, exponent = 14)!!.text(QuantityKind.Frequency, digits = 3))
        assertEquals("790 THz", Quantity.of(digits = 79, exponent = 13)!!.text(QuantityKind.Frequency, digits = 3))
        assertEquals("48 kHz", Quantity.of(digits = 48, exponent = 3)!!.text(QuantityKind.Frequency, digits = 2))
        assertEquals("1 MHz", Quantity.of(digits = 1, exponent = 6)!!.text(QuantityKind.Frequency, digits = 1))
        assertEquals(4e14, Quantity.of(digits = 4, exponent = 14)!!.value, 1.0)
        assertNull(Quantity.of(digits = 0, exponent = 0))
    }
}
