import SwiftUI
import FractonicaInstruments
import FractonicaKit

// The controls of the classic visual: the bars, the grouped table and its
// cells, the glossy buttons. Drawn, not the system's own: the system has
// long given up this look. Everything is laid out in view points, as those
// screens were, and every colour is ``ClassicPaint``'s.

/// Where the classic visual's bars stand on a view.
struct ClassicMetrics {
    let space: DesignSpace

    static let bar: CGFloat = 44
    static let tabs: CGFloat = 49
    static let strip: CGFloat = 26

    /// The foot of the navigation bar.
    func top(strip: Bool) -> CGFloat {
        space.safeArea.top + (strip ? ClassicMetrics.strip : 0) + ClassicMetrics.bar
    }

    /// The tab bar's height, the home indicator's band with it.
    var bottom: CGFloat { ClassicMetrics.tabs + space.safeArea.bottom }

    /// The widest a table is set: a column, in a wide window.
    static let column: CGFloat = 620
}

/// White letters pressed into a bar.
private struct Pressed: ViewModifier {
    func body(content: Content) -> some View {
        content.foregroundStyle(ClassicPaint.white).shadow(color: ClassicPaint.black.opacity(0.5), radius: 0, y: -1)
    }
}

extension View {
    func pressedIntoBar() -> some View { modifier(Pressed()) }
}

/// A page: the bar with its title over a ground, the content between the
/// bars. The strip that leads back to the present stands over the bar while
/// the moment shown is another.
struct ClassicPage<Trailing: View, Content: View>: View {
    @Environment(AppModel.self) private var model
    @Environment(\.designSpace) private var space
    let title: String
    /// The page behind, named on the button that leads to it.
    var back: (title: String, go: () -> Void)?
    /// Whether the page shows the moment (then the strip may stand over it).
    var showsMoment = true
    /// The content is a page of the instrument, which places itself (``CarriedPage``).
    var carries = false
    @ViewBuilder var trailing: () -> Trailing
    @ViewBuilder let content: () -> Content

    var body: some View {
        let metrics = ClassicMetrics(space: space), away = showsMoment && !model.isAtNow
        let top = metrics.top(strip: away)
        ZStack(alignment: .top) {
            if carries {
                content()
            } else {
                content().padding(.top, top).padding(.bottom, metrics.bottom)
            }
            VStack(spacing: 0) {
                if away { ClassicStrip() }
                bar.frame(height: ClassicMetrics.bar)
                    .frame(height: top - (away ? space.safeArea.top + ClassicMetrics.strip : 0), alignment: .bottom)
                    .frame(maxWidth: .infinity)
                    .background(ClassicPaint.bar)
                    .overlay(alignment: .bottom) { ClassicPaint.barEdge.frame(height: 1) }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
    }

    private var bar: some View {
        ZStack {
            Text(title)
                .font(ClassicPaint.bold(20))
                .pressedIntoBar()
                .lineLimit(1)
                .minimumScaleFactor(0.6)
                .padding(.horizontal, 92)
                .accessibilityAddTraits(.isHeader)
            HStack(spacing: 6) {
                if let back {
                    ClassicBarButton(title: back.title, pointsBack: true, identifier: "classic.back", action: back.go)
                }
                Spacer(minLength: 0)
                trailing()
            }
            .padding(.horizontal, 6)
        }
    }
}

extension ClassicPage where Trailing == ClassicModeButton {
    /// A page of the clock: the mode stands at the bar's right.
    init(title: String, back: (title: String, go: () -> Void)? = nil, @ViewBuilder content: @escaping () -> Content) {
        self.init(title: title, back: back, trailing: { ClassicModeButton() }, content: content)
    }
}

/// The green strip of a call in progress; here the present is what one returns to.
private struct ClassicStrip: View {
    @Environment(AppModel.self) private var model
    @Environment(\.designSpace) private var space

    var body: some View {
        let offset = model.cursor.flatMap { try? model.clock.span(from: model.now, to: $0) }?.signedText() ?? ""
        Button { model.returnToNow() } label: {
            Text("Touch to return to now  \(offset)")
                .font(ClassicPaint.bold(14))
                .pressedIntoBar()
                .lineLimit(1)
                .frame(height: ClassicMetrics.strip)
                .frame(maxWidth: .infinity)
                .padding(.top, space.safeArea.top)
                .background(ClassicPaint.strip)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Return to now")
        .accessibilityValue(offset)
        .accessibilityIdentifier("return.now")
    }
}

/// PURE or EARTH, on a bar.
struct ClassicModeButton: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        ClassicBarButton(title: model.mode.word.capitalized, lit: model.mode == .earth, identifier: "mode", spoken: "Mode") { model.toggleMode() }
    }
}

/// A button on a bar; the one that leads back is an arrow.
struct ClassicBarButton: View {
    var title: String?
    /// A mark in place of words.
    var mark: String?
    var pointsBack = false
    var lit = false
    let identifier: String
    /// What it is called aloud, its title being then its value.
    var spoken: String?
    let action: () -> Void

    var body: some View {
        let shape = ClassicArrow(points: pointsBack)
        Button(action: action) {
            Group {
                if let mark { Image(systemName: mark).font(ClassicPaint.bold(14)) } else { Text(title ?? "").font(ClassicPaint.bold(12.5)) }
            }
            .pressedIntoBar()
            .lineLimit(1)
            .padding(.leading, pointsBack ? 15 : 10)
            .padding(.trailing, 10)
            .frame(minWidth: 34, minHeight: 30, maxHeight: 30)
            .background(shape.fill(lit ? ClassicPaint.buttonLit : ClassicPaint.button))
            .overlay(shape.stroke(ClassicPaint.buttonEdge, lineWidth: 1))
            .frame(height: ClassicMetrics.bar)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .fixedSize(horizontal: true, vertical: false)
        .accessibilityLabel(spoken ?? title ?? "")
        .accessibilityValue(spoken == nil ? "" : title ?? "")
        .accessibilityIdentifier(identifier)
    }
}

/// A rounded button, or one with a point at its left.
struct ClassicArrow: Shape {
    var points = false

    func path(in rect: CGRect) -> Path {
        guard points else { return Path(roundedRect: rect, cornerRadius: 5) }
        let radius: CGFloat = 5, shoulder = rect.minX + 11
        return Path { path in
            path.move(to: CGPoint(x: rect.minX, y: rect.midY))
            path.addLine(to: CGPoint(x: shoulder - 2, y: rect.minY + 2))
            path.addQuadCurve(to: CGPoint(x: shoulder + 3, y: rect.minY), control: CGPoint(x: shoulder, y: rect.minY))
            path.addArc(tangent1End: CGPoint(x: rect.maxX, y: rect.minY), tangent2End: CGPoint(x: rect.maxX, y: rect.maxY), radius: radius)
            path.addArc(tangent1End: CGPoint(x: rect.maxX, y: rect.maxY), tangent2End: CGPoint(x: shoulder, y: rect.maxY), radius: radius)
            path.addLine(to: CGPoint(x: shoulder + 3, y: rect.maxY))
            path.addQuadCurve(to: CGPoint(x: shoulder - 2, y: rect.maxY - 2), control: CGPoint(x: shoulder, y: rect.maxY))
            path.closeSubpath()
        }
    }
}

/// The grouped table's ground: thin upright stripes.
struct ClassicStripes: View {
    var body: some View {
        Canvas { context, size in
            context.fill(Path(CGRect(origin: .zero, size: size)), with: .color(ClassicPaint.ground))
            var x: CGFloat = 0
            while x < size.width {
                context.fill(Path(CGRect(x: x, y: 0, width: 5, height: size.height)), with: .color(ClassicPaint.stripe))
                x += 7
            }
        }
        .accessibilityHidden(true)
    }
}

/// A grouped table: a column of groups on the stripes.
struct ClassicTable<Content: View>: View {
    @ViewBuilder let content: () -> Content

    var body: some View {
        Scroll {
            VStack(alignment: .leading, spacing: 18) { content() }
                .padding(.vertical, 18)
                .frame(maxWidth: ClassicMetrics.column)
                .frame(maxWidth: .infinity)
        }
        .background(ClassicStripes())
    }
}

/// A group of cells in one rounded white plate, its heading over it and its note under.
struct ClassicGroup<Content: View>: View {
    var heading: String?
    var note: String?
    @ViewBuilder let content: () -> Content

    var body: some View {
        VStack(alignment: .leading, spacing: 7) {
            if let heading {
                Text(heading)
                    .font(ClassicPaint.bold(17))
                    .foregroundStyle(ClassicPaint.heading)
                    .shadow(color: ClassicPaint.white, radius: 0, y: 1)
                    .padding(.horizontal, 20)
                    .accessibilityAddTraits(.isHeader)
            }
            // The rule under the last cell falls on the plate's own edge.
            VStack(spacing: 0) { content() }
                .background(ClassicPaint.white)
                .clipShape(RoundedRectangle(cornerRadius: 9))
                .overlay(RoundedRectangle(cornerRadius: 9).stroke(ClassicPaint.rule, lineWidth: 1))
                .padding(.horizontal, 10)
            if let note {
                Text(note)
                    .font(ClassicPaint.font(14))
                    .foregroundStyle(ClassicPaint.heading)
                    .shadow(color: ClassicPaint.white, radius: 0, y: 1)
                    .multilineTextAlignment(.center)
                    .frame(maxWidth: .infinity)
                    .padding(.horizontal, 20)
            }
        }
    }
}

/// One cell: a word at the left, its value at the right, a second line, and
/// the arrow of one that leads somewhere.
struct ClassicCell: View {
    var icon: Screen?
    let title: String
    var detail: String?
    var value = ""
    /// Earth mode only: the translation under the value.
    var earth: String?
    /// The value is the content: set over the full width under the title.
    var stacks = false
    var leads = false
    var checked = false
    var chosen = false
    var identifier: String?
    var action: (() -> Void)?

    var body: some View {
        if let action {
            Button(action: action) { cell }
                .buttonStyle(.plain)
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(title)
                .accessibilityValue(spoken)
                .accessibilityAddTraits(checked || chosen ? [.isButton, .isSelected] : .isButton)
                .accessibilityIdentifier(identifier ?? "")
        } else {
            cell.accessibilityElement(children: .ignore)
                .accessibilityLabel(title)
                .accessibilityValue(spoken)
                .accessibilityIdentifier(identifier ?? "")
        }
    }

    private var spoken: String { [value, earth, detail].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: ", ") }

    private var cell: some View {
        HStack(spacing: 10) {
            if let icon { ClassicIcon(screen: icon, side: 29, glossy: false) }
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(ClassicPaint.bold(17)).foregroundStyle(chosen ? ClassicPaint.white : ClassicPaint.text)
                if let detail, !detail.isEmpty {
                    Text(detail).font(ClassicPaint.font(13.5)).foregroundStyle(chosen ? ClassicPaint.white : ClassicPaint.quiet)
                }
                if stacks { values(.leading).padding(.top, 1) }
            }
            .layoutPriority(1)
            Spacer(minLength: 6)
            if !stacks { values(.trailing) }
            if checked { Image(systemName: "checkmark").font(ClassicPaint.bold(16)).foregroundStyle(ClassicPaint.value) }
            if leads {
                Image(systemName: "chevron.right").font(ClassicPaint.bold(13)).foregroundStyle(chosen ? ClassicPaint.white : ClassicPaint.rule)
            }
        }
        .lineLimit(stacks ? 3 : 2)
        .padding(.horizontal, 11)
        .padding(.vertical, 7)
        .frame(maxWidth: .infinity, minHeight: 44)
        .background { if chosen { ClassicPaint.chosen } }
        .overlay(alignment: .bottom) { ClassicPaint.rule.opacity(0.7).frame(height: 1) }
        .contentShape(Rectangle())
    }

    @ViewBuilder private func values(_ side: HorizontalAlignment) -> some View {
        VStack(alignment: side, spacing: 1) {
            if !value.isEmpty {
                Text(value).font(ClassicPaint.font(16)).foregroundStyle(chosen ? ClassicPaint.white : ClassicPaint.value)
            }
            if let earth, !earth.isEmpty {
                Text(Ink.earth(earth)).font(ClassicPaint.font(12.5)).foregroundStyle(chosen ? ClassicPaint.white : ClassicPaint.earth)
            }
        }
        .minimumScaleFactor(0.7)
        .multilineTextAlignment(side == .leading ? .leading : .trailing)
    }
}

/// ON and OFF on a white knob's track.
struct ClassicSwitch: View {
    let title: String
    let isOn: Bool
    let identifier: String
    let set: (Bool) -> Void

    var body: some View {
        Button { set(!isOn) } label: {
            HStack {
                Text(title).font(ClassicPaint.bold(17)).foregroundStyle(ClassicPaint.text)
                Spacer()
                ZStack(alignment: isOn ? .trailing : .leading) {
                    RoundedRectangle(cornerRadius: 4)
                        .fill(isOn ? AnyShapeStyle(ClassicPaint.buttonLit) : AnyShapeStyle(ClassicPaint.white))
                    Text(isOn ? "ON" : "OFF")
                        .font(ClassicPaint.bold(16))
                        .foregroundStyle(isOn ? ClassicPaint.white : ClassicPaint.quiet)
                        .frame(maxWidth: .infinity, alignment: isOn ? .leading : .trailing)
                        .padding(.horizontal, 12)
                    RoundedRectangle(cornerRadius: 4)
                        .fill(ClassicPaint.drum)
                        .overlay(RoundedRectangle(cornerRadius: 4).stroke(ClassicPaint.rule, lineWidth: 1))
                        .frame(width: 40)
                }
                .overlay(RoundedRectangle(cornerRadius: 4).stroke(ClassicPaint.rule, lineWidth: 1))
                .frame(width: 94, height: 27)
            }
            .padding(.horizontal, 11)
            .frame(minHeight: 44)
            .overlay(alignment: .bottom) { ClassicPaint.rule.opacity(0.7).frame(height: 1) }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(title)
        .accessibilityValue(isOn ? "On" : "Off")
        .accessibilityAddTraits(.isButton)
        .accessibilityIdentifier(identifier)
    }
}

/// A row of joined buttons, one of them pressed in.
struct ClassicSegments<Value: Hashable>: View {
    let choices: [(value: Value, word: String)]
    let chosen: Value?
    var height: CGFloat = 32
    let pick: (Value) -> Void

    var body: some View {
        HStack(spacing: 0) {
            ForEach(Array(choices.enumerated()), id: \.element.value) { index, choice in
                Button { pick(choice.value) } label: {
                    Text(choice.word)
                        .font(ClassicPaint.bold(14))
                        .pressedIntoBar()
                        .lineLimit(1)
                        .minimumScaleFactor(0.6)
                        .padding(.horizontal, 4)
                        .frame(maxWidth: .infinity)
                        .frame(height: height)
                        .background(choice.value == chosen ? ClassicPaint.buttonLit : ClassicPaint.button)
                        .overlay(alignment: .leading) { if index > 0 { ClassicPaint.buttonEdge.frame(width: 1) } }
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(choice.word)
                .accessibilityAddTraits(choice.value == chosen ? .isSelected : [])
                .accessibilityIdentifier("segment.\(choice.word)")
            }
        }
        .clipShape(RoundedRectangle(cornerRadius: 6))
        .overlay(RoundedRectangle(cornerRadius: 6).stroke(ClassicPaint.buttonEdge, lineWidth: 1))
    }
}

/// One step coarser, the level the app is turned to, one step finer.
struct ClassicLevelStepper: View {
    let level: Level
    let step: (Int) -> Void

    var body: some View {
        HStack(spacing: 8) {
            ClassicBarButton(mark: "chevron.left", identifier: "level.coarser", spoken: "Coarser") { step(-1) }
            Text("\(level.name)  \(level.title)")
                .font(ClassicPaint.bold(17))
                .pressedIntoBar()
                .lineLimit(1)
                .frame(maxWidth: .infinity)
                .accessibilityLabel("Level")
                .accessibilityValue(level.title)
                .accessibilityIdentifier("level")
            ClassicBarButton(mark: "chevron.right", identifier: "level.finer", spoken: "Finer") { step(1) }
        }
    }
}

/// A wide glossy button standing on the stripes.
struct ClassicButton: View {
    let title: String
    var destructive = false
    let identifier: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(title)
                .font(ClassicPaint.bold(18))
                .pressedIntoBar()
                .frame(maxWidth: .infinity)
                .frame(height: 46)
                .background(RoundedRectangle(cornerRadius: 9).fill(destructive ? ClassicPaint.destructive : ClassicPaint.button))
                .overlay(RoundedRectangle(cornerRadius: 9).stroke(ClassicPaint.barEdge, lineWidth: 1))
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(identifier)
    }
}

/// An app icon: a screen's sigil in white on its colour, under a gloss.
struct ClassicIcon: View {
    @Environment(\.theme) private var theme
    let screen: Screen
    var side: CGFloat = 60
    var glossy = true

    var body: some View {
        let theme = theme, screen = screen
        let shape = RoundedRectangle(cornerRadius: side * 0.175)
        shape.fill(ClassicPaint.icon(screen))
            .overlay {
                Canvas { context, size in
                    context.translateBy(x: size.width / 2, y: size.height / 2)
                    // A sigil is drawn in a square of about 24 points.
                    context.scaleBy(x: size.width / 34, y: size.height / 34)
                    var ink = Ink(context: context, theme: theme, layout: .phone, pixelsPerPoint: 0, pixelOrigin: .zero)
                    SigilRenderer.draw(screen, center: .zero, color: ClassicPaint.white, in: &ink)
                }
            }
            .overlay {
                if glossy {
                    Ellipse().fill(ClassicPaint.white.opacity(0.24))
                        .frame(width: side * 1.7, height: side)
                        .offset(y: -side * 0.52)
                }
            }
            .clipShape(shape)
            .frame(width: side, height: side)
            .accessibilityHidden(true)
    }
}

/// The black bar of tabs at the foot of every page.
struct ClassicTabBar: View {
    @Environment(AppModel.self) private var model
    @Environment(\.theme) private var theme
    @Environment(\.designSpace) private var space

    var body: some View {
        VStack(spacing: 0) {
            // What streams to the hub now, and STOP, on every page.
            if !model.live.live.isEmpty {
                LiveLine(words: LiveInstrument.words(model.live.live), scribe: Scribe(theme, space), open: { model.screen = .device }, stop: { model.live.stop() })
                    .padding(.horizontal, 14)
                    .frame(height: 40)
                    .background(theme.palette.void)
            }
            tabs
        }
        .frame(maxHeight: .infinity, alignment: .bottom)
    }

    private var tabs: some View {
        let metrics = ClassicMetrics(space: space)
        return HStack(spacing: 0) {
            ForEach(Screen.tabs(boards: model.fleet.showsTab), id: \.self) { tab in
                let lit = tab == model.screen.tab
                Button { model.open(tab: tab) } label: {
                    VStack(spacing: 1) {
                        TabSigil(screen: tab, color: lit ? ClassicPaint.tabLit : ClassicPaint.tab).frame(width: 30, height: 28)
                        Text(tab.word.capitalized)
                            .font(ClassicPaint.bold(10))
                            .foregroundStyle(lit ? ClassicPaint.white : ClassicPaint.tab)
                    }
                    .frame(maxWidth: 110)
                    .frame(height: ClassicMetrics.tabs - 4)
                    .background { if lit { RoundedRectangle(cornerRadius: 4).fill(ClassicPaint.gloss) } }
                    .frame(maxWidth: .infinity)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(tab.word.capitalized)
                .accessibilityAddTraits(lit ? .isSelected : [])
                .accessibilityIdentifier("sigil.\(tab.rawValue)")
            }
        }
        .frame(height: ClassicMetrics.tabs)
        .padding(.horizontal, 2)
        .frame(height: metrics.bottom, alignment: .top)
        .frame(maxWidth: .infinity)
        .background(alignment: .top) {
            ClassicPaint.black
            ClassicPaint.tabs.frame(height: ClassicMetrics.tabs)
        }
    }
}

private struct TabSigil: View {
    @Environment(\.theme) private var theme
    let screen: Screen
    let color: Color

    var body: some View {
        let theme = theme, screen = screen, color = color
        Canvas { context, size in
            context.translateBy(x: size.width / 2, y: size.height / 2)
            var ink = Ink(context: context, theme: theme, layout: .phone, pixelsPerPoint: 0, pixelOrigin: .zero)
            SigilRenderer.draw(screen, center: .zero, color: color, in: &ink)
        }
    }
}
