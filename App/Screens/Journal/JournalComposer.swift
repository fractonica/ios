import PhotosUI
import SwiftUI
import FractonicaKit
import FractonicaRecords

/// Where an entry is written or corrected: an emoji, a title, the text and
/// photos. A sheet over the journal, set with the theme's own type.
///
/// A new entry's time is the moment it is saved; a corrected one keeps its
/// time. The line at the top says that moment in Fractonica, in both modes.
struct JournalComposer: View {
    @Environment(AppModel.self) private var model
    @Environment(\.theme) private var theme
    @Environment(\.dismiss) private var dismiss
    @State var draft: EntryDraft
    @State private var picked: [PhotosPickerItem] = []
    @State private var isTaking = false
    @State private var isSaving = false
    @FocusState private var focus: Field?

    private enum Field {
        case emoji, title, text
    }

    var body: some View {
        let scribe = Scribe(sheet: theme), palette = theme.palette
        VStack(alignment: .leading, spacing: 14) {
            HStack {
                EngravedButton(title: "Cancel", scribe: scribe, identifier: "composer.cancel") { dismiss() }
                Spacer()
                scribe.value(moment, 11, digits: palette.ash, letters: palette.etch3)
                Spacer()
                EngravedButton(title: "Save", scribe: scribe, lit: true, identifier: "composer.save") { save() }
                    .disabled(draft.isEmpty || isSaving || isTaking)
                    .opacity(draft.isEmpty ? 0.4 : 1)
            }
            HStack(alignment: .lastTextBaseline, spacing: 12) {
                line("Emoji") {
                    TextField("", text: $draft.emoji, prompt: scribe.letter("·", 22, palette.etch3))
                        .textFieldStyle(.plain)
                        .font(scribe.font(22))
                        .multilineTextAlignment(.center)
                        .focused($focus, equals: .emoji)
                        .accessibilityLabel("Emoji")
                        .accessibilityIdentifier("composer.emoji")
                        // One sign: the last one typed stays.
                        .onChange(of: draft.emoji) { _, typed in
                            if let last = typed.last, typed.count > 1 { draft.emoji = String(last) }
                        }
                }
                .frame(width: 52)
                line("Title") {
                    TextField("", text: $draft.title)
                        .textFieldStyle(.plain)
                        .font(scribe.font(19))
                        .foregroundStyle(palette.bone)
                        .focused($focus, equals: .title)
                        .submitLabel(.next)
                        .onSubmit { focus = .text }
                        .accessibilityLabel("Title")
                        .accessibilityIdentifier("composer.title")
                }
            }
            scribe.engraved("Text", 6.5, palette.etch3)
            TextEditor(text: $draft.text)
                .font(scribe.font(15))
                .foregroundStyle(palette.bone)
                .scrollContentBackground(.hidden)
                .focused($focus, equals: .text)
                .frame(minHeight: 140)
                .overlay(alignment: .bottom) { Rectangle().fill(focus == .text ? palette.lumen : palette.etch2).frame(height: 1) }
                .accessibilityLabel("Text")
                .accessibilityIdentifier("composer.text")
            photos(scribe)
        }
        .tint(palette.lumen)
        .padding(20)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .background(palette.void)
        .presentationBackground(palette.void)
        // The system's status bar shows an Earth clock: hidden here as on
        // every screen (AGENTS.md, rule 3).
        #if os(iOS)
        .statusBarHidden(true)
        #endif
        #if os(macOS)
        .frame(minWidth: 460, minHeight: 440)
        #endif
        .onAppear { focus = draft.id == nil ? .text : nil }
        .onChange(of: picked) { _, items in take(items) }
    }

    /// The moment the entry bears: its own when it is corrected, now when it is new.
    private var moment: String {
        let instant = draft.id.flatMap { model.journal.entry($0) }.map { RecordTime.instant($0.time) } ?? model.now
        return (try? model.clock.date(at: instant))?.text(.shortLetters, finest: .preon) ?? ""
    }

    private func line<Content: View>(_ label: String, @ViewBuilder _ content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Scribe(sheet: theme).engraved(label, 6.5, theme.palette.etch3)
            content().frame(minHeight: 30)
            Rectangle().fill(theme.palette.etch2).frame(height: 1)
        }
    }

    private func photos(_ scribe: Scribe) -> some View {
        let word = isTaking ? "Adding" : "Add photo"
        return ScrollView(.horizontal) {
            HStack(spacing: 8) {
                ForEach(draft.blobs, id: \.hash) { blob in
                    BlobTile(blob: blob, scribe: scribe)
                        .frame(width: 72, height: 72)
                        .overlay(alignment: .topTrailing) {
                            Button { draft.blobs.removeAll { $0.hash == blob.hash } } label: {
                                scribe.letter("×", 15, scribe.palette.bone)
                                    .frame(width: 26, height: 26)
                                    .background(Circle().fill(scribe.palette.void.opacity(0.7)))
                                    .frame(width: 36, height: 36)
                                    .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel("Take the photo out")
                        }
                }
                PhotosPicker(selection: $picked, maxSelectionCount: 12, matching: .images) {
                    scribe.engraved(word, 7, scribe.palette.ash)
                        .frame(width: 96, height: 72)
                        .overlay(RoundedRectangle(cornerRadius: 3).stroke(scribe.palette.etch2, lineWidth: 1))
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("composer.photo")
            }
        }
        .scrollIndicators(.hidden)
    }

    private func take(_ items: [PhotosPickerItem]) {
        guard !items.isEmpty else { return }
        picked = []
        isTaking = true
        Task {
            for item in items {
                guard let data = try? await item.loadTransferable(type: Data.self), let blob = await model.journal.addPhoto(data) else { continue }
                if !draft.blobs.contains(where: { $0.hash == blob.hash }) { draft.blobs.append(blob) }
            }
            isTaking = false
        }
    }

    private func save() {
        isSaving = true
        Task {
            if await model.journal.save(draft, at: model.now, zone: model.timeZone) { dismiss() }
            isSaving = false
        }
    }
}
