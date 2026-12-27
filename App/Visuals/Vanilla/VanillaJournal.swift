import SwiftUI
import FractonicaKit
import FractonicaRecords

/// JOURNAL on the system's list: its search, its pull to refresh, a swipe to
/// edit or delete. An entry is pushed over it.
struct VanillaJournal: View {
    @Environment(AppModel.self) private var model
    @State private var desk = JournalDesk()
    @State private var searches = false
    /// The entry a swipe asked to delete.
    @State private var condemned: EntryReading?

    var body: some View {
        @Bindable var journal = model.journal
        let reading = journal.reading(clock: model.clock, mode: model.mode, zone: model.timeZone)
        NavigationStack(path: Binding(get: { desk.opened.map { [$0] } ?? [] }, set: { desk.opened = $0.last })) {
            List {
                if journal.offersChoice {
                    Picker("Show", selection: $journal.showing) {
                        ForEach(JournalModel.Showing.allCases, id: \.self) { Text($0.word).tag($0) }
                    }
                    .pickerStyle(.segmented)
                    .labelsHidden()
                    .listRowBackground(Color.clear)
                    .listRowInsets(EdgeInsets())
                }
                ForEach(reading.sections) { section in
                    Section {
                        ForEach(section.rows) { row in
                            NavigationLink(value: row.id) { VanillaEntryRow(row: row) }
                                .accessibilityIdentifier("journal.row")
                                .swipeActions(edge: .trailing) { actions(row.id) }
                        }
                    } header: {
                        HStack {
                            Text("\(section.helion) \(section.name)")
                            Spacer()
                            Text(section.earth.map(Ink.earth) ?? section.nuclide ?? "")
                        }
                    }
                }
            }
            .overlay { if reading.isEmpty { nothing } }
            .refreshable { await model.journal.syncNow() }
            .searchable(text: $journal.search, isPresented: $searches)
            .navigationTitle("Journal")
            .toolbar { bar }
            .navigationDestination(for: String.self) { VanillaEntry(id: $0, desk: desk) }
        }
        .onChange(of: searches) { _, searches in model.isTyping = searches }
        .onDisappear { model.isTyping = false }
        .confirmationDialog("Delete this entry?", isPresented: Binding(get: { condemned != nil }, set: { if !$0 { condemned = nil } }),
                            titleVisibility: .visible, presenting: condemned) { entry in
            Button("Delete entry", role: .destructive) { desk.delete(entry, model) }
        } message: { _ in Text("It is deleted on the hub and on every device too.") }
        .journalDesk(desk)
    }

    @ViewBuilder private var nothing: some View {
        let journal = model.journal
        if let problem = journal.problem {
            ContentUnavailableView("Journal", systemImage: "exclamationmark.triangle", description: Text(problem))
        } else if journal.search.isEmpty {
            ContentUnavailableView("Nothing written yet", systemImage: Screen.journal.symbol)
        } else {
            ContentUnavailableView.search(text: journal.search)
        }
    }

    @ToolbarContentBuilder private var bar: some ToolbarContent {
        let status = model.journal.status
        let waiting = status.state == .unpaired ? 0 : status.pending
        let word = HubReading.word(status.state).capitalized
        ToolbarItem(placement: .cancellationAction) {
            Button { model.screen = .hub } label: { Label("Hub", systemImage: Screen.hub.symbol) }
                .accessibilityLabel("Hub")
                .accessibilityValue(waiting > 0 ? "\(word), \(waiting) waiting" : word)
                .accessibilityIdentifier("journal.hub")
        }
        ToolbarItemGroup(placement: .primaryAction) {
            if StoryFilming.isOffered(model) {
                Button { desk.filming = StoryStart() } label: { Label("Film a story", systemImage: "video") }
                    .accessibilityIdentifier("journal.film")
            }
            Button { desk.draft = EntryDraft() } label: { Label("Write an entry", systemImage: "square.and.pencil") }
                .accessibilityIdentifier("journal.compose")
        }
    }

    @ViewBuilder private func actions(_ id: String) -> some View {
        if let entry = VanillaEntry.read(id, model), entry.canDelete {
            Button { condemned = entry } label: { Label("Delete", systemImage: "trash") }.tint(.red)
            if entry.canEdit { Button { desk.edit(entry) } label: { Label("Edit", systemImage: "pencil") } }
        }
    }
}

private struct VanillaEntryRow: View {
    @Environment(\.theme) private var theme
    let row: JournalReading.Row

    var body: some View {
        let files = row.blobs.shown
        HStack(alignment: .top, spacing: 12) {
            VStack(alignment: .leading, spacing: 3) {
                HStack(alignment: .firstTextBaseline) {
                    Text([row.emoji, row.title ?? row.source].compactMap { $0 }.joined(separator: " ")).font(.headline).lineLimit(1)
                    Spacer(minLength: 6)
                    Text(row.place).font(.subheadline).foregroundStyle(.secondary).monospacedDigit()
                }
                if let earth = row.earth { Text(Ink.earth(earth)).font(.caption).foregroundStyle(.secondary) }
                if let measure = row.words.feed?.measure { Text("\(measure.name) \(measure.spoken)").font(.subheadline) }
                if !row.text.isEmpty { Scribe(sheet: theme).prose(row.text).font(.subheadline).foregroundStyle(.secondary).lineLimit(2) }
                if files.count > 1 { Text("\(files.count) files").font(.caption).foregroundStyle(.secondary) }
            }
            if let file = files.first, row.words.feed?.levels.isEmpty ?? true {
                BlobTile(blob: file.blob, poster: file.poster, scribe: Scribe(sheet: theme))
                    .frame(width: 60, height: 60)
                    .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(JournalTimeline.spoken(row))
    }
}

private struct VanillaEntry: View {
    @Environment(AppModel.self) private var model
    @Environment(\.theme) private var theme
    let id: String
    let desk: JournalDesk
    @State private var asksDelete = false

    @MainActor static func read(_ id: String, _ model: AppModel) -> EntryReading? {
        model.journal.entry(id).map {
            EntryReading.read($0, client: model.journal.status.link?.client, clock: model.clock, mode: model.mode, zone: model.timeZone)
        }
    }

    var body: some View {
        if let reading = VanillaEntry.read(id, model) {
            page(reading)
        } else {
            ContentUnavailableView("This entry is gone", systemImage: Screen.journal.symbol)
        }
    }

    private func page(_ reading: EntryReading) -> some View {
        let scribe = Scribe(sheet: theme)
        return ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                VStack(alignment: .leading, spacing: 4) {
                    if reading.emoji != nil || reading.title != nil {
                        Text([reading.emoji, reading.title].compactMap { $0 }.joined(separator: " ")).font(.title.bold())
                    }
                    Group {
                        Text(reading.stamp).monospacedDigit().accessibilityIdentifier("entry.stamp")
                        Text([reading.pentad, reading.name, reading.source ?? ""].filter { !$0.isEmpty }.joined(separator: " · "))
                        if let earth = reading.earth { Text(Ink.earth(earth)) }
                    }
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                }
                if !reading.text.isEmpty { scribe.prose(reading.text).textSelection(.enabled).accessibilityIdentifier("entry.text") }
                if let measure = reading.words.feed?.measure { MeasureView(measure: measure, span: reading.words.feed?.span, large: true, scribe: scribe) }
                EntryFiles(reading: reading, scribe: scribe)
                if let transcript = reading.transcript {
                    Text(transcript).foregroundStyle(.secondary).textSelection(.enabled).accessibilityIdentifier("entry.transcript")
                }
                if !reading.canDelete {
                    Text("The hub wrote this entry: it is deleted there.").font(.footnote).foregroundStyle(.secondary)
                }
            }
            .frame(maxWidth: 680, alignment: .leading)
            .padding()
            .frame(maxWidth: .infinity)
        }
        .navigationTitle(reading.title ?? "Entry")
        .vanillaInlineTitle()
        .toolbar {
            if reading.canDelete {
                ToolbarItemGroup(placement: .primaryAction) {
                    if reading.canEdit { Button("Edit") { desk.edit(reading) }.accessibilityIdentifier("entry.edit") }
                    Button(role: .destructive) { asksDelete = true } label: { Label("Delete", systemImage: "trash") }
                        .accessibilityIdentifier("entry.delete")
                }
            }
        }
        .confirmationDialog("Delete this entry?", isPresented: $asksDelete, titleVisibility: .visible) {
            Button("Delete entry", role: .destructive) { desk.delete(reading, model) }
        } message: { Text("It is deleted on the hub and on every device too.") }
    }
}
