import FractonicaRecords

/// What boards can have and do: the hub's catalog of capabilities (spec 07). An app draws a
/// board's values and controls from it, so a new capability needs no new app.
///
/// It is read from what the hub sends (``FleetLink``). A part this version does not understand
/// is left out or kept as ``CatalogField/Kind/other(_:)``, never fatal.
public struct Catalog: Sendable, Hashable {
    public let hash: Int64
    public let capabilities: [String: Capability]

    public init(hash: Int64, json: JSONValue) {
        self.hash = hash
        let all = (json["capabilities"]?.array ?? []).compactMap(Capability.init(json:))
        capabilities = Dictionary(all.map { ($0.name, $0) }, uniquingKeysWith: { first, _ in first })
    }
}

/// One capability: `fr.led`, its values, and its commands.
public struct Capability: Sendable, Hashable {
    public let name: String
    public let summary: String
    public let properties: [CatalogField]
    public let commands: [CatalogCommand]

    init?(json: JSONValue) {
        guard let name = json["name"]?.string else { return nil }
        self.name = name
        summary = json["summary"]?.string ?? ""
        let types = json["types"]?.object ?? [:]
        properties = (json["properties"]?.array ?? []).compactMap { CatalogField(json: $0, types: types) }
        commands = (json["commands"]?.array ?? []).compactMap { CatalogCommand(json: $0, types: types) }
    }

    public func property(_ name: String) -> CatalogField? { properties.first { $0.name == name } }
    public func command(_ name: String) -> CatalogCommand? { commands.first { $0.name == name } }
}

/// A command of a capability and what it takes.
public struct CatalogCommand: Sendable, Hashable {
    public let name: String
    public let doc: String
    public var fields: [CatalogField]
    /// Only a debug build of a board takes it.
    public let isTest: Bool

    init?(json: JSONValue, types: JSONObject) {
        guard let name = json["name"]?.string else { return nil }
        self.name = name
        doc = json["doc"]?.string ?? ""
        fields = (json["fields"]?.array ?? []).compactMap { CatalogField(json: $0, types: types) }
        isTest = json["visibility"]?.string == "test"
    }
}

/// A value: a property a board reports, or one thing a command takes.
public struct CatalogField: Sendable, Hashable {
    public enum Kind: Sendable, Hashable {
        case bool
        /// A whole number within its range.
        case integer(ClosedRange<Int64>)
        /// A colour, `0xRRGGBB`.
        case colour
        /// One of these words, in the catalog's order. The word is what is sent.
        case choice([Choice])
        case text(longest: Int?)
        /// Bytes, lists and layouts: nothing to draw a simple control for. The catalog's own name.
        case other(String)
    }

    public struct Choice: Sendable, Hashable {
        public let name: String
        /// Its number: a board may report it so.
        public let number: Int64
    }

    /// The trait an instrument must have for the value to be there.
    struct Requirement: Sendable, Hashable {
        let trait: String
        let equals: JSONValue?
    }

    public let name: String
    public let kind: Kind
    /// Whether the catalog narrows the number itself, beyond what its type can hold.
    public let hasRange: Bool
    /// `ms`, `Hz`, `%`, `mV`, … as the catalog writes it.
    public let unit: String?
    public let doc: String
    public let isOptional: Bool
    public let standard: JSONValue?
    let requirement: Requirement?

    static let integers: [String: ClosedRange<Int64>] = [
        "u8": 0...255, "i8": -128...127, "u16": 0...65535, "i16": -32768...32767, "u32": 0...4_294_967_295,
        "i32": -2_147_483_648...2_147_483_647, "u64": 0...9_007_199_254_740_991,
    ]

    init?(json: JSONValue, types: JSONObject) {
        guard let name = json["name"]?.string, let type = json["type"]?.string else { return nil }
        self.name = name
        unit = json["unit"]?.string
        doc = json["doc"]?.string ?? ""
        isOptional = json["optional"]?.bool ?? false
        standard = json["default"]
        let range = (json["range"]?.array ?? []).compactMap(\.integer)
        let given = range.count == 2 && range[0] <= range[1] ? range[0]...range[1] : nil
        hasRange = given != nil
        if let words = types[type]?.object {
            let all = words.members.compactMap { member in member.value.integer.map { Choice(name: member.key, number: $0) } }
            kind = .choice(all.sorted { $0.number < $1.number })
        } else if type == "bool" {
            kind = .bool
        } else if type == "rgb" {
            kind = .colour
        } else if type == "string" {
            kind = .text(longest: json["max"]?.integer.map(Int.init))
        } else if type != "u64", let whole = CatalogField.integers[type] {
            // A u64 travels as text and is nothing a person sets with a finger.
            kind = .integer(given ?? whole)
        } else {
            kind = .other(type)
        }
        requirement = json["requires"]?["trait"]?.string.map { Requirement(trait: $0, equals: json["requires"]?["eq"]) }
    }

    /// The name of the choice a board reported, by name or by number.
    public func choice(_ value: JSONValue?) -> String? {
        guard case .choice(let all) = kind, let value else { return nil }
        return all.first { $0.name == value.string || (value.integer != nil && $0.number == value.integer) }?.name
    }

    func isThere(with traits: JSONObject?) -> Bool {
        // Traits not known (firmware the hub did not build): everything is shown.
        guard let requirement, let traits else { return true }
        let has = traits[requirement.trait]
        if let equals = requirement.equals { return has == equals }
        return has != nil && has != .bool(false) && has != .null
    }
}

extension Capability {
    /// The capability as one instrument has it: without the values its traits rule out (the
    /// colour of a light that has none), nor the optional fields that would set them, nor the
    /// commands of a debug build.
    public func narrowed(to traits: JSONObject?) -> (properties: [CatalogField], commands: [CatalogCommand]) {
        let shown = properties.filter { $0.isThere(with: traits) }
        let hidden = Set(properties.map(\.name)).subtracting(shown.map(\.name))
        let taken = commands.filter { !$0.isTest }.map { command in
            var command = command
            command.fields.removeAll { $0.isOptional && hidden.contains($0.name) }
            return command
        }
        return (shown, taken)
    }
}

/// The command that sets a property, so that the property's own row can be its control: `set`
/// or `set_<name>` with a field of that name, or `set_<name>` with one field of that kind.
public struct PropertySetter: Sendable, Hashable {
    public let property: String
    public let command: String
    public let field: String
    /// What else the command must have, taken from the board's own values.
    public let fill: [String]

    public init?(for property: CatalogField, among commands: [CatalogCommand], of properties: [CatalogField]) {
        for command in commands {
            let named = command.name == "set" || command.name == "set_\(property.name)"
            guard named, let field = command.fields.first(where: { $0.name == property.name && $0.kind.isAlike(property.kind) })
                ?? (command.name == "set_\(property.name)" && command.fields.count == 1 && command.fields[0].kind.isAlike(property.kind) ? command.fields[0] : nil)
            else { continue }
            let others = command.fields.filter { $0.name != field.name && !$0.isOptional }
            guard others.allSatisfy({ other in properties.contains { $0.name == other.name && $0.kind.isAlike(other.kind) } }) else { continue }
            self.property = property.name
            self.command = command.name
            self.field = field.name
            fill = others.map(\.name)
            return
        }
        return nil
    }

    /// What to send to set the property to `value`; `nil` while the board has not told what else is needed.
    public func arguments(_ value: JSONValue, values: JSONObject) -> JSONObject? {
        var arguments = JSONObject([(field, value)])
        for name in fill {
            guard let known = values[name] else { return nil }
            arguments[name] = known
        }
        return arguments
    }
}

extension CatalogField.Kind {
    /// The same kind of value, whatever its range.
    func isAlike(_ other: CatalogField.Kind) -> Bool {
        switch (self, other) {
        case (.bool, .bool), (.integer, .integer), (.colour, .colour), (.text, .text): return true
        case (.choice(let a), .choice(let b)): return a == b
        default: return false
        }
    }
}
