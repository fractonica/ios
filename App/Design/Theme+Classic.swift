import SwiftUI

extension Theme {
    /// The first iPhones' colours, for the pages the classic visual carries
    /// from the instrument (dark text on the grouped table's blue-grey) and
    /// for the pieces both share. What only the classic visual has (glossy
    /// bars, cells, the wheel) is in ``ClassicPaint``.
    static let classic = Theme(
        name: "classic",
        palette: Palette(
            void: Color(token: 0xD5D9DF),
            plate: Color(token: 0xD5D9DF),      // no vignette on a table's ground
            etch1: Color(token: 0xC3C9D1),
            etch2: Color(token: 0xA9B0BA),
            etch3: Color(token: 0x5F6B7C),
            ash: Color(token: 0x4C566C),        // a group's heading
            bone: Color(token: 0x111417),
            lumen: Color(token: 0x1B4F9C),
            lumenMid: Color(token: 0x385487),   // a cell's value
            lumenDim: Color(token: 0x8CA1C2),
            lumenEtch: Color(token: 0xA9B8D0),
            lumenMajor: Color(token: 0x6D84A2),
            now: Color(token: 0xC4201C),
            nowCore: Color(token: 0xFFFFFF),
            sol: Color(token: 0xB36B00),
            solDim: Color(token: 0xC9A15B),
            solLabel: Color(token: 0x8A5A0C),
            solEmpty: Color(token: 0xD9CBB0),
            hAlpha: Color(token: 0xC4201C),
            earth: Color(token: 0x2F6B3A),
            between: Color(token: 0x5F6B7C),
            majorLabel: Color(token: 0x5F6B7C),
            majorName: Color(token: 0x2B3444),
            seal: Color(token: 0x4C566C),
            listText: Color(token: 0x2B3444)
        ),
        type: Typography(
            reading: .named("Helvetica"),
            engraved: .named("Helvetica-Bold"),
            earth: .named("Helvetica"),
            readingWeight: .regular,
            valueWeight: .regular,
            earthWeight: .regular,
            engravedTracking: 0.04,
            dateTracking: 0.02,
            engravedHasGreek: true
        ),
        line: Theme.astrolabe.line,
        glow: Glow(radiusPhone: 0, radiusDesktop: 0, arc: 0, glyph: 0, now: 0, planet: 0),
        // The wallpaper every one of them came with: a blue planet.
        globe: Globe(
            light: 0xDCE6D2, dark: 0x173A6B, penumbra: 0.28, umbra: 1,
            limb: 0x7FA8DC, mirror: 0x7FA8DC, mark: 0xFFFFFF
        ),
        isTurned: false
    )
}

/// What the classic visual is painted with, beyond the token table every
/// visual has: the stops of its glossy gradients, its cells, its faces.
enum ClassicPaint {
    private static func stops(_ pairs: [(Double, UInt32)]) -> LinearGradient {
        LinearGradient(stops: pairs.map { Gradient.Stop(color: Color(token: $0.1), location: $0.0) }, startPoint: .top, endPoint: .bottom)
    }

    static let white = Color(token: 0xFFFFFF)
    static let black = Color(token: 0x000000)
    static let text = Color(token: 0x000000)
    /// The second line of a cell.
    static let quiet = Color(token: 0x6B6B6B)
    /// What stands at a cell's right.
    static let value = Color(token: 0x385487)
    static let heading = Color(token: 0x4C566C)
    static let rule = Color(token: 0xABABAB)
    static let earth = Color(token: 0x2F6B3A)
    static let ground = Color(token: 0xC5CCD4)
    static let stripe = Color(token: 0xCBD2D8)
    static let destructive = stops([(0, 0xE98A86), (0.5, 0xD5403A), (0.5, 0xC4201C), (1, 0xA81612)])

    /// The navigation bar, its buttons, and a button held down.
    static let bar = stops([(0, 0xB4C1D2), (0.5, 0x8AA0BC), (0.5, 0x7C94B3), (1, 0x6A83A5)])
    static let barEdge = Color(token: 0x2D3642)
    static let button = stops([(0, 0x8FA6C3), (0.5, 0x6482AC), (0.5, 0x5574A1), (1, 0x4A6B9A)])
    static let buttonLit = stops([(0, 0x7FA7EE), (0.5, 0x3B73DE), (0.5, 0x2463DB), (1, 0x2566DD)])
    static let buttonEdge = Color(token: 0x39506F)
    /// The black bar at the foot, and the light under its chosen tab.
    static let tabs = stops([(0, 0x434343), (0.5, 0x222222), (0.5, 0x0B0B0B), (1, 0x000000)])
    static let tab = Color(token: 0x9A9A9A)
    static let tabLit = Color(token: 0x6FB2F6)
    static let gloss = Color(token: 0xFFFFFF).opacity(0.14)
    /// A chosen row.
    static let chosen = stops([(0, 0x058CF5), (1, 0x015DE6)])
    /// A plain table's section heading.
    static let section = stops([(0, 0x909FAA), (1, 0xB8C1C8)])
    /// The strip that leads back: a call in progress, then; now, the present.
    static let strip = stops([(0, 0x8BD56C), (0.5, 0x4FB02C), (0.5, 0x3FA01B), (1, 0x4DAE28)])
    /// The wheel: its case, its drums and the pane over the chosen row.
    static let wheelCase = stops([(0, 0x6E7180), (0.5, 0x3B3D4A), (0.5, 0x292A37), (1, 0x282936)])
    static let drum = stops([(0, 0x85868E), (0.18, 0xD2D3D8), (0.4, 0xFDFDFE), (0.6, 0xFDFDFE), (0.82, 0xD2D3D8), (1, 0x85868E)])
    static let pane = Color(token: 0x5F7FBF).opacity(0.28)
    static let paneEdge = Color(token: 0x5A6B8E)
    static let drumText = Color(token: 0x14151A)
    /// The chart's blue.
    static let chart = stops([(0, 0x35507C), (0.5, 0x1C3258), (0.5, 0x14284B), (1, 0x0D1C38)])
    static let chartLine = Color(token: 0xFFFFFF)
    static let chartFill = Color(token: 0x9CC3F5).opacity(0.28)
    static let chartGrid = Color(token: 0xFFFFFF).opacity(0.16)
    static let chartNow = Color(token: 0xFFD24A)
    /// Ruled yellow paper.
    static let paper = Color(token: 0xFBF6B4)
    static let paperRule = Color(token: 0xA9C3D9)
    static let paperMargin = Color(token: 0xD98C7C)
    static let ink = Color(token: 0x4A2C14)
    /// The springboard's ground.
    static let board = stops([(0, 0x2B3A4F), (0.55, 0x0F1722), (1, 0x000000)])

    /// The two ends of an app icon's colour.
    static func icon(_ screen: Screen) -> LinearGradient {
        switch screen {
        case .now: return stops([(0, 0x3A4C66), (1, 0x070B12)])
        case .journal: return stops([(0, 0xF7E27A), (1, 0xD9A520)])
        case .ladder: return stops([(0, 0xB58BE8), (1, 0x5A2BA3)])
        case .lens: return stops([(0, 0x8FC7F7), (1, 0x1D62B8)])
        case .wave: return stops([(0, 0x7FD1C8), (1, 0x0F6E6A)])
        case .sequence: return stops([(0, 0xD0A77C), (1, 0x7A4A22)])
        case .nuclide: return stops([(0, 0xF6A46C), (1, 0xC4401C)])
        case .boards, .board, .instrument: return stops([(0, 0x9BDA7C), (1, 0x2F7F1E)])
        case .alarms: return stops([(0, 0xF08A8A), (1, 0xA81616)])
        case .standby: return stops([(0, 0x8C86D9), (1, 0x2B2470)])
        case .hub: return stops([(0, 0x9FB6D6), (1, 0x3B5B8C)])
        case .device, .clock, .settings: return stops([(0, 0xC9CDD3), (1, 0x6A7079)])
        }
    }

    // The faces: Helvetica as it was before San Francisco, and a note's hand.
    static func font(_ size: CGFloat) -> Font { .custom("Helvetica", fixedSize: size) }
    static func bold(_ size: CGFloat) -> Font { .custom("Helvetica-Bold", fixedSize: size) }
    static func light(_ size: CGFloat) -> Font { .custom("Helvetica-Light", fixedSize: size) }
    static func hand(_ size: CGFloat) -> Font { .custom("MarkerFelt-Thin", fixedSize: size) }
}
