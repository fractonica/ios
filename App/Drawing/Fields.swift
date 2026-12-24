import SwiftUI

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
