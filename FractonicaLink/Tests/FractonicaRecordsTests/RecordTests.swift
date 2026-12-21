import Foundation
import XCTest
@testable import FractonicaRecords

/// A record's checks and what a client makes of one (a tombstone, an edit, a hub's answer,
/// searchable text, a journal entry). What a record keeps of a body, its canonical JSON, its
/// hash and the last-writer rule are held to the vectors every implementation shares:
/// ``SharedVectorTests``. The refusals follow the hub's own cases
/// (`devices/packages/hub/test/records-store.test.ts`): the shared vectors hold none.
final class RecordTests: XCTestCase {
    /// A record body as the hub's tests make one: a journal entry at vector A.
    static func body(_ over: JSONObject = [:], time: Double = 1791460800) -> JSONValue {
        var body: JSONObject = [
            "kind": "journal.entry", "time": .number(time), "created": .number(time), "updated": .number(time),
            "data": ["emoji": "🌙", "title": "Night walk", "markdown": "Saw the moon rise"],
        ]
        for member in over.members { body[member.key] = member.value }
        return .object(body)
    }

    func testWhatIsRefused() throws {
        // "validation" of the hub's PUT test, and the limits of spec 12 §12.2.
        XCTAssertNoThrow(try Record(json: RecordTests.body(), id: "0b6c1d0e"))
        func refused(_ json: JSONValue, id: String? = "x", _ code: RecordError.Code = .badRequest, line: UInt = #line) {
            XCTAssertThrowsError(try Record(json: json, id: id), line: line) { XCTAssertEqual(($0 as? RecordError)?.code, code, line: line) }
        }
        refused(RecordTests.body(), id: "bad id")
        refused(RecordTests.body(), id: "")
        refused(RecordTests.body(), id: String(repeating: "a", count: 129))
        refused(RecordTests.body(), id: "é")
        refused(RecordTests.body(), id: nil)                                   // no id anywhere
        refused(RecordTests.body(["id": "other"]))                             // the body's id differs from the path's
        refused(RecordTests.body(["kind": "Journal"]))
        refused(RecordTests.body(["kind": "journal"]))                         // one part
        refused(RecordTests.body(["kind": "journal..entry"]))
        refused(RecordTests.body(["kind": "journal.Entry"]))
        refused(RecordTests.body(["time": "now"]))
        refused(RecordTests.body(["time": .number(.infinity)]))
        refused(RecordTests.body(["created": .null]))
        refused(RecordTests.body(["updated": true]))
        refused(RecordTests.body(["end": "later"]))
        refused(RecordTests.body(["zone": .string(String(repeating: "z", count: 65))]))
        refused(RecordTests.body(["data": [1, 2]]))
        refused(RecordTests.body(["data": .null]))
        refused(RecordTests.body(["text": 5]))
        refused(RecordTests.body(["tags": ["ok", 5]]))
        refused(RecordTests.body(["tags": .array(Array(repeating: "t", count: 257))]))
        refused(RecordTests.body(["tags": [.string(String(repeating: "t", count: 129))]]))
        refused(RecordTests.body(["blobs": "none"]))
        refused(RecordTests.body(["blobs": [["hash": "abc", "type": "image/jpeg", "size": 1, "role": "photo"]]]))
        let hash = JSONValue.string(String(repeating: "a", count: 64))
        refused(RecordTests.body(["blobs": [["hash": hash, "type": "", "size": 1, "role": "photo"]]]))
        refused(RecordTests.body(["blobs": [["hash": hash, "type": "image/jpeg", "size": 1.5, "role": "photo"]]]))
        refused(RecordTests.body(["blobs": [["hash": hash, "type": "image/jpeg", "size": -1, "role": "photo"]]]))
        refused(RecordTests.body(["blobs": [["hash": hash, "type": "image/jpeg", "size": 1]]]))
        refused(RecordTests.body(["data": ["s": .string(String(repeating: "x", count: 1024 * 1024 + 1))]]), .tooLarge)
        refused(.array([]))
        // What is allowed: the id from the body, a kind of three parts, every optional field as null.
        XCTAssertEqual(try Record(json: RecordTests.body(["id": "from.body:1"])).id, "from.body:1")
        XCTAssertNoThrow(try Record(json: RecordTests.body(["kind": "sensor.air_quality.pm2-5", "end": .null, "zone": .null, "text": .null, "tags": .null, "blobs": .null]), id: "x"))
        XCTAssertEqual(try Record(json: RecordTests.body(["source": "c_fake", "rev": 5, "unknown": 1]), id: "x").canonicalJSON,
                       try Record(json: RecordTests.body(), id: "x").canonicalJSON)
    }

    func testTombstonesAndEdits() throws {
        let record = try Record(json: RecordTests.body(["tags": ["x"], "updated": 2000]), id: "d1")
        let dead = record.tombstone(at: 1000)                                  // a clock that is behind
        XCTAssertTrue(dead.deleted)
        XCTAssertEqual(dead.updated, 2000.001, accuracy: 1e-9)                // still wins
        XCTAssertEqual(LastWriter.decide(stored: record, incoming: dead), .replace)
        XCTAssertEqual(try dead.normalized(), dead)
        XCTAssertEqual(record.tombstone(at: 3000).updated, 3000)
        XCTAssertEqual(record.nextUpdated(at: 1), 2000.001, accuracy: 1e-9)
        XCTAssertEqual(record.nextUpdated(at: 2500), 2500)
        let withPoster = BlobRef(hash: String(repeating: "c", count: 64), type: "video/mp4", size: 9, role: "video", poster: String(repeating: "d", count: 64))
        XCTAssertEqual(Record(id: "v", kind: "journal.entry", time: 1, blobs: [withPoster], created: 1, updated: 1).blobHashes.count, 2)
    }

    func testAStoredRecordReadsTheHubsFields() throws {
        // What a hub answered for an entry at vector A (spec 12 §12.2).
        let text = #"{"id":"try-1","kind":"journal.entry","time":1791460800.25,"end":null,"zone":null,"data":{"emoji":"🌙","title":"Night walk","markdown":"Saw the **moon** rise"},"text":null,"tags":[],"blobs":[],"created":1791460800.25,"updated":1791460800.25,"deleted":false,"source":"c_01K8","editor":"c_01K9","rev":1042,"fx":{"stamp":"α#6 β#4 γ#4 δ#2 ε#7 34η 29ι","clock":"34η 29ι 8λ","pentad":{"index":1,"name":"Pentad II","short":"⬠II","helion":2},"helion":{"number":34,"name":"Jesse"},"later":"ignored"}}"#
        let stored = try StoredRecord(json: try JSONValue(parsing: text))
        XCTAssertEqual(stored.id, "try-1")
        XCTAssertEqual(stored.kind, "journal.entry")
        XCTAssertEqual(stored.time, 1791460800.25)
        XCTAssertEqual(stored.source, "c_01K8")
        XCTAssertEqual(stored.editor, "c_01K9")
        XCTAssertEqual(stored.rev, 1042)
        XCTAssertEqual(stored.fx, Fx(stamp: "α#6 β#4 γ#4 δ#2 ε#7 34η 29ι", clock: "34η 29ι 8λ",
                                     pentad: .init(index: 1, name: "Pentad II", short: "⬠II", helion: 2), helion: .init(number: 34, name: "Jesse")))
        // Written back and read again it is the same record.
        XCTAssertEqual(try StoredRecord(json: .object(stored.json)), stored)
        // Outside the catalogue a hub answers nulls.
        let none = try StoredRecord(json: RecordTests.body(["id": "x", "fx": ["stamp": .null, "clock": .null, "pentad": .null, "helion": .null]]))
        XCTAssertEqual(none.fx, Fx())
        XCTAssertNil(try StoredRecord(json: RecordTests.body(["id": "x"])).fx)
    }

    func testSearchableTextByKind() {
        // "searchable text and what the worker embeds, by kind"
        var s = SearchText.searchable(kind: "journal.entry", data: ["emoji": "🌙", "title": "Walk", "markdown": "body", "transcript": "said"], text: "ignored")
        XCTAssertEqual(s.title, "🌙 Walk"); XCTAssertEqual(s.body, "body\n\nsaid")
        s = SearchText.searchable(kind: "sensor.note", data: ["title": "T", "text": "from data", "summary": "s"], text: nil)
        XCTAssertEqual(s.title, "T"); XCTAssertEqual(s.body, "from data")
        s = SearchText.searchable(kind: "sensor.note", data: ["summary": "s"], text: "own text")
        XCTAssertEqual(s.title, ""); XCTAssertEqual(s.body, "own text")
        s = SearchText.searchable(kind: "sensor.note", data: ["summary": "s", "title": "  "], text: " ")
        XCTAssertEqual(s.title, ""); XCTAssertEqual(s.body, "s")

        // "list: … keyword q": `cafe creme` finds `Crème brûlée at the CAFÉ`.
        let folded = SearchText.fold("Crème brûlée at the CAFÉ")
        XCTAssertEqual(folded, "creme brulee at the cafe")
        XCTAssertEqual(SearchText.terms("cafe  Crème, cafe!"), ["cafe", "creme"])
        XCTAssertTrue(SearchText.matches(folded: folded, terms: SearchText.terms("cafe creme")))
        XCTAssertFalse(SearchText.matches(folded: folded, terms: SearchText.terms("cafe moon")))
        XCTAssertTrue(SearchText.matches(folded: folded, terms: []))
        XCTAssertEqual(SearchText.terms("ﬁn Ⅻ été-2026"), ["fin", "xii", "ete", "2026"])
    }

    func testAJournalEntryKeepsWhatItDoesNotKnow() throws {
        var data: JSONObject = ["markdown": "old", "emoji": "🌙", "title": "T", "capture": ["at": 5], "later": true]
        JournalEntry(emoji: "", title: "New", markdown: "text").write(into: &data)
        XCTAssertEqual(JSONValue.object(data).text, #"{"capture":{"at":5},"later":true,"markdown":"text","title":"New"}"#)
        let entry = JournalEntry(data: data)
        XCTAssertEqual(entry, JournalEntry(title: "New", markdown: "text"))
        XCTAssertFalse(entry.isEmpty)
        XCTAssertTrue(JournalEntry(emoji: " ", markdown: "\n").isEmpty)
        let record = JournalEntry(emoji: "🌙", markdown: "x").record(time: 5, zone: "UTC", now: 6)
        XCTAssertEqual(record.kind, "journal.entry")
        XCTAssertEqual(record.id, record.id.lowercased())
        XCTAssertEqual(try record.normalized(), record)
        XCTAssertNil(JournalEntry(Record(id: "s", kind: "sensor.t", time: 1, created: 1, updated: 1)))
        XCTAssertEqual(BlobType.fileExtension(for: "image/HEIC; q=1"), "heic")
        XCTAssertEqual(BlobType.fileExtension(for: "application/x-unknown"), "bin")
        XCTAssertEqual(BlobType.type(forExtension: "JPEG"), "image/jpeg")
        XCTAssertEqual(BlobType.role(for: "audio/mp4"), "audio")
    }
}
