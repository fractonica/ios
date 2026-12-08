import FractonicaKit
import XCTest

/// SPEC.md §16.5 typed in literally, plus the tables of §16.1, §16.2 and §16.3.
final class SpecLadderVectorTests: XCTestCase {
    private let blink = Level.blink // level 12, ν
    private let xi = Level(13)!
    private let zeta1 = Level(29)! // depth 30
    private let omicron2 = Level(62)!

    /// A double must agree with an exact fraction to the last bits.
    private func assertClose(
        _ value: Double, _ numerator: Double, _ denominator: Double,
        file: StaticString = #filePath, line: UInt = #line
    ) {
        let expected = numerator / denominator
        XCTAssertEqual(value, expected, accuracy: abs(expected) * 1e-14, file: file, line: line)
    }

    /// The table of §16.1 typed in literally (SPEC 3.0.0): level, name,
    /// siblings, period, frequency, band and light in vacuum, four digits, on
    /// the 2010–2028 interval. The rungs the sequence of 3.0.0 moved (L mod 8
    /// = 2 or 3: γ 2.885 y, δ 210.7 d, λ 20.21 s, μ 4.042 s …) are in it, and
    /// μ1 (level 35) is X-ray now: the gamma-ray band begins at ν1.
    private let section16_1: [(level: Int, name: String, siblings: Int, period: String, frequency: String,
                               band: Band, light: String)] = [
        (0, "α", 0, "72.12 y", "439.4 pHz", .noBand, "682.3 Pm"),
        (1, "β", 5, "14.42 y", "2.197 nHz", .noBand, "136.5 Pm"),
        (2, "γ", 5, "2.885 y", "10.98 nHz", .noBand, "27.29 Pm"),
        (3, "δ", 5, "210.7 d", "54.92 nHz", .noBand, "5.458 Pm"),
        (4, "ε", 13, "16.21 d", "714.0 nHz", .noBand, "419.9 Tm"),
        (5, "ζ", 7, "2.316 d", "4.998 µHz", .noBand, "59.98 Tm"),
        (6, "η", 11, "5.052 h", "54.98 µHz", .noBand, "5.453 Tm"),
        (7, "θ", 9, "33.68 min", "494.8 µHz", .noBand, "605.9 Gm"),
        (8, "ι", 4, "8.421 min", "1.979 mHz", .noBand, "151.5 Gm"),
        (9, "κ", 5, "1.684 min", "9.896 mHz", .noBand, "30.29 Gm"),
        (10, "λ", 5, "20.21 s", "49.48 mHz", .noBand, "6.059 Gm"),
        (11, "μ", 5, "4.042 s", "247.4 mHz", .noBand, "1.212 Gm"),
        (12, "ν", 13, "310.9 ms", "3.216 Hz", .noBand, "93.21 Mm"),
        (13, "ξ", 7, "44.42 ms", "22.51 Hz", .audible, "13.32 Mm"),
        (14, "ο", 11, "4.038 ms", "247.7 Hz", .audible, "1.211 Mm"),
        (15, "π", 9, "448.7 µs", "2.229 kHz", .audible, "134.5 km"),
        (16, "ρ", 4, "112.2 µs", "8.915 kHz", .audible, "33.63 km"),
        (17, "σ", 5, "22.43 µs", "44.58 kHz", .radio, "6.725 km"),
        (18, "τ", 5, "4.487 µs", "222.9 kHz", .radio, "1.345 km"),
        (19, "υ", 5, "897.3 ns", "1.114 MHz", .radio, "269.0 m"),
        (20, "φ", 13, "69.02 ns", "14.49 MHz", .radio, "20.69 m"),
        (21, "χ", 7, "9.861 ns", "101.4 MHz", .radio, "2.956 m"),
        (22, "ψ", 11, "896.4 ps", "1.116 GHz", .microwave, "268.7 mm"),
        (23, "ω", 9, "99.60 ps", "10.04 GHz", .microwave, "29.86 mm"),
        (24, "α1", 4, "24.90 ps", "40.16 GHz", .microwave, "7.465 mm"),
        (25, "β1", 5, "4.980 ps", "200.8 GHz", .microwave, "1.493 mm"),
        (26, "γ1", 5, "996.0 fs", "1.004 THz", .infrared, "298.6 µm"),
        (27, "δ1", 5, "199.2 fs", "5.020 THz", .infrared, "59.72 µm"),
        (28, "ε1", 13, "15.32 fs", "65.26 THz", .infrared, "4.594 µm"),
        (29, "ζ1", 7, "2.189 fs", "456.8 THz", .visible, "656.3 nm"),
        (30, "η1", 11, "199.0 as", "5.025 PHz", .ultraviolet, "59.66 nm"),
        (31, "θ1", 9, "22.11 as", "45.22 PHz", .xray, "6.629 nm"),
        (32, "ι1", 4, "5.528 as", "180.9 PHz", .xray, "1.657 nm"),
        (33, "κ1", 5, "1.106 as", "904.5 PHz", .xray, "331.4 pm"),
        (34, "λ1", 5, "221.1 zs", "4.522 EHz", .xray, "66.29 pm"),
        (35, "μ1", 5, "44.22 zs", "22.61 EHz", .xray, "13.26 pm"),
        (36, "ν1", 13, "3.402 zs", "294.0 EHz", .gamma, "1.020 pm"),
        (37, "ξ1", 7, "486.0 ys", "2.058 ZHz", .gamma, "145.7 fm"),
        (38, "ο1", 11, "44.18 ys", "22.63 ZHz", .gamma, "13.24 fm"),
        (39, "π1", 9, "4.909 ys", "203.7 ZHz", .gamma, "1.472 fm"),
        (40, "ρ1", 4, "1.227 ys", "814.9 ZHz", .gamma, "367.9 am"),
        (41, "σ1", 5, "2.454 × 10⁻²⁵ s", "4.074 YHz", .gamma, "73.58 am"),
        (42, "τ1", 5, "4.909 × 10⁻²⁶ s", "20.37 YHz", .gamma, "14.72 am"),
        (43, "υ1", 5, "9.818 × 10⁻²⁷ s", "101.9 YHz", .gamma, "2.943 am"),
        (44, "φ1", 13, "7.552 × 10⁻²⁸ s", "1.324 × 10²⁷ Hz", .gamma, "226.4 zm"),
        (45, "χ1", 7, "1.079 × 10⁻²⁸ s", "9.269 × 10²⁷ Hz", .gamma, "32.34 zm"),
        (46, "ψ1", 11, "9.808 × 10⁻³⁰ s", "1.020 × 10²⁹ Hz", .gamma, "2.940 zm"),
        (47, "ω1", 9, "1.090 × 10⁻³⁰ s", "9.176 × 10²⁹ Hz", .noBand, "326.7 ym"),
        (48, "α2", 4, "2.724 × 10⁻³¹ s", "3.671 × 10³⁰ Hz", .noBand, "81.68 ym"),
        (49, "β2", 5, "5.449 × 10⁻³² s", "1.835 × 10³¹ Hz", .noBand, "16.34 ym"),
        (50, "γ2", 5, "1.090 × 10⁻³² s", "9.176 × 10³¹ Hz", .noBand, "3.267 ym"),
        (51, "δ2", 5, "2.180 × 10⁻³³ s", "4.588 × 10³² Hz", .noBand, "6.534 × 10⁻²⁵ m"),
        (52, "ε2", 13, "1.677 × 10⁻³⁴ s", "5.965 × 10³³ Hz", .noBand, "5.026 × 10⁻²⁶ m"),
        (53, "ζ2", 7, "2.395 × 10⁻³⁵ s", "4.175 × 10³⁴ Hz", .noBand, "7.180 × 10⁻²⁷ m"),
        (54, "η2", 11, "2.177 × 10⁻³⁶ s", "4.593 × 10³⁵ Hz", .noBand, "6.528 × 10⁻²⁸ m"),
        (55, "θ2", 9, "2.419 × 10⁻³⁷ s", "4.133 × 10³⁶ Hz", .noBand, "7.253 × 10⁻²⁹ m"),
        (56, "ι2", 4, "6.048 × 10⁻³⁸ s", "1.653 × 10³⁷ Hz", .noBand, "1.813 × 10⁻²⁹ m"),
        (57, "κ2", 5, "1.210 × 10⁻³⁸ s", "8.267 × 10³⁷ Hz", .noBand, "3.626 × 10⁻³⁰ m"),
        (58, "λ2", 5, "2.419 × 10⁻³⁹ s", "4.133 × 10³⁸ Hz", .noBand, "7.253 × 10⁻³¹ m"),
        (59, "μ2", 5, "4.839 × 10⁻⁴⁰ s", "2.067 × 10³⁹ Hz", .noBand, "1.451 × 10⁻³¹ m"),
        (60, "ν2", 13, "3.722 × 10⁻⁴¹ s", "2.687 × 10⁴⁰ Hz", .noBand, "1.116 × 10⁻³² m"),
        (61, "ξ2", 7, "5.317 × 10⁻⁴² s", "1.881 × 10⁴¹ Hz", .noBand, "1.594 × 10⁻³³ m"),
        (62, "ο2", 11, "4.834 × 10⁻⁴³ s", "2.069 × 10⁴² Hz", .noBand, "1.449 × 10⁻³⁴ m"),
    ]

    func testSection16_1Table() throws {
        XCTAssertEqual(section16_1.count, Level.count)
        for row in section16_1 {
            let level = try XCTUnwrap(Level(row.level))
            XCTAssertEqual(level.name, row.name, "\(row.level)")
            XCTAssertEqual(level.siblings, row.siblings, "\(row.level)")
            XCTAssertEqual(level.periodText(), row.period, "\(row.level)")
            XCTAssertEqual(level.frequencyText(), row.frequency, "\(row.level)")
            XCTAssertEqual(level.band(), row.band, "\(row.level)")
            XCTAssertEqual(level.lengthText(), row.light, "\(row.level)")
        }
    }

    func testReferenceInterval() {
        // "In the reference interval, I = 568,972,877,000 ms"
        XCTAssertEqual(SarosInterval.reference.numerator, 568_972_877_000)
        XCTAssertEqual(SarosInterval.reference.denominator, 1)
    }

    func testPeriodsAndFrequencies() throws {
        // T(12), the Blink: 51724807/166359375 s = 310.922 ms
        assertClose(blink.periodSeconds(), 51_724_807, 166_359_375)
        assertClose(try blink.period().value, 51_724_807, 166_359_375)
        XCTAssertEqual(blink.periodText(digits: 6), "310.922 ms")
        XCTAssertEqual(try blink.period().text(.time, digits: 6), "310.922 ms")

        // f(13), ξ: 1164515625/51724807 Hz = 22.5137 Hz
        assertClose(xi.frequencyHertz(), 1_164_515_625, 51_724_807)
        assertClose(try xi.frequency().value, 1_164_515_625, 51_724_807)
        XCTAssertEqual(xi.frequencyText(digits: 6), "22.5137 Hz")

        // f(62), ο2: 107008321717714395645982788862060546875000000000000/51724807 Hz = 2.0688 × 10⁴² Hz
        assertClose(omicron2.frequencyHertz(), 1.07008321717714395645982788862060546875e50, 51_724_807)
        XCTAssertEqual(omicron2.frequencyText(digits: 5), "2.0688 × 10⁴² Hz")
        XCTAssertEqual(omicron2.name, "ο2")

        // The 17 exact digits of T(12): 0.31092208058758…
        let period = try blink.period()
        XCTAssertTrue((10_000_000_000_000_000 ..< 100_000_000_000_000_000).contains(period.mantissa))
        XCTAssertEqual(period.exponent, -17)
    }

    func testLengths() throws {
        // length(12), light in vacuum: 2215243861443658/23765625 m = 93,212.1 km
        assertClose(blink.lengthMetres(), 2_215_243_861_443_658, 23_765_625)
        assertClose(try blink.length().value, 2_215_243_861_443_658, 23_765_625)
        XCTAssertEqual(blink.lengthText(digits: 6), "93.2121 Mm")
        XCTAssertEqual(blink.lengthText(), "93.21 Mm")

        // length(12, air): 2534515543/23765625 m = 106.646 m
        assertClose(blink.lengthMetres(speed: Medium.air.speed), 2_534_515_543, 23_765_625)
        XCTAssertEqual(blink.lengthText(speed: Medium.air.speed, digits: 6), "106.646 m")

        // length(12, nerve): 413798456/11090625 m = 37.3107 m
        assertClose(blink.lengthMetres(speed: Medium.nerve.speed), 413_798_456, 11_090_625)
        XCTAssertEqual(blink.lengthText(speed: Medium.nerve.speed, digits: 6), "37.3107 m")

        // length(12, chemical): 51724807/166359375000 m = 310.922 µm
        assertClose(blink.lengthMetres(speed: Medium.chemical.speed), 51_724_807, 166_359_375_000)
        XCTAssertEqual(blink.lengthText(speed: Medium.chemical.speed, digits: 6), "310.922 µm")

        // length(29), ζ1, light in vacuum: 1107621930721829/1687759133607421875000 m = 656.268 nm
        assertClose(zeta1.lengthMetres(), 1_107_621_930_721_829, 1.687759133607421875e21)
        XCTAssertEqual(zeta1.lengthText(digits: 6), "656.268 nm")
        XCTAssertEqual(zeta1.name, "ζ1")
        XCTAssertEqual(zeta1.depth, 30)
    }

    func testMeanInterval() throws {
        // "On the mean interval of Saros 141, 39,259,007,522,784 / 69 ms:
        //  f(12) = 250529296875/77894856196 Hz, which is 3.21625 Hz, and T(12) is 310.921 ms"
        let mean = clock.meanInterval
        XCTAssertEqual(mean.numerator, 39_259_007_522_784)
        XCTAssertEqual(mean.denominator, 69)
        assertClose(blink.frequencyHertz(mean), 250_529_296_875, 77_894_856_196)
        XCTAssertEqual(blink.frequencyText(mean, digits: 6), "3.21625 Hz")
        XCTAssertEqual(blink.periodText(mean, digits: 6), "310.921 ms")

        // The interval that holds A is the 2010 – 2028 one: the reference.
        let held = try clock.interval(at: Vector.a)
        XCTAssertEqual(blink.periodText(held, digits: 6), "310.922 ms")
        assertClose(blink.periodSeconds(held), 51_724_807, 166_359_375)
    }

    func testSection16_3Media() {
        XCTAssertEqual(Medium.allCases.map(\.id), [
            "vacuum", "bounded", "diamond", "water", "air", "nerve", "chemical",
        ])
        XCTAssertEqual(Medium.allCases.map(\.name), [
            "Light in vacuum", "Light in bounded medium", "Diamond sound", "Water sound", "Air sound",
            "Nerve conduction", "Chemical transport",
        ])
        XCTAssertEqual(Medium.allCases.map(\.phase), [
            "Vacuum", "Vacuum + solid", "Solid", "Liquid", "Gas", "Solid + liquid", "Liquid + gas + solid",
        ])
        XCTAssertEqual(Medium.vacuum.speed, Speed(numerator: 299_792_458))
        XCTAssertEqual(Medium.bounded.speed, Speed(numerator: 200_000_000))
        XCTAssertEqual(Medium.air.speed, Speed(numerator: 343))
        XCTAssertEqual(Medium.chemical.speed, Speed(numerator: 1, denominator: 1000))
        XCTAssertEqual(Speed.light, Medium.vacuum.speed)
    }

    func testSection16_2Bands() throws {
        // "Depth 30 (ζ1) is red light, 656.3 nm."
        XCTAssertEqual(zeta1.band(), .visible)
        XCTAssertEqual(zeta1.lengthText(), "656.3 nm")
        // The Blink is 3.2 Hz: below 20 Hz, no band. ξ is 22.5 Hz: audible.
        XCTAssertEqual(blink.band(), .noBand)
        XCTAssertEqual(xi.band(), .audible)
        XCTAssertEqual(Band.allCases.map(\.name), [
            // The core said "—" for no band until it took design ruling 4's words.
            "no band", "audible", "radio", "microwave", "infrared", "visible", "ultraviolet", "X-ray", "gamma ray",
        ])
        // Going down the ladder the bands never go back.
        let order = Band.allCases
        var last = 0
        var seen = Set<Band>()
        for level in Level.all {
            let band = level.band()
            seen.insert(band)
            guard band != .noBand else { continue }
            let rank = try XCTUnwrap(order.firstIndex(of: band))
            XCTAssertGreaterThanOrEqual(rank, last, "\(level)")
            last = rank
        }
        XCTAssertEqual(seen, Set(Band.allCases))
    }

    func testSection16_4Devices() throws {
        // One Blink on a 1 MHz timer: round(T(12) × 10⁶) = round(310922.08…) ticks.
        XCTAssertEqual(try blink.deviceTicks(rate: 1_000_000), 310_922)
        // ξ (22.5 Hz) on a 48 kHz, 32-bit oscillator: round(f × 2³² / 48000).
        let step = try xi.deviceStep(rate: 48000, bits: 32)
        XCTAssertEqual(Double(step), (1_164_515_625.0 / 51_724_807.0) * 4_294_967_296.0 / 48000.0, accuracy: 0.5)
        // "A period of less than half a tick cannot be counted. A frequency
        //  above half the sample rate cannot be made": refused, not rounded.
        XCTAssertThrows(.refused, try zeta1.deviceTicks(rate: 1_000_000))
        XCTAssertThrows(.refused, try zeta1.deviceStep(rate: 48000, bits: 32))
        XCTAssertThrows(.invalidArgument, try blink.deviceTicks(rate: 0))
        XCTAssertThrows(.invalidArgument, try blink.deviceStep(rate: 48000, bits: 65))
    }

    func testZeroIntervalIsRefused() {
        let zero = SarosInterval(numerator: 0)
        XCTAssertThrows(.invalidArgument, try blink.period(zero))
        XCTAssertThrows(.invalidArgument, try blink.frequency(zero))
        XCTAssertThrows(.invalidArgument, try blink.length(zero))
        XCTAssertEqual(blink.periodText(zero), "")
        XCTAssertEqual(blink.periodSeconds(zero), 0)
        XCTAssertEqual(blink.band(zero), .noBand)
    }

    func testAlphaInterval() {
        // interval = alpha / 4: an Alpha of four reference intervals is the reference scale.
        let nominal = SarosInterval(alphaMilliseconds: 4 * 568_972_877_000)
        XCTAssertEqual(blink.periodText(nominal, digits: 6), "310.922 ms")
    }

    func testCallerQuantityIsWrittenByTheCore() throws {
        // A value of the caller's own goes through frc_format_quantity: the
        // edges of SPEC §16.2 and a device's rate.
        XCTAssertEqual(try XCTUnwrap(Quantity(digits: 4, exponent: 14)).text(.frequency, digits: 3), "400 THz")
        XCTAssertEqual(try XCTUnwrap(Quantity(digits: 79, exponent: 13)).text(.frequency, digits: 3), "790 THz")
        XCTAssertEqual(try XCTUnwrap(Quantity(digits: 48, exponent: 3)).text(.frequency, digits: 2), "48 kHz")
        XCTAssertEqual(try XCTUnwrap(Quantity(digits: 1, exponent: 6)).text(.frequency, digits: 1), "1 MHz")
        XCTAssertEqual(try XCTUnwrap(Quantity(digits: 4, exponent: 14)).value, 4e14, accuracy: 1)
        XCTAssertNil(Quantity(digits: 0, exponent: 0))
    }
}
