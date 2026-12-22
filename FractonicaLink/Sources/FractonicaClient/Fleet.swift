import Foundation
import FractonicaRecords

/// The boards of a hub as an app sees them (spec 13 §13.9): who is there, what each has, and
/// what each of its values is now. A value of this type is a picture of one moment; a
/// ``FleetLink`` hands a new one out whenever something changes.
public struct Fleet: Sendable {
    /// The boards by their id.
    public private(set) var boards: [String: Board] = [:]
    /// What their instruments can do.
    public internal(set) var catalog: Catalog?
    /// The commands this app may send, by capability. `nil` on a hub that does not say:
    /// then a command that turns out closed is remembered in ``closed``.
    public private(set) var open: [String: Set<String>]?
    /// Commands a hub refused as closed, `fr.node.reboot`.
    private(set) var closed: Set<String> = []

    public init(boards: [Board] = [], catalog: Catalog? = nil, open: [String: Set<String>]? = nil) {
        self.boards = Dictionary(boards.map { ($0.id, $0) }, uniquingKeysWith: { _, last in last })
        self.catalog = catalog
        self.open = open
    }

    /// The boards as a list shows them: those that are there first, each half by name.
    public var list: [Board] {
        boards.values.sorted { a, b in
            a.isHere != b.isHere ? a.isHere : (a.alias, a.id) < (b.alias, b.id)
        }
    }

    /// Whether this app may send the command to a capability.
    public func may(_ command: String, _ capability: String) -> Bool {
        !closed.contains("\(capability).\(command)") && (open.map { $0[capability]?.contains(command) ?? false } ?? true)
    }

    /// The values an instrument has and the commands this app may give it.
    public func members(of instrument: Instrument) -> (properties: [CatalogField], commands: [CatalogCommand]) {
        guard let capability = catalog?.capabilities[instrument.capability] else { return ([], []) }
        var members = capability.narrowed(to: instrument.traits)
        members.commands.removeAll { !may($0.name, instrument.capability) }
        return members
    }

    // MARK: What the hub tells

    /// Takes one of the hub's frames. Answers whether the picture changed.
    mutating func take(_ frame: JSONValue, now: Double) -> Bool {
        switch frame["t"]?.string {
        case "welcome":
            let seen = boards
            boards = [:]
            for json in frame["devices"]?.array ?? [] {
                guard var board = Board(json: json) else { continue }
                // The welcome does not say when a board that is away was last there; what was known stays.
                board.lastSeen = seen[board.id]?.lastSeen
                board.kind = seen[board.id]?.kind
                boards[board.id] = board
            }
            open = frame["may"]?["commands"]?.object.map { commands in
                Dictionary(commands.members.map { ($0.key, Set(($0.value.array ?? []).compactMap(\.string))) }, uniquingKeysWith: { _, last in last })
            }
            closed = []
            return true
        case "device.added":
            guard let json = frame["device"], var board = Board(json: json) else { return false }
            board.lastSeen = boards[board.id]?.lastSeen
            board.kind = boards[board.id]?.kind
            boards[board.id] = board
            return true
        case "device.removed":
            return frame["dev"]?.string.flatMap { boards.removeValue(forKey: $0) } != nil
        case "registry.drift":
            guard let id = frame["dev"]?.string, let alias = frame["alias"]?.string, boards[id] != nil, boards[id]?.alias != alias else { return false }
            boards[id]?.alias = alias
            return true
        case "presence":
            guard let id = frame["dev"]?.string, let board = boards[id] else { return false }
            let presence = Board.Presence(frame["state"]?.string)
            if board.isHere || presence.isHere { boards[id]?.lastSeen = now }
            boards[id]?.presence = presence
            boards[id]?.reason = frame["reason"]?.string
            boards[id]?.hub = frame["hub"]?.string
            return true
        case "state":
            guard let id = frame["dev"]?.string, boards[id] != nil, let instrument = frame["inst"]?.string,
                  let property = frame["prop"]?.string, let value = frame["value"] else { return false }
            guard boards[id]?.values[instrument]?[property] != value else { return false }
            boards[id]?.values[instrument, default: [:]][property] = value
            return true
        default:
            return false
        }
    }

    /// What `device_list` adds to the picture: when each board was last there, and what it is.
    mutating func take(list: JSONValue) {
        for row in list["devices"]?.array ?? [] {
            guard let id = row["device_id"]?.string, var board = boards[id] else { continue }
            if let seen = row["last_seen"]?.string.flatMap(Fleet.seconds(iso:)) { board.lastSeen = max(seen, board.lastSeen ?? seen) }
            board.kind = row["board"]?.string ?? row["chip"]?.string
            boards[id] = board
        }
    }

    /// Sets one value by hand, as a board telling it would, or forgets it (`nil`): for made-up boards.
    public mutating func tell(_ board: String, _ instrument: String, _ property: String, _ value: JSONValue?) {
        boards[board]?.values[instrument, default: [:]][property] = value
    }

    mutating func close(_ command: String, _ capability: String) {
        closed.insert("\(capability).\(command)")
    }

    /// Unix seconds of the hub's way of writing a moment, `2026-12-21T23:18:18.254Z`.
    static func seconds(iso text: String) -> Double? {
        let format = ISO8601DateFormatter()
        format.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return format.date(from: text)?.timeIntervalSince1970
    }
}

/// One board (or an app that is a device) of the fleet.
public struct Board: Sendable, Identifiable, Hashable {
    public enum Presence: String, Sendable {
        /// It is there.
        case online
        /// It has been silent a little too long.
        case suspect
        /// It went away.
        case offline
        /// Not seen since the hub knows it.
        case unknown

        init(_ text: String?) { self = text.flatMap(Presence.init(rawValue:)) ?? .unknown }
        var isHere: Bool { self == .online || self == .suspect }
    }

    /// 12 hex digits.
    public let id: String
    /// The name its owner gave it.
    public internal(set) var alias: String
    public internal(set) var presence: Presence
    /// Why it went away: `sleep`, `shutdown`, …
    public internal(set) var reason: String?
    /// What it was built as: `c6-pad`.
    public let profile: String?
    /// The hardware, or its chip.
    public internal(set) var kind: String?
    /// What it has, in the order of its own list.
    public let instruments: [Instrument]
    /// Its values, by instrument, as it last reported them.
    public internal(set) var values: [String: JSONObject]
    /// When it was last there, in Unix seconds.
    public internal(set) var lastSeen: Double?
    /// Another hub of the network that holds it.
    public internal(set) var hub: String?

    public init(
        id: String, alias: String, presence: Presence = .online, profile: String? = nil, kind: String? = nil,
        instruments: [Instrument] = [], values: [String: JSONObject] = [:], lastSeen: Double? = nil
    ) {
        self.id = id
        self.alias = alias
        self.presence = presence
        self.profile = profile
        self.kind = kind
        self.instruments = instruments
        self.values = values
        self.lastSeen = lastSeen
    }

    init?(json: JSONValue) {
        guard let id = json["id"]?.string else { return nil }
        self.init(
            id: id, alias: json["alias"]?.string ?? id, presence: Presence(json["presence"]?.string), profile: json["profile"]?.string,
            instruments: (json["caps"]?.array ?? []).compactMap(Instrument.init(json:)).sorted { $0.port < $1.port },
            values: Dictionary((json["props"]?.object?.members ?? []).map { ($0.key, $0.value.object ?? [:]) }, uniquingKeysWith: { _, last in last }))
        hub = json["hub"]?.string
    }

    /// Whether it can be talked to.
    public var isHere: Bool { presence.isHere }

    public func instrument(_ name: String) -> Instrument? { instruments.first { $0.name == name } }
}

/// One thing a board has: a light, a button, a motor.
public struct Instrument: Sendable, Hashable, Identifiable {
    /// Its name on the board: `status`.
    public let name: String
    /// What it is: `fr.led`.
    public let capability: String
    public let port: Int
    /// What sort of its kind it is; `nil` when the hub does not know the board's program.
    public let traits: JSONObject?

    public var id: String { name }

    public init(name: String, capability: String, port: Int, traits: JSONObject? = nil) {
        self.name = name
        self.capability = capability
        self.port = port
        self.traits = traits
    }

    init?(json: JSONValue) {
        guard let name = json["name"]?.string, let capability = json["cap"]?.string else { return nil }
        self.init(name: name, capability: capability, port: Int(json["port"]?.integer ?? 0), traits: json["traits"]?.object)
    }
}

/// What came of a command.
public struct CommandAnswer: Sendable, Hashable {
    public let ok: Bool
    /// The hub's word for it: `ok`, `busy`, `invalid_args`, `offline`, `timeout`, `forbidden`, …
    /// `away` when this app had no link to send it over, `lost` when the link ended before the answer.
    public let status: String
    /// The hub's or the board's own sentence, when it said no.
    public let message: String?
    /// What the board answered with.
    public let fields: JSONObject

    public init(ok: Bool, status: String, message: String? = nil, fields: JSONObject = [:]) {
        self.ok = ok
        self.status = status
        self.message = message
        self.fields = fields
    }
}
