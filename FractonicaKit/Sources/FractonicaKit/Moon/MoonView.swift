import CFractonica

/// The Earth seen from an observatory on the Moon at one instant
/// (`frc_moon_view_t`, SPEC §19): where it stands in the Moon's frame of
/// 8 × 8 cells, how much of it is lit, the Moon's shadow on it. The view
/// looks from the site to the Earth's centre with lunar north up and the
/// site's east on the left. The astronomy is the core's (float, no
/// ephemeris files); this type only carries it.
///
/// The pictures are the core's too: ``rasterEarth(width:height:rows:style:)``
/// and ``rasterMirror(width:height:rows:style:)`` return one ``EarthInk``
/// byte a pixel, never a colour, so a client maps inks to its own palette.
public struct MoonView: Sendable {
    let raw: frc_moon_view_t

    /// The view from the site at `latitude`, `longitude` on the Moon
    /// (selenographic degrees, east positive; 0, 0 is Sinus Medii, the
    /// centre of the near side) (`frc_moon_view`).
    /// - Throws: ``FractonicaError/outOfRange`` outside 1000-01-01 ...
    ///   3000-01-01 (SPEC §19.2); ``FractonicaError/invalidArgument`` for a
    ///   latitude beyond 90 or a longitude beyond 360.
    public init(at instant: Instant, siteLatitude latitude: Float = 0, siteLongitude longitude: Float = 0) throws {
        var view = frc_moon_view_t()
        try check(frc_moon_view(instant.microseconds, latitude, longitude, &view))
        raw = view
    }

    /// The instant seen.
    public var instant: Instant { Instant(microseconds: raw.t) }
    /// Where the Earth is in the frame, as a value (``libration``).
    public var point: Libration { Libration(l: raw.l, b: raw.b) }
    /// The optical libration in degrees: where the Earth is in the frame
    /// (SPEC §19.1). Positive `l` is the Moon's east, drawn on the left.
    public var libration: (l: Float, b: Float) { (raw.l, raw.b) }
    /// The cell the Earth is in: column 0 (east) ... 7, row 0 (north) ... 7,
    /// and `8 row + col`, two octal digits.
    public var column: Int { Int(raw.col) }
    public var row: Int { Int(raw.row) }
    public var cell: Int { Int(raw.cell) }
    /// The Moon's shadow on the Earth.
    public var shadow: MoonShadow { MoonShadow(rawValue: Int(raw.shadow)) ?? .none }
    /// Whether the lit part grows (from new Earth to full Earth).
    public var isWaxing: Bool { raw.waxing != 0 }
    /// The share of the disc in daylight, 0 ... 1.
    public var lit: Float { raw.lit }
    /// The Earth's angular radius from the site, degrees.
    public var angularRadius: Float { raw.radius }

    // MARK: Pictures

    /// The Earth as the observatory sees it, centred (`frc_raster_earth`):
    /// the inks of the band `rows` of a `width` × `height` image, row by
    /// row (`width` bytes a row). A band gets exactly the pixels the whole
    /// picture has there.
    /// - Throws: ``FractonicaError/invalidArgument`` for a band outside the
    ///   image, a size beyond 65 535 or a style the core refuses.
    public func rasterEarth(width: Int, height: Int, rows: Range<Int>? = nil, style: EarthStyle) throws -> [UInt8] {
        try raster(width: width, height: height, rows: rows, style: style) { view, style, raster in
            frc_raster_earth(view, style, raster)
        }
    }

    /// The mirror pair (a symbol of the time of day) (`frc_raster_mirror`):
    /// the upper disc is the Earth's left half beside its mirror image, the
    /// lower disc its right half beside its own. A disc's centre is 1.12
    /// radii above or below the middle of the image; with the radius
    /// `width / 2.24` and `height = 2 width`, each disc fills one square
    /// half of the image, the upper rows `0 ..< width`, the lower
    /// `width ..< 2 width`. Bands and errors as ``rasterEarth(width:height:rows:style:)``.
    public func rasterMirror(width: Int, height: Int, rows: Range<Int>? = nil, style: EarthStyle) throws -> [UInt8] {
        try raster(width: width, height: height, rows: rows, style: style) { view, style, raster in
            frc_raster_mirror(view, style, raster)
        }
    }

    // MARK: Paths

    /// The libration at `steps + 1` instants from `start` to `end`, evenly
    /// spaced, both ends included (`frc_moon_path`). For a cycle's path,
    /// `start` and `end` are its own: within one Saros interval its
    /// sub-cycles are evenly spaced too, so point `k * steps / m` starts
    /// sub-cycle `k` of `m` (a Nuclide: 308 steps, 4 a Helion).
    /// - Throws: ``FractonicaError/invalidArgument`` for no steps, more than
    ///   65 535, or `end` before `start`; ``FractonicaError/outOfRange``
    ///   outside 1000-01-01 ... 3000-01-01.
    public static func path(from start: Instant, to end: Instant, steps: Int) throws -> [Libration] {
        guard let n = UInt16(exactly: steps), n > 0 else { throw FractonicaError.invalidArgument }
        var lb = [Float](repeating: 0, count: 2 * steps + 2)
        try check(frc_moon_path(start.microseconds, end.microseconds, n, &lb))
        return (0 ... steps).map { Libration(l: lb[2 * $0], b: lb[2 * $0 + 1]) }
    }

    private func raster(
        width: Int, height: Int, rows: Range<Int>?, style: EarthStyle,
        _ draw: (UnsafePointer<frc_moon_view_t>, UnsafePointer<frc_earth_style_t>, UnsafePointer<frc_raster_t>) -> frc_status_t
    ) throws -> [UInt8] {
        let band = rows ?? 0 ..< height
        guard let w = UInt16(exactly: width), let h = UInt16(exactly: height),
              let y0 = UInt16(exactly: band.lowerBound), let count = UInt16(exactly: band.count),
              width > 0, count > 0
        else { throw FractonicaError.invalidArgument }
        var pixels = [UInt8](repeating: 0, count: width * band.count)
        var view = raw, style = style.raw
        let status = pixels.withUnsafeMutableBufferPointer { buffer in
            var raster = frc_raster_t(pixels: buffer.baseAddress, width: w, height: h, y0: y0, rows: count, stride: w)
            return draw(&view, &style, &raster)
        }
        try check(status)
        return pixels
    }
}

/// Where the Earth stands in the Moon's frame: the optical libration in
/// degrees (SPEC §19.1). Positive `l` is the Moon's east, drawn on the left;
/// positive `b` its north, drawn up.
public struct Libration: Hashable, Sendable {
    public let l: Float
    public let b: Float

    public init(l: Float, b: Float) {
        self.l = l
        self.b = b
    }

    /// The cell it is in (`frc_moon_cell`): column 0 (east) ... 7, row 0
    /// (north) ... 7, and `8 row + col`, two octal digits. A point outside
    /// the frame is in the nearest edge cell.
    public var cell: MoonCell {
        var col: UInt8 = 0, row: UInt8 = 0
        let index = frc_moon_cell(l, b, &col, &row)
        return MoonCell(column: Int(col), row: Int(row), index: Int(index))
    }
}

/// A cell of the Moon's frame: column 0 (east) ... 7, row 0 (north) ... 7,
/// and its index `8 row + column` (two octal digits, row first).
public struct MoonCell: Hashable, Sendable {
    public let column: Int
    public let row: Int
    public let index: Int

    public init(column: Int, row: Int, index: Int) {
        self.column = column
        self.row = row
        self.index = index
    }
}

/// The Moon's frame (SPEC §19.1): `|l|`, `|b|` up to ``half`` degrees, in
/// ``cells`` × ``cells`` cells of ``cellDegrees``, each wider than the
/// Earth ever is from the Moon.
public enum MoonFrame {
    /// Cells a side: 8 (`FRC_FRAME_CELLS`).
    public static let cells = Int(FRC_FRAME_CELLS)
    /// Its half width, degrees: 8.25 (`FRC_FRAME_HALF`).
    public static let half = Float(FRC_FRAME_HALF)
    /// A cell's side, degrees: 2.0625 (`FRC_FRAME_CELL`).
    public static let cellDegrees = Float(FRC_FRAME_CELL)
}

/// The Moon's shadow on the Earth (`frc_shadow_kind_t`).
public enum MoonShadow: Int, Hashable, Sendable {
    case none = 0
    /// The penumbra only: the axis misses the Earth.
    case partial = 1
    /// The antumbra on the ground.
    case annular = 2
    /// The umbra on the ground.
    case total = 3
}

/// What a picture of the Earth draws (`FRC_DRAW_*`).
public struct EarthDraw: OptionSet, Hashable, Sendable {
    public let rawValue: UInt16
    public init(rawValue: UInt16) { self.rawValue = rawValue }

    public static let land = EarthDraw(rawValue: UInt16(FRC_DRAW_LAND))
    public static let night = EarthDraw(rawValue: UInt16(FRC_DRAW_NIGHT))
    /// The equator, the tropics, the polar circles.
    public static let grid = EarthDraw(rawValue: UInt16(FRC_DRAW_GRID))
    public static let terminator = EarthDraw(rawValue: UInt16(FRC_DRAW_TERMINATOR))
    public static let shadow = EarthDraw(rawValue: UInt16(FRC_DRAW_SHADOW))
    public static let subsolar = EarthDraw(rawValue: UInt16(FRC_DRAW_SUBSOLAR))
    public static let anchor = EarthDraw(rawValue: UInt16(FRC_DRAW_ANCHOR))
    /// The axis and the visible pole; the mirror pair's middle line.
    public static let axis = EarthDraw(rawValue: UInt16(FRC_DRAW_AXIS))
    public static let limb = EarthDraw(rawValue: UInt16(FRC_DRAW_LIMB))
    public static let all = EarthDraw(rawValue: UInt16(FRC_DRAW_ALL))
}

/// How the mirror pair is cut (`FRC_MIRROR_*`).
public enum EarthMirror: Hashable, Sendable {
    /// Along the view's vertical, lunar north (the default).
    case view
    /// Along the Earth's axis, turned upright.
    case axis

    var raw: UInt8 {
        switch self {
        case .view: return UInt8(FRC_MIRROR_VIEW)
        case .axis: return UInt8(FRC_MIRROR_AXIS)
        }
    }
}

/// How to draw the Earth (`frc_earth_style_t`).
public struct EarthStyle: Hashable, Sendable {
    public var draw: EarthDraw
    public var mirror: EarthMirror
    /// The disc's radius in pixels; 0 fits it to the image.
    public var radius: Float
    /// Line width in pixels, 1...255.
    public var line: Int
    /// Degrees, for ``EarthDraw/anchor``.
    public var anchorLatitude: Float
    public var anchorLongitude: Float

    public init(draw: EarthDraw, mirror: EarthMirror = .view, radius: Float = 0, line: Int = 1,
                anchorLatitude: Float = 0, anchorLongitude: Float = 0) {
        self.draw = draw
        self.mirror = mirror
        self.radius = radius
        self.line = line
        self.anchorLatitude = anchorLatitude
        self.anchorLongitude = anchorLongitude
    }

    var raw: frc_earth_style_t {
        frc_earth_style_t(anchor_lat: anchorLatitude, anchor_lon: anchorLongitude, radius: radius,
                          draw: draw.rawValue, mirror: mirror.raw, line: UInt8(clamping: max(line, 1)))
    }
}

/// What a pixel of a picture of the Earth shows (`frc_ink_t`). Below
/// ``firstMark`` the Earth's surface, a combination of the five flags (0 is
/// empty space); from it, marks drawn over it, one value each. Every ink is
/// below ``count``, so a table of 64 colours covers them all.
public enum EarthInk {
    public static let space = UInt8(FRC_INK_SPACE.rawValue)
    /// On the disc.
    public static let earth = UInt8(FRC_INK_EARTH.rawValue)
    /// Land (else ocean).
    public static let land = UInt8(FRC_INK_LAND.rawValue)
    /// The Sun below the horizon.
    public static let night = UInt8(FRC_INK_NIGHT.rawValue)
    /// In the Moon's penumbra.
    public static let penumbra = UInt8(FRC_INK_PENUMBRA.rawValue)
    /// In its umbra or antumbra.
    public static let umbra = UInt8(FRC_INK_UMBRA.rawValue)
    /// The first mark: inks from here on are not the surface.
    public static let firstMark = UInt8(FRC_INK_LIMB.rawValue)
    public static let limb = UInt8(FRC_INK_LIMB.rawValue)
    public static let terminator = UInt8(FRC_INK_TERMINATOR.rawValue)
    public static let equator = UInt8(FRC_INK_EQUATOR.rawValue)
    public static let tropic = UInt8(FRC_INK_TROPIC.rawValue)
    public static let polar = UInt8(FRC_INK_POLAR.rawValue)
    /// The axis beyond the poles.
    public static let axis = UInt8(FRC_INK_AXIS.rawValue)
    /// The pole that faces the Moon.
    public static let pole = UInt8(FRC_INK_POLE.rawValue)
    public static let subsolar = UInt8(FRC_INK_SUBSOLAR.rawValue)
    public static let anchor = UInt8(FRC_INK_ANCHOR.rawValue)
    public static let anchorFar = UInt8(FRC_INK_ANCHOR_FAR.rawValue)
    /// The mirror pair's middle line.
    public static let mirror = UInt8(FRC_INK_MIRROR.rawValue)
    /// Inks there are: every one is below this (0x40).
    public static let count = 0x40
}
