import Foundation
import XCTest
@testable import FractonicaRecords

/// The package held to the vectors every implementation of a record shares:
/// `devices/schema/vectors/records.json` (spec 12 §12.4), written by `fr gen` from a
/// reference of its own. The hub checks itself against the same file, so a pass here means
/// this package and the hub agree on the canonical JSON of a record, its hash, and who wins.
///
/// The file is read from the `devices` checkout beside `ios`, or where `FRACTONICA_DEVICES`
/// says. Without it every test here is skipped and says so.
///
/// Texts are compared byte for byte: Swift's `==` on strings takes two spellings of `é`
/// for one, which is exactly what must not pass.
final class SharedVectorTests: XCTestCase {
    private static let schema = "fractonica/record-vectors@1"
    /// How many cases each section had when this was written. The file may grow; a section
    /// that shrank was cut by mistake.
    private static let least = ["json": 23, "numbers": 298, "records": 57, "order": 23]

    private static func file() -> URL {
        if let path = ProcessInfo.processInfo.environment["FRACTONICA_DEVICES"], !path.isEmpty {
            return URL(fileURLWithPath: path).appendingPathComponent("schema/vectors/records.json")
        }
        // …/ios/FractonicaLink/Tests/FractonicaRecordsTests/SharedVectorTests.swift → the folder that holds `ios`.
        var url = URL(fileURLWithPath: #filePath)
        for _ in 0..<5 { url.deleteLastPathComponent() }
        return url.appendingPathComponent("devices/schema/vectors/records.json")
    }

    private func section(_ name: String) throws -> [JSONValue] {
        guard let data = try? Data(contentsOf: SharedVectorTests.file()) else {
            throw XCTSkip("no devices checkout beside ios with schema/vectors/records.json (set FRACTONICA_DEVICES): the shared record vectors were not checked")
        }
        let vectors = try JSONValue(parsing: data)
        guard vectors["schema"]?.string == SharedVectorTests.schema else {
            XCTFail("the vectors are \(vectors["schema"]?.string ?? "of no schema"); this package reads \(SharedVectorTests.schema)")
            return []
        }
        let cases = vectors[name]?.array ?? []
        XCTAssertGreaterThanOrEqual(cases.count, SharedVectorTests.least[name] ?? 1, "section \(name)")
        return cases
    }

    private func assertSameBytes(_ ours: String, _ theirs: String?, _ what: String, file: StaticString = #filePath, line: UInt = #line) {
        guard let theirs else { return XCTFail("\(what): the case has no text", file: file, line: line) }
        if Array(ours.utf8) != Array(theirs.utf8) {
            XCTFail("\(what): here \(ours), the vectors \(theirs)", file: file, line: line)
        }
    }

    func testTheCanonicalTextOfJSONValues() throws {
        for item in try section("json") {
            let name = item["name"]?.string ?? "?"
            guard let value = item["value"] else { XCTFail("\(name): no value"); continue }
            assertSameBytes(value.text, item["text"]?.string, name)
            // Read back, the text is the same value: written again it is the same text.
            if let text = item["text"]?.string {
                assertSameBytes(try JSONValue(parsing: text).text, text, "\(name), read back")
            }
        }
    }

    func testNumbersByTheirBits() throws {
        for item in try section("numbers") {
            guard let bits = item["bits"]?.string, bits.count == 16, let pattern = UInt64(bits, radix: 16), let text = item["text"]?.string else {
                XCTFail("a numbers case without its bits or text: \(item.text)")
                continue
            }
            let value = Double(bitPattern: pattern)
            assertSameBytes(JSONValue.ecmaScriptText(of: value), text, bits)
            assertSameBytes(JSONValue.number(value).text, text, bits)
            // The text reads as the number it came from (−0 reads as 0, and equals it).
            XCTAssertEqual(try JSONValue(parsing: text).number, value, bits)
        }
    }

    /// The records of the file by name, read as a client's body.
    private func records() throws -> [(name: String, item: JSONValue, record: Record)] {
        try section("records").map { item in
            let name = item["name"]?.string ?? "?"
            guard let body = item["record"] else { throw RecordError.bad("\(name): no record") }
            return (name, item, try Record(json: body))
        }
    }

    func testRecordsNormalisedWrittenAndHashed() throws {
        let all = try records()
        var hashes: [String: String] = [:]
        for (name, item, record) in all {
            // What is kept of the body: the normalised written fields.
            guard let fields = item["fields"] else { XCTFail("\(name): no fields"); continue }
            assertSameBytes(JSONValue.object(record.json).text, fields.text, "\(name), fields")
            assertSameBytes(record.canonicalJSON, item["canonical"]?.string, "\(name), canonical")
            XCTAssertEqual(record.contentHash, item["hash"]?.string, name)
            XCTAssertEqual(SHA256Text.hex(of: Data(record.canonicalJSON.utf8)), item["hash"]?.string, name)
            // Normalising is done once: again it changes nothing, and so does a trip through the text.
            XCTAssertEqual(try record.normalized(), record, name)
            assertSameBytes(try Record(json: try JSONValue(parsing: record.canonicalJSON)).canonicalJSON, item["canonical"]?.string, "\(name), read back")
            // As a hub's answer it is the same record: the hub's own fields are not part of it.
            XCTAssertEqual(try StoredRecord(json: item["record"] ?? .null).record, record, name)
            hashes[name] = record.contentHash
        }
        for (name, item, record) in all {
            guard let other = item["equals"]?.string else { continue }
            XCTAssertEqual(record.contentHash, hashes[other], "\(name) has the content of \(other)")
        }
    }

    func testWhoWinsWhicheverArrivesFirst() async throws {
        let byName = Dictionary(try records().map { ($0.name, $0.record) }, uniquingKeysWith: { first, _ in first })
        for item in try section("order") {
            let name = item["name"]?.string ?? "?"
            guard let a = item["a"]?.string.flatMap({ byName[$0] }), let b = item["b"]?.string.flatMap({ byName[$0] }), let winner = item["winner"]?.string else {
                XCTFail("\(name): a, b or winner is missing")
                continue
            }
            XCTAssertEqual(a.id, b.id, name)
            let expected: (LastWriter.Decision, LastWriter.Decision, String)
            switch winner {
            case "a": expected = (.keep, .replace, a.contentHash)
            case "b": expected = (.replace, .keep, b.contentHash)
            case "same": expected = (.same, .same, a.contentHash)
            default:
                XCTFail("\(name): winner \(winner)")
                continue
            }
            XCTAssertEqual(LastWriter.decide(stored: a, incoming: b), expected.0, "\(name): b arrives where a is")
            XCTAssertEqual(LastWriter.decide(stored: b, incoming: a), expected.1, "\(name): a arrives where b is")
            XCTAssertEqual(LastWriter.decide(stored: nil, incoming: a), .create, name)
            if winner == "same" { XCTAssertEqual(a.contentHash, b.contentHash, name) }

            // And through the store, on each way in: written here, or told by a hub.
            for order in [[a, b], [b, a]] {
                let written = try SQLiteRecordStore(), merged = try SQLiteRecordStore()
                for record in order {
                    _ = try await written.write(record)
                    try await merged.merge([StoredRecord(record)])
                }
                let afterWrites = try await written.record(id: a.id)
                XCTAssertEqual(afterWrites?.record.contentHash, expected.2, "\(name), written")
                let afterMerges = try await merged.record(id: a.id)
                XCTAssertEqual(afterMerges?.record.contentHash, expected.2, "\(name), merged")
            }
        }
    }
}
