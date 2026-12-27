import SwiftUI
import FractonicaInstruments
import FractonicaKit
import FractonicaRecords

/// The terminal's character cell on a view, and the room its desk takes.
struct TermMetrics {
    let space: DesignSpace

    static let margin: CGFloat = 8
    static let key: CGFloat = 40
    static let prompt: CGFloat = 34

    /// Forty-six columns across a phone; as many as fit, up to a hundred, in a window.
    var size: CGFloat { space.layout == .phone ? (space.viewSize.width - 2 * TermMetrics.margin) / 46 / TermFace.advance : 14 }
    var columns: Int {
        space.layout == .phone ? 46 : min(Int((space.viewSize.width - 2 * TermMetrics.margin) / (size * TermFace.advance)), 100)
    }
    var line: CGFloat { size * TermFace.leading }

    /// The foot of the status line.
    var top: CGFloat { space.safeArea.top + 28 }

    /// The desk at the foot: what was said, the prompt, two rows of keys.
    var desk: CGFloat { line + 6 + TermMetrics.prompt + 2 * TermMetrics.key }
    var bottom: CGFloat { desk + space.safeArea.bottom }

    static func carries(_ screen: Screen) -> Bool { [.hub, .alarms, .standby, .device, .boards, .board, .instrument].contains(screen) }
}

/// The terminal's page for each screen.
struct TerminalPages: View {
    @Environment(AppModel.self) private var model
    @Environment(TerminalShell.self) private var shell
    @Environment(\.designSpace) private var space
    @Environment(\.theme) private var theme
    let screen: Screen

    var body: some View {
        let metrics = TermMetrics(space: space)
        if TermMetrics.carries(screen), !shell.helps {
            CarriedPage(screen: screen, top: metrics.top, bottom: metrics.bottom)
        } else if screen == .journal {
            // What is open over the log is presented from its page.
            page(metrics).journalDesk(shell.desk)
        } else {
            page(metrics)
        }
    }

    private func page(_ metrics: TermMetrics) -> some View {
        let lines = shell.helps ? TermPrograms.help(columns: metrics.columns) : program(metrics.columns)
        let entry = screen == .journal && !shell.helps ? shell.opened(model) : nil
        let here = lines.firstIndex(where: \.isHere)
        return ScrollViewReader { reader in
            Scroll {
                VStack(alignment: .leading, spacing: 0) {
                    TermText(lines: lines, size: metrics.size) { shell.run($0, model) }
                    if let entry {
                        if let measure = entry.words.feed?.measure {
                            MeasureView(measure: measure, span: entry.words.feed?.span, large: true, scribe: Scribe(theme, space))
                        }
                        EntryFiles(reading: entry, scribe: Scribe(theme, space))
                    }
                }
                .padding(.bottom, metrics.line)
                .frame(width: CGFloat(metrics.columns) * metrics.size * TermFace.advance, alignment: .topLeading)
                .frame(maxWidth: .infinity)
                // The tube's own glow.
                .shadow(color: theme.palette.bone.opacity(0.45), radius: 3)
            }
            .onAppear { if let here, !model.drawsStill { reader.scrollTo(here, anchor: .center) } }
        }
        // Another page of the log begins at its top.
        .id([screen.rawValue, entry?.id ?? "", shell.helps ? "help" : ""])
        .padding(.top, metrics.top)
        .padding(.bottom, metrics.bottom)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(theme.palette.void)
    }

    private func program(_ columns: Int) -> [TermLine] {
        let context = TermContext(
            clock: model.clock, instant: model.instant, focus: model.focus, rung: model.lensLevel,
            zone: model.mode == .earth ? model.timeZone : nil, columns: columns)
        switch screen {
        case .now: return TermPrograms.now(context, picture: model.centreEarth)
        case .clock: return TermPrograms.clock(context)
        case .ladder: return TermPrograms.ladder(context)
        case .lens: return TermPrograms.lens(context)
        case .wave: return TermPrograms.wave(context)
        case .sequence: return TermPrograms.sequence(context)
        case .nuclide: return TermPrograms.nuclide(context)
        case .journal: return log(columns)
        case .settings: return TermPrograms.settings(SettingsLine.read(model), mode: model.mode, visual: model.visual, columns: columns)
        case .hub, .alarms, .standby, .device, .boards, .board, .instrument: return []
        }
    }

    private func log(_ columns: Int) -> [TermLine] {
        if let entry = shell.opened(model) { return TermPrograms.entry(entry, columns: columns) }
        let journal = model.journal
        let reading = journal.reading(clock: model.clock, mode: model.mode, zone: model.timeZone)
        let count = journal.search.isEmpty ? journal.count : journal.entries.count
        var lines = [TermLine(), TermLine([
            TermSpan("\(count) ", .bright), TermSpan(journal.search.isEmpty ? "ENTRIES" : "WITH \"\(journal.search)\""),
            TermSpan("  HUB: \(HubReading.word(journal.status.state).uppercased())", .dim),
        ])]
        if !journal.search.isEmpty { lines.append(TermLine("[ SHOW ALL ]", .bright, command: "find")) }
        if journal.offersChoice {
            lines.append(TermLine(JournalModel.Showing.allCases.flatMap { showing in
                [TermSpan(" \(showing.word.uppercased()) ", showing == journal.showing ? .inverse : .bright, command: "feed \(showing.rawValue)"), TermSpan(" ")]
            }))
        }
        lines.append(TermLine())
        if reading.isEmpty { return lines + [TermLine(journal.problem ?? (journal.search.isEmpty ? "NOTHING WRITTEN YET" : "NOTHING FOUND"))] }
        return lines + TermPrograms.journal(reading, columns: columns)
    }
}

/// What stands round every page: the status line at the head, the prompt and
/// the function keys at the foot, and the lines of the tube over it all.
struct TerminalDesk: View {
    @Environment(AppModel.self) private var model
    @Environment(TerminalShell.self) private var shell
    @Environment(\.designSpace) private var space
    @Environment(\.theme) private var theme
    @FocusState private var types: Bool
    /// How much of the view the keyboard covers.
    @State private var keyboard: CGFloat = 0

    var body: some View {
        let metrics = TermMetrics(space: space)
        ZStack {
            VStack(spacing: 0) {
                head(metrics)
                Spacer(minLength: 0).allowsHitTesting(false)
                if !model.live.live.isEmpty {
                    LiveLine(words: LiveInstrument.words(model.live.live), scribe: Scribe(theme, space), open: { model.screen = .device }, stop: { model.live.stop() })
                        .padding(.horizontal, TermMetrics.margin)
                        .frame(height: 40)
                        .background(theme.palette.void)
                }
                foot(metrics)
            }
            scanlines
        }
        .onChange(of: types) { _, has in model.isTyping = has }
        .onDisappear { model.isTyping = false }
        #if os(iOS)
        .onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardWillChangeFrameNotification)) { note in
            guard let frame = note.userInfo?[UIResponder.keyboardFrameEndUserInfoKey] as? CGRect else { return }
            // A hidden keyboard's frame lies under the screen.
            withAnimation(.easeOut(duration: 0.25)) { keyboard = types ? max(space.viewSize.height - frame.minY, 0) : 0 }
        }
        .onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardWillHideNotification)) { _ in
            withAnimation(.easeOut(duration: 0.25)) { keyboard = 0 }
        }
        #endif
    }

    private func head(_ metrics: TermMetrics) -> some View {
        let palette = theme.palette, size = metrics.size
        let away = model.cursor.flatMap { try? model.clock.span(from: model.now, to: $0) }?.signedText()
        return HStack(spacing: 0) {
            Text(" FRACTONICA  \(model.screen.word)").accessibilityLabel(model.screen.word.capitalized).accessibilityAddTraits(.isHeader)
            Spacer(minLength: 4)
            if let away {
                Button { shell.run("home", model) } label: { Text("NOW\(away)  ").frame(maxHeight: .infinity).contentShape(Rectangle()) }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Return to now")
                    .accessibilityValue(away)
                    .accessibilityIdentifier("return.now")
            }
            Button { shell.run("mode", model) } label: {
                Text("[\(model.mode.word)] ").frame(minWidth: 72, maxHeight: .infinity, alignment: .trailing).contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Mode")
            .accessibilityValue(model.mode.word.capitalized)
            .accessibilityIdentifier("mode")
        }
        .font(TermFace.font(size))
        .foregroundStyle(palette.void)
        .lineLimit(1)
        .frame(height: 24)
        .background(palette.ash, ignoresSafeAreaEdges: [])
        .padding(.horizontal, TermMetrics.margin)
        .frame(height: metrics.top - 4, alignment: .bottom)
        .padding(.bottom, 4)
        .background(palette.void)
    }

    private func foot(_ metrics: TermMetrics) -> some View {
        @Bindable var shell = shell
        let palette = theme.palette, size = metrics.size
        return VStack(spacing: 0) {
            // The command before, or what came of it.
            Text(shell.said.isEmpty ? (shell.last.isEmpty ? "READY." : "> \(shell.last)") : "? \(shell.said)")
                .font(TermFace.font(size))
                .foregroundStyle(shell.said.isEmpty ? palette.etch3 : palette.sol)
                .lineLimit(1)
                .truncationMode(.tail)
                .frame(maxWidth: .infinity, alignment: .leading)
                .frame(height: metrics.line + 6)
                .accessibilityIdentifier("term.said")
            HStack(spacing: 6) {
                Text(">").accessibilityHidden(true)
                if model.drawsStill {
                    palette.bone.frame(width: size * TermFace.advance, height: metrics.line)
                    Spacer(minLength: 0)
                } else {
                    TextField("", text: $shell.input)
                        .textFieldStyle(.plain)
                        .tint(palette.bone)
                        .autocorrectionDisabled()
                        #if os(iOS)
                        .textInputAutocapitalization(.never)
                        .submitLabel(.go)
                        #endif
                        .focused($types)
                        .onSubmit {
                            shell.submit(model)
                            // The keyboard leaves with the command, so that what it did is seen.
                            types = false
                        }
                        .onKeyPress(.escape) {
                            types = false
                            return .handled
                        }
                        // A steady cursor while nothing is typed: it does not blink.
                        .overlay(alignment: .leading) {
                            if !types { palette.bone.frame(width: size * TermFace.advance, height: metrics.line).allowsHitTesting(false) }
                        }
                        .accessibilityLabel("Command")
                        .accessibilityIdentifier("term.prompt")
                }
                key("HELP", "help", metrics).fixedSize(horizontal: true, vertical: false)
            }
            .font(TermFace.font(size))
            .foregroundStyle(palette.bone)
            .frame(height: TermMetrics.prompt)
            keys(actions, metrics)
            keys(Screen.tabs(boards: model.fleet.showsTab).map { (TerminalDesk.word($0), $0 == .journal ? "log" : $0.rawValue, $0 == model.screen.tab) }, metrics)
        }
        .padding(.horizontal, TermMetrics.margin)
        .padding(.bottom, max(space.safeArea.bottom, keyboard))
        .background(palette.void)
    }

    private static func word(_ tab: Screen) -> String {
        switch tab {
        case .journal: return "LOG"
        case .settings: return "SET"
        default: return tab.word
        }
    }

    /// The keys of the page in front.
    private var actions: [(word: String, command: String, lit: Bool)] {
        let keys: [(String, String)]
        switch model.screen {
        case .now, .wave: keys = [("-", "coarser"), (model.focus.name, "focus \(model.focus.index)"), ("+", "finer"), ("|<", "prev"), (">|", "next"), ("HOME", "home")]
        case .lens: keys = [("BACK", "back"), ("-", "coarser"), ("+", "finer"), ("FOCUS", "focus")]
        case .journal where shell.asks: keys = [("YES", "yes"), ("NO", "read \(shell.desk.opened ?? "")")]
        case .journal where shell.desk.opened != nil: keys = [("CLOSE", "close"), ("EDIT", "edit"), ("DELETE", "delete")]
        case .journal: keys = [("NEW", "new")] + (StoryFilming.isOffered(model) ? [("FILM", "film")] : []) + [("HUB", "hub")]
        case .clock, .settings, .boards: keys = [("HOME", "home")]
        case .ladder, .sequence, .nuclide: keys = [("BACK", "back"), ("|<", "prev"), (">|", "next"), ("HOME", "home")]
        case .hub, .alarms, .standby, .device, .board, .instrument: keys = [("BACK", "back")]
        }
        return keys.map { ($0.0, $0.1, false) }
    }

    private func keys(_ keys: [(word: String, command: String, lit: Bool)], _ metrics: TermMetrics) -> some View {
        HStack(spacing: 5) {
            ForEach(keys, id: \.command) { key($0.word, $0.command, metrics, lit: $0.lit) }
        }
        .frame(height: TermMetrics.key)
    }

    private func key(_ word: String, _ command: String, _ metrics: TermMetrics, lit: Bool = false) -> some View {
        let palette = theme.palette
        return Button { shell.run(command, model) } label: {
            Text(word)
                .font(TermFace.font(metrics.size))
                .foregroundStyle(lit ? palette.void : palette.bone)
                .lineLimit(1)
                .minimumScaleFactor(0.7)
                .padding(.horizontal, 6)
                .frame(maxWidth: .infinity)
                .frame(height: TermMetrics.key - 12)
                .background(lit ? palette.bone : palette.etch2)
                .frame(maxHeight: .infinity)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(word.capitalized)
        .accessibilityAddTraits(lit ? .isSelected : [])
        .accessibilityIdentifier("key.\(command)")
    }

    /// The dark between the lines the beam draws. It stands still.
    private var scanlines: some View {
        let dark = theme.palette.void.opacity(0.28)
        return Canvas { context, size in
            var lines = Path()
            for y in stride(from: CGFloat(0), to: size.height, by: 3) { lines.addRect(CGRect(x: 0, y: y, width: size.width, height: 1)) }
            context.fill(lines, with: .color(dark))
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}
