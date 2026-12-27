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
    /// The draft as it was opened: a swipe back asks before it drops more.
    @State private var opened: EntryDraft?
    @State private var asksToDrop = false
    @FocusState private var focus: Field?

    private enum Field {
        case emoji, title, text
    }

    var body: some View {
        page
        // The system's status bar shows an Earth clock: hidden here as on
        // every screen (AGENTS.md, rule 3).
        #if os(iOS)
        .leavesBySwipe(allows: {
            // A swipe is easily made: what was written is asked about first.
            let drops = draft.id == nil ? !draft.isEmpty : draft != opened
            if drops { asksToDrop = true }
            return !drops
        }, go: cancel)
        // An alert and no sheet of choices: an iPad shows that one without its way back.
        .alert(draft.id == nil ? "Drop this entry?" : "Drop what you changed?", isPresented: $asksToDrop) {
            Button("Drop", role: .destructive) { cancel() }
            Button("Keep writing", role: .cancel) {}
        }
        .statusBarHidden(true)
        #endif
        #if os(macOS)
        .presentationBackground(theme.palette.void)
        .frame(minWidth: 460, minHeight: 440)
        #endif
        .onAppear {
            if opened == nil { opened = draft }
            focus = draft.id == nil ? .text : nil
        }
        .onChange(of: picked) { _, items in take(items) }
    }

    @ViewBuilder private var page: some View {
        if model.visual == .vanilla { form } else { engraved }
    }

    /// The vanilla visual's: the system's form in a stack of its own.
    private var form: some View {
        NavigationStack {
            Form {
                if let node = draft.capture {
                    Section { VanillaFact(label: node.what, value: node.title, identifier: "composer.node") }
                }
                Section {
                    TextField("Emoji", text: $draft.emoji)
                        .focused($focus, equals: .emoji)
                        .accessibilityIdentifier("composer.emoji")
                        .onChange(of: draft.emoji) { _, typed in keepLast(typed) }
                    TextField("Title", text: $draft.title)
                        .focused($focus, equals: .title)
                        .submitLabel(.next)
                        .onSubmit { focus = .text }
                        .accessibilityIdentifier("composer.title")
                    TextField("Text", text: $draft.text, axis: .vertical)
                        .lineLimit(6...)
                        .focused($focus, equals: .text)
                        .accessibilityIdentifier("composer.text")
                } footer: { Text(moment).monospacedDigit().accessibilityIdentifier("composer.moment") }
                Section("Photos") { photos(Scribe(sheet: theme)) }
            }
            .formStyle(.grouped)
            .navigationTitle(draft.id == nil ? "New Entry" : "Edit Entry")
            .vanillaInlineTitle()
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { cancel() }.accessibilityIdentifier("composer.cancel") }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") { save() }
                        .disabled(draft.isEmpty || isSaving || isTaking)
                        .accessibilityIdentifier("composer.save")
                }
            }
        }
    }

    /// One sign: the last one typed stays.
    private func keepLast(_ typed: String) {
        if let last = typed.last, typed.count > 1 { draft.emoji = String(last) }
    }

    private var engraved: some View {
        let scribe = Scribe(sheet: theme), palette = theme.palette
        return VStack(alignment: .leading, spacing: 14) {
            HStack {
                EngravedButton(title: "Cancel", scribe: scribe, identifier: "composer.cancel") { cancel() }
                Spacer()
                scribe.value(moment, 11, digits: palette.ash, letters: palette.etch3)
                    .accessibilityIdentifier("composer.moment")
                Spacer()
                EngravedButton(title: "Save", scribe: scribe, lit: true, identifier: "composer.save") { save() }
                    .disabled(draft.isEmpty || isSaving || isTaking)
                    .opacity(draft.isEmpty ? 0.4 : 1)
            }
            if let node = draft.capture {
                // The entry is written at a node an alarm rang for.
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    scribe.engraved("At", 6.5, palette.etch3)
                    scribe.value(node.title, 13, digits: palette.lumen, letters: palette.lumenMid)
                    scribe.engraved(node.what, 7, palette.ash)
                    Spacer()
                    scribe.value(node.stamp, 10, digits: palette.ash, letters: palette.etch3)
                }
                .accessibilityElement(children: .ignore)
                .accessibilityLabel("Node")
                .accessibilityValue("\(node.title), \(node.what), \(node.stamp)")
                .accessibilityIdentifier("composer.node")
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
                        .onChange(of: draft.emoji) { _, typed in keepLast(typed) }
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
    }

    /// The moment the entry bears: its own when it is corrected, now when it is new.
    private var moment: String {
        let instant = draft.id.flatMap { model.journal.entry($0) }.map { RecordTime.instant($0.time) } ?? draft.time ?? model.now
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
                ForEach(draft.blobs.shown, id: \.blob.hash) { shown in
                    BlobTile(blob: shown.blob, poster: shown.poster, scribe: scribe)
                        .frame(width: 72, height: 72)
                        .overlay(alignment: .topTrailing) {
                            Button {
                                if draft.id == nil, shown.isVideo { model.journal.forgetStory(in: [shown.blob] + [shown.poster].compactMap { $0 }) }
                                draft.blobs = draft.blobs.removing(shown.blob)
                            } label: {
                                scribe.letter("×", 15, scribe.palette.bone)
                                    .frame(width: 26, height: 26)
                                    .background(Circle().fill(scribe.palette.void.opacity(0.7)))
                                    .frame(width: 36, height: 36)
                                    .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel(shown.isVideo ? "Take the story out" : "Take the photo out")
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

    /// Leaves without writing the entry.
    private func cancel() {
        // A story filmed for an entry that is not written is not kept.
        if draft.id == nil { model.journal.forgetStory(in: draft.blobs) }
        dismiss()
    }

    private func save() {
        isSaving = true
        Task {
            // The app's own moment stands still while the story camera is open.
            let now = model.isTimeFrozen ? model.now : .now
            if await model.journal.save(draft, at: now, zone: model.timeZone) { dismiss() }
            isSaving = false
        }
    }
}
