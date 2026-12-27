import SwiftUI
import FractonicaKit
import FractonicaRecords

/// JOURNAL as a log sheet, each entry typed under its Helion with its
/// pictures clipped to it. An entry opens as a statement of its own.
struct PaperJournal: View {
    @Environment(AppModel.self) private var model
    @Environment(\.designSpace) private var space
    @State private var desk = JournalDesk()
    @State private var swipe = BackSwipe()
    @FocusState private var searches: Bool

    var body: some View {
        let journal = model.journal
        let entry = journal.entry(desk.opened).map {
            EntryReading.read($0, client: journal.status.link?.client, clock: model.clock, mode: model.mode, zone: model.timeZone)
        }
        ZStack {
            // The log keeps its place under the statement that lies on it.
            log.accessibilityHidden(entry != nil)
            if let entry {
                PaperStatement(reading: entry, desk: desk).offset(x: swipe.travel)
                #if os(iOS)
                BackEdge(swipe: $swipe, width: space.viewSize.width) { desk.opened = nil }
                    .frame(maxWidth: .infinity, alignment: .leading)
                #endif
            }
        }
        .onChange(of: searches) { _, has in model.isTyping = has }
        .onDisappear { model.isTyping = false }
        .journalDesk(desk)
    }

    private var log: some View {
        @Bindable var journal = model.journal
        let reading = journal.reading(clock: model.clock, mode: model.mode, zone: model.timeZone)
        return PaperSheet(screen: .journal, title: "Log", showsMoment: false) {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 18) {
                    PaperButton(title: "+ New entry", identifier: "journal.compose") { desk.draft = EntryDraft() }
                    if StoryFilming.isOffered(model) { PaperButton(title: "+ Film", identifier: "journal.film") { desk.filming = StoryStart() } }
                    Spacer(minLength: 0)
                    hub
                }
                HStack(alignment: .firstTextBaseline, spacing: 6) {
                    Text("Find:").font(PaperInk.heavy(14)).foregroundStyle(PaperInk.type)
                    if model.drawsStill {
                        Text(journal.search).font(PaperInk.hand(18)).foregroundStyle(PaperInk.pen)
                    } else {
                        TextField("", text: $journal.search)
                            .textFieldStyle(.plain)
                            .font(PaperInk.hand(18))
                            .foregroundStyle(PaperInk.pen)
                            .autocorrectionDisabled()
                            .focused($searches)
                            .accessibilityLabel("Find")
                            .accessibilityIdentifier("journal.search")
                    }
                    Spacer(minLength: 0)
                    Text("\(journal.search.isEmpty ? journal.count : journal.entries.count)").font(PaperInk.typed(14)).foregroundStyle(PaperInk.faint)
                }
                .frame(minHeight: 40)
                .overlay(alignment: .bottom) { PaperInk.type.frame(height: 1) }
                if journal.offersChoice {
                    HStack(spacing: 18) {
                        ForEach(JournalModel.Showing.allCases, id: \.self) { showing in
                            PaperTick(title: showing.word, isOn: journal.showing == showing, identifier: "segment.\(showing.word)") { journal.showing = showing }
                        }
                    }
                }
            }
            if reading.isEmpty {
                Text(journal.problem ?? (journal.search.isEmpty ? "Nothing written yet." : "Nothing found.")).font(PaperInk.typed(15)).foregroundStyle(PaperInk.faint)
            }
            ForEach(reading.sections) { section in
                VStack(alignment: .leading, spacing: 0) {
                    HStack(alignment: .firstTextBaseline) {
                        Text("\(section.helion) \(section.name)").font(PaperInk.heavy(15)).foregroundStyle(PaperInk.type)
                        Spacer(minLength: 6)
                        if let earth = section.earth { PaperNote(earth) } else { Text(section.nuclide ?? "").font(PaperInk.typed(13)).foregroundStyle(PaperInk.faint) }
                    }
                    .padding(.vertical, 5)
                    .overlay(alignment: .bottom) { PaperInk.type.frame(height: 1.2) }
                    .accessibilityElement(children: .combine)
                    .accessibilityAddTraits(.isHeader)
                    ForEach(section.rows) { row in
                        Button { desk.opened = row.id } label: { PaperEntryRow(row: row) }
                            .buttonStyle(.plain)
                            .accessibilityElement(children: .ignore)
                            .accessibilityLabel(JournalTimeline.spoken(row))
                            .accessibilityIdentifier("journal.row")
                            .accessibilityAddTraits(.isButton)
                    }
                }
            }
        }
    }

    /// How the link to the hub stands: where copies of the log go.
    private var hub: some View {
        let status = model.journal.status
        let waiting = status.state == .unpaired ? 0 : status.pending
        let word = HubReading.word(status.state).capitalized
        return Button { model.screen = .hub } label: {
            Text(waiting > 0 ? "\(word), \(waiting) waiting" : word).font(PaperInk.typed(12)).foregroundStyle(PaperInk.faint).lineLimit(1)
                .minimumScaleFactor(0.7).frame(minHeight: 44).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Hub")
        .accessibilityValue(waiting > 0 ? "\(word), \(waiting) waiting" : word)
        .accessibilityIdentifier("journal.hub")
    }
}

private struct PaperEntryRow: View {
    @Environment(\.theme) private var theme
    let row: JournalReading.Row

    var body: some View {
        let files = row.blobs.shown
        HStack(alignment: .top, spacing: 10) {
            VStack(alignment: .leading, spacing: 2) {
                Text(row.place).font(PaperInk.typed(12)).foregroundStyle(PaperInk.faint)
                if let earth = row.earth { PaperNote(earth, size: 12) }
            }
            .frame(width: 62, alignment: .leading)
            VStack(alignment: .leading, spacing: 3) {
                Text([row.emoji, row.title ?? row.source].compactMap { $0 }.joined(separator: " ")).font(PaperInk.heavy(15)).lineLimit(2)
                if let measure = row.words.feed?.measure { Text("\(measure.name) \(measure.spoken)").font(PaperInk.typed(13)) }
                if !row.text.isEmpty { Scribe(sheet: theme).prose(row.text).font(PaperInk.typed(13)).lineLimit(4) }
                if files.count > 1 { Text("Encl. \(files.count)").font(PaperInk.hand(14)).foregroundStyle(PaperInk.pencil) }
            }
            .foregroundStyle(PaperInk.type)
            .frame(maxWidth: .infinity, alignment: .leading)
            if let file = files.first, row.words.feed?.levels.isEmpty ?? true {
                PaperPhoto(turn: 3) { BlobTile(blob: file.blob, poster: file.poster, scribe: Scribe(sheet: theme)).frame(width: 58, height: 58) }
                    .padding(.top, 8)
            }
        }
        .multilineTextAlignment(.leading)
        .padding(.vertical, 10)
        .overlay(alignment: .bottom) { PaperInk.rule.frame(height: 0.7) }
        .contentShape(Rectangle())
    }
}

/// One entry: what was stated, when, and what is enclosed.
private struct PaperStatement: View {
    @Environment(AppModel.self) private var model
    @Environment(\.theme) private var theme
    let reading: EntryReading
    let desk: JournalDesk
    @State private var asksDelete = false

    var body: some View {
        let scribe = Scribe(sheet: theme)
        PaperSheet(screen: .journal, title: reading.title ?? "Statement", back: ("Log", { desk.opened = nil }), showsMoment: false) {
            HStack(alignment: .top) {
                VStack(alignment: .leading, spacing: 3) {
                    Text(reading.stamp).font(PaperInk.heavy(14)).accessibilityIdentifier("entry.stamp")
                    Text([reading.pentad, reading.name, reading.source ?? ""].filter { !$0.isEmpty }.joined(separator: ", ")).font(PaperInk.typed(13))
                    if let earth = reading.earth { PaperNote(earth, size: 15) }
                }
                .foregroundStyle(PaperInk.type)
                Spacer(minLength: 4)
                if let emoji = reading.emoji { Text(emoji).font(PaperInk.hand(34)) }
            }
            PaperInk.type.frame(height: 1)
            if !reading.text.isEmpty {
                scribe.prose(reading.text).font(PaperInk.typed(16)).foregroundStyle(PaperInk.type).lineSpacing(6).textSelection(.enabled)
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityIdentifier("entry.text")
            }
            if let measure = reading.words.feed?.measure { MeasureView(measure: measure, span: reading.words.feed?.span, large: true, scribe: scribe) }
            EntryFiles(reading: reading, scribe: scribe)
            if let transcript = reading.transcript {
                Text(transcript).font(PaperInk.typed(14)).foregroundStyle(PaperInk.type).lineSpacing(4).accessibilityIdentifier("entry.transcript")
            }
            if reading.canDelete {
                HStack(spacing: 24) {
                    if reading.canEdit { PaperButton(title: "Correct", identifier: "entry.edit") { desk.edit(reading) } }
                    PaperButton(title: "Delete", red: true, identifier: "entry.delete") { asksDelete = true }
                }
            } else {
                Text("The hub wrote this entry: it is deleted there.").font(PaperInk.typed(12)).foregroundStyle(PaperInk.faint)
            }
        }
        .confirmationDialog("Delete this entry?", isPresented: $asksDelete, titleVisibility: .visible) {
            Button("Delete entry", role: .destructive) { desk.delete(reading, model) }
            Button("Keep", role: .cancel) {}
        } message: {
            Text("It is deleted on the hub and on every device too.")
        }
    }
}
