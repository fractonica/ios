import Foundation
import XCTest
@testable import FractonicaRecords

/// The package's own JSON: read as `JSON.parse` reads, written as the canonical form of spec
/// 12 §12.4 wants (`JSON.stringify`'s strings and numbers, keys in UTF-16 order).
final class JSONTests: XCTestCase {
    func testReadsEveryKindOfValue() throws {
        let value = try JSONValue(parsing: #" { "a" : [1, 2.5, -0, 1e3, true, false, null], "b": {"c": "d"}, "e": "" } "#)
        XCTAssertEqual(value["a"]?.array?.count, 7)
        XCTAssertEqual(value["a"]?[1]?.number, 2.5)
        XCTAssertEqual(value["a"]?[3]?.number, 1000)
        XCTAssertEqual(value["a"]?[4]?.bool, true)
        XCTAssertEqual(value["a"]?[6]?.isNull, true)
        XCTAssertEqual(value["b"]?["c"]?.string, "d")
        XCTAssertEqual(value["e"]?.string, "")
        XCTAssertEqual(value.text, #"{"a":[1,2.5,0,1000,true,false,null],"b":{"c":"d"},"e":""}"#)
    }

    func testStringsAndEscapes() throws {
        let value = try JSONValue(parsing: #"["\"\\\/\b\f\n\r\t", "\u00e9\u0416", "\ud83c\udf19", "🌙 as it is", "\ud83c", "\udf19x"]"#)
        XCTAssertEqual(value[0]?.string, "\"\\/\u{8}\u{C}\n\r\t")
        XCTAssertEqual(value[1]?.string, "éЖ")
        XCTAssertEqual(value[2]?.string, "🌙")
        XCTAssertEqual(value[3]?.string, "🌙 as it is")
        // Half a pair cannot be held: it becomes U+FFFD.
        XCTAssertEqual(value[4]?.string, "\u{FFFD}")
        XCTAssertEqual(value[5]?.string, "\u{FFFD}x")
        // Written back as JSON.stringify writes: the slash and non-ASCII as they are.
        XCTAssertEqual(JSONValue.string("\"\\/\u{8}\u{C}\n\r\t\u{1}\u{1F}\u{7F}é🌙\u{2028}").text,
                       "\"\\\"\\\\/\\b\\f\\n\\r\\t\\u0001\\u001f\u{7F}é🌙\u{2028}\"")
    }

    func testRefusesWhatIsNotJSON() {
        for text in ["", "{", "[1,]", "{\"a\":1,}", "{a:1}", "01", "1.", ".5", "1e", "+1", "nul", "\"a", "\"\\x\"", "[1] 2",
                     "\"tab\there\"", "NaN", "Infinity", "'a'", "{\"a\" 1}"] {
            XCTAssertThrowsError(try JSONValue(parsing: text), text)
        }
        let deep = String(repeating: "[", count: 300) + String(repeating: "]", count: 300)
        XCTAssertThrowsError(try JSONValue(parsing: deep))
        XCTAssertNoThrow(try JSONValue(parsing: String(repeating: "[", count: 200) + String(repeating: "]", count: 200)))
    }

    func testObjectKeysAreToldApartAndOrderedByCodeUnits() throws {
        // U+00E9 and e + U+0301 are one key to a Swift dictionary and two to JavaScript.
        let value = try JSONValue(parsing: "{\"\u{E9}\":1,\"e\u{301}\":2,\"Z\":3,\"a\":4,\"\u{1F319}\":5,\"\u{FF5E}\":6}")
        let object = try XCTUnwrap(value.object)
        XCTAssertEqual(object.count, 6)
        XCTAssertEqual(object["\u{E9}"]?.number, 1)
        XCTAssertEqual(object["e\u{301}"]?.number, 2)
        // UTF-16 order: Z, a, e+accent, é, then the moon's surrogates (D83C…) before U+FF5E.
        XCTAssertEqual(object.keys.map { Array($0.utf16) }, [[0x5A], [0x61], [0x65, 0x301], [0xE9], [0xD83C, 0xDF19], [0xFF5E]])
        // A key given twice keeps its last value.
        XCTAssertEqual(try JSONValue(parsing: #"{"a":1,"b":2,"a":3}"#).text, #"{"a":3,"b":2}"#)
        // Equality is JavaScript's too.
        XCTAssertNotEqual(JSONValue.string("\u{E9}"), JSONValue.string("e\u{301}"))
        XCTAssertEqual(JSONValue.number(0), JSONValue.number(-0.0))
        XCTAssertEqual(JSONValue.number(0).hashValue, JSONValue.number(-0.0).hashValue)
    }

    func testObjectMembersCanBeSetAndRemoved() {
        var object: JSONObject = ["b": 2, "a": 1]
        object["c"] = "three"
        object["a"] = nil
        object["b"] = .bool(true)
        XCTAssertEqual(JSONValue.object(object).text, #"{"b":true,"c":"three"}"#)
        XCTAssertNil(object["a"])
        XCTAssertFalse(object.isEmpty)
    }

    /// The numbers ECMA-262 itself gives as examples of each form, and the edges between them.
    func testNumbersAsECMAScriptWritesThem() {
        let cases: [(Double, String)] = [
            (0, "0"), (-0.0, "0"), (1, "1"), (-1, "-1"), (1.5, "1.5"), (0.1, "0.1"), (100, "100"), (1e21, "1e+21"),
            (1e20, "100000000000000000000"), (1.2345678901234568e20, "123456789012345680000"), (1.2e21, "1.2e+21"),
            (1e-6, "0.000001"), (1e-7, "1e-7"), (1.5e-7, "1.5e-7"), (0.000123, "0.000123"), (123.456, "123.456"),
            (1791460800.25, "1791460800.25"), (1791460912.8, "1791460912.8"), (5e-324, "5e-324"),
            (1.7976931348623157e308, "1.7976931348623157e+308"), (9007199254740992, "9007199254740992"),
            (0.30000000000000004, "0.30000000000000004"), (1e16, "10000000000000000"), (-2.5e-10, "-2.5e-10"),
            (4.35, "4.35"), (1234567.875, "1234567.875"), (0.001, "0.001"), (1e300, "1e+300"),
        ]
        for (value, text) in cases {
            XCTAssertEqual(JSONValue.ecmaScriptText(of: value), text)
        }
        XCTAssertEqual(JSONValue.ecmaScriptText(of: .infinity), "null")
        XCTAssertEqual(JSONValue.ecmaScriptText(of: .nan), "null")
        XCTAssertEqual(JSONValue.array([.number(.infinity), .number(-.infinity)]).text, "[null,null]")
        // A number too large for a double reads as infinity, as JSON.parse reads it, and is written as null.
        XCTAssertEqual(try JSONValue(parsing: "[1e400]").text, "[null]")
    }

    /// Twenty thousand doubles of every size, written here and by Node's `JSON.stringify`:
    /// every one the same text. Skipped where Node is not installed.
    func testNumbersAgreeWithNode() throws {
        var generator = SplitMix64(seed: 0x5EED_F00D)
        var values: [Double] = []
        while values.count < 20000 {
            let value: Double
            switch values.count % 4 {
            case 0: value = Double(bitPattern: generator.next())                       // any bit pattern
            case 1: value = Double(Int64(bitPattern: generator.next()) >> 20) / 1000  // times with a fraction
            case 2: value = Double(generator.next() % 2_000_000_000) + Double(generator.next() % 1000) / 1000
            default: value = Double(Int64(bitPattern: generator.next()) >> Int64(generator.next() % 60))
            }
            if value.isFinite { values.append(value) }
        }
        let script = """
        const lines = require('fs').readFileSync(0, 'utf8').trim().split('\\n');
        const view = new DataView(new ArrayBuffer(8));
        process.stdout.write(lines.map((hex) => { view.setBigUint64(0, BigInt('0x' + hex)); return JSON.stringify(view.getFloat64(0)); }).join('\\n'));
        """
        let input = values.map { String($0.bitPattern, radix: 16) }.joined(separator: "\n")
        guard let output = try Node.run(script: script, input: input) else {
            throw XCTSkip("Node is not installed: the comparison with JSON.stringify was not run")
        }
        let theirs = output.split(separator: "\n", omittingEmptySubsequences: false)
        XCTAssertEqual(theirs.count, values.count)
        for (value, text) in zip(values, theirs) where JSONValue.ecmaScriptText(of: value) != text {
            XCTFail("\(value.bitPattern): here \(JSONValue.ecmaScriptText(of: value)), Node \(text)")
            break
        }
        // And read back: every text is the double it came from.
        for value in values.prefix(2000) {
            XCTAssertEqual(try JSONValue(parsing: JSONValue.ecmaScriptText(of: value)).number, value)
        }
    }
}

/// A small deterministic generator, so a failing case can be found again.
struct SplitMix64 {
    var state: UInt64
    init(seed: UInt64) { state = seed }
    mutating func next() -> UInt64 {
        state &+= 0x9E37_79B9_7F4A_7C15
        var z = state
        z = (z ^ (z >> 30)) &* 0xBF58_476D_1CE4_E5B9
        z = (z ^ (z >> 27)) &* 0x94D0_49BB_1331_11EB
        return z ^ (z >> 31)
    }
}

/// Runs a script in Node, for the tests that compare this package with JavaScript itself.
enum Node {
    /// The script's standard output; `nil` when there is no `node` to run.
    static func run(script: String, input: String) throws -> String? {
        let process = Process()
        process.executableURL = URL(fileURLWithPath: "/usr/bin/env")
        process.arguments = ["node", "-e", script]
        let stdin = Pipe(), stdout = Pipe()
        process.standardInput = stdin
        process.standardOutput = stdout
        process.standardError = FileHandle.nullDevice
        do { try process.run() } catch { return nil }
        // Written from another thread: a pipe holds little, and Node answers as it reads.
        let bytes = Data(input.utf8)
        let writer = Thread { stdin.fileHandleForWriting.write(bytes); try? stdin.fileHandleForWriting.close() }
        writer.start()
        let data = stdout.fileHandleForReading.readDataToEndOfFile()
        process.waitUntilExit()
        guard process.terminationStatus == 0 else { return nil }
        return String(decoding: data, as: UTF8.self)
    }
}
