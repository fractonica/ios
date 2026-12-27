import SwiftUI

extension Theme {
    /// Typewriter ink on a sheet of paper, for the pages the paper visual
    /// carries from the instrument. What only the paper visual has (the
    /// folder, the stamps, the pencil) is in ``PaperInk``.
    static let paper = Theme(
        name: "paper",
        palette: Palette(
            void: Color(token: 0xF3ECDA),
            plate: Color(token: 0xF3ECDA),
            etch1: Color(token: 0xD9CFB8),
            etch2: Color(token: 0xB3A88F),
            etch3: Color(token: 0x756C5B),
            ash: Color(token: 0x5A5245),
            bone: Color(token: 0x25211C),
            lumen: Color(token: 0x1D3C8F),      // a fountain pen
            lumenMid: Color(token: 0x3A56A0),
            lumenDim: Color(token: 0x8F9EC6),
            lumenEtch: Color(token: 0xB9C1D8),
            lumenMajor: Color(token: 0x3A56A0),
            now: Color(token: 0xB3261E),
            nowCore: Color(token: 0xF3ECDA),
            sol: Color(token: 0x9A5B00),
            solDim: Color(token: 0xC9A15B),
            solLabel: Color(token: 0x7D5516),
            solEmpty: Color(token: 0xDCCDA9),
            hAlpha: Color(token: 0xB3261E),
            earth: Color(token: 0x2F4F9E),
            between: Color(token: 0x756C5B),
            majorLabel: Color(token: 0x756C5B),
            majorName: Color(token: 0x3D372E),
            seal: Color(token: 0x5A5245),
            listText: Color(token: 0x3D372E)
        ),
        type: Typography(
            reading: .named("CourierNewPSMT"),
            engraved: .named("CourierNewPS-BoldMT"),
            earth: .named("BradleyHandITCTT-Bold"),
            readingWeight: .regular,
            valueWeight: .regular,
            earthWeight: .regular,
            engravedTracking: 0.02,
            dateTracking: 0,
            engravedHasGreek: true
        ),
        line: Theme.astrolabe.line,
        glow: Glow(radiusPhone: 0, radiusDesktop: 0, arc: 0, glyph: 0, now: 0, planet: 0),
        // A print from a black-and-white negative.
        globe: Globe(
            light: 0xD8D2C2, dark: 0x34312C, penumbra: 0.28, umbra: 1,
            limb: 0x9A9484, mirror: 0x9A9484, mark: 0xF3ECDA
        ),
        isTurned: false
    )
}

/// What a dossier is made of, beyond the token table every visual has.
enum PaperInk {
    /// The folder, its darker edge, and the sheet that lies in it.
    static let folder = Color(token: 0xCDA973)
    static let folderEdge = Color(token: 0x9C7A48)
    static let sheet = Color(token: 0xF3ECDA)
    static let under = Color(token: 0xE4DAC2)
    static let fibre = Color(token: 0x8C7B58)
    static let shadow = Color(token: 0x3B2A12)
    /// Typed, typed faintly, ruled.
    static let type = Color(token: 0x25211C)
    static let faint = Color(token: 0x4C4538)
    static let rule = Color(token: 0xA89D85)
    /// By hand: a pen, a red pencil, a grey one, a marker.
    static let pen = Color(token: 0x1D3C8F)
    static let red = Color(token: 0xB3261E)
    static let pencil = Color(token: 0x6B655C)
    static let marker = Color(token: 0xF6DE3F)
    /// A photograph's border, the clip that holds it.
    static let border = Color(token: 0xFBF8F0)
    static let night = Color(token: 0x1E1C19)
    static let steel = Color(token: 0x7E838A)
    /// An index card and its lines; squared paper.
    static let card = Color(token: 0xFBF7EA)
    static let cardLine = Color(token: 0x9FB8D3)
    static let grid = Color(token: 0x6FA58B)
    static let slip = Color(token: 0xF3C9C2)

    /// The card an index tab is cut from.
    static func tab(_ screen: Screen) -> Color {
        switch screen {
        case .now: return Color(token: 0xE9B9A6)
        case .journal: return Color(token: 0xB9CDDD)
        case .clock: return Color(token: 0xC3D3AE)
        case .boards: return Color(token: 0xEAD79A)
        default: return Color(token: 0xD6CDE0)
        }
    }

    static func typed(_ size: CGFloat) -> Font { .custom("CourierNewPSMT", fixedSize: size) }
    static func heavy(_ size: CGFloat) -> Font { .custom("CourierNewPS-BoldMT", fixedSize: size) }
    static func title(_ size: CGFloat) -> Font { .custom("AmericanTypewriter-Bold", fixedSize: size) }
    static func hand(_ size: CGFloat) -> Font { .custom("BradleyHandITCTT-Bold", fixedSize: size) }
}
