import Foundation
import CoreGraphics
import FractonicaKit

/// The Earth seen from the Moon (SPEC §19) as NOW shows it at the
/// instrument's centre: whole, or one disc of the mirror pair. The picture
/// is the core's raster of inks (`MoonView.rasterEarth`, `.rasterMirror`:
/// the astronomy, the land, night and the Moon's shadow are all the core's);
/// this file only paints the inks in the theme's ``Globe`` colours and
/// places the image.
///
/// The raster is made at ``minimumPixelsPerPoint`` or the screen's density,
/// whichever is more, and drawn smaller, so that the disc's edge is smooth
/// (the core's inks have none). It is drawn at the start of the running
/// Flavon (about 20 s, in which the Earth turns a sixth of a pixel at the
/// centre of the phone's disc) and kept: a new picture is made when the
/// Flavon, the view, the size or the theme changes, not at every redraw.
enum GlobeRenderer {
    /// What the face shows: land, night and the Moon's shadow, and the limb
    /// (as the DIARY's Earths). No axis: the mirror pair's discs come without
    /// their middle line (the owner, 2026-12-15; the core draws it only with
    /// ``EarthDraw/axis``).
    static let face: EarthDraw = [.land, .night, .shadow, .limb]
    /// The square a disc is drawn in, in radii: the core lays each disc of
    /// the mirror pair in a box 2.24 radii wide (`frc_raster_mirror`), and
    /// the whole Earth is given the same box.
    static let box: CGFloat = 2.24
    /// Raster pixels per design point, at least.
    static let minimumPixelsPerPoint: CGFloat = 4
    /// The largest raster side, in pixels (about 9 ms of the core's work).
    static let maximumSide = 640

    /// The picture of `picture` at `instant` for a disc of `radius` design
    /// points; `nil` where the core has no view (outside 1000 ... 3000).
    static func image(
        _ clock: Catalogue, at instant: Instant, picture: CentreEarth, radius: CGFloat,
        pixelsPerPoint: CGFloat, theme: Theme
    ) -> CGImage? {
        let density = max(pixelsPerPoint, minimumPixelsPerPoint)
        let side = min(max(Int((box * radius * density).rounded()), 16), maximumSide)
        let line = max(1, Int((theme.line.engraving * CGFloat(side) / (box * radius)).rounded()))
        // The running Flavon's start: one picture per Flavon.
        let seen = (try? clock.cycle(.flavon, at: instant).start) ?? instant
        let key = GlobeCache.Key(instant: seen, picture: picture, side: side, line: line, theme: theme.name)
        if let kept = GlobeCache.shared.image(for: key) { return kept }
        guard let inks = try? raster(at: seen, picture: picture, side: side, line: line),
              let image = paint(inks, side: side, globe: theme.globe)
        else { return nil }
        GlobeCache.shared.keep(image, for: key)
        return image
    }

    /// Draws the picture with its disc of `radius` centred on `center`.
    static func draw(_ image: CGImage, center: CGPoint, radius: CGFloat, opacity: Double = 1, in ink: inout Ink) {
        let half = box * radius / 2
        ink.image(image, in: CGRect(x: center.x - half, y: center.y - half, width: 2 * half, height: 2 * half),
                  opacity: opacity)
    }

    // MARK: The core's raster

    /// `side` × `side` inks: the whole Earth, or the upper (left half) or
    /// lower (right half) disc of the mirror pair, which the core lays in
    /// the two square halves of a picture twice as tall when the radius is
    /// the width over 2.24.
    private static func raster(at instant: Instant, picture: CentreEarth, side: Int, line: Int) throws -> [UInt8] {
        let view = try MoonView(at: instant)
        let style = EarthStyle(draw: face, mirror: .view, radius: Float(side) / Float(box), line: line)
        switch picture {
        case .whole:
            return try view.rasterEarth(width: side, height: side, style: style)
        case .leftHalf, .rightHalf:
            let rows = picture == .leftHalf ? 0 ..< side : side ..< 2 * side
            return try view.rasterMirror(width: side, height: 2 * side, rows: rows, style: style)
        }
    }

    // MARK: Painting

    /// The inks in the globe's colours, premultiplied RGBA; empty space clear.
    private static func paint(_ inks: [UInt8], side: Int, globe: Globe) -> CGImage? {
        let table = colours(globe)
        var bytes = [UInt8](repeating: 0, count: inks.count * 4)
        bytes.withUnsafeMutableBufferPointer { out in
            table.withUnsafeBufferPointer { table in
                for (index, ink) in inks.enumerated() {
                    let colour = table[Int(ink) & (EarthInk.count - 1)]
                    out[4 * index] = UInt8(truncatingIfNeeded: colour >> 24)
                    out[4 * index + 1] = UInt8(truncatingIfNeeded: colour >> 16)
                    out[4 * index + 2] = UInt8(truncatingIfNeeded: colour >> 8)
                    out[4 * index + 3] = UInt8(truncatingIfNeeded: colour)
                }
            }
        }
        guard let provider = CGDataProvider(data: Data(bytes) as CFData),
              let space = CGColorSpace(name: CGColorSpace.sRGB)
        else { return nil }
        return CGImage(
            width: side, height: side, bitsPerComponent: 8, bitsPerPixel: 32, bytesPerRow: 4 * side,
            space: space, bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.premultipliedLast.rawValue),
            provider: provider, decode: nil, shouldInterpolate: true, intent: .defaultIntent
        )
    }

    /// The colour of every ink as `0xRRGGBBAA`: the surface by its flags
    /// (land or ocean, day or night, then the Moon's shadow laid over it),
    /// the marks by what they are, empty space clear.
    static func colours(_ globe: Globe) -> [UInt32] {
        var table = [UInt32](repeating: 0, count: EarthInk.count)
        for ink in 1 ..< Int(EarthInk.firstMark) where UInt8(ink) & EarthInk.earth != 0 {
            let flags = UInt8(ink)
            let land = flags & EarthInk.land != 0, night = flags & EarthInk.night != 0
            var colour = land ? (night ? globe.nightLand : globe.land) : (night ? globe.nightSea : globe.sea)
            if flags & EarthInk.umbra != 0 {
                colour = mix(colour, globe.shade, globe.umbra)
            } else if flags & EarthInk.penumbra != 0 {
                colour = mix(colour, globe.shade, globe.penumbra)
            }
            table[ink] = colour << 8 | 0xFF
        }
        for ink in Int(EarthInk.firstMark) ..< EarthInk.count {
            table[ink] = globe.mark << 8 | 0xFF
        }
        table[Int(EarthInk.limb)] = globe.limb << 8 | 0xFF
        table[Int(EarthInk.mirror)] = globe.mirror << 8 | 0xFF
        return table
    }

    /// `over` laid on `base` with opacity `amount`, channel by channel.
    private static func mix(_ base: UInt32, _ over: UInt32, _ amount: Double) -> UInt32 {
        var out: UInt32 = 0
        for shift in [16, 8, 0] as [UInt32] {
            let a = Double((base >> shift) & 0xFF), b = Double((over >> shift) & 0xFF)
            out |= UInt32((a + (b - a) * amount).rounded()) << shift
        }
        return out
    }
}

/// The last few pictures of the Earth, by what they show. Drawn from the
/// canvas's closure and from tests, so it guards itself with a lock.
final class GlobeCache: @unchecked Sendable {
    struct Key: Hashable {
        let instant: Instant
        let picture: CentreEarth
        let side: Int
        let line: Int
        let theme: String
    }

    static let shared = GlobeCache()
    /// The three views of one Flavon, and one more.
    private let capacity = 4
    private let lock = NSLock()
    private var images: [(key: Key, image: CGImage)] = []

    func image(for key: Key) -> CGImage? {
        lock.lock()
        defer { lock.unlock() }
        return images.first { $0.key == key }?.image
    }

    func keep(_ image: CGImage, for key: Key) {
        lock.lock()
        defer { lock.unlock() }
        images.removeAll { $0.key == key }
        images.append((key, image))
        if images.count > capacity { images.removeFirst(images.count - capacity) }
    }
}
