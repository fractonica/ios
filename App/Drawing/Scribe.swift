import SwiftUI

/// Sets text where there is no canvas: the rows of a list, a form, a sheet.
/// The same styles as ``Ink`` draws with (`Theme.engraved`, `.value`,
/// `.letter`, `.earthText`), the same tokens; sizes are given in design
/// points and scaled as a canvas scales its drawing.
struct Scribe {
    let theme: Theme
    /// View points per design point.
    let scale: CGFloat
    /// The smallest engraved word, in view points (DESIGN.md §3).
    let engravedFloor: CGFloat

    /// For a view laid into the design (a screen's list or form).
    init(_ theme: Theme, _ space: DesignSpace) {
        self.theme = theme
        scale = space.scale
        engravedFloor = space.layout == .phone ? DesignSpace.phoneEngravedMinimum : 0
    }

    /// For a sheet: the system's own space, nothing scaled.
    init(sheet theme: Theme) {
        self.theme = theme
        scale = 1
        engravedFloor = DesignSpace.phoneEngravedMinimum
    }

    /// For the small app Fractonica Device, whose page is read from further away.
    init(_ theme: Theme, scale: CGFloat) {
        self.theme = theme
        self.scale = scale
        engravedFloor = DesignSpace.phoneEngravedMinimum
    }

    var palette: Palette { theme.palette }

    /// A design length in view points.
    func length(_ design: CGFloat) -> CGFloat { design * scale }

    func engraved(_ text: String, _ size: CGFloat, _ color: Color) -> Text {
        Text(Ink.attributed(text, theme.engraved(max(size * scale, engravedFloor), color)))
    }

    func value(_ text: String, _ size: CGFloat, weight: Font.Weight? = nil, digits: Color? = nil, letters: Color? = nil) -> Text {
        Text(Ink.attributed(text, theme.value(size * scale, weight: weight, digits: digits, letters: letters)))
    }

    func letter(_ text: String, _ size: CGFloat, _ color: Color, weight: Font.Weight? = nil) -> Text {
        Text(Ink.attributed(text, theme.letter(size * scale, color, weight: weight)))
    }

    func earth(_ text: String, _ size: CGFloat) -> Text {
        Text(Ink.attributed(text, theme.earthText(size * scale)))
    }

    /// The reading face, for text that is typed or flows over lines.
    func font(_ size: CGFloat, weight: Font.Weight? = nil) -> Font {
        theme.type.reading.font(size: size * scale, weight: weight ?? theme.type.valueWeight)
    }

    /// Written text with its inline Markdown shown (`**bold**`, `*italic*`,
    /// `` `code` ``, links): what a journal entry's text is.
    func prose(_ text: String) -> Text {
        let options = AttributedString.MarkdownParsingOptions(interpretedSyntax: .inlineOnlyPreservingWhitespace)
        return Text((try? AttributedString(markdown: text, options: options)) ?? AttributedString(text))
    }
}

/// A word that is pressed: engraved capitals in a hairline frame, at least
/// 44 points tall to the finger.
struct EngravedButton: View {
    let title: String
    let scribe: Scribe
    var lit = false
    /// It stands over a camera's picture or a video: on a ground of its own.
    var overPicture = false
    var identifier: String?
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            scribe.engraved(title, 7.5, lit ? scribe.palette.lumen : overPicture ? scribe.palette.bone : scribe.palette.ash)
                .padding(.horizontal, scribe.length(12))
                .frame(minHeight: max(scribe.length(30), 30))
                .background(Capsule().fill(scribe.palette.void.opacity(overPicture ? 0.5 : 0)))
                .overlay(Capsule().stroke(lit ? scribe.palette.lumenDim : overPicture ? scribe.palette.etch3 : scribe.palette.etch2, lineWidth: 1))
                .frame(minHeight: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(title.capitalized)
        .accessibilityIdentifier(identifier ?? title)
    }
}

/// A button that acts only when it is held for a second, for what cannot be
/// taken back: it fills while it is pressed, and empties when it is let go.
struct HoldButton: View {
    let title: String
    let scribe: Scribe
    var identifier: String?
    let action: () -> Void
    @State private var isHeld = false

    /// Seconds.
    static let hold = 1.0

    var body: some View {
        let palette = scribe.palette
        scribe.engraved(title, 7.5, palette.bone)
            .padding(.horizontal, scribe.length(16))
            .frame(minHeight: max(scribe.length(34), 34))
            .background {
                ZStack {
                    palette.void.opacity(0.5)
                    palette.now.opacity(0.7).scaleEffect(x: isHeld ? 1 : 0, anchor: .leading)
                }
                .clipShape(Capsule())
            }
            .overlay(Capsule().stroke(palette.etch3, lineWidth: 1))
            .frame(minHeight: 44)
            .contentShape(Rectangle())
            .onLongPressGesture(minimumDuration: HoldButton.hold, maximumDistance: 60, perform: action) { pressing in
                withAnimation(pressing ? .linear(duration: HoldButton.hold) : .easeOut(duration: 0.2)) { isHeld = pressing }
            }
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(title.capitalized)
            .accessibilityAddTraits(.isButton)
            .accessibilityAction { action() }
            .accessibilityIdentifier(identifier ?? title)
    }
}
