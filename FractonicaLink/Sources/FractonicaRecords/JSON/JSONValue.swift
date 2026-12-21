/// Any JSON value: what a record's `data` holds, and what the hub's answers are read into.
///
/// The package reads and writes JSON itself (``JSONValue/init(parsing:)``, ``JSONValue/text``)
/// because a record's canonical form must be the hub's byte for byte (spec 12 §12.4): numbers
/// are doubles written as ECMAScript writes them, and an object's keys are told apart and
/// ordered by their UTF-16 code units, as JavaScript does. Two values are equal when a hub
/// would call them equal: strings are compared by their code units, not as Swift compares
/// strings (which takes two spellings of `é` for one).
public enum JSONValue: Sendable {
    case null
    case bool(Bool)
    /// A JSON number, as JavaScript holds it.
    case number(Double)
    case string(String)
    case array([JSONValue])
    case object(JSONObject)

    public var string: String? { if case .string(let value) = self { value } else { nil } }
    public var number: Double? { if case .number(let value) = self { value } else { nil } }
    public var bool: Bool? { if case .bool(let value) = self { value } else { nil } }
    public var array: [JSONValue]? { if case .array(let value) = self { value } else { nil } }
    public var object: JSONObject? { if case .object(let value) = self { value } else { nil } }
    public var isNull: Bool { if case .null = self { true } else { false } }

    /// A whole number that a 64-bit integer holds (JavaScript's `Number.isInteger`, within Int64).
    public var integer: Int64? {
        guard case .number(let value) = self, value.isFinite, value == value.rounded(.towardZero),
              abs(value) < 9.3e18 else { return nil }
        return Int64(value)
    }

    /// A member of an object value; `nil` for any other kind of value and for an absent key.
    public subscript(key: String) -> JSONValue? { object?[key] }

    /// An element of an array value; `nil` for any other kind of value and outside its bounds.
    public subscript(index: Int) -> JSONValue? {
        guard case .array(let items) = self, items.indices.contains(index) else { return nil }
        return items[index]
    }
}

extension JSONValue: Hashable {
    public static func == (a: JSONValue, b: JSONValue) -> Bool {
        switch (a, b) {
        case (.null, .null): return true
        case (.bool(let x), .bool(let y)): return x == y
        case (.number(let x), .number(let y)): return x == y
        case (.string(let x), .string(let y)): return x.utf16.elementsEqual(y.utf16)
        case (.array(let x), .array(let y)): return x == y
        case (.object(let x), .object(let y)): return x == y
        default: return false
        }
    }

    public func hash(into hasher: inout Hasher) {
        switch self {
        case .null: hasher.combine(0)
        case .bool(let value): hasher.combine(value)
        // 0 and -0 are equal, so they must hash alike.
        case .number(let value): hasher.combine(value == 0 ? 0 : value)
        case .string(let value): JSONObject.hash(value, into: &hasher)
        case .array(let items): hasher.combine(items)
        case .object(let object): hasher.combine(object)
        }
    }
}

// No nil literal: `nil` must always mean "no value here", never JSON's null (write `.null`).
extension JSONValue: ExpressibleByBooleanLiteral, ExpressibleByIntegerLiteral,
    ExpressibleByFloatLiteral, ExpressibleByStringLiteral, ExpressibleByArrayLiteral, ExpressibleByDictionaryLiteral {
    public init(booleanLiteral value: Bool) { self = .bool(value) }
    public init(integerLiteral value: Int) { self = .number(Double(value)) }
    public init(floatLiteral value: Double) { self = .number(value) }
    public init(stringLiteral value: String) { self = .string(value) }
    public init(arrayLiteral elements: JSONValue...) { self = .array(elements) }
    public init(dictionaryLiteral elements: (String, JSONValue)...) { self = .object(JSONObject(elements)) }
}

/// A JSON object: members with distinct keys, kept in the order of the canonical form (keys
/// by UTF-16 code units, spec 12 §12.4).
///
/// Keys are distinct as JavaScript's are: by code units. `"é"` written as one character and as
/// `e` with a combining accent are two keys here, as they are on a hub.
public struct JSONObject: Sendable {
    public struct Member: Sendable {
        public let key: String
        public var value: JSONValue
    }

    /// The members, ordered by key.
    public private(set) var members: [Member] = []

    public init() {}

    /// From key-value pairs in any order; a key given twice keeps its last value, as
    /// `JSON.parse` does.
    public init(_ pairs: some Sequence<(String, JSONValue)>) {
        for (key, value) in pairs { self[key] = value }
    }

    public var isEmpty: Bool { members.isEmpty }
    public var count: Int { members.count }
    public var keys: [String] { members.map(\.key) }

    /// Reads, sets or (with `nil`) removes a member.
    public subscript(key: String) -> JSONValue? {
        get {
            let (index, found) = position(of: key)
            guard found else { return nil }
            return members[index].value
        }
        set {
            let (index, found) = position(of: key)
            switch (newValue, found) {
            case (let value?, true): members[index].value = value
            case (let value?, false): members.insert(Member(key: key, value: value), at: index)
            case (nil, true): members.remove(at: index)
            case (nil, false): break
            }
        }
    }

    /// Where `key` is, or where it would be inserted to keep the order.
    private func position(of key: String) -> (index: Int, found: Bool) {
        var low = 0, high = members.count
        while low < high {
            let middle = (low + high) / 2
            if members[middle].key.utf16.lexicographicallyPrecedes(key.utf16) {
                low = middle + 1
            } else {
                high = middle
            }
        }
        let found = low < members.count && members[low].key.utf16.elementsEqual(key.utf16)
        return (low, found)
    }

    static func hash(_ text: String, into hasher: inout Hasher) {
        for unit in text.utf16 { hasher.combine(unit) }
        hasher.combine(UInt32.max)
    }
}

extension JSONObject: Hashable {
    public static func == (a: JSONObject, b: JSONObject) -> Bool {
        a.members.count == b.members.count && zip(a.members, b.members).allSatisfy {
            $0.key.utf16.elementsEqual($1.key.utf16) && $0.value == $1.value
        }
    }

    public func hash(into hasher: inout Hasher) {
        for member in members {
            JSONObject.hash(member.key, into: &hasher)
            hasher.combine(member.value)
        }
    }
}

extension JSONObject: ExpressibleByDictionaryLiteral {
    public init(dictionaryLiteral elements: (String, JSONValue)...) { self.init(elements) }
}
