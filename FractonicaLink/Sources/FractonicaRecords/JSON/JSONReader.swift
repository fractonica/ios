import Foundation

/// Why a text is not JSON.
public struct JSONError: Error, Sendable, CustomStringConvertible {
    public let message: String
    /// The byte the reader stopped at.
    public let offset: Int
    public var description: String { "not JSON at byte \(offset): \(message)" }
}

extension JSONValue {
    /// Reads a JSON text (RFC 8259) as `JSON.parse` does: a number becomes the nearest double,
    /// a key given twice keeps its last value. One difference: a `\u` escape of half a
    /// surrogate pair, which a Swift string cannot hold, becomes U+FFFD.
    public init(parsing data: Data) throws {
        self = try data.withUnsafeBytes { raw in
            var reader = JSONReader(bytes: raw.bindMemory(to: UInt8.self))
            return try reader.document()
        }
    }

    public init(parsing text: String) throws {
        try self.init(parsing: Data(text.utf8))
    }
}

private struct JSONReader {
    let bytes: UnsafeBufferPointer<UInt8>
    var index = 0
    /// Arrays and objects inside one another, at most: a text nested deeper is refused
    /// rather than read on the stack.
    static let maxDepth = 256

    init(bytes: UnsafeBufferPointer<UInt8>) { self.bytes = bytes }

    mutating func document() throws -> JSONValue {
        skipSpace()
        let value = try value(depth: 0)
        skipSpace()
        guard index == bytes.count else { throw fail("text after the value") }
        return value
    }

    private func fail(_ message: String) -> JSONError { JSONError(message: message, offset: index) }

    private var peek: UInt8? { index < bytes.count ? bytes[index] : nil }

    private mutating func skipSpace() {
        while let byte = peek, byte == 0x20 || byte == 0x0A || byte == 0x0D || byte == 0x09 { index += 1 }
    }

    private mutating func value(depth: Int) throws -> JSONValue {
        guard let byte = peek else { throw fail("the text ends where a value should be") }
        switch byte {
        case UInt8(ascii: "{"): return .object(try object(depth: depth))
        case UInt8(ascii: "["): return .array(try array(depth: depth))
        case UInt8(ascii: "\""): return .string(try string())
        case UInt8(ascii: "t"): try word("true"); return .bool(true)
        case UInt8(ascii: "f"): try word("false"); return .bool(false)
        case UInt8(ascii: "n"): try word("null"); return .null
        case UInt8(ascii: "-"), UInt8(ascii: "0") ... UInt8(ascii: "9"): return .number(try number())
        default: throw fail("a value cannot start here")
        }
    }

    private mutating func word(_ word: StaticString) throws {
        let count = word.utf8CodeUnitCount
        guard index + count <= bytes.count,
              (0 ..< count).allSatisfy({ bytes[index + $0] == word.utf8Start[$0] })
        else { throw fail("an unknown word") }
        index += count
    }

    private mutating func object(depth: Int) throws -> JSONObject {
        guard depth < JSONReader.maxDepth else { throw fail("nested too deep") }
        index += 1
        var object = JSONObject()
        skipSpace()
        if peek == UInt8(ascii: "}") { index += 1; return object }
        while true {
            skipSpace()
            guard peek == UInt8(ascii: "\"") else { throw fail("a key must be a string") }
            let key = try string()
            skipSpace()
            guard peek == UInt8(ascii: ":") else { throw fail("a colon must follow a key") }
            index += 1
            skipSpace()
            object[key] = try value(depth: depth + 1)
            skipSpace()
            switch peek {
            case UInt8(ascii: ","): index += 1
            case UInt8(ascii: "}"): index += 1; return object
            default: throw fail("a comma or the object's end must follow a member")
            }
        }
    }

    private mutating func array(depth: Int) throws -> [JSONValue] {
        guard depth < JSONReader.maxDepth else { throw fail("nested too deep") }
        index += 1
        var items: [JSONValue] = []
        skipSpace()
        if peek == UInt8(ascii: "]") { index += 1; return items }
        while true {
            skipSpace()
            items.append(try value(depth: depth + 1))
            skipSpace()
            switch peek {
            case UInt8(ascii: ","): index += 1
            case UInt8(ascii: "]"): index += 1; return items
            default: throw fail("a comma or the array's end must follow an element")
            }
        }
    }

    private mutating func number() throws -> Double {
        let start = index
        if peek == UInt8(ascii: "-") { index += 1 }
        guard let first = peek, isDigit(first) else { throw fail("a number needs a digit") }
        index += 1
        if first != UInt8(ascii: "0") {
            while let byte = peek, isDigit(byte) { index += 1 }
        }
        if peek == UInt8(ascii: ".") {
            index += 1
            guard let byte = peek, isDigit(byte) else { throw fail("a digit must follow the point") }
            while let byte = peek, isDigit(byte) { index += 1 }
        }
        if peek == UInt8(ascii: "e") || peek == UInt8(ascii: "E") {
            index += 1
            if peek == UInt8(ascii: "+") || peek == UInt8(ascii: "-") { index += 1 }
            guard let byte = peek, isDigit(byte) else { throw fail("a digit must follow the exponent") }
            while let byte = peek, isDigit(byte) { index += 1 }
        }
        let text = String(decoding: UnsafeBufferPointer(rebasing: bytes[start ..< index]), as: UTF8.self)
        guard let value = Double(text) else { throw fail("a number that cannot be read") }
        return value
    }

    private func isDigit(_ byte: UInt8) -> Bool { byte >= UInt8(ascii: "0") && byte <= UInt8(ascii: "9") }

    private mutating func string() throws -> String {
        index += 1
        var units: [UInt8] = []
        var runStart = index
        while true {
            guard let byte = peek else { throw fail("the text ends inside a string") }
            switch byte {
            case UInt8(ascii: "\""):
                units.append(contentsOf: bytes[runStart ..< index])
                index += 1
                return String(decoding: units, as: UTF8.self)
            case UInt8(ascii: "\\"):
                units.append(contentsOf: bytes[runStart ..< index])
                index += 1
                try escape(into: &units)
                runStart = index
            case 0 ..< 0x20:
                throw fail("a control character inside a string")
            default:
                index += 1
            }
        }
    }

    private mutating func escape(into units: inout [UInt8]) throws {
        guard let byte = peek else { throw fail("the text ends inside an escape") }
        index += 1
        switch byte {
        case UInt8(ascii: "\""): units.append(0x22)
        case UInt8(ascii: "\\"): units.append(0x5C)
        case UInt8(ascii: "/"): units.append(0x2F)
        case UInt8(ascii: "b"): units.append(0x08)
        case UInt8(ascii: "f"): units.append(0x0C)
        case UInt8(ascii: "n"): units.append(0x0A)
        case UInt8(ascii: "r"): units.append(0x0D)
        case UInt8(ascii: "t"): units.append(0x09)
        case UInt8(ascii: "u"):
            var scalar = UInt32(try hex4())
            if (0xD800 ..< 0xDC00).contains(scalar) {
                // The high half of a pair: the low half must follow as its own escape.
                let mark = index
                if peek == UInt8(ascii: "\\"), index + 1 < bytes.count, bytes[index + 1] == UInt8(ascii: "u") {
                    index += 2
                    let low = UInt32(try hex4())
                    if (0xDC00 ..< 0xE000).contains(low) {
                        scalar = 0x10000 + ((scalar - 0xD800) << 10) + (low - 0xDC00)
                    } else {
                        index = mark
                        scalar = 0xFFFD
                    }
                } else {
                    scalar = 0xFFFD
                }
            } else if (0xDC00 ..< 0xE000).contains(scalar) {
                scalar = 0xFFFD
            }
            let character = Unicode.Scalar(scalar) ?? "\u{FFFD}"
            units.append(contentsOf: Array(String(character).utf8))
        default:
            throw fail("an unknown escape")
        }
    }

    private mutating func hex4() throws -> UInt16 {
        guard index + 4 <= bytes.count else { throw fail("the text ends inside an escape") }
        var value: UInt16 = 0
        for _ in 0 ..< 4 {
            let byte = bytes[index]
            let digit: UInt8
            switch byte {
            case UInt8(ascii: "0") ... UInt8(ascii: "9"): digit = byte - UInt8(ascii: "0")
            case UInt8(ascii: "a") ... UInt8(ascii: "f"): digit = byte - UInt8(ascii: "a") + 10
            case UInt8(ascii: "A") ... UInt8(ascii: "F"): digit = byte - UInt8(ascii: "A") + 10
            default: throw fail("an escape needs four hex digits")
            }
            value = value << 4 | UInt16(digit)
            index += 1
        }
        return value
    }
}
