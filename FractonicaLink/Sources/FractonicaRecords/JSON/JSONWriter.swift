import Foundation

extension JSONValue {
    /// The value as JSON text in the one form this package writes, the **canonical** form of
    /// spec 12 §12.4: no whitespace, object keys in UTF-16 order at every depth, strings and
    /// numbers as ECMAScript's `JSON.stringify` writes them (`1`, not `1.0`; a number that is
    /// not finite as `null`). It is what a hub hashes, so the bytes matter.
    public var text: String {
        var out = ""
        write(into: &out)
        return out
    }

    /// ``text`` as UTF-8, for a request body or a file.
    public var data: Data { Data(text.utf8) }

    func write(into out: inout String) {
        switch self {
        case .null: out += "null"
        case .bool(let value): out += value ? "true" : "false"
        case .number(let value): out += JSONValue.ecmaScriptText(of: value)
        case .string(let value): JSONValue.quote(value, into: &out)
        case .array(let items):
            out += "["
            for (index, item) in items.enumerated() {
                if index > 0 { out += "," }
                item.write(into: &out)
            }
            out += "]"
        case .object(let object):
            out += "{"
            for (index, member) in object.members.enumerated() {
                if index > 0 { out += "," }
                JSONValue.quote(member.key, into: &out)
                out += ":"
                member.value.write(into: &out)
            }
            out += "}"
        }
    }

    /// A string as `JSON.stringify` quotes it: `"` and `\` escaped, the control characters
    /// under U+0020 as `\b \t \n \f \r` or `\u00xx`, everything else as it is.
    static func quote(_ text: String, into out: inout String) {
        out += "\""
        for scalar in text.unicodeScalars {
            switch scalar.value {
            case 0x22: out += "\\\""
            case 0x5C: out += "\\\\"
            case 0x08: out += "\\b"
            case 0x09: out += "\\t"
            case 0x0A: out += "\\n"
            case 0x0C: out += "\\f"
            case 0x0D: out += "\\r"
            case 0 ..< 0x20:
                let hex = String(scalar.value, radix: 16)
                out += "\\u" + String(repeating: "0", count: 4 - hex.count) + hex
            default: out.unicodeScalars.append(scalar)
            }
        }
        out += "\""
    }

    /// A number as ECMAScript writes it (ECMA-262, Number::toString in base 10, and
    /// `JSON.stringify` for what is not finite): the shortest digits that read back as the
    /// same double, as a plain decimal from 1e-6 up to 1e21 and with an exponent outside
    /// (`1e+21`, `1.5e-7`), and `0` for both zeros.
    public static func ecmaScriptText(of value: Double) -> String {
        guard value.isFinite else { return "null" }
        if value == 0 { return "0" }
        let (digits, point) = shortestDigits(of: abs(value))
        let count = digits.count
        var out = value < 0 ? "-" : ""
        if count <= point, point <= 21 {
            out += digits + String(repeating: "0", count: point - count)
        } else if 0 < point, point <= 21 {
            out += digits.prefix(point) + "." + digits.dropFirst(point)
        } else if -6 < point, point <= 0 {
            out += "0." + String(repeating: "0", count: -point) + digits
        } else {
            let exponent = point - 1
            out += digits.prefix(1)
            if count > 1 { out += "." + digits.dropFirst() }
            out += (exponent < 0 ? "e-" : "e+") + String(abs(exponent))
        }
        return out
    }

    /// The shortest decimal digits that name `value` (positive, finite), and where the point
    /// stands: the value is `0.<digits> × 10^point`. The digits are the ones Swift's own
    /// description of a double prints (the shortest that read back, the closest when several
    /// do), read out of whichever form it chose.
    private static func shortestDigits(of value: Double) -> (digits: String, point: Int) {
        let description = "\(value)"
        var mantissa = Substring(description)
        var exponent = 0
        if let mark = description.firstIndex(where: { $0 == "e" || $0 == "E" }) {
            mantissa = description[..<mark]
            exponent = Int(description[description.index(after: mark)...]) ?? 0
        }
        var whole = mantissa
        var fraction = Substring()
        if let dot = mantissa.firstIndex(of: ".") {
            whole = mantissa[..<dot]
            fraction = mantissa[mantissa.index(after: dot)...]
        }
        var digits = String(whole) + String(fraction)
        var point = whole.count + exponent
        // No zeros at either end: `0.001` is the digit 1 with the point two places left of it.
        let leading = digits.prefix { $0 == "0" }.count
        digits.removeFirst(leading)
        point -= leading
        while digits.last == "0" { digits.removeLast() }
        return (digits, point)
    }
}
