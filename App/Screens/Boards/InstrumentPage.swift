import SwiftUI
import FractonicaClient
import FractonicaKit
import FractonicaRecords

/// One instrument: its values, each with the control that sets it where a
/// command does, the commands that remain, then what else it tells. All of it comes of the hub's
/// catalog, so an instrument nobody thought of here has its page too. A
/// camera or a microphone is seen and heard over them (`WatchPane`).
struct InstrumentPage: View {
    @Environment(AppModel.self) private var model
    let board: Board
    let instrument: Instrument
    let scribe: Scribe
    let covers: Bool
    /// The command whose fields are open.
    @State private var openCommand: String?
    /// What was set in the fields of that command.
    @State private var touched: [String: JSONValue] = [:]

    var body: some View {
        let palette = scribe.palette, fleet = model.fleet
        let reading = PartReading.read(instrument, on: board, fleet: fleet, clock: model.clock, now: model.now, mode: model.mode)
        let isHere = fleet.canReach(board)
        VStack(alignment: .leading, spacing: 0) {
            if covers { PageBack(to: board.alias, scribe: scribe) { model.screen = .board } }
            HStack(spacing: scribe.length(10)) {
                scribe.letter(reading.name, 17, palette.bone).lineLimit(1)
                Spacer(minLength: scribe.length(6))
                scribe.engraved(reading.kind, 7.5, palette.ash).lineLimit(1)
            }
            .frame(minHeight: scribe.length(34))
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(reading.name)
            .accessibilityValue(reading.kind)
            .accessibilityIdentifier("instrument.state")
            Scroll {
                VStack(alignment: .leading, spacing: 0) {
                    if let target = model.watchable { WatchPane(target: target, board: board, scribe: scribe) }
                    if !isHere {
                        scribe.letter("\(board.alias) is out of reach: these are the last values it told.", 10.5, palette.ash)
                            .fixedSize(horizontal: false, vertical: true)
                            .padding(.bottom, scribe.length(6))
                    }
                    ForEach(reading.values) { value in row(value, isHere: isHere) }
                    if !reading.commands.isEmpty {
                        commands(reading.commands, isHere: isHere)
                            .padding(.vertical, scribe.length(12))
                    }
                    ForEach(reading.others) { value in row(value, isHere: isHere) }
                    if reading.values.isEmpty, reading.commands.isEmpty, reading.others.isEmpty {
                        scribe.letter("It tells nothing and takes no command from here.", 11, palette.ash)
                            .padding(.vertical, scribe.length(8))
                    }
                }
                .padding(.bottom, scribe.length(24))
            }
        }
        .padding(.horizontal, scribe.length(20))
    }

    // MARK: Values

    private func row(_ value: PartReading.Value, isHere: Bool) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            FieldRow(
                words: value.words, field: value.field, value: value.value, text: value.text, capability: instrument.capability,
                control: value.setter == nil ? .none : Control(value.field), isPending: value.isPending, isDim: !isHere,
                identifier: "value.\(value.field.name)", scribe: scribe
            ) { new in
                guard let setter = value.setter else { return }
                Task { await model.fleet.set(value.field, to: new, with: setter, of: instrument, on: board) }
            }
            .disabled(!isHere)
            if let answer = model.fleet.answer(board, instrument, value.field.name) {
                AnswerLine(answer: answer, scribe: scribe).padding(.bottom, scribe.length(6))
            }
            Rectangle().fill(scribe.palette.etch1).frame(height: 1)
        }
    }

    // MARK: Commands

    private func commands(_ commands: [CatalogCommand], isHere: Bool) -> some View {
        VStack(alignment: .leading, spacing: scribe.length(4)) {
            FlowLayout(spacing: scribe.length(8)) {
                ForEach(commands, id: \.name) { command in
                    EngravedButton(
                        title: InstrumentWords.command(instrument.capability, command.name), scribe: scribe,
                        lit: openCommand == command.name || command.fields.isEmpty, identifier: "command.\(command.name)"
                    ) { press(command) }
                    .disabled(!isHere)
                    .accessibilityHint(command.fields.isEmpty ? "" : "Shows its fields")
                }
            }
            if let command = commands.first(where: { $0.name == openCommand }) {
                form(command, isHere: isHere)
            }
            ForEach(commands.filter { $0.name != openCommand }, id: \.name) { command in
                if let answer = model.fleet.answer(board, instrument, command.name) { outcome(command, answer) }
            }
        }
    }

    /// A command that asks for nothing is given at once; another opens its fields.
    private func press(_ command: CatalogCommand) {
        guard !command.fields.isEmpty else {
            openCommand = nil
            Task { await model.fleet.run(command.name, of: instrument, on: board) }
            return
        }
        openCommand = openCommand == command.name ? nil : command.name
        touched = [:]
    }

    private func form(_ command: CatalogCommand, isHere: Bool) -> some View {
        let values = board.values[instrument.name] ?? [:]
        let missing = CommandForm.missing(command, touched: touched, values: values, capability: instrument.capability)
        let isRunning = model.fleet.running.contains(ControlKey(board: board.id, instrument: instrument.name, member: command.name))
        return VStack(alignment: .leading, spacing: 0) {
            ForEach(command.fields.filter { Control($0) != .none }, id: \.name) { field in
                let now = field.isOptional && touched[field.name] == nil ? nil : touched[field.name] ?? CommandForm.standing(field, now: values[field.name])
                FieldRow(
                    words: InstrumentWords.member(instrument.capability, field.name, unit: field.unit).words, field: field,
                    value: now ?? CommandForm.standing(field, now: values[field.name]),
                    text: QuantityText.write(now, of: field, instrument.capability, clock: model.clock, now: model.now, mode: model.mode),
                    capability: instrument.capability, control: Control(field), isPending: now == nil, isDim: false,
                    identifier: "field.\(field.name)", scribe: scribe
                ) { touched[field.name] = $0 }
            }
            HStack(spacing: scribe.length(12)) {
                EngravedButton(
                    title: InstrumentWords.command(instrument.capability, command.name), scribe: scribe, lit: true, identifier: "command.send"
                ) {
                    let arguments = CommandForm.arguments(command, touched: touched, values: values)
                    Task { await model.fleet.run(command.name, arguments, of: instrument, on: board) }
                }
                .disabled(!isHere || isRunning || !missing.isEmpty)
                if !missing.isEmpty {
                    scribe.letter("Fill in \(missing.joined(separator: ", "))", 10.5, scribe.palette.ash)
                }
            }
            if let answer = model.fleet.answer(board, instrument, command.name) { outcome(command, answer) }
        }
        .padding(.leading, scribe.length(10))
        .overlay(alignment: .leading) { Rectangle().fill(scribe.palette.lumenDim).frame(width: 1) }
    }

    /// What came of a command, with what the board answered.
    private func outcome(_ command: CatalogCommand, _ answer: CommandAnswer) -> some View {
        VStack(alignment: .leading, spacing: scribe.length(4)) {
            AnswerLine(answer: answer, scribe: scribe)
            ForEach(answer.fields.members.filter { $0.value.array == nil && $0.value.object == nil }, id: \.key) { member in
                let words = InstrumentWords.member(instrument.capability, member.key, unit: nil)
                HStack {
                    scribe.engraved(words.words, 6.5, scribe.palette.etch3)
                    Spacer(minLength: scribe.length(6))
                    QuantityView(text: answered(member.key, member.value), scribe: scribe, size: 11.5)
                }
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(words.words)
                .accessibilityValue(answered(member.key, member.value).spoken)
            }
        }
        .padding(.vertical, scribe.length(6))
    }

    /// A value a board answered with: written as the property of that name, or as its own name says.
    private func answered(_ name: String, _ value: JSONValue) -> QuantityText {
        let capability = instrument.capability
        if let field = model.fleet.link.fleet.catalog?.capabilities[capability]?.property(name) {
            return QuantityText.write(value, of: field, capability, clock: model.clock, now: model.now, mode: model.mode)
        }
        if let number = value.number {
            let member = InstrumentWords.member(capability, name, unit: nil)
            return QuantityText.write(
                number * member.scale, unit: member.unit, earthUnit: member.earthUnit, clock: model.clock, now: model.now, mode: model.mode)
        }
        if let bool = value.bool { return QuantityText(text: bool ? "yes" : "no") }
        return QuantityText(text: value.string ?? "—")
    }
}

/// One value or field: its name, what it is, and under them the control that
/// sets it. A value asked for and not answered yet is dim, its knob hollow.
struct FieldRow: View {
    let words: String
    let field: CatalogField
    let value: JSONValue?
    let text: QuantityText
    let capability: String
    let control: Control
    let isPending: Bool
    let isDim: Bool
    let identifier: String
    let scribe: Scribe
    let set: (JSONValue) -> Void

    @Environment(AppModel.self) private var model
    /// What the finger is choosing, before it lets go.
    @State private var sliding: Int64?

    var body: some View {
        let shown = sliding.map { QuantityText.write(.number(Double($0)), of: field, capability, clock: model.clock, now: model.now, mode: model.mode) } ?? text
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: scribe.length(10)) {
                scribe.engraved(words, 7.5, scribe.palette.ash)
                    .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: scribe.length(6))
                switch control {
                case .toggle: toggle
                case .slider where shown.share != nil:
                    if let earth = shown.earth { scribe.earth(earth, 9) }
                case .number, .text: EmptyView()
                default: QuantityView(text: shown, scribe: scribe, isDim: isDim || isPending)
                }
            }
            .frame(minHeight: scribe.length(control == .none ? 34 : 38))
            .accessibilityElement(children: control == .toggle ? .contain : .ignore)
            .accessibilityLabel(words)
            .accessibilityValue(shown.spoken)
            .accessibilityIdentifier(identifier)
            // A slider says its value itself.
            .accessibilityHidden(isSlid)
            switch control {
            case .choices: choices
            case .colour: colour
            case .slider(let range): slider(range, shown)
            case .number(let range): TypedField(words: words, value: value, range: range, identifier: "\(identifier).set", scribe: scribe, set: set)
            case .text: TypedField(words: words, value: value, range: nil, identifier: "\(identifier).set", scribe: scribe, set: set)
            case .toggle, .none: EmptyView()
            }
        }
    }

    private var isSlid: Bool { if case .slider = control { true } else { false } }

    private var toggle: some View {
        let isOn = value?.bool == true, words = InstrumentWords.yes(capability, field.name)
        return EngravedButton(title: isOn ? words.yes : words.no, scribe: scribe, lit: isOn && !isPending, identifier: "\(identifier).set") {
            set(.bool(!isOn))
        }
        .accessibilityLabel(self.words)
        .accessibilityValue(isOn ? words.yes : words.no)
        .accessibilityAddTraits(.isToggle)
    }

    @ViewBuilder
    private var choices: some View {
        if case .choice(let all) = field.kind {
            let now = field.choice(value)
            FlowLayout(spacing: scribe.length(6)) {
                ForEach(all, id: \.name) { choice in
                    EngravedButton(
                        title: InstrumentWords.choice(capability, field.name, choice.name), scribe: scribe, lit: choice.name == now && !isPending,
                        identifier: "\(identifier).\(choice.name)"
                    ) { set(.string(choice.name)) }
                    .accessibilityAddTraits(choice.name == now ? .isSelected : [])
                }
            }
        }
    }

    private func slider(_ range: ClosedRange<Int64>, _ shown: QuantityText) -> some View {
        let scale = SliderScale(range: range)
        let now = sliding ?? value?.integer ?? range.lowerBound
        return LightSlider(place: scale.place(of: now), isHollow: isPending && sliding == nil, isDim: isDim, scribe: scribe) { place, isDone in
            let value = scale.value(at: place)
            sliding = isDone ? nil : value
            if isDone { set(.number(Double(value))) }
        }
        .accessibilityElement()
        .accessibilityLabel(words)
        .accessibilityValue(shown.spoken)
        .accessibilityAdjustableAction { direction in
            set(.number(Double(scale.stepped(now, by: direction == .increment ? 1 : -1))))
        }
        .accessibilityIdentifier("\(identifier).set")
    }

    /// A lamp's colour: round the hues, and from white to full.
    private var colour: some View {
        let lamp = LampColour(rgb: value?.integer ?? 0xFFFFFF)
        return VStack(spacing: 0) {
            LightSlider(place: lamp.hue, isHollow: isPending, isDim: isDim, scribe: scribe, line: LampColour.hues) { place, isDone in
                // The far end of the hues is the near one again.
                if isDone { set(.number(Double(LampColour(hue: min(place, 0.999), depth: max(lamp.depth, 0.1)).rgb))) }
            }
            .accessibilityElement()
            .accessibilityLabel("\(words), hue")
            .accessibilityAdjustableAction { direction in
                let hue = lamp.hue + (direction == .increment ? 1.0 : -1) / 24
                set(.number(Double(LampColour(hue: hue - hue.rounded(.down), depth: max(lamp.depth, 0.1)).rgb)))
            }
            .accessibilityIdentifier("\(identifier).hue")
            LightSlider(
                place: lamp.depth, isHollow: isPending, isDim: isDim, scribe: scribe,
                line: [LampColour(hue: lamp.hue, depth: 0).color, LampColour(hue: lamp.hue, depth: 1).color]
            ) { place, isDone in
                if isDone { set(.number(Double(LampColour(hue: lamp.hue, depth: place).rgb))) }
            }
            .accessibilityElement()
            .accessibilityLabel("\(words), depth")
            .accessibilityAdjustableAction { direction in
                set(.number(Double(LampColour(hue: lamp.hue, depth: min(max(lamp.depth + (direction == .increment ? 0.1 : -0.1), 0), 1)).rgb)))
            }
            .accessibilityIdentifier("\(identifier).depth")
        }
    }
}

/// A line a finger moves a bead along. It tells the place as the finger goes
/// and once more when it lets go; nothing is sent before that.
struct LightSlider: View {
    let place: Double
    let isHollow: Bool
    let isDim: Bool
    let scribe: Scribe
    /// The colours laid along the line; `nil` is the plain one, lit up to the bead.
    var line: [Color]?
    let move: (_ place: Double, _ isDone: Bool) -> Void

    @Environment(\.isEnabled) private var isEnabled
    @State private var held: Double?

    var body: some View {
        let palette = scribe.palette, radius = scribe.length(6)
        GeometryReader { proxy in
            let width = max(proxy.size.width - 2 * radius, 1), shown = held ?? min(max(place, 0), 1)
            let color = isDim ? palette.etch3 : palette.lumen
            ZStack(alignment: .leading) {
                if let line {
                    LinearGradient(colors: line, startPoint: .leading, endPoint: .trailing)
                        .frame(width: width, height: 2)
                        .opacity(isDim ? 0.4 : 1)
                        .offset(x: radius)
                } else {
                    Rectangle().fill(palette.etch2).frame(width: width, height: 1).offset(x: radius)
                    Rectangle().fill(color).frame(width: width * shown, height: 2).offset(x: radius)
                }
                Circle()
                    .fill(isHollow || isDim ? palette.void : color)
                    .stroke(color, lineWidth: 1)
                    .frame(width: 2 * radius, height: 2 * radius)
                    .offset(x: width * shown)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
            .contentShape(Rectangle())
            // Beside the scrolling of the page: a drag along the line is the
            // slider's, one across it the page's.
            .gesture(
                DragGesture(minimumDistance: 4)
                    .onChanged { drag in
                        guard held != nil || abs(drag.translation.width) > abs(drag.translation.height) else { return }
                        let place = min(max((drag.location.x - radius) / width, 0), 1)
                        held = place
                        move(place, false)
                    }
                    .onEnded { _ in
                        if let held { move(held, true) }
                        held = nil
                    })
            .simultaneousGesture(
                SpatialTapGesture().onEnded { tap in move(min(max((tap.location.x - radius) / width, 0), 1), true) })
        }
        .frame(height: 44)
        .allowsHitTesting(isEnabled)
    }
}

/// A number or a text that is typed. It counts when the keyboard's return is
/// pressed, or when the field is left.
struct TypedField: View {
    let words: String
    let value: JSONValue?
    /// The range of a number; `nil` for a text.
    let range: ClosedRange<Int64>?
    let identifier: String
    let scribe: Scribe
    let set: (JSONValue) -> Void

    @Environment(AppModel.self) private var model
    @State private var text = ""
    @FocusState private var hasKeyboard: Bool

    var body: some View {
        let palette = scribe.palette, given = TypedField.text(value)
        VStack(alignment: .leading, spacing: scribe.length(4)) {
            Group {
                if model.drawsStill {
                    scribe.letter(given.isEmpty ? "—" : given, 12.5, palette.bone)
                } else {
                    TextField("", text: $text, prompt: scribe.letter(given.isEmpty ? "—" : given, 12.5, palette.etch3))
                        .textFieldStyle(.plain)
                        .font(scribe.font(12.5))
                        .foregroundStyle(palette.bone)
                        .tint(palette.lumen)
                        .autocorrectionDisabled()
                        #if os(iOS)
                        .textInputAutocapitalization(.never)
                        .keyboardType(range == nil ? .default : .numbersAndPunctuation)
                        #endif
                        .focused($hasKeyboard)
                        .onSubmit(take)
                        .accessibilityLabel(words)
                        .accessibilityIdentifier(identifier)
                }
            }
            .frame(maxWidth: .infinity, minHeight: 30, alignment: .leading)
            Rectangle().fill(hasKeyboard ? palette.lumen : palette.etch2).frame(height: 1)
        }
        .padding(.bottom, scribe.length(8))
        .onChange(of: hasKeyboard) { _, has in
            model.isTyping = has
            if !has { take() }
        }
        .onDisappear { if hasKeyboard { model.isTyping = false } }
    }

    private func take() {
        guard !text.isEmpty, let taken = TypedField.value(text, range: range) else { return }
        if taken != value { set(taken) }
        text = TypedField.text(taken)
    }

    /// What was typed, brought into the range; `nil` for something that is no whole number.
    static func value(_ text: String, range: ClosedRange<Int64>?) -> JSONValue? {
        guard let range else { return .string(text) }
        let digits = text.filter { !$0.isWhitespace }.replacingOccurrences(of: "−", with: "-")
        return Int64(digits).map { .number(Double(min(max($0, range.lowerBound), range.upperBound))) }
    }

    static func text(_ value: JSONValue?) -> String {
        value?.string ?? value?.integer.map { Fractonica.count(signed: $0) } ?? ""
    }
}

/// Lays its pieces out in lines, as words are.
struct FlowLayout: Layout {
    let spacing: CGFloat

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let places = place(subviews, width: proposal.width ?? .infinity)
        return CGSize(width: proposal.width ?? places.width, height: places.height)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        for (subview, point) in zip(subviews, place(subviews, width: bounds.width).points) {
            subview.place(at: CGPoint(x: bounds.minX + point.x, y: bounds.minY + point.y), proposal: .unspecified)
        }
    }

    private func place(_ subviews: Subviews, width: CGFloat) -> (points: [CGPoint], width: CGFloat, height: CGFloat) {
        var points: [CGPoint] = [], x: CGFloat = 0, y: CGFloat = 0, line: CGFloat = 0, widest: CGFloat = 0
        for subview in subviews {
            let size = subview.sizeThatFits(.unspecified)
            if x > 0, x + size.width > width {
                x = 0
                y += line
                line = 0
            }
            points.append(CGPoint(x: x, y: y))
            x += size.width + spacing
            widest = max(widest, x - spacing)
            line = max(line, size.height)
        }
        return (points, widest, y + line)
    }
}
