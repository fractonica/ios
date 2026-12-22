import Foundation
import FractonicaClient
import FractonicaKit
import FractonicaRecords

/// What a value of a board says on screen. Pure mode shows only Fractonica
/// (rule 2 of AGENTS.md), so what a board tells in an Earth unit is said in
/// another way there, as the dashboard of `devices` says it
/// (`device-units.ts`):
///
/// - a time is a span, a rate is cycles per Blink, both the core's words;
/// - a share is light on a hairline and never a number;
/// - a quantity the core has no unit for (a voltage, a weight, a
///   temperature) is the bare number the board told;
/// - counts are counts.
///
/// Earth mode adds the value in its own unit.
struct QuantityText: Equatable, Sendable {
    /// The value in either mode; `nil` for a share.
    var text: String?
    /// `⊕ 200 ms`: Earth mode only.
    var earth: String?
    /// How much of the line is lit, 0...1, for a share.
    var share: Double?
    /// `0xRRGGBB`, for a colour.
    var colour: Int64?

    /// What assistive technology says: the same, and a share as so many of 100.
    var spoken: String {
        [text ?? share.map { "\(Int(($0 * 100).rounded())) of 100" }, earth].compactMap { $0 }.joined(separator: ", ")
    }

    /// A value the board has not told yet.
    static let untold = QuantityText(text: "—")

    /// - Parameter value: as the board tells it: a number in the catalog's unit, a word, a yes or no.
    static func write(
        _ value: JSONValue?, of field: CatalogField, _ capability: String, clock: Catalogue, now: Instant, mode: DisplayMode
    ) -> QuantityText {
        guard let value, !value.isNull else { return .untold }
        if let choice = field.choice(value) { return QuantityText(text: InstrumentWords.choice(capability, field.name, choice)) }
        if let bool = value.bool {
            let words = InstrumentWords.yes(capability, field.name)
            return QuantityText(text: bool ? words.yes : words.no)
        }
        if let string = value.string { return QuantityText(text: string.isEmpty ? "—" : string) }
        guard let number = value.number, number.isFinite else { return .untold }
        if field.kind == .colour { return QuantityText(colour: Int64(number)) }
        let member = InstrumentWords.member(capability, field.name, unit: field.unit)
        if field.name == "unix" {
            // A board's clock: its moment, as every moment is written.
            let moment = RecordTime.instant(number)
            return QuantityText(
                text: (try? clock.date(at: moment))?.text(.letters, finest: .flavon) ?? "—",
                earth: mode == .earth ? Ink.earth(EarthText.when(moment, from: now, zone: .gmt, seconds: true)) : nil)
        }
        return write(number * member.scale, unit: member.unit, earthUnit: member.earthUnit, clock: clock, now: now, mode: mode)
    }

    static func write(_ number: Double, unit: String?, earthUnit: String? = nil, clock: Catalogue, now: Instant, mode: DisplayMode) -> QuantityText {
        let earthly = mode == .earth
        func earth(_ symbol: String, _ value: Double = number) -> String? { earthly ? Ink.earth("\(plain(value)) \(earthUnit ?? symbol)") : nil }
        switch unit {
        case "ms", "s", "us":
            let microseconds = number * (unit == "ms" ? 1_000 : unit == "s" ? 1_000_000 : 1)
            guard abs(microseconds) < 1e17 else { return QuantityText(text: plain(number)) }
            let span = ShimCoreGaps.span(ofMicroseconds: Int64(microseconds), clock, at: now)
            return QuantityText(text: span?.text(maxParts: 2) ?? "—", earth: earth(unit == "us" ? "µs" : unit!))
        case "Hz":
            guard number != 0 else { return QuantityText(text: Fractonica.count(0), earth: earth("Hz")) }
            let rate = ShimCoreGaps.rate(hertz: number, clock, at: now)?.text ?? "—"
            return QuantityText(text: number < 0 ? "−\(rate)" : rate, earth: earth("Hz"))
        case "%":
            return QuantityText(earth: earth("%"), share: min(max(number / 100, 0), 1))
        case "degC/10": return QuantityText(text: plain(number), earth: earth("°C", number / 10))
        case "dBFS/10": return QuantityText(text: plain(number), earth: earth("dBFS", number / 10))
        case "ohm": return QuantityText(text: plain(number), earth: earth("Ω"))
        case nil, "", "px", "B": return QuantityText(text: plain(number), earth: earthUnit == nil ? nil : earth(""))
        case let symbol?: return QuantityText(text: plain(number), earth: earth(symbol))
        }
    }

    /// A number as the core groups it, with a decimal only where there is one.
    static func plain(_ number: Double) -> String {
        guard abs(number) < 9e15 else { return "—" }
        if number == number.rounded() { return Fractonica.count(signed: Int64(number)) }
        let tenths = Int64((abs(number) * 10).rounded())
        return "\(number < 0 ? "−" : "")\(Fractonica.count(UInt64(tenths / 10))).\(tenths % 10)"
    }
}

/// Where a number stands on a slider. A short range is laid out evenly; a
/// long one has more of the line for its small numbers, where a step says
/// more (a pitch, a length of time).
struct SliderScale: Equatable, Sendable {
    let range: ClosedRange<Int64>

    private static let bend = 3.0
    private var isBent: Bool { range.upperBound - range.lowerBound > 1_000 }
    /// The number the small ones are near: 0 where the range holds it, else its lower end.
    private var origin: Double { range.contains(0) ? 0 : Double(range.lowerBound) }

    /// More numbers than this are typed, not slid.
    static let mostSteps: Int64 = 100_000

    func place(of value: Int64) -> Double {
        let low = Double(range.lowerBound), high = Double(range.upperBound)
        guard high > low else { return 0 }
        let value = min(max(Double(value), low), high)
        guard isBent else { return (value - low) / (high - low) }
        let from = bent(low), to = bent(high)
        return (bent(value) - from) / (to - from)
    }

    func value(at place: Double) -> Int64 {
        let low = Double(range.lowerBound), high = Double(range.upperBound), place = min(max(place, 0), 1)
        let value: Double
        if isBent {
            let from = bent(low), to = bent(high), bentValue = from + place * (to - from)
            value = origin + (bentValue < 0 ? -1 : 1) * pow(abs(bentValue), SliderScale.bend)
        } else {
            value = low + place * (high - low)
        }
        return Int64(min(max(value.rounded(), low), high))
    }

    /// One step of the arrows and of VoiceOver: a twentieth of the line, and never none.
    func stepped(_ value: Int64, by steps: Int) -> Int64 {
        let next = self.value(at: place(of: value) + Double(steps) / 20)
        guard next == value else { return next }
        return min(max(value + Int64(steps), range.lowerBound), range.upperBound)
    }

    private func bent(_ value: Double) -> Double {
        let away = value - origin
        return (away < 0 ? -1 : 1) * pow(abs(away), 1 / SliderScale.bend)
    }
}
