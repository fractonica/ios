import SwiftUI
import FractonicaKit
import FractonicaRecords

/// JOURNAL: what was written down, each entry at its moment.
///
/// The head is drawn like every screen's: the name, the hub's mark with the
/// state of the link (it opens HUB), a line to search on and the mark that
/// opens the composer. Under it the entries, newest first, under their
/// Helions: what people wrote, and what boards sent to the hub's Feed, so
/// the list is the same here and there. Where boards have sent something, a
/// line over the list chooses whose entries it shows. An entry opens over
/// the list on the phone and beside it on the desktop.
///
/// What is shown is this device's own store: the journal reads and writes
/// with no hub at all, and the link only says how far the two agree.
struct JournalScreen: View {
    @Environment(AppModel.self) private var model
    @Environment(\.designSpace) private var space
    @Environment(\.theme) private var theme
    @State private var opened: String?
    @State private var draft: EntryDraft?
    /// The story camera is open.
    @State private var filming: StoryStart?
    /// A story the camera has made, waiting for the camera to close.
    @State private var filmed: EntryDraft?
    @State private var isSearching = false
    /// The swipe back from an opened entry to the list (where it covers it).
    @State private var swipe = BackSwipe()
    @FocusState private var searchHasKeyboard: Bool

    var body: some View {
        @Bindable var journal = model.journal
        let films = StoryFilming.isOffered(model)
        let places = JournalPlaces(layout: space.layout, films: films, filters: journal.offersChoice)
        let scribe = Scribe(theme, space)
        let reading = journal.reading(clock: model.clock, mode: model.mode, zone: model.timeZone)
        let entry = journal.entry(opened).map { EntryReading.read($0, client: journal.status.link?.client, clock: model.clock, mode: model.mode, zone: model.timeZone) }
        let covered = entry != nil && places.entryCovers
        // With no hub nothing waits for one: the count is said only of a link.
        let state = HubReading.word(journal.status.state)
        let waiting = journal.status.state == .unpaired ? 0 : journal.status.pending
        let trouble = ![.idle, .syncing].contains(journal.status.state) || !journal.status.parked.isEmpty
        let showing = journal.showing, search = journal.search, count = search.isEmpty ? journal.count : journal.entries.count, searching = isSearching, problem = journal.problem
        ZStack {
            PlateView(center: places.plate, firstRadius: 150)
            if !covered || swipe.isMoving {
                DesignCanvas { ink in
                    let palette = ink.palette, theme = ink.theme
                    ink.text(Screen.journal.word, at: CGPoint(x: places.left, y: 85), theme.engraved(8.5, palette.ash))
                    // The hub's mark and the state of the link.
                    HubMark.draw(center: places.hubMark, radius: 6.5, color: trouble ? palette.etch3 : palette.lumenMid, in: &ink)
                    var words = [TextPiece(text: state, style: theme.engraved(6.8, trouble ? palette.ash : palette.etch3))]
                    if waiting > 0 {
                        words.append(TextPiece(text: "\(waiting)", style: theme.value(9.5), gapBefore: 10))
                        words.append(TextPiece(text: "waiting", style: theme.engraved(6.8, palette.etch3), gapBefore: 4))
                    }
                    ink.line(words, at: CGPoint(x: places.hubMark.x + 14, y: places.hubMark.y + 2.6))
                    // The line to search on.
                    let frame = places.search
                    ink.text("Find", at: CGPoint(x: frame.minX, y: places.searchBaseline), theme.engraved(6.8, palette.etch3))
                    ink.line(from: CGPoint(x: frame.minX + 34, y: places.searchBaseline + 4.5), to: CGPoint(x: frame.maxX, y: places.searchBaseline + 4.5),
                             searching ? palette.lumen : palette.etch2, width: searching ? 1 : theme.line.engraving)
                    if !searching, !search.isEmpty {
                        ink.text(search, at: CGPoint(x: frame.minX + 35, y: places.searchBaseline), theme.letter(12.5, palette.bone))
                    }
                    ink.text("\(count)", at: CGPoint(x: frame.maxX, y: places.searchBaseline), theme.value(9.5, digits: palette.ash), anchor: .end)
                    // The mark that opens the composer: a ring with a cross.
                    let at = places.compose
                    ink.circle(at, radius: 10, stroke: palette.lumenMid, width: theme.line.sigil)
                    ink.line(from: CGPoint(x: at.x - 4.5, y: at.y), to: CGPoint(x: at.x + 4.5, y: at.y), palette.lumen, width: theme.line.sigil)
                    ink.line(from: CGPoint(x: at.x, y: at.y - 4.5), to: CGPoint(x: at.x, y: at.y + 4.5), palette.lumen, width: theme.line.sigil)
                    // The mark that opens the story camera: a ring with a camera.
                    if films { StoryMark.draw(center: places.film, radius: 10, in: &ink) }
                    if reading.isEmpty {
                        let words = problem ?? (!search.isEmpty ? "Nothing found" : showing == .boards ? "Nothing sent yet" : "Nothing written yet")
                        ink.text(words, at: CGPoint(x: places.timeline.midX, y: places.timeline.minY + 120), theme.engraved(7.5, palette.etch3), anchor: .middle)
                    }
                }
                Button { model.screen = .hub } label: { Color.clear.contentShape(Rectangle()) }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Hub")
                    .accessibilityValue(waiting > 0 ? "\(state), \(waiting) waiting" : state)
                    .accessibilityIdentifier("journal.hub")
                    .designFrame(places.hubFrame)
                if isSearching {
                    TextField("", text: $journal.search)
                        .textFieldStyle(.plain)
                        .font(scribe.font(12.5))
                        .foregroundStyle(theme.palette.bone)
                        .tint(theme.palette.lumen)
                        .autocorrectionDisabled()
                        #if os(iOS)
                        .textInputAutocapitalization(.never)
                        .submitLabel(.search)
                        #endif
                        .focused($searchHasKeyboard)
                        .onSubmit { searchHasKeyboard = false }
                        .onKeyPress(.escape) {
                            journal.search = ""
                            searchHasKeyboard = false
                            return .handled
                        }
                        .onAppear { searchHasKeyboard = true }
                        .accessibilityLabel("Find")
                        .accessibilityIdentifier("journal.search")
                        .designFrame(CGRect(x: places.search.minX + 35, y: places.searchBaseline - 14, width: places.search.width - 35, height: 20))
                } else {
                    Button { isSearching = true } label: { Color.clear.contentShape(Rectangle()) }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Find")
                        .accessibilityValue(search)
                        .accessibilityIdentifier("journal.find")
                        .designFrame(places.search.insetBy(dx: 0, dy: -8))
                }
                Button { draft = EntryDraft() } label: { Color.clear.contentShape(Rectangle()) }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Write an entry")
                    .accessibilityIdentifier("journal.compose")
                    .help("Write an entry (⌘N)")
                    .keyboardShortcut("n", modifiers: .command)
                    .designFrame(center: places.compose, radius: 24)
                if films {
                    Button { filming = StoryStart() } label: { Color.clear.contentShape(Rectangle()) }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Film a story")
                        .accessibilityIdentifier("journal.film")
                        .designFrame(center: places.film, radius: 24)
                }
                if places.filters {
                    TimelineFilter(showing: $journal.showing, scribe: scribe).designFrame(places.filter)
                }
                // Beside the list (a wide window) the open entry's own row
                // closes it; on the phone the entry covers the list and has
                // its own way back.
                JournalTimeline(reading: reading, scribe: scribe, opened: opened) { opened = opened == $0 ? nil : $0 }
                    .designFrame(places.timeline)
            }
            if let entry {
                JournalEntryView(
                    reading: entry, scribe: scribe, covers: places.entryCovers,
                    close: { opened = nil },
                    edit: { draft = EntryDraft(id: entry.id, emoji: entry.emoji ?? "", title: entry.title ?? "", text: entry.text, blobs: entry.blobs) },
                    delete: {
                        let id = entry.id
                        opened = nil
                        Task { await model.journal.delete(id, at: model.now) }
                    }
                )
                .designFrame(places.entry)
                .offset(x: swipe.travel)
                #if os(iOS)
                if covered {
                    BackEdge(swipe: $swipe, width: space.viewSize.width) { opened = nil }
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
                #endif
            }
        }
        .onChange(of: searchHasKeyboard) { _, has in
            model.isTyping = has
            if !has { isSearching = false }
        }
        .onDisappear { model.isTyping = false }
        // An alarm that was pressed leads here: the composer opens for an
        // entry written at that node.
        .onAppear {
            takeAlarm()
            takeWanted()
        }
        .onChange(of: model.alarms.opened) { _, _ in takeAlarm() }
        .onChange(of: journal.wanted) { _, _ in takeWanted() }
        // On the phone the composer takes the whole screen: a sheet would
        // bring the system's status bar back, and with it an Earth clock.
        #if os(iOS)
        .fullScreenCover(isPresented: composing) { composer }
        // The story camera takes the whole screen too. When it has made a
        // story it closes, and then the composer opens with the story in it.
        .fullScreenCover(item: $filming, onDismiss: afterFilming) { _ in
            StoryScreen { blobs, began in filmed = EntryDraft(blobs: blobs, time: began) }
                .environment(model)
                .environment(\.theme, theme)
                .carriesLiveLine(model.live, theme)
                .showsIdentity(model, theme, space)
        }
        #else
        .sheet(isPresented: composing) { composer.carriesCall(model) }
        #endif
        // The hub puts nothing over an entry that is being written, and the
        // screen saver does not come.
        .onChange(of: draft != nil) { _, writes in
            if writes { model.live.hold(.entry) } else { model.live.giveBack(.entry) }
        }
    }
}


extension JournalScreen {
    /// An alarm pressed where nothing films (a Mac) leads to the composer,
    /// for an entry at its node. Where there is a camera a node rings as a
    /// call instead (`CallModel`).
    private func takeAlarm() {
        guard let node = model.alarms.opened else { return }
        model.alarms.opened = nil
        draft = EntryDraft(capture: node)
    }

    /// Another screen leads to an entry (what was just taken of a board). It
    /// opens as soon as the hub has told of it.
    private func takeWanted() {
        guard let wanted = model.journal.wanted else { return }
        model.journal.wanted = nil
        opened = wanted
    }

    /// The camera has closed: the composer opens with the story it made.
    private func afterFilming() {
        if let story = filmed { draft = story }
        filmed = nil
    }

    private var composing: Binding<Bool> {
        Binding(get: { draft != nil }, set: { if !$0 { draft = nil } })
    }

    @ViewBuilder private var composer: some View {
        if let draft {
            JournalComposer(draft: draft)
                .environment(model)
                .environment(\.theme, theme)
                .carriesLiveLine(model.live, theme)
                .showsIdentity(model, theme, space)
        }
    }
}

/// Where JOURNAL's pieces sit in each arrangement (design coordinates).
struct JournalPlaces {
    let layout: LayoutClass
    /// Whether the camera's mark stands beside the composer's (a story can
    /// be filmed here): the line to search on is shorter by it.
    var films = false
    /// Whether the line that says whose entries are shown stands over the
    /// list (boards have sent some): the list begins under it.
    var filters = false

    private var phone: Bool { layout == .phone }
    /// The left edge of the column.
    var left: CGFloat { phone ? 20 : 132 }
    /// The right edge of the list's column.
    var right: CGFloat { phone ? 373 : 640 }
    var plate: CGPoint { phone ? CGPoint(x: 196.5, y: 430) : CGPoint(x: 684, y: 400) }
    /// Centre of the hub's mark, under the screen's name.
    var hubMark: CGPoint { CGPoint(x: left + 6.5, y: 107) }
    /// The whole of mark and words answers a tap: 40 design points tall.
    var hubFrame: CGRect { CGRect(x: left - 10, y: 84, width: 230, height: 40) }
    /// The line to search on, and the baseline of what is typed on it.
    var search: CGRect { CGRect(x: left, y: 133, width: (phone ? 316 : 460) - left + (phone ? 0 : 132) - (films ? 40 : 0), height: 22) }
    var searchBaseline: CGFloat { 148 }
    /// Centre of the composer's mark, at the column's right end.
    var compose: CGPoint { CGPoint(x: phone ? 361 : 628, y: 141) }
    /// Centre of the camera's mark, left of the composer's: each answers a
    /// press in a square of 48 design points, side by side.
    var film: CGPoint { CGPoint(x: compose.x - 48, y: compose.y) }
    /// The list. It runs the full width of its column; rows keep the margin.
    var timeline: CGRect {
        let top: CGFloat = filters ? 194 : 166
        return phone ? CGRect(x: 0, y: top, width: 393, height: 754 - top) : CGRect(x: 112, y: top, width: 548, height: 776 - top)
    }
    /// The words that choose whose entries are shown.
    var filter: CGRect { CGRect(x: left, y: 160, width: 300, height: 34) }
    /// Whether an opened entry covers the list (phone) or stands beside it.
    var entryCovers: Bool { phone }
    var entry: CGRect {
        phone ? CGRect(x: 0, y: 60, width: 393, height: 694) : CGRect(x: 700, y: 72, width: 540, height: 704)
    }
}
