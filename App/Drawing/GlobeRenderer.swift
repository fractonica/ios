import Foundation
import CoreGraphics
import os
import FractonicaKit

/// The Earth seen from the Moon (SPEC §19) as NOW shows it at the
/// instrument's centre: whole, or one disc of the mirror pair. The picture
/// is the core's raster of inks (`MoonView.rasterEarth`, `.rasterMirror`:
/// the astronomy, the land, night and the Moon's shadow are all the core's);
/// this file only paints the inks in the theme's ``Globe`` colours and
/// places the image.
///
/// The core's inks have hard edges, so the raster is made at ``samples``
/// pixels for each of the picture's and averaged: black against white, a
/// coast or a terminator would show its steps. It is made in bands, side by
/// side on the processor's cores (the core draws any band by itself). It is
/// drawn at the start of the running Flavon (about 20 s, in which the Earth
/// turns a sixth of a pixel at the centre of the phone's disc) and kept: a
/// new picture is made when the Flavon, the view, the size or the theme
/// changes, not at every redraw. While time runs, the next Flavon's is made
/// in the background beforehand, so that no frame waits for it.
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
    /// The picture's pixels per design point, at least.
    static let minimumPixelsPerPoint: CGFloat = 2
    /// The largest side of a picture, in pixels.
    static let maximumSide = 960
    /// Raster pixels for each pixel of the picture, along a side.
    static let samples = 2
    /// Bands the raster is made in.
    private static let bands = 12

    /// The picture of `picture` at `instant` for a disc of `radius` design
    /// points; `nil` where the core has no view (outside 1000 ... 3000).
    /// - Parameter ahead: whether to make the next Flavon's picture too, in
    ///   the background: where time runs.
    static func image(
        _ clock: Catalogue, at instant: Instant, picture: CentreEarth, radius: CGFloat,
        pixelsPerPoint: CGFloat, theme: Theme, ahead: Bool = false
    ) -> CGImage? {
        let density = max(pixelsPerPoint, minimumPixelsPerPoint)
        let side = min(max(Int((box * radius * density).rounded()), 16), maximumSide)
        let line = max(1, Int((theme.line.engraving * CGFloat(side) / (box * radius)).rounded()))
        // The running Flavon's start: one picture per Flavon.
        let flavon = try? clock.cycle(.flavon, at: instant)
        let key = GlobeCache.Key(instant: flavon?.start ?? instant, picture: picture, side: side, line: line, theme: theme.name)
        let globe = theme.globe
        if ahead, let end = flavon?.end {
            let next = GlobeCache.Key(instant: end, picture: picture, side: side, line: line, theme: theme.name)
            if GlobeCache.shared.awaits(next) {
                Task.detached(priority: .utility) { GlobeCache.shared.keep(make(next, globe: globe), for: next) }
            }
        }
        if let kept = GlobeCache.shared.image(for: key) { return kept }
        let image = make(key, globe: globe)
        GlobeCache.shared.keep(image, for: key)
        return image
    }

    private static func make(_ key: GlobeCache.Key, globe: Globe) -> CGImage? {
        guard let view = try? MoonView(at: key.instant) else { return nil }
        return paint(view, picture: key.picture, side: key.side, line: key.line, globe: globe)
    }

    /// Draws the picture with its disc of `radius` centred on `center`.
    static func draw(_ image: CGImage, center: CGPoint, radius: CGFloat, opacity: Double = 1, in ink: inout Ink) {
        let half = box * radius / 2
        ink.image(image, in: CGRect(x: center.x - half, y: center.y - half, width: 2 * half, height: 2 * half),
                  opacity: opacity)
    }

    // MARK: The core's raster

    /// Rows `rows` of the raster `side` × `side` inks: the whole Earth, or
    /// the upper (left half) or lower (right half) disc of the mirror pair,
    /// which the core lays in the two square halves of a picture twice as
    /// tall when the radius is the width over 2.24.
    private static func raster(_ view: MoonView, picture: CentreEarth, side: Int, rows: Range<Int>, line: Int) throws -> [UInt8] {
        let style = EarthStyle(draw: face, mirror: .view, radius: Float(side) / Float(box), line: line)
        switch picture {
        case .whole:
            return try view.rasterEarth(width: side, height: side, rows: rows, style: style)
        case .leftHalf, .rightHalf:
            let first = picture == .leftHalf ? 0 : side
            return try view.rasterMirror(width: side, height: 2 * side, rows: first + rows.lowerBound ..< first + rows.upperBound, style: style)
        }
    }

    // MARK: Painting

    /// Where the bands are painted, each its own rows and no other's.
    private struct Canvas: @unchecked Sendable {
        let bytes: UnsafeMutablePointer<UInt8>
    }

    /// The picture, premultiplied RGBA: each pixel the mean of its samples'
    /// colours, empty space clear.
    private static func paint(_ view: MoonView, picture: CentreEarth, side: Int, line: Int, globe: Globe) -> CGImage? {
        let table = colours(globe), fine = side * samples
        let count = min(bands, side)
        var data = Data(count: 4 * side * side)
        let made = data.withUnsafeMutableBytes { raw -> Bool in
            guard let base = raw.bindMemory(to: UInt8.self).baseAddress else { return false }
            let canvas = Canvas(bytes: base), failed = OSAllocatedUnfairLock(initialState: false)
            DispatchQueue.concurrentPerform(iterations: count) { band in
                let rows = band * side / count ..< (band + 1) * side / count
                guard let inks = try? raster(view, picture: picture, side: fine,
                                             rows: rows.lowerBound * samples ..< rows.upperBound * samples, line: line * samples)
                else { return failed.withLock { $0 = true } }
                average(inks, fine: fine, table: table, into: canvas.bytes + 4 * side * rows.lowerBound, side: side, rows: rows.count)
            }
            return !failed.withLock { $0 }
        }
        guard made, let provider = CGDataProvider(data: data as CFData), let space = CGColorSpace(name: CGColorSpace.sRGB)
        else { return nil }
        return CGImage(
            width: side, height: side, bitsPerComponent: 8, bitsPerPixel: 32, bytesPerRow: 4 * side,
            space: space, bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.premultipliedLast.rawValue),
            provider: provider, decode: nil, shouldInterpolate: true, intent: .defaultIntent
        )
    }

    /// One band's inks as `rows` rows of the picture.
    private static func average(_ inks: [UInt8], fine: Int, table: [UInt32], into out: UnsafeMutablePointer<UInt8>, side: Int, rows: Int) {
        inks.withUnsafeBufferPointer { inks in
            table.withUnsafeBufferPointer { table in
                let whole = UInt32(samples * samples), mask = EarthInk.count - 1
                for row in 0 ..< rows {
                    for column in 0 ..< side {
                        // Two channels at a time, 16 bits each: the sums of a few bytes fit.
                        var high: UInt32 = 0, low: UInt32 = 0
                        for y in 0 ..< samples {
                            let start = (row * samples + y) * fine + column * samples
                            for x in 0 ..< samples {
                                let colour = table[Int(inks[start + x]) & mask]
                                high &+= (colour >> 8) & 0x00FF_00FF
                                low &+= colour & 0x00FF_00FF
                            }
                        }
                        let pixel = out + 4 * (row * side + column)
                        pixel[0] = UInt8(truncatingIfNeeded: (high >> 16) / whole)
                        pixel[1] = UInt8(truncatingIfNeeded: (low >> 16) / whole)
                        pixel[2] = UInt8(truncatingIfNeeded: (high & 0xFFFF) / whole)
                        pixel[3] = UInt8(truncatingIfNeeded: (low & 0xFFFF) / whole)
                    }
                }
            }
        }
    }

    /// The colour of every ink as `0xRRGGBBAA`: the surface by its flags,
    /// the marks by what they are, empty space clear. Land is light by day
    /// and dark by night, the ocean the other way round; the Moon's shadow
    /// takes the face towards those inverted colours (``Globe``).
    static func colours(_ globe: Globe) -> [UInt32] {
        var table = [UInt32](repeating: 0, count: EarthInk.count)
        for ink in 1 ..< Int(EarthInk.firstMark) where UInt8(ink) & EarthInk.earth != 0 {
            let flags = UInt8(ink)
            let land = flags & EarthInk.land != 0, night = flags & EarthInk.night != 0
            // Night inverts the two, so land by night is as the ocean by day.
            var colour = land != night ? globe.light : globe.dark
            let inverted = land != night ? globe.dark : globe.light
            // The shadow falls on the day side; where it is night already it changes nothing.
            if !night, flags & EarthInk.umbra != 0 {
                colour = mix(colour, inverted, globe.umbra)
            } else if !night, flags & EarthInk.penumbra != 0 {
                colour = mix(colour, inverted, globe.penumbra)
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
    /// The three views of one Flavon and of the next.
    private let capacity = 6
    private let lock = NSLock()
    private var images: [(key: Key, image: CGImage)] = []
    /// What is being made in the background.
    private var coming: Set<Key> = []

    func image(for key: Key) -> CGImage? {
        lock.lock()
        defer { lock.unlock() }
        return images.first { $0.key == key }?.image
    }

    /// Whether `key` is to be made: neither kept nor being made. Answered
    /// yes once; ``keep(_:for:)`` ends the wait.
    func awaits(_ key: Key) -> Bool {
        lock.lock()
        defer { lock.unlock() }
        guard !images.contains(where: { $0.key == key }) else { return false }
        return coming.insert(key).inserted
    }

    /// Keeps a picture; none, where the core has no view.
    func keep(_ image: CGImage?, for key: Key) {
        lock.lock()
        defer { lock.unlock() }
        coming.remove(key)
        guard let image else { return }
        images.removeAll { $0.key == key }
        images.append((key, image))
        if images.count > capacity { images.removeFirst(images.count - capacity) }
    }
}
