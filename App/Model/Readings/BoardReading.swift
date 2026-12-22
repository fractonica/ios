import Foundation
import FractonicaClient
import FractonicaKit
import FractonicaRecords

/// What the list of BOARDS says: how the link to the boards stands, and a
/// line for each board.
struct BoardsReading: Equatable, Sendable {
    /// `5 HERE`, `CONNECTING`, `OUT OF REACH`, `NOT ALLOWED`.
    let state: String
    let isOpen: Bool
    /// What stopped the link, in the hub's or the system's words.
    let problem: String?
    let rows: [Row]

    struct Row: Equatable, Sendable, Identifiable {
        let id: String
        let name: String
        let isHere: Bool
        /// What it has: `light, stepper, buzzer`. For one that is away, since
        /// when: `Away 3η`.
        let what: String
        let earth: String?
        /// The app itself.
        let isThisDevice: Bool
    }

    static func read(_ link: FleetLink.Status, deviceID: String, clock: Catalogue, now: Instant, mode: DisplayMode, zone: TimeZone) -> BoardsReading {
        let list = link.fleet.list
        let isOpen = link.state == .open
        let state: String
        switch link.state {
        case .open: state = "\(Fractonica.count(UInt64(list.count(where: \.isHere)))) here"
        case .refused: state = "Not allowed"
        case .unpaired: state = "Not paired"
        case .away: state = "Out of reach"
        case .closed, .connecting: state = "Connecting"
        }
        return BoardsReading(
            state: state, isOpen: isOpen, problem: link.state == .away || link.state == .refused ? link.problem : nil,
            rows: list.map { board in
                let away = board.isHere ? nil : Away.read(board, clock: clock, now: now, mode: mode, zone: zone)
                return Row(
                    id: board.id, name: board.alias, isHere: board.isHere && isOpen, what: away?.text ?? BoardsReading.kinds(of: board),
                    earth: away?.earth, isThisDevice: board.id == deviceID)
            })
    }

    /// `light, stepper, buzzer`: each kind once, in the board's own order.
    static func kinds(of board: Board) -> String {
        var seen: Set<String> = []
        return board.instruments.map { InstrumentWords.capability($0.capability) }.filter { seen.insert($0).inserted }.joined(separator: ", ")
    }
}

/// Since when a board is away.
struct Away: Equatable, Sendable {
    /// `Away 3η`, `Asleep 2λ`, `Never seen`.
    let text: String
    let earth: String?

    static func read(_ board: Board, clock: Catalogue, now: Instant, mode: DisplayMode, zone: TimeZone) -> Away {
        let word = board.reason == "sleep" ? "Asleep" : "Away"
        guard let seen = board.lastSeen else { return Away(text: board.presence == .unknown ? "Not seen yet" : word, earth: nil) }
        let instant = min(RecordTime.instant(seen), now)
        return Away(
            text: [word, (try? clock.span(from: instant, to: now))?.text(maxParts: 1)].compactMap { $0 }.joined(separator: " "),
            earth: mode == .earth ? Ink.earth(EarthText.when(instant, from: now, zone: zone, seconds: false)) : nil)
    }
}

/// What a board's page says: what the board is, and a line for each thing it has.
struct BoardReading: Equatable, Sendable {
    let id: String
    let name: String
    let isHere: Bool
    /// `Here`, `Away 3η`.
    let state: String
    let earth: String?
    /// What it runs, and on what: `c6-pad`, `esp32c6`.
    let facts: [Fact]
    let isThisDevice: Bool
    let canIdentify: Bool
    let rows: [Row]

    struct Fact: Equatable, Sendable {
        let label: String
        let value: String
    }

    struct Row: Equatable, Sendable, Identifiable {
        /// The instrument's name.
        let id: String
        /// `light`.
        let kind: String
        /// How it is, in one word; `nil` when it has nothing to say of itself.
        let value: QuantityText?
        /// Whether it is on, for one that is switched right on its line: a light.
        var power: Power?
    }

    struct Power: Equatable, Sendable {
        /// `nil`: the board has not said yet. A press then turns it on.
        let isOn: Bool?
        /// It was asked to become so, and has not said it did.
        let isPending: Bool
        let field: CatalogField
        let setter: PropertySetter
    }

    /// - Parameter pending: what was set and not answered yet.
    static func read(
        _ board: Board, fleet: Fleet, pending: [ControlKey: JSONValue] = [:], deviceID: String, clock: Catalogue, now: Instant,
        mode: DisplayMode, zone: TimeZone
    ) -> BoardReading {
        let away = board.isHere ? nil : Away.read(board, clock: clock, now: now, mode: mode, zone: zone)
        return BoardReading(
            id: board.id, name: board.alias, isHere: board.isHere, state: away?.text ?? "Here", earth: away?.earth,
            facts: [board.profile.map { Fact(label: "Runs", value: $0) }, board.kind.map { Fact(label: "Board", value: $0) }].compactMap { $0 },
            isThisDevice: board.id == deviceID, canIdentify: board.isHere && fleet.may("identify", FleetModel.itself.capability),
            rows: board.instruments.map { instrument in
                let members = fleet.members(of: instrument)
                let leading = InstrumentWords.leading(instrument.capability).flatMap { name in members.properties.first { $0.name == name } }
                let asked = leading.flatMap { pending[ControlKey(board: board.id, instrument: instrument.name, member: $0.name)] }
                let told = asked ?? leading.flatMap { board.values[instrument.name]?[$0.name] }
                var row = Row(
                    id: instrument.name, kind: InstrumentWords.capability(instrument.capability),
                    value: leading.flatMap { field in
                        told.map { QuantityText.write($0, of: field, instrument.capability, clock: clock, now: now, mode: mode) }
                    })
                if let leading, case .bool = leading.kind, let setter = PropertySetter(for: leading, among: members.commands, of: members.properties) {
                    row.power = Power(isOn: told?.bool, isPending: asked != nil, field: leading, setter: setter)
                }
                return row
            })
    }
}

/// What an instrument's page holds (a part of a board: the app's own
/// instrument is the ring of NOW, read by `InstrumentReading`): its values, each with the control that
/// sets it where there is one, and the commands that remain.
struct PartReading: Equatable, Sendable {
    let name: String
    let kind: String
    /// What a person came for: how it is, in the value its line on the
    /// board's page shows, then every value that can be set.
    let values: [Value]
    /// The commands the values' own rows do not give.
    let commands: [CatalogCommand]
    /// What else it tells.
    let others: [Value]

    struct Value: Equatable, Sendable, Identifiable {
        let field: CatalogField
        let words: String
        /// What the board told, or what it was just asked to become.
        let value: JSONValue?
        let text: QuantityText
        let isPending: Bool
        /// The command that sets it; `nil` for one that is only read.
        let setter: PropertySetter?
        var id: String { field.name }
    }

    @MainActor
    static func read(_ instrument: Instrument, on board: Board, fleet: FleetModel, clock: Catalogue, now: Instant, mode: DisplayMode) -> PartReading {
        let capability = instrument.capability
        let members = fleet.link.fleet.members(of: instrument)
        let commands = members.commands.filter { !InstrumentWords.undrawn.contains("\(capability).\($0.name)") }
        let values = members.properties.map { field in
            let waiting = fleet.pending[ControlKey(board: board.id, instrument: instrument.name, member: field.name)]
            let value = waiting ?? board.values[instrument.name]?[field.name]
            return Value(
                field: field, words: InstrumentWords.member(capability, field.name, unit: field.unit).words, value: value,
                text: QuantityText.write(value, of: field, capability, clock: clock, now: now, mode: mode), isPending: waiting != nil,
                setter: Control(field) == .none ? nil : PropertySetter(for: field, among: commands, of: members.properties))
        }
        let leading = InstrumentWords.leading(capability)
        let first = values.filter { $0.id == leading } + values.filter { $0.id != leading && $0.setter != nil }
        return PartReading(
            name: instrument.name, kind: InstrumentWords.capability(capability), values: first,
            commands: InstrumentWords.stopFirst(commands.filter { PartReading.needsButton($0, values: values) }, capability),
            others: values.filter { $0.id != leading && $0.setter == nil })
    }

    /// A command gets no button of its own when the rows of the values do all
    /// it does (`set`, `set_volume`), nor when it needs something the phone
    /// has no control for (bytes, a list, a layout).
    static func needsButton(_ command: CatalogCommand, values: [Value]) -> Bool {
        guard command.fields.allSatisfy({ $0.isOptional || Control($0) != .none }) else { return false }
        let set = Set(values.compactMap { $0.setter?.command == command.name ? $0.setter?.field : nil })
        return command.fields.isEmpty || !command.fields.allSatisfy { set.contains($0.name) }
    }
}

/// How a value is set with a finger.
enum Control: Equatable, Sendable {
    case toggle, choices, colour
    /// Along a line: a share, or a number of a range a finger can lay out.
    case slider(ClosedRange<Int64>)
    /// Typed.
    case number(ClosedRange<Int64>), text
    case none

    init(_ field: CatalogField) {
        switch field.kind {
        case .bool: self = .toggle
        case .choice: self = .choices
        case .colour: self = .colour
        case .text: self = .text
        case .other: self = .none
        case .integer(let whole):
            let isShare = field.unit == "%" && !field.hasRange
            let range = isShare ? 0 ... 100 : whole
            let laysOut = range.upperBound - range.lowerBound <= SliderScale.mostSteps && (field.hasRange || field.unit != nil || whole.upperBound <= 255)
            self = laysOut ? .slider(range) : .number(range)
        }
    }
}

/// What a command's fields hold before it is sent.
enum CommandForm {
    /// What stands in a field nobody touched: the catalog's own, or for one
    /// that must be sent something a person would expect; `nil` stays blank.
    static func standing(_ field: CatalogField, now: JSONValue?) -> JSONValue? {
        if let standard = field.standard { return standard }
        if let now { return now }
        guard !field.isOptional else { return nil }
        switch field.kind {
        case .bool: return false
        case .choice(let all): return all.first.map { .string($0.name) }
        case .colour: return .number(Double(0xFFFFFF))
        case .integer(let range):
            guard case .slider = Control(field) else { return nil }
            return .number(Double(range.contains(0) ? 0 : range.lowerBound))
        case .text, .other: return nil
        }
    }

    /// What is sent: what the person set, and what stands in the fields that
    /// must be there. An optional one that was not touched is left to the board.
    static func arguments(_ command: CatalogCommand, touched: [String: JSONValue], values: JSONObject) -> JSONObject {
        JSONObject(command.fields.compactMap { field -> (String, JSONValue)? in
            if let value = touched[field.name] { return (field.name, value) }
            guard !field.isOptional else { return nil }
            return standing(field, now: values[field.name]).map { (field.name, $0) }
        })
    }

    /// The fields that must be filled before it can be sent, in words.
    static func missing(_ command: CatalogCommand, touched: [String: JSONValue], values: JSONObject, capability: String) -> [String] {
        command.fields.filter { !$0.isOptional && touched[$0.name] == nil && standing($0, now: values[$0.name]) == nil }
            .map { InstrumentWords.member(capability, $0.name, unit: $0.unit).words }
    }
}

extension CommandAnswer {
    /// `Done`, or why not: the hub's sentence, or this app's for what never reached it.
    var words: String {
        if ok { return "Done" }
        switch status {
        case "away": return "No link to the hub"
        case "lost": return "The link ended before the answer: it may have been done"
        case "timeout": return "The board did not answer: it may have been done"
        default: return message ?? status.replacingOccurrences(of: "_", with: " ")
        }
    }
}

/// What HUB says of the boards: whether the hub lets this app see them, and
/// what the app is among them.
struct RightsReading: Equatable, Sendable {
    /// `Shown in BOARDS`, `Not allowed`.
    let boards: String
    /// `pocket`, `Not allowed`, or how it stands.
    let device: String
    /// How the rights are given, or why the hub did not take the app in.
    let note: String?

    /// `nil` where there is nothing to say: no hub was asked yet, or this launch has no boards.
    @MainActor
    static func read(_ fleet: FleetModel) -> RightsReading? {
        guard fleet.source == .live, let standing = fleet.standing else { return nil }
        return read(standing, isDevice: fleet.isDevice, problem: fleet.nodeProblem)
    }

    static func read(_ standing: FleetModel.Standing, isDevice: Bool, problem: String?) -> RightsReading {
        let lacks = !standing.mayBoards || !standing.mayBeDevice
        // One option a scope: an `fr` from before 2026-12-22 refuses a list with commas.
        let scopes = FleetModel.Standing.wanted.map { "--scopes \($0)" }.joined(separator: " ")
        return RightsReading(
            boards: standing.mayBoards ? "Allowed" : "Not allowed",
            device: standing.mayBeDevice ? [standing.alias, isDevice ? nil : "not linked"].compactMap { $0 }.joined(separator: ", ") : "Not allowed",
            note: lacks
                ? "This app was paired before it could show boards. Pair anew, or on the hub's machine run  fr records client set \(standing.client) \(scopes) , then press Sync now."
                : problem)
    }
}
