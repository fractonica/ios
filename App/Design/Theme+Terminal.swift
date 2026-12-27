import SwiftUI

extension Theme {
    /// One phosphor on black glass, for the pages the terminal carries from
    /// the instrument and for its own lines (``TermTone`` picks from it).
    static let terminal = Theme(
        name: "terminal",
        palette: Palette(
            void: Color(token: 0x020A05),
            plate: Color(token: 0x03130A),
            etch1: Color(token: 0x08301A),
            etch2: Color(token: 0x0E4A28),
            etch3: Color(token: 0x1F9A4E),
            ash: Color(token: 0x29B85F),
            bone: Color(token: 0x4DFF8C),
            lumen: Color(token: 0xC8FFD9),
            lumenMid: Color(token: 0x4DFF8C),
            lumenDim: Color(token: 0x1F9A4E),
            lumenEtch: Color(token: 0x0E4A28),
            lumenMajor: Color(token: 0x29B85F),
            now: Color(token: 0xC8FFD9),
            nowCore: Color(token: 0xFFFFFF),
            sol: Color(token: 0xFFB545),
            solDim: Color(token: 0x7A561F),
            solLabel: Color(token: 0xC98B2E),
            solEmpty: Color(token: 0x3A2A10),
            hAlpha: Color(token: 0xFF6A5A),
            earth: Color(token: 0x6FD3E8),
            between: Color(token: 0x1F9A4E),
            majorLabel: Color(token: 0x1F9A4E),
            majorName: Color(token: 0x29B85F),
            seal: Color(token: 0x29B85F),
            listText: Color(token: 0x4DFF8C)
        ),
        type: Typography(
            reading: .named("Menlo-Regular"),
            engraved: .named("Menlo-Regular"),
            earth: .named("Menlo-Regular"),
            readingWeight: .regular,
            valueWeight: .regular,
            earthWeight: .regular,
            engravedTracking: 0,
            dateTracking: 0,
            engravedHasGreek: true
        ),
        line: Theme.astrolabe.line,
        glow: Glow(radiusPhone: 2.0, radiusDesktop: 2.4, arc: 0.4, glyph: 0.4, now: 0.6, planet: 0.4),
        globe: Globe(
            light: 0x4DFF8C, dark: 0x06240F, penumbra: 0.28, umbra: 1,
            limb: 0x1F9A4E, mirror: 0x29B85F, mark: 0xC8FFD9
        ),
        isTurned: false
    )
}

/// The terminal's character cell.
enum TermFace {
    /// A character's width and a line's height, in parts of the size:
    /// Menlo's own, so that box drawing joins.
    static let advance: CGFloat = 0.60205
    static let leading: CGFloat = 1.17

    static func font(_ size: CGFloat) -> Font { .custom("Menlo-Regular", fixedSize: size) }
}
