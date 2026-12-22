import SwiftUI

/// The colours a board's own light shows. They are values of that board, not
/// tokens of the theme: the light on the desk is the colour it is in either
/// theme.
struct LampColour: Equatable, Sendable {
    /// 0...1 round the circle of hues.
    var hue: Double
    /// 0 white, 1 full.
    var depth: Double

    init(hue: Double, depth: Double) {
        self.hue = hue
        self.depth = depth
    }

    /// From `0xRRGGBB`, whatever its brightness: a lamp's brightness is a value of its own.
    init(rgb: Int64) {
        let red = Double(rgb >> 16 & 0xFF), green = Double(rgb >> 8 & 0xFF), blue = Double(rgb & 0xFF)
        let most = max(red, green, blue), spread = most - min(red, green, blue)
        guard most > 0, spread > 0 else {
            self.init(hue: 0, depth: 0)
            return
        }
        let sector: Double
        if most == red {
            sector = (green - blue) / spread + (green < blue ? 6 : 0)
        } else if most == green {
            sector = (blue - red) / spread + 2
        } else {
            sector = (red - green) / spread + 4
        }
        self.init(hue: sector / 6, depth: spread / most)
    }

    /// `0xRRGGBB` at its brightest.
    var rgb: Int64 {
        func channel(_ offset: Double) -> Int64 {
            let place = (offset + hue * 6).truncatingRemainder(dividingBy: 6)
            return Int64((255 * (1 - depth * max(0, min(place, 4 - place, 1)))).rounded())
        }
        return channel(5) << 16 | channel(3) << 8 | channel(1)
    }

    var color: Color { LampColour.color(rgb: rgb) }

    /// The colour a board reports.
    static func color(rgb: Int64) -> Color {
        Color(.sRGB, red: Double(rgb >> 16 & 0xFF) / 255, green: Double(rgb >> 8 & 0xFF) / 255, blue: Double(rgb & 0xFF) / 255)
    }

    /// The circle of hues laid along a line.
    static let hues: [Color] = stride(from: 0.0, through: 1, by: 1.0 / 12).map { LampColour(hue: $0, depth: 1).color }
}
