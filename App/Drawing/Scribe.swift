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

/// A line to type on: an engraved label, the text, a rule under it. In a
/// still picture the text is drawn (a text field is not a drawing).
struct RuledField: View {
    let label: String
    @Binding var text: String
    var prompt = ""
    let identifier: String
    let scribe: Scribe
    var onSubmit: () -> Void = {}

    @Environment(AppModel.self) private var model
    @FocusState private var hasKeyboard: Bool

    var body: some View {
        let palette = scribe.palette
        VStack(alignment: .leading, spacing: scribe.length(4)) {
            scribe.engraved(label, 6.5, palette.etch3)
            Group {
                if model.drawsStill {
                    (text.isEmpty ? scribe.letter(prompt, 12.5, palette.etch3) : scribe.letter(text, 12.5, palette.bone))
                } else {
                    TextField("", text: $text, prompt: scribe.letter(prompt, 12.5, palette.etch3))
                        .textFieldStyle(.plain)
                        .font(scribe.font(12.5))
                        .foregroundStyle(palette.bone)
                        .tint(palette.lumen)
                        .autocorrectionDisabled()
                        #if os(iOS)
                        .textInputAutocapitalization(.never)
                        #endif
                        .focused($hasKeyboard)
                        .onSubmit(onSubmit)
                        .accessibilityLabel(label.capitalized)
                        .accessibilityIdentifier(identifier)
                }
            }
            .frame(maxWidth: .infinity, minHeight: scribe.length(18), alignment: .leading)
            Rectangle().fill(hasKeyboard ? palette.lumen : palette.etch2).frame(height: 1)
        }
        .onChange(of: hasKeyboard) { _, has in model.isTyping = has }
        .onDisappear { if hasKeyboard { model.isTyping = false } }
    }
}

/// What scrolls on a live screen and stands still in a still picture: the
/// renderer of a still picture draws no scroll view, so there the first part
/// is laid out as it is and cut at the frame.
struct Scroll<Content: View>: View {
    @Environment(AppModel.self) private var model
    @ViewBuilder let content: () -> Content

    var body: some View {
        if model.drawsStill {
            // The frame keeps its size whatever the content's height; the
            // content hangs from its top and is cut at its bottom.
            Color.clear
                .overlay(alignment: .topLeading) { content().fixedSize(horizontal: false, vertical: true) }
                .clipped()
        } else {
            ScrollView { content().frame(maxWidth: .infinity, alignment: .topLeading) }
                .scrollIndicators(.hidden)
        }
    }
}
