import CFractonica

/// An Octant: 8¹⁵ = 2⁴⁵ cycles of the υ rung, about a year (365.41 days),
/// counted from the catalogue's FIRST eclipse (`frc_octant_t`, SPEC §18).
/// Its ``value`` is fifteen octal digits; its ``slip`` says how far it has
/// fallen behind a year that keeps step with the Sun, in the same ticks.
public struct Octant: Hashable, Sendable {
    /// 0 for the 1st Octant, which begins at the catalogue's first eclipse.
    public let index: Int
    /// υ cycles since the Octant began, 0 ..< 2⁴⁵: fifteen octal digits
    /// (``digit(_:)``).
    public let value: UInt64
    /// floor(2⁴⁵ (t − E[0]) / ``yearMicroseconds``) minus the υ index:
    /// how far the reading is behind a year that keeps step with the Sun,
    /// in υ ticks (SPEC §18.3).
    public let slip: Int64
    /// The Octant's first microsecond.
    public let start: Instant
    /// The next Octant's first microsecond; `nil` when the catalogue ends first.
    public let end: Instant?

    /// The rung an Octant counts: υ, level 19 (`FRC_OCTANT_LEVEL`).
    public static let level = Level(unchecked: Int(FRC_OCTANT_LEVEL))
    /// Octal digits of a value: 15 (`FRC_OCTANT_DIGITS`).
    public static let digitCount = Int(FRC_OCTANT_DIGITS)
    /// Bits of a value: 45 (`FRC_OCTANT_BITS`).
    public static let bits = Int(FRC_OCTANT_BITS)
    /// The year the slip is measured against, the mean tropical year
    /// 365.24219 days, in microseconds (`FRC_OCTANT_YEAR_US`).
    public static let yearMicroseconds = Int64(FRC_OCTANT_YEAR_US)

    init(_ raw: frc_octant_t) {
        index = Int(raw.index)
        value = raw.value
        slip = raw.slip
        start = Instant(microseconds: raw.start)
        end = Instant(raw: raw.end)
    }

    /// Digit `k` of the value, 1 (eighths of the Octant) ... 15 (υ), 0...7
    /// (`frc_octant_digit`); 0 for `k` outside 1...15.
    public func digit(_ k: Int) -> Int {
        Octant.digit(k, of: value)
    }

    /// Digit `k` of any value in an Octant's fifteen digits (a slip's too)
    /// (`frc_octant_digit`).
    public static func digit(_ k: Int, of value: UInt64) -> Int {
        guard let k = UInt8(exactly: k) else { return 0 }
        return Int(frc_octant_digit(value, k))
    }
}

extension Catalogue {
    /// The Octant running at `instant` (`frc_octant_at`). The closing instant
    /// of the catalogue is read one microsecond early.
    /// - Throws: ``FractonicaError/outOfRange`` outside the catalogue.
    public func octant(at instant: Instant) throws -> Octant {
        Octant(try read(into: frc_octant_t()) { frc_octant_at($0, instant.microseconds, $1) })
    }

    /// Octant `index` (`frc_octant_by_index`): its value is 0 and its slip
    /// the slip at its start.
    /// - Throws: ``FractonicaError/outOfRange`` when it does not begin inside
    ///   the catalogue.
    public func octant(index: Int) throws -> Octant {
        guard let index = UInt32(exactly: index) else { throw FractonicaError.outOfRange }
        return Octant(try read(into: frc_octant_t()) { frc_octant_by_index($0, index, $1) })
    }
}

extension Fractonica {
    /// A number in octal, at least `digits` digits (1...22, zero-padded on
    /// the left), U+2212 before a negative one; `grouped` separates groups of
    /// three from the right with U+202F (`frc_format_octal`, SPEC §18.2):
    /// `302 421 515 004 700`.
    /// - Throws: ``FractonicaError/invalidArgument`` for digits outside 1...22.
    public static func octal(_ value: Int64, digits: Int, grouped: Bool = true) throws -> String {
        guard let digits = UInt8(exactly: digits) else { throw FractonicaError.invalidArgument }
        return try CoreText.make { frc_format_octal(value, digits, grouped ? 1 : 0, $0, $1) }
    }
}
