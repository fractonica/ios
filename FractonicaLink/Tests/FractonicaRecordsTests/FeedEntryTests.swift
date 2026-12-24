import XCTest
import FractonicaRecords

/// What boards sent to the Feed, read as the hub writes it (spec 12 §12.14).
final class FeedEntryTests: XCTestCase {
    private func record(_ kind: String, _ data: JSONObject, text: String? = nil) -> Record {
        Record(id: "e", kind: kind, time: 1000, end: 2000, data: data, text: text, created: 1, updated: 1)
    }

    func testAPhotoOfABoard() throws {
        let entry = try XCTUnwrap(FeedEntry(record("feed.photo", [
            "medium": "photo", "emoji": "🚺", "title": "Photo at 7η", "device": "0a0b0c0d0e0f", "alias": "cam", "board": "some-board",
            "instance": "cam", "cap": "fr.camera", "width": 800, "height": 600,
        ], text: "The *yard*")))
        XCTAssertEqual(entry.type, "photo")
        XCTAssertEqual(entry.medium, .photo)
        XCTAssertEqual(entry.emoji, "🚺")
        XCTAssertEqual(entry.title, "Photo at 7η")
        XCTAssertEqual(entry.text, "The *yard*")
        XCTAssertEqual(entry.alias, "cam")
        XCTAssertEqual(entry.capability, "fr.camera")
        XCTAssertNil(entry.value)
        XCTAssertEqual(entry.points, [])
    }

    func testATypeOfItsOwnersIsReadByItsMedium() throws {
        let sky = try XCTUnwrap(FeedEntry(record("feed.sky", ["medium": "timelapse", "frames": 36])))
        XCTAssertEqual(sky.type, "sky")
        XCTAssertEqual(sky.medium, .timelapse)
        XCTAssertEqual(sky.frames, 36)
        // A medium from a later hub, or none, is a note.
        XCTAssertEqual(FeedEntry(record("feed.sky", ["medium": "hologram"]))?.medium, .note)
        XCTAssertEqual(FeedEntry(record("feed.sky", ["text": "Said"]))?.text, "Said")
    }

    func testAValueAndACurve() throws {
        let value = try XCTUnwrap(FeedEntry(record("feed.value", ["medium": "value", "member": "mv", "unit": "mV", "measures": "battery voltage", "value": 3990])))
        XCTAssertEqual(value.value, 3990)
        XCTAssertEqual(value.measures, "battery voltage")
        let curve = try XCTUnwrap(FeedEntry(record("feed.curve", ["medium": "curve", "points": [[1, 2, 3, 9], .null, ["x", 2, 3], [4, 4, 4, 1]]])))
        XCTAssertEqual(curve.points, [.init(least: 1, mean: 2, greatest: 3), nil, nil, .init(least: 4, mean: 4, greatest: 4)])
    }

    func testNothingElseIsOne() {
        for kind in ["journal.entry", "feed", "feed.", "feeding.time"] { XCTAssertNil(FeedEntry(record(kind, ["medium": "photo"])), kind) }
    }
}
