import SwiftUI
import FractonicaKit
import FractonicaRecords

/// JOURNAL as the mail: a list with its search field and its filter, and the
/// state of the link at the foot. An entry opens as a sheet of the notes'
/// yellow paper.
struct ClassicJournal: View {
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
            if entry == nil || swipe.isMoving { list }
            if let entry {
                ClassicNote(reading: entry, desk: desk).offset(x: swipe.travel)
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

    private var list: some View {
        @Bindable var journal = model.journal
        let reading = journal.reading(clock: model.clock, mode: model.mode, zone: model.timeZone)
        return ClassicPage(title: "Journal", showsMoment: false, trailing: {
            if StoryFilming.isOffered(model) {
                ClassicBarButton(mark: "video.fill", identifier: "journal.film", spoken: "Film a story") { desk.filming = StoryStart() }
            }
            ClassicBarButton(mark: "square.and.pencil", identifier: "journal.compose", spoken: "Write an entry") { desk.draft = EntryDraft() }
        }) {
            VStack(spacing: 0) {
                VStack(spacing: 7) {
                    HStack(spacing: 6) {
                        Image(systemName: "magnifyingglass").foregroundStyle(ClassicPaint.quiet)
                        if model.drawsStill {
                            Text(journal.search.isEmpty ? "Search" : journal.search).foregroundStyle(ClassicPaint.quiet)
                            Spacer(minLength: 0)
                        } else {
                            TextField("Search", text: $journal.search, prompt: Text("Search").foregroundStyle(ClassicPaint.quiet))
                                .textFieldStyle(.plain)
                                .foregroundStyle(ClassicPaint.text)
                                .autocorrectionDisabled()
                                .focused($searches)
                                .accessibilityIdentifier("journal.search")
                        }
                        Text("\(journal.search.isEmpty ? journal.count : journal.entries.count)").foregroundStyle(ClassicPaint.quiet)
                    }
                    .font(ClassicPaint.font(15))
                    .padding(.horizontal, 11)
                    .frame(height: 30)
                    .background(Capsule().fill(ClassicPaint.white))
                    .overlay(Capsule().stroke(ClassicPaint.buttonEdge, lineWidth: 1))
                    if journal.offersChoice {
                        ClassicSegments(choices: JournalModel.Showing.allCases.map { ($0, $0.word) }, chosen: journal.showing) { journal.showing = $0 }
                    }
                }
                .padding(8)
                .background(ClassicPaint.bar)
                if reading.isEmpty {
                    Text(journal.problem ?? (journal.search.isEmpty ? "Nothing written yet" : "Nothing found"))
                        .font(ClassicPaint.bold(18))
                        .foregroundStyle(ClassicPaint.quiet)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                        .background(ClassicPaint.white)
                } else {
                    ClassicList(start: nil) {
                        ForEach(reading.sections) { section in
                            SwiftUI.Section {
                                ForEach(section.rows) { row in
                                    Button { desk.opened = row.id } label: { ClassicEntryRow(row: row) }
                                        .buttonStyle(.plain)
                                        .accessibilityElement(children: .ignore)
                                        .accessibilityLabel(JournalTimeline.spoken(row))
                                        .accessibilityIdentifier("journal.row")
                                        .accessibilityAddTraits(.isButton)
                                }
                            } header: {
                                ClassicSectionHead(words: "\(section.helion) \(section.name)", trailing: section.earth.map(Ink.earth) ?? section.nuclide ?? "")
                            }
                        }
                    }
                }
                state
            }
        }
    }

    /// How the link to the hub stands, where the mail said when it last looked.
    private var state: some View {
        let status = model.journal.status
        let waiting = status.state == .unpaired ? 0 : status.pending
        let word = HubReading.word(status.state)
        return Button { model.screen = .hub } label: {
            Text(waiting > 0 ? "\(word), \(waiting) waiting" : word)
                .font(ClassicPaint.bold(13))
                .pressedIntoBar()
                .frame(maxWidth: .infinity, minHeight: 40)
                .background(ClassicPaint.bar)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Hub")
        .accessibilityValue(waiting > 0 ? "\(word), \(waiting) waiting" : word)
        .accessibilityIdentifier("journal.hub")
    }
}

private struct ClassicEntryRow: View {
    @Environment(\.theme) private var theme
    @Environment(\.designSpace) private var space
    let row: JournalReading.Row

    var body: some View {
        let files = row.blobs.shown
        HStack(alignment: .top, spacing: 10) {
            if let file = files.first, row.words.feed?.levels.isEmpty ?? true {
                BlobTile(blob: file.blob, poster: file.poster, scribe: Scribe(theme, space)).frame(width: 60, height: 60)
            }
            VStack(alignment: .leading, spacing: 3) {
                HStack(alignment: .firstTextBaseline) {
                    Text([row.emoji, row.title ?? row.source].compactMap { $0 }.joined(separator: " "))
                        .font(ClassicPaint.bold(17))
                        .foregroundStyle(ClassicPaint.text)
                        .lineLimit(1)
                    Spacer(minLength: 6)
                    Text(row.place).font(ClassicPaint.font(14)).foregroundStyle(ClassicPaint.value)
                }
                if let earth = row.earth { Text(Ink.earth(earth)).font(ClassicPaint.font(12.5)).foregroundStyle(ClassicPaint.earth) }
                if let measure = row.words.feed?.measure {
                    Text("\(measure.name) \(measure.spoken)").font(ClassicPaint.font(14)).foregroundStyle(ClassicPaint.quiet)
                }
                if !row.text.isEmpty {
                    Scribe(theme, space).prose(row.text).font(ClassicPaint.font(14)).foregroundStyle(ClassicPaint.quiet).lineLimit(2)
                }
                if files.count > 1 { Text("\(files.count) files").font(ClassicPaint.font(13)).foregroundStyle(ClassicPaint.quiet) }
            }
            Image(systemName: "chevron.right").font(ClassicPaint.bold(13)).foregroundStyle(ClassicPaint.rule).frame(maxHeight: .infinity)
        }
        .multilineTextAlignment(.leading)
        .padding(.horizontal, 11)
        .padding(.vertical, 9)
        .frame(maxWidth: .infinity, minHeight: 60, alignment: .topLeading)
        .overlay(alignment: .bottom) { ClassicPaint.rule.opacity(0.7).frame(height: 1) }
        .contentShape(Rectangle())
    }
}

/// One entry on ruled yellow paper, written by hand.
private struct ClassicNote: View {
    @Environment(AppModel.self) private var model
    @Environment(\.designSpace) private var space
    @Environment(\.theme) private var theme
    let reading: EntryReading
    let desk: JournalDesk
    @State private var asksDelete = false

    /// From one rule of the paper to the next.
    private static let rule: CGFloat = 25

    var body: some View {
        let scribe = Scribe(theme, space)
        ClassicPage(title: reading.title ?? reading.emoji ?? "Entry", back: ("Journal", { desk.opened = nil }), showsMoment: false, trailing: {
            if reading.canDelete, reading.canEdit {
                ClassicBarButton(title: "Edit", identifier: "entry.edit") { desk.edit(reading) }
            }
        }) {
            Scroll {
                VStack(alignment: .leading, spacing: ClassicNote.rule) {
                    VStack(alignment: .leading, spacing: 3) {
                        Text(reading.stamp).font(ClassicPaint.bold(14)).accessibilityIdentifier("entry.stamp")
                        Text([reading.pentad, reading.name, reading.source ?? ""].filter { !$0.isEmpty }.joined(separator: ", ")).font(ClassicPaint.font(13))
                        if let earth = reading.earth { Text(Ink.earth(earth)).font(ClassicPaint.font(13)).foregroundStyle(ClassicPaint.earth) }
                    }
                    if reading.emoji != nil || reading.title != nil {
                        Text([reading.emoji, reading.title].compactMap { $0 }.joined(separator: " ")).font(ClassicPaint.hand(26))
                    }
                    if !reading.text.isEmpty {
                        scribe.prose(reading.text).font(ClassicPaint.hand(20)).lineSpacing(1).textSelection(.enabled).accessibilityIdentifier("entry.text")
                    }
                    if let measure = reading.words.feed?.measure {
                        MeasureView(measure: measure, span: reading.words.feed?.span, large: true, scribe: scribe)
                    }
                    EntryFiles(reading: reading, scribe: scribe)
                    if let transcript = reading.transcript { Text(transcript).font(ClassicPaint.hand(17)).accessibilityIdentifier("entry.transcript") }
                    if reading.canDelete {
                        ClassicButton(title: "Delete Entry", destructive: true, identifier: "entry.delete") { asksDelete = true }
                    } else {
                        Text("The hub wrote this entry: it is deleted there.").font(ClassicPaint.font(13))
                    }
                }
                .foregroundStyle(ClassicPaint.ink)
                .padding(.leading, 46)
                .padding(.trailing, 16)
                .padding(.vertical, 14)
                .frame(maxWidth: .infinity, alignment: .topLeading)
            }
            .background(ClassicNotePaper(rule: ClassicNote.rule))
        }
        .confirmationDialog("Delete this entry?", isPresented: $asksDelete, titleVisibility: .visible) {
            Button("Delete entry", role: .destructive) { desk.delete(reading, model) }
            Button("Keep", role: .cancel) {}
        } message: {
            Text("It is deleted on the hub and on every device too.")
        }
    }
}

private struct ClassicNotePaper: View {
    let rule: CGFloat

    var body: some View {
        Canvas { context, size in
            context.fill(Path(CGRect(origin: .zero, size: size)), with: .color(ClassicPaint.paper))
            for y in stride(from: 10 + rule, to: size.height, by: rule) {
                context.fill(Path(CGRect(x: 0, y: y, width: size.width, height: 1)), with: .color(ClassicPaint.paperRule.opacity(0.7)))
            }
            for x in [CGFloat(34), 37] {
                context.fill(Path(CGRect(x: x, y: 10, width: 1, height: size.height)), with: .color(ClassicPaint.paperMargin))
            }
            context.fill(Path(CGRect(x: 0, y: 0, width: size.width, height: 10)), with: .linearGradient(
                Gradient(colors: [ClassicPaint.ink, ClassicPaint.ink.opacity(0.85)]), startPoint: .zero, endPoint: CGPoint(x: 0, y: 10)))
        }
        .accessibilityHidden(true)
    }
}
