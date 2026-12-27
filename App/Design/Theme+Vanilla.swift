import SwiftUI

extension Theme {
    /// The system's own semantic colours and its own face, light or dark as
    /// the device is: for the instrument's pieces the vanilla visual sets
    /// among the system's controls (a board's instrument, an entry's files).
    /// The pages themselves ask the system and need no token.
    static let vanilla = Theme(
        name: "vanilla",
        palette: Palette(
            void: SystemColor.background,
            plate: SystemColor.background,
            etch1: SystemColor.separator,
            etch2: SystemColor.separator,
            etch3: SystemColor.tertiary,
            ash: SystemColor.secondary,
            bone: SystemColor.label,
            lumen: .accentColor,
            lumenMid: .accentColor,
            lumenDim: SystemColor.separator,
            lumenEtch: SystemColor.separator,
            lumenMajor: .accentColor,
            now: .red,
            nowCore: SystemColor.background,
            sol: .orange,
            solDim: SystemColor.tertiary,
            solLabel: SystemColor.secondary,
            solEmpty: SystemColor.separator,
            hAlpha: .red,
            earth: SystemColor.secondary,
            between: SystemColor.tertiary,
            majorLabel: SystemColor.secondary,
            majorName: SystemColor.secondary,
            seal: SystemColor.secondary,
            listText: SystemColor.secondary
        ),
        type: Typography(
            reading: .system,
            engraved: .system,
            earth: .system,
            readingWeight: .regular,
            valueWeight: .regular,
            earthWeight: .regular,
            engravedTracking: 0.04,
            dateTracking: 0,
            engravedHasGreek: true
        ),
        line: Theme.astrolabe.line,
        glow: Glow(radiusPhone: 0, radiusDesktop: 0, arc: 0, glyph: 0, now: 0, planet: 0),
        // One picture for light and dark: a blue ocean and green land.
        globe: Globe(
            light: 0xDDEBCF, dark: 0x1F6FD6, penumbra: 0.28, umbra: 1,
            limb: 0x8FBEF5, mirror: 0x8FBEF5, mark: 0xFFFFFF
        ),
        isTurned: false
    )
}

/// The system's semantic colours by one name on both platforms.
enum SystemColor {
    #if os(iOS)
    static let background = Color(uiColor: .systemBackground)
    static let label = Color(uiColor: .label)
    static let secondary = Color(uiColor: .secondaryLabel)
    static let tertiary = Color(uiColor: .tertiaryLabel)
    static let separator = Color(uiColor: .separator)
    #else
    static let background = Color(nsColor: .windowBackgroundColor)
    static let label = Color(nsColor: .labelColor)
    static let secondary = Color(nsColor: .secondaryLabelColor)
    static let tertiary = Color(nsColor: .tertiaryLabelColor)
    static let separator = Color(nsColor: .separatorColor)
    #endif

    /// The colour of a screen's icon, as the system's Settings has one for each.
    static func icon(_ screen: Screen) -> Color {
        switch screen {
        case .now: return .blue
        case .journal: return .orange
        case .ladder: return .purple
        case .lens: return .cyan
        case .wave: return .teal
        case .sequence: return .brown
        case .nuclide: return .pink
        case .boards, .board, .instrument: return .green
        case .alarms: return .red
        case .standby: return .mint
        case .hub: return .indigo
        case .device, .clock, .settings: return .gray
        }
    }
    static let onIcon = Color.white
}
