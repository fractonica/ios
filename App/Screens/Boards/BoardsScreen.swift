import SwiftUI
import FractonicaClient
import FractonicaKit
import FractonicaRecords

/// BOARDS: the devices of the paired hub (the owner, 2026-12-22: "a tab of
/// its own"; docs/design/unify-u1-stage3.md).
///
/// Three pages: the list of the boards, a board with the instruments it has,
/// an instrument with its values and commands. On the phone each covers the
/// one before it; on the desktop they stand side by side, as many as are open.
struct BoardsScreen: View {
    @Environment(AppModel.self) private var model
    @Environment(\.designSpace) private var space
    @Environment(\.theme) private var theme
    /// The page in front: 0 the list, 1 a board, 2 an instrument.
    let depth: Int

    var body: some View {
        let places = BoardsPlaces(layout: space.layout)
        let scribe = Scribe(theme, space)
        let shown = Screen.boards.word
        ZStack {
            PlateView(center: places.plate, firstRadius: 150)
            DesignCanvas { ink in
                ink.text(shown, at: CGPoint(x: places.left, y: 85), ink.theme.engraved(8.5, ink.palette.ash))
                guard !places.covers else { return }
                for column in 1 ..< 3 where column <= depth {
                    let x = places.column(column).minX
                    ink.line(from: CGPoint(x: x, y: 112), to: CGPoint(x: x, y: 760), ink.palette.etch1, width: 1)
                }
            }
            ForEach(places.covers ? depth ... depth : 0 ... depth, id: \.self) { page in
                self.page(page, scribe)
                    .designFrame(places.column(page))
            }
        }
    }

    @ViewBuilder
    private func page(_ page: Int, _ scribe: Scribe) -> some View {
        let covers = space.layout == .phone
        let board = model.fleet.board(model.fleet.shownBoard)
        switch page {
        case 0:
            BoardList(scribe: scribe, selected: covers || depth == 0 ? nil : board?.id)
        case 1:
            if let board {
                BoardPage(board: board, scribe: scribe, covers: covers, selected: covers || depth < 2 ? nil : model.fleet.shownInstrument)
            } else {
                gone("The hub no longer has this board.", scribe, covers: covers)
            }
        default:
            if let board, let instrument = model.fleet.shownInstrument.flatMap(board.instrument) {
                InstrumentPage(board: board, instrument: instrument, scribe: scribe, covers: covers)
                    // Another instrument begins with its own fields.
                    .id(ControlKey(board: board.id, instrument: instrument.name, member: ""))
            } else {
                gone("The board no longer has this instrument.", scribe, covers: covers)
            }
        }
    }

    private func gone(_ words: String, _ scribe: Scribe, covers: Bool) -> some View {
        VStack(alignment: .leading, spacing: scribe.length(10)) {
            if covers { PageBack(to: "Boards", scribe: scribe) { model.screen = .boards } }
            scribe.letter(words, 11, scribe.palette.ash)
        }
        .padding(.horizontal, scribe.length(20))
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    }
}

/// The boards, those that are here first.
private struct BoardList: View {
    @Environment(AppModel.self) private var model
    let scribe: Scribe
    let selected: String?

    var body: some View {
        let palette = scribe.palette
        let reading = BoardsReading.read(
            model.fleet.link, deviceID: model.fleet.deviceID, clock: model.clock, now: model.now, mode: model.mode, zone: model.timeZone)
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: scribe.length(10)) {
                SigilView(screen: .boards, color: reading.isOpen ? palette.lumenMid : palette.etch3)
                    .frame(width: scribe.length(22), height: scribe.length(22))
                scribe.engraved(reading.state, 9.5, reading.isOpen ? palette.lumen : palette.ash)
            }
            .frame(minHeight: scribe.length(34))
            .accessibilityElement(children: .ignore)
            .accessibilityLabel("Boards")
            .accessibilityValue(reading.state)
            .accessibilityIdentifier("boards.state")
            Scroll {
                VStack(alignment: .leading, spacing: 0) {
                    if let problem = reading.problem {
                        scribe.letter(problem, 11, palette.ash)
                            .fixedSize(horizontal: false, vertical: true)
                            .padding(.vertical, scribe.length(8))
                            .accessibilityIdentifier("boards.problem")
                    }
                    if reading.isOpen, reading.rows.isEmpty {
                        scribe.letter("This hub knows no board yet.", 11, palette.ash)
                            .padding(.vertical, scribe.length(8))
                    }
                    ForEach(reading.rows) { row in line(row) }
                }
                .padding(.bottom, scribe.length(24))
            }
        }
        .padding(.horizontal, scribe.length(20))
    }

    private func line(_ row: BoardsReading.Row) -> some View {
        let palette = scribe.palette
        return Button { model.open(board: row.id) } label: {
            PageLine(scribe: scribe, isSelected: row.id == selected) {
                PresenceBead(isHere: row.isHere, scribe: scribe)
                scribe.letter(row.name, 13.5, row.isHere ? palette.bone : palette.ash)
                    .lineLimit(1)
                    .layoutPriority(1)
                Spacer(minLength: scribe.length(6))
                VStack(alignment: .trailing, spacing: scribe.length(2)) {
                    scribe.engraved(row.isThisDevice ? "This device" : row.what, 6.5, row.isThisDevice ? palette.lumen : palette.ash)
                        .lineLimit(2)
                        .multilineTextAlignment(.trailing)
                    if let earth = row.earth { scribe.earth(earth, 8.5).lineLimit(1) }
                }
            }
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(row.name)
        .accessibilityValue([row.isHere ? "Here" : "", row.isThisDevice ? "This device" : row.what, row.earth ?? ""].filter { !$0.isEmpty }.joined(separator: ", "))
        .accessibilityAddTraits(row.id == selected ? [.isButton, .isSelected] : .isButton)
        .accessibilityIdentifier("board.\(row.name)")
    }
}

/// One board: what it is, and what it has.
private struct BoardPage: View {
    @Environment(AppModel.self) private var model
    let board: Board
    let scribe: Scribe
    let covers: Bool
    let selected: String?

    var body: some View {
        let palette = scribe.palette, fleet = model.fleet
        let reading = BoardReading.read(
            board, fleet: fleet.link.fleet, pending: fleet.pending, deviceID: fleet.deviceID, clock: model.clock, now: model.now, mode: model.mode, zone: model.timeZone)
        let isHere = fleet.canReach(board)
        VStack(alignment: .leading, spacing: 0) {
            if covers { PageBack(to: "Boards", scribe: scribe) { model.screen = .boards } }
            HStack(spacing: scribe.length(10)) {
                PresenceBead(isHere: isHere, scribe: scribe)
                scribe.letter(reading.name, 17, palette.bone).lineLimit(1)
                Spacer(minLength: scribe.length(6))
                scribe.engraved(reading.state, 7.5, isHere ? palette.lumen : palette.ash).lineLimit(1)
            }
            .frame(minHeight: scribe.length(34))
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(reading.name)
            .accessibilityValue([reading.state, reading.earth ?? ""].filter { !$0.isEmpty }.joined(separator: ", "))
            .accessibilityIdentifier("board.state")
            Scroll {
                VStack(alignment: .leading, spacing: 0) {
                    VStack(alignment: .leading, spacing: scribe.length(6)) {
                        ForEach(reading.facts, id: \.label) { fact in PageFact(label: fact.label, value: fact.value, scribe: scribe) }
                        if let earth = reading.earth { scribe.earth(earth, 10) }
                        if reading.isThisDevice {
                            scribe.letter("Fractonica on this device. The hub sees its battery while the app is open.", 10.5, palette.ash)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                    }
                    .padding(.vertical, scribe.length(8))
                    if reading.canIdentify {
                        HStack(spacing: scribe.length(12)) {
                            EngravedButton(title: "Identify", scribe: scribe, identifier: "board.identify") {
                                Task { await fleet.identify(board) }
                            }
                            .disabled(!isHere)
                            if let answer = fleet.answer(board, FleetModel.itself, "identify") { AnswerLine(answer: answer, scribe: scribe) }
                        }
                    }
                    ForEach(reading.rows) { row in line(row, isHere: isHere) }
                    if reading.rows.isEmpty {
                        scribe.letter(reading.isHere ? "It has told of nothing it has." : "What it has is told when it comes back.", 11, palette.ash)
                            .fixedSize(horizontal: false, vertical: true)
                            .padding(.vertical, scribe.length(8))
                    }
                }
                .padding(.bottom, scribe.length(24))
            }
        }
        .padding(.horizontal, scribe.length(20))
    }

    private func line(_ row: BoardReading.Row, isHere: Bool) -> some View {
        opening(row)
            .overlay(alignment: .trailing) {
                if let power = row.power { self.power(power, of: row, isHere: isHere).padding(.trailing, scribe.length(20)) }
            }
    }

    /// A light is switched right on its line, without opening it.
    private func power(_ power: BoardReading.Power, of row: BoardReading.Row, isHere: Bool) -> some View {
        let isOn = power.isOn == true
        return EngravedButton(title: row.value?.text ?? "—", scribe: scribe, lit: isOn && !power.isPending && isHere, identifier: "power.\(row.id)") {
            guard let instrument = board.instrument(row.id) else { return }
            Task { await model.fleet.set(power.field, to: .bool(!isOn), with: power.setter, of: instrument, on: board) }
        }
        .disabled(!isHere)
        .accessibilityLabel(row.id)
        .accessibilityValue(row.value?.spoken ?? "")
        .accessibilityAddTraits(.isToggle)
    }

    private func opening(_ row: BoardReading.Row) -> some View {
        let palette = scribe.palette
        return Button { model.open(instrument: row.id) } label: {
            PageLine(scribe: scribe, isSelected: row.id == selected) {
                VStack(alignment: .leading, spacing: scribe.length(2)) {
                    scribe.letter(row.id, 13.5, palette.bone).lineLimit(1)
                    scribe.engraved(row.kind, 6.5, palette.ash).lineLimit(1)
                }
                Spacer(minLength: scribe.length(6))
                if row.power == nil, let value = row.value { QuantityView(text: value, scribe: scribe, size: 11.5, isDim: !board.isHere) }
            }
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("\(row.id), \(row.kind)")
        .accessibilityValue(row.value?.spoken ?? "")
        .accessibilityAddTraits(row.id == selected ? [.isButton, .isSelected] : .isButton)
        .accessibilityIdentifier("instrument.\(row.id)")
    }
}

// MARK: The pieces of the pages

/// Whether a board is here: a lit bead, or a hollow one.
struct PresenceBead: View {
    let isHere: Bool
    let scribe: Scribe

    var body: some View {
        Circle()
            .fill(isHere ? scribe.palette.lumen : .clear)
            .strokeBorder(isHere ? scribe.palette.lumen : scribe.palette.etch3, lineWidth: 1)
            .frame(width: scribe.length(7), height: scribe.length(7))
            .accessibilityHidden(true)
    }
}

/// A line that opens the next page: what it says, the way in, a rule under it.
struct PageLine<Content: View>: View {
    let scribe: Scribe
    let isSelected: Bool
    @ViewBuilder let content: () -> Content

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: scribe.length(10)) {
                content()
                scribe.engraved("›", 9, isSelected ? scribe.palette.lumen : scribe.palette.etch3)
            }
            .frame(minHeight: max(scribe.length(52), 44))
            Rectangle().fill(isSelected ? scribe.palette.lumenDim : scribe.palette.etch2).frame(height: 1)
        }
        .contentShape(Rectangle())
    }
}

/// The way back to the page before, on the phone.
struct PageBack: View {
    let to: String
    let scribe: Scribe
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            scribe.engraved("‹  \(to)", 7.5, scribe.palette.ash)
                .lineLimit(1)
                .frame(minWidth: 64, minHeight: 44, alignment: .leading)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Back to \(to)")
        .accessibilityIdentifier("boards.back")
    }
}

/// `RUNS   c6-pad`.
struct PageFact: View {
    let label: String
    let value: String
    let scribe: Scribe

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: scribe.length(10)) {
            scribe.engraved(label, 6.5, scribe.palette.etch3)
                .frame(width: scribe.length(60), alignment: .leading)
            scribe.letter(value, 11.5, scribe.palette.ash).lineLimit(1)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(label)
        .accessibilityValue(value)
    }
}

/// A value: its text, or for a share a line lit so far, or a colour's bead;
/// in Earth mode the value in its own unit under it.
struct QuantityView: View {
    let text: QuantityText
    let scribe: Scribe
    var size: CGFloat = 12.5
    /// Not said by a board that is here.
    var isDim = false

    var body: some View {
        let palette = scribe.palette
        VStack(alignment: .trailing, spacing: scribe.length(2)) {
            if let colour = text.colour {
                Circle().fill(LampColour.color(rgb: colour)).stroke(palette.etch3, lineWidth: 1)
                    .frame(width: scribe.length(14), height: scribe.length(14))
            } else if let share = text.share {
                ShareLine(share: share, scribe: scribe, isDim: isDim)
            } else if let words = text.text {
                scribe.value(words, size, digits: isDim ? palette.etch3 : nil, letters: isDim ? palette.etch3 : nil)
                    .lineLimit(1)
                    .minimumScaleFactor(0.7)
            }
            if let earth = text.earth { scribe.earth(earth, 9).lineLimit(1) }
        }
        .accessibilityHidden(true)
    }
}

/// A share as light on a hairline.
struct ShareLine: View {
    let share: Double
    let scribe: Scribe
    var isDim = false

    var body: some View {
        let width = scribe.length(64)
        ZStack(alignment: .leading) {
            Rectangle().fill(scribe.palette.etch2).frame(width: width, height: 1)
            Rectangle().fill(isDim ? scribe.palette.etch3 : scribe.palette.lumen).frame(width: width * share, height: 2)
        }
        .frame(height: scribe.length(12))
    }
}

/// What came of a command.
struct AnswerLine: View {
    let answer: CommandAnswer
    let scribe: Scribe

    var body: some View {
        scribe.letter(answer.words, 11, answer.ok ? scribe.palette.lumen : scribe.palette.now)
            .fixedSize(horizontal: false, vertical: true)
            .accessibilityIdentifier("answer")
    }
}

/// The name this device shows while someone looks for it (`fr identify`, the
/// dashboard, another app): over whatever is on screen, still, for a while.
struct IdentityMark: View {
    @Environment(AppModel.self) private var model
    @Environment(\.designSpace) private var space
    @Environment(\.theme) private var theme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        let scribe = Scribe(theme, space), palette = theme.palette
        ZStack {
            if let name = model.fleet.identity {
                VStack(spacing: scribe.length(8)) {
                    scribe.engraved("This is", 8, palette.ash)
                    scribe.letter(name, 26, palette.lumen).lineLimit(1).minimumScaleFactor(0.5)
                }
                .padding(.horizontal, scribe.length(30))
                .padding(.vertical, scribe.length(20))
                .background(RoundedRectangle(cornerRadius: scribe.length(10)).fill(palette.void))
                .overlay(RoundedRectangle(cornerRadius: scribe.length(10)).stroke(palette.lumenDim, lineWidth: 1))
                .padding(.horizontal, scribe.length(30))
                .accessibilityElement(children: .ignore)
                .accessibilityLabel("This is \(name)")
                .accessibilityIdentifier("identity")
                .transition(.opacity)
            }
        }
        .allowsHitTesting(false)
        .animation(Motion.screen.animation(reduceMotion: reduceMotion), value: model.fleet.identity)
    }
}

extension View {
    /// The device's name over a page that covers the whole screen, and with it
    /// the mark `RootView` draws. What the page itself needs of the
    /// environment is its own.
    func showsIdentity(_ model: AppModel, _ theme: Theme, _ space: DesignSpace) -> some View {
        overlay { IdentityMark().environment(model).environment(\.theme, theme).environment(\.designSpace, space) }
    }
}

/// Where BOARDS's pieces sit in each arrangement (design coordinates).
struct BoardsPlaces {
    let layout: LayoutClass

    /// Whether a page covers the one before it.
    var covers: Bool { layout == .phone }
    var left: CGFloat { covers ? 20 : 132 }
    var plate: CGPoint { covers ? CGPoint(x: 196.5, y: 430) : CGPoint(x: 684, y: 400) }

    /// The frame of a page. On the phone under the head and above the tabs;
    /// on the desktop three columns between the rail and the right margin.
    func column(_ page: Int) -> CGRect {
        covers
            ? CGRect(x: 0, y: page == 0 ? 112 : 96, width: 393, height: page == 0 ? 642 : 658)
            : CGRect(x: 112 + CGFloat(page) * 380, y: 112, width: page == 2 ? 388 : 380, height: 648)
    }
}
