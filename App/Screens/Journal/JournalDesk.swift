import SwiftUI

/// What is open over the journal: an entry, the composer, the story camera.
/// Every visual's journal has one and presents it with `journalDesk(_:)`.
@MainActor
@Observable
final class JournalDesk {
    /// The entry that is open.
    var opened: String?
    /// What the composer writes; `nil` while it is closed.
    var draft: EntryDraft?
    /// The story camera is open.
    var filming: StoryStart?
    /// A story the camera has made, waiting for the camera to close.
    var filmed: EntryDraft?

    /// The composer, with an entry to correct in it.
    func edit(_ entry: EntryReading) {
        draft = EntryDraft(id: entry.id, emoji: entry.emoji ?? "", title: entry.title ?? "", text: entry.text, blobs: entry.blobs)
    }

    func delete(_ entry: EntryReading, _ model: AppModel) {
        opened = nil
        Task { await model.journal.delete(entry.id, at: model.now) }
    }
}

extension View {
    /// Shows what is open over the journal, and takes what other screens
    /// lead here with (an alarm that was pressed, an entry to open).
    func journalDesk(_ desk: JournalDesk) -> some View {
        modifier(JournalDeskCovers(desk: desk))
    }
}

private struct JournalDeskCovers: ViewModifier {
    @Bindable var desk: JournalDesk
    @Environment(AppModel.self) private var model
    @Environment(\.designSpace) private var space
    @Environment(\.theme) private var theme

    func body(content: Content) -> some View {
        content
            // An alarm that was pressed leads here: the composer opens for an
            // entry written at that node.
            .onAppear {
                takeAlarm()
                takeWanted()
            }
            .onChange(of: model.alarms.opened) { _, _ in takeAlarm() }
            .onChange(of: model.journal.wanted) { _, _ in takeWanted() }
            // On the phone the composer takes the whole screen: a sheet would
            // bring the system's status bar back, and with it an Earth clock.
            #if os(iOS)
            .fullScreenCover(isPresented: composing) { composer }
            // The story camera takes the whole screen too. When it has made a
            // story it closes, and then the composer opens with the story in it.
            .fullScreenCover(item: $desk.filming, onDismiss: afterFilming) { _ in
                StoryScreen { blobs, began in desk.filmed = EntryDraft(blobs: blobs, time: began) }
                    .environment(model)
                    .environment(\.theme, model.coverTheme)
                    .carriesLiveLine(model.live, model.coverTheme)
                    .showsIdentity(model, model.coverTheme, space)
            }
            #else
            .sheet(isPresented: composing) { composer.carriesCall(model) }
            #endif
            // The hub puts nothing over an entry that is being written, and the
            // screen saver does not come.
            .onChange(of: desk.draft != nil) { _, writes in
                if writes { model.live.hold(.entry) } else { model.live.giveBack(.entry) }
            }
    }

    /// An alarm pressed where nothing films (a Mac) leads to the composer,
    /// for an entry at its node. Where there is a camera a node rings as a
    /// call instead (`CallModel`).
    private func takeAlarm() {
        guard let node = model.alarms.opened else { return }
        model.alarms.opened = nil
        desk.draft = EntryDraft(capture: node)
    }

    /// Another screen leads to an entry (what was just taken of a board). It
    /// opens as soon as the hub has told of it.
    private func takeWanted() {
        guard let wanted = model.journal.wanted else { return }
        model.journal.wanted = nil
        desk.opened = wanted
    }

    /// The camera has closed: the composer opens with the story it made.
    private func afterFilming() {
        if let story = desk.filmed { desk.draft = story }
        desk.filmed = nil
    }

    private var composing: Binding<Bool> {
        Binding(get: { desk.draft != nil }, set: { if !$0 { desk.draft = nil } })
    }

    @ViewBuilder private var composer: some View {
        if let draft = desk.draft {
            JournalComposer(draft: draft)
                .environment(model)
                .environment(\.theme, theme)
                .carriesLiveLine(model.live, theme)
                .showsIdentity(model, theme, space)
        }
    }
}
