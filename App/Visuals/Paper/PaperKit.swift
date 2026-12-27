import SwiftUI
import FractonicaInstruments
import FractonicaKit

// What the dossier is made of: the folder and its index tabs, a sheet, the
// boxes and tables of a typed form, and what is added by hand (a ring round
// a word, a marker over a line, a stamp). In Earth mode the translations are
// notes written on the sheets by hand: ``PaperNote``.

/// Where the sheet lies in the folder.
struct PaperMetrics {
    let space: DesignSpace

    /// The strip at the right the index tabs stand in.
    static let tabs: CGFloat = 38
    static let left: CGFloat = 8
    /// The widest a sheet's writing is set.
    static let column: CGFloat = 720
    /// The sheet's head: its form number and its boxes to tick.
    static let head: CGFloat = 44

    var top: CGFloat { max(space.safeArea.top, 10) + 2 }
    var bottom: CGFloat { max(space.safeArea.bottom * 0.6, 10) }
    var sheet: CGSize {
        CGSize(width: max(space.viewSize.width - PaperMetrics.left - PaperMetrics.tabs, 1), height: max(space.viewSize.height - top - bottom, 1))
    }
}

/// The ground of a sheet: paper has fibres. The same ones every time.
private struct PaperGrain: View, Equatable {
    var body: some View {
        Canvas { context, size in
            var seed: UInt64 = 0x141
            func next() -> CGFloat {
                seed = seed &* 6_364_136_223_846_793_005 &+ 1_442_695_040_888_963_407
                return CGFloat(seed >> 40) / CGFloat(1 << 24)
            }
            for _ in 0 ..< Int(size.width * size.height / 900) {
                let at = CGPoint(x: next() * size.width, y: next() * size.height), turn = next() * .pi, length = 2 + next() * 7
                var fibre = Path()
                fibre.move(to: at)
                fibre.addLine(to: CGPoint(x: at.x + cos(turn) * length, y: at.y + sin(turn) * length))
                context.stroke(fibre, with: .color(PaperInk.fibre.opacity(0.05 + 0.13 * next())), lineWidth: 0.6)
            }
        }
        .accessibilityHidden(true)
    }
}

/// A sheet in the folder, others under it.
struct PaperSheet<Content: View>: View {
    @Environment(AppModel.self) private var model
    @Environment(\.designSpace) private var space
    let screen: Screen
    /// What the sheet is headed with, where that is not the screen's name.
    var title: String?
    var back: (title: String, go: () -> Void)?
    /// Whether the sheet shows the moment (then the slip that leads back may hang on it).
    var showsMoment = true
    /// The content scrolls by itself, or is a page of the instrument.
    var isLoose = false
    /// A row that opens the sheet at it.
    var start: Int?
    @ViewBuilder let content: () -> Content

    var body: some View {
        let metrics = PaperMetrics(space: space), size = metrics.sheet
        ZStack(alignment: .topLeading) {
            PaperInk.folder
            Rectangle().fill(PaperInk.folderEdge.opacity(0.55)).frame(width: 3)
            ForEach([-0.9, 0.7], id: \.self) { turn in
                PaperInk.under.frame(width: size.width, height: size.height)
                    .overlay(Rectangle().stroke(PaperInk.rule.opacity(0.6), lineWidth: 0.5))
                    .rotationEffect(.degrees(turn), anchor: .center)
                    .offset(x: PaperMetrics.left, y: metrics.top)
            }
            VStack(spacing: 0) {
                head
                if showsMoment, !model.isAtNow { PaperSlip() }
                if isLoose { content().frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top) } else { written }
            }
            .frame(width: size.width, height: size.height, alignment: .top)
            .clipped()
            // The shadow is the sheet's, not of what is written on it.
            .background { ZStack { PaperInk.sheet.shadow(color: PaperInk.shadow.opacity(0.35), radius: 5, x: 1, y: 3); PaperGrain().equatable() } }
            .offset(x: PaperMetrics.left, y: metrics.top)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .clipped()
    }

    @ViewBuilder private var written: some View {
        let sheet = VStack(alignment: .leading, spacing: 20) {
            Text((title ?? screen.word).uppercased())
                .font(PaperInk.title(25))
                .foregroundStyle(PaperInk.type)
                .lineLimit(2)
                .minimumScaleFactor(0.6)
                .accessibilityAddTraits(.isHeader)
            content()
        }
        .padding(.horizontal, 18)
        .padding(.top, 10)
        .padding(.bottom, 40)
        .frame(maxWidth: PaperMetrics.column, alignment: .leading)
        .frame(maxWidth: .infinity)
        if model.drawsStill {
            Scroll { sheet }
        } else {
            ScrollViewReader { reader in
                ScrollView { sheet }
                    .scrollIndicators(.hidden)
                    .onAppear { if let start { reader.scrollTo(start, anchor: .center) } }
            }
        }
    }

    private var head: some View {
        HStack(spacing: 8) {
            if let back {
                Button(action: back.go) {
                    Text("◂ \(back.title)").font(PaperInk.heavy(13)).foregroundStyle(PaperInk.pen).underline()
                        .frame(minHeight: PaperMetrics.head).contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Back to \(back.title)")
                .accessibilityIdentifier("paper.back")
            } else {
                Text("Fractonica").font(PaperInk.typed(13)).foregroundStyle(PaperInk.faint)
            }
            Spacer(minLength: 4)
            PaperTick(title: "Earth", isOn: model.mode == .earth, identifier: "mode", spoken: model.mode.word.capitalized) { model.toggleMode() }
        }
        .lineLimit(1)
        .padding(.horizontal, 18)
        .frame(height: PaperMetrics.head)
        .overlay(alignment: .bottom) { PaperInk.rule.frame(height: 1).padding(.horizontal, 18) }
    }
}

/// The red slip clipped to a sheet that shows another moment: torn off, it leads back.
private struct PaperSlip: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        let offset = model.cursor.flatMap { try? model.clock.span(from: model.now, to: $0) }?.signedText() ?? ""
        Button { model.returnToNow() } label: {
            HStack {
                Text("Not the present")
                Spacer()
                Text(offset)
                Text("▸ Return").underline()
            }
            .font(PaperInk.heavy(13))
            .foregroundStyle(PaperInk.red)
            .lineLimit(1)
            .minimumScaleFactor(0.7)
            .padding(.horizontal, 18)
            .frame(height: 34)
            .background(PaperInk.slip)
            .overlay(alignment: .bottom) {
                Line().stroke(PaperInk.red.opacity(0.7), style: StrokeStyle(lineWidth: 1, dash: [4, 3])).frame(height: 1)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Return to now")
        .accessibilityValue(offset)
        .accessibilityIdentifier("return.now")
    }
}

/// From side to side.
private struct Line: Shape {
    func path(in rect: CGRect) -> Path {
        Path { path in
            path.move(to: CGPoint(x: rect.minX, y: rect.midY))
            path.addLine(to: CGPoint(x: rect.maxX, y: rect.midY))
        }
    }
}

/// The index tabs at the folder's right edge.
struct PaperTabs: View {
    @Environment(AppModel.self) private var model
    @Environment(\.designSpace) private var space

    var body: some View {
        let metrics = PaperMetrics(space: space)
        let tabs = Screen.tabs(boards: model.fleet.showsTab)
        ZStack(alignment: .topTrailing) {
            VStack(spacing: 6) {
                ForEach(tabs, id: \.self) { tab in self.tab(tab) }
            }
            .padding(.top, metrics.top + 58)
            .frame(maxHeight: min(CGFloat(tabs.count) * 130 + metrics.top + 58, space.viewSize.height - 60), alignment: .top)
            if !model.live.live.isEmpty { live(metrics) }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
    }

    private func tab(_ tab: Screen) -> some View {
        let lit = tab == model.screen.tab
        let shape = UnevenRoundedRectangle(bottomTrailingRadius: 9, topTrailingRadius: 9)
        return Button { model.open(tab: tab) } label: {
            Text(tab.word)
                .font(PaperInk.heavy(13))
                .kerning(1)
                .foregroundStyle(lit ? PaperInk.type : PaperInk.faint)
                .fixedSize()
                .rotationEffect(.degrees(90))
                .frame(width: lit ? PaperMetrics.tabs - 2 : PaperMetrics.tabs - 8)
                .frame(maxHeight: .infinity)
                .background(shape.fill(lit ? PaperInk.sheet : PaperInk.tab(tab)))
                .overlay(shape.stroke(PaperInk.folderEdge.opacity(lit ? 0.5 : 0.8), lineWidth: 0.7).mask { Rectangle().padding(.leading, 1) })
                .frame(width: PaperMetrics.tabs, alignment: .leading)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(tab.word.capitalized)
        .accessibilityAddTraits(lit ? .isSelected : [])
        .accessibilityIdentifier("sigil.\(tab.rawValue)")
        .help(tab.hint)
    }

    /// What streams to the hub now, and STOP: a slip at the sheet's foot.
    private func live(_ metrics: PaperMetrics) -> some View {
        LiveLine(words: LiveInstrument.words(model.live.live), scribe: Scribe(sheet: .paper), open: { model.screen = .device }, stop: { model.live.stop() })
            .padding(.horizontal, 14)
            .frame(width: metrics.sheet.width, height: 44)
            .background(PaperInk.slip)
            .overlay(Rectangle().stroke(PaperInk.red.opacity(0.6), lineWidth: 1))
            .padding(.bottom, metrics.bottom)
            .padding(.trailing, PaperMetrics.tabs)
            .frame(maxHeight: .infinity, alignment: .bottom)
    }
}

// MARK: - Typed

/// A heading of a report: `2. NEXT`, underlined. One that names a level
/// keeps its letters: a capital Zeta is another sign.
struct PaperSection<Content: View>: View {
    let title: String
    var isCapital = true
    @ViewBuilder let content: () -> Content

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(isCapital ? title.uppercased() : title).font(PaperInk.heavy(14)).foregroundStyle(PaperInk.type).underline()
                .accessibilityAddTraits(.isHeader)
            content()
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// `Peak of Helion ........ 6ι 16λ`, the translation written after it by hand.
struct PaperLine: View {
    let label: String
    var detail: String?
    let value: String
    var earth: String?
    /// Gone over with a marker, struck through, set in red.
    var marked = false
    var struck = false
    var red = false
    var identifier = ""
    var action: (() -> Void)?

    var body: some View {
        Group {
            if let action {
                Button(action: action) { line }.buttonStyle(.plain)
            } else {
                line
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(label)
        .accessibilityValue([value, earth, detail].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: ", "))
        .accessibilityAddTraits(action == nil ? [] : .isButton)
        .accessibilityAddTraits(marked ? .isSelected : [])
        .accessibilityIdentifier(identifier)
    }

    private var line: some View {
        VStack(alignment: .leading, spacing: 1) {
            HStack(alignment: .firstTextBaseline, spacing: 4) {
                Text(label).font(PaperInk.heavy(14)).strikethrough(struck, color: PaperInk.pencil).layoutPriority(1)
                Text(String(repeating: ".", count: 80)).font(PaperInk.typed(14)).foregroundStyle(PaperInk.rule)
                    .lineLimit(1).truncationMode(.tail).frame(minWidth: 14, maxWidth: .infinity, alignment: .leading).frame(height: 14).clipped()
                Text(value).font(PaperInk.typed(14)).multilineTextAlignment(.trailing).layoutPriority(2)
            }
            .foregroundStyle(red ? PaperInk.red : struck ? PaperInk.faint : PaperInk.type)
            .lineLimit(1)
            .minimumScaleFactor(0.65)
            if detail != nil || earth != nil {
                HStack(alignment: .firstTextBaseline) {
                    if let detail { Text(detail).font(PaperInk.typed(12)).foregroundStyle(PaperInk.faint).lineLimit(1).minimumScaleFactor(0.7) }
                    Spacer(minLength: 4)
                    if let earth, !earth.isEmpty { PaperNote(earth) }
                }
            }
        }
        .padding(.vertical, 5)
        .frame(minHeight: action == nil ? 0 : 44)
        .background { if marked { PaperMarker() } }
        .contentShape(Rectangle())
    }
}

/// A box of a form: what it asks for, small, and what was typed in it.
struct PaperBox: View {
    let label: String
    let value: String
    var size: CGFloat = 20

    var body: some View {
        VStack(alignment: .leading, spacing: 1) {
            Text(label).font(PaperInk.typed(10)).foregroundStyle(PaperInk.faint)
            Text(value).font(PaperInk.heavy(size)).foregroundStyle(PaperInk.type)
        }
        .lineLimit(1)
        .minimumScaleFactor(0.5)
        .padding(.horizontal, 5)
        .padding(.vertical, 4)
        .frame(maxWidth: .infinity, alignment: .leading)
        .overlay(Rectangle().stroke(PaperInk.type.opacity(0.75), lineWidth: 1))
        .accessibilityElement(children: .combine)
    }
}

/// A box to tick.
struct PaperTick: View {
    let title: String
    let isOn: Bool
    let identifier: String
    /// What stands for the state aloud, where that is not on and off.
    var spoken: String?
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 7) {
                Canvas { context, size in
                    let box = CGRect(x: 1, y: 3, width: size.height - 4, height: size.height - 4)
                    context.stroke(Path(box), with: .color(PaperInk.type), lineWidth: 1.2)
                    guard isOn else { return }
                    // Two strokes of a pen, not quite inside the lines.
                    var cross = Path()
                    cross.move(to: CGPoint(x: box.minX - 1, y: box.minY + 1))
                    cross.addQuadCurve(to: CGPoint(x: box.maxX + 2, y: box.maxY + 1), control: CGPoint(x: box.midX + 1, y: box.midY - 2))
                    cross.move(to: CGPoint(x: box.maxX + 2, y: box.minY - 3))
                    cross.addQuadCurve(to: CGPoint(x: box.minX, y: box.maxY + 2), control: CGPoint(x: box.midX - 1, y: box.midY - 1))
                    context.stroke(cross, with: .color(PaperInk.pen), style: StrokeStyle(lineWidth: 2, lineCap: .round))
                }
                .frame(width: 18, height: 17)
                Text(title).font(PaperInk.heavy(14)).foregroundStyle(PaperInk.type)
            }
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(title)
        .accessibilityValue(spoken ?? (isOn ? "On" : "Off"))
        .accessibilityAddTraits(isOn ? [.isButton, .isSelected] : .isButton)
        .accessibilityIdentifier(identifier)
    }
}

/// Words that are pressed: typed between brackets.
struct PaperButton: View {
    let title: String
    var red = false
    let identifier: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(title)
                .font(PaperInk.heavy(14))
                .foregroundStyle(red ? PaperInk.red : PaperInk.pen)
                .underline()
                .frame(minHeight: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(identifier)
    }
}

// MARK: - By hand

/// EARTH MODE ONLY: a translation, written on the sheet with a pen.
struct PaperNote: View {
    let words: String
    var size: CGFloat = 14

    init(_ words: String, size: CGFloat = 14) {
        self.words = words
        self.size = size
    }

    var body: some View {
        Text(Ink.earth(words)).font(PaperInk.hand(size)).foregroundStyle(PaperInk.pen).lineLimit(1).minimumScaleFactor(0.7)
    }
}

/// A marker drawn over a line, its ends uneven.
struct PaperMarker: View {
    var body: some View {
        GeometryReader { box in
            let size = box.size
            Path { path in
                path.move(to: CGPoint(x: -5, y: 4))
                path.addLine(to: CGPoint(x: size.width + 3, y: 2))
                path.addLine(to: CGPoint(x: size.width + 6, y: size.height - 4))
                path.addLine(to: CGPoint(x: -3, y: size.height - 1))
                path.closeSubpath()
            }
            .fill(PaperInk.marker.opacity(0.6))
        }
        .accessibilityHidden(true)
    }
}

/// A ring drawn round something with a pen: it does not quite close.
struct PenRing: Shape {
    func path(in rect: CGRect) -> Path {
        let steps = 40
        return Path { path in
            for step in 0 ... steps {
                let part = Double(step) / Double(steps), turn = -2.1 + part * 2 * .pi * 1.06
                let reach = 1 + 0.07 * sin(turn * 2 + 0.6) + 0.10 * part
                let at = CGPoint(x: rect.midX + rect.width / 2 * reach * cos(turn), y: rect.midY + rect.height / 2 * reach * sin(turn))
                if step == 0 { path.move(to: at) } else { path.addLine(to: at) }
            }
        }
    }
}

/// A rubber stamp, set down a little askew.
struct PaperStamp: View {
    let words: String
    var turn: Double = -9
    var size: CGFloat = 21

    var body: some View {
        Text(words.uppercased())
            .font(PaperInk.title(size))
            .kerning(2)
            .foregroundStyle(PaperInk.red)
            .padding(.horizontal, 10)
            .padding(.vertical, 5)
            .overlay(RoundedRectangle(cornerRadius: 4).stroke(PaperInk.red, lineWidth: 2.5))
            .overlay(RoundedRectangle(cornerRadius: 6).inset(by: -3.5).stroke(PaperInk.red, lineWidth: 1))
            .opacity(0.72)
            .fixedSize()
            .rotationEffect(.degrees(turn))
    }
}

/// A photograph with its white border, held by a clip.
struct PaperPhoto<Picture: View>: View {
    var turn: Double = 2.5
    @ViewBuilder let picture: () -> Picture

    var body: some View {
        picture()
            .padding(7)
            .background(PaperInk.border.shadow(color: PaperInk.shadow.opacity(0.4), radius: 3, x: 1, y: 2))
            .overlay(alignment: .topLeading) { PaperClip().offset(x: 16, y: -13) }
            .rotationEffect(.degrees(turn))
    }
}

struct PaperClip: View {
    var body: some View {
        Canvas { context, size in
            // One wire: three loops, each inside the one before.
            func loop(_ inset: CGFloat, _ top: CGFloat, _ bottom: CGFloat) -> Path {
                Path(roundedRect: CGRect(x: inset, y: top, width: size.width - 2 * inset, height: bottom - top), cornerRadius: size.width / 2 - inset)
            }
            for wire in [loop(1.5, 1.5, size.height - 6), loop(4.5, 8, size.height - 1.5)] {
                context.stroke(wire, with: .color(PaperInk.steel), lineWidth: 1.8)
            }
        }
        .frame(width: 14, height: 38)
        .accessibilityHidden(true)
    }
}

/// The levels the app may be turned to, the one it is turned to ringed with a pen.
struct PaperLevels: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        HStack(spacing: 0) {
            ForEach(Level.all.filter { AppModel.focusRange.contains($0.index) }, id: \.self) { level in
                let lit = level == model.focus
                Button { model.setFocus(level) } label: {
                    Text(level.name)
                        .font(lit ? PaperInk.heavy(16) : PaperInk.typed(16))
                        .foregroundStyle(lit ? PaperInk.pen : PaperInk.type)
                        .lineLimit(1)
                        .minimumScaleFactor(0.6)
                        .frame(maxWidth: .infinity, minHeight: 44)
                        .background { if lit { PenRing().stroke(PaperInk.pen, style: StrokeStyle(lineWidth: 1.6, lineCap: .round)).frame(width: 23, height: 25) } }
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(level.title)
                .accessibilityAddTraits(lit ? .isSelected : [])
                .accessibilityIdentifier("level.\(level.index)")
            }
        }
    }
}
