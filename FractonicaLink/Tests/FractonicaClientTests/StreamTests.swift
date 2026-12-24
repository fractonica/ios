import FractonicaRecords
import XCTest
@testable import FractonicaClient

/// A stream's blocks and a capture's job, as the hub writes them. The way itself is tested against
/// a private hub with a device on it (FractonicaDevice, WatchTests).
final class StreamTests: XCTestCase {
    private func little(_ numbers: [(Int, Int)]) -> Data {
        Data(numbers.flatMap { value, bytes in (0..<bytes).map { UInt8(truncatingIfNeeded: value >> (8 * $0)) } })
    }

    func testAPicture() throws {
        let jpeg = Data([0xFF, 0xD8, 1, 2, 3, 0xFF, 0xD9])
        // seq, index, t_us, width, height, quality, frame_size, flags, len
        let head: [(Int, Int)] = [(7, 4), (9, 4), (1_000_000, 4), (800, 2), (600, 2), (80, 1), (2, 1), (0, 2)]
        let block = little(head + [(jpeg.count, 4)]) + jpeg
        let picture = try XCTUnwrap(PictureBlock(block))
        XCTAssertEqual([Int(picture.index), picture.width, picture.height], [9, 800, 600])
        XCTAssertEqual(picture.jpeg, jpeg)
        XCTAssertEqual(PictureBlock(Data([0]) + block.dropFirst(0)), nil, "shifted")
        XCTAssertEqual(PictureBlock((Data([0]) + block).dropFirst()), picture, "a slice counts from its own beginning")
        XCTAssertNil(PictureBlock(block.dropLast()), "cut")
        XCTAssertNil(PictureBlock(little(head + [(3, 4)]) + Data([1, 2, 3])), "no JPEG")
        XCTAssertNil(PictureBlock(Data(count: 24)))
        XCTAssertNil(PictureBlock(Data()))
    }

    func testASound() throws {
        let block = little([(3, 4), (4800, 4), (48_000, 4), (0, 4), (-2, 2), (32_767, 2), (0, 2)])
        let sound = try XCTUnwrap(SoundBlock(block))
        XCTAssertEqual(sound, SoundBlock(first: 4800, rate: 48_000, samples: [-2, 32_767, 0]))
        XCTAssertEqual(SoundBlock((Data([9]) + block).dropFirst()), sound)
        XCTAssertNil(SoundBlock(block.dropLast()), "half a sample")
        XCTAssertNil(SoundBlock(little([(3, 4), (0, 4), (0, 4), (0, 4), (1, 2)])), "no rate")
        XCTAssertNil(SoundBlock(Data(count: 16)))
    }

    func testAJob() throws {
        let json = try JSONValue(parsing: #"""
        {"job_id":"j_1","kind":"capture","status":"completed","stage":"video","targets":["a"],"created_at":"2026-12-23T12:00:00.250Z",
         "started_at":"2026-12-23T12:00:01Z","result":{"entry":"feed:j_1","type":"video","medium":"video","device":"cam"}}
        """#)
        let job = try XCTUnwrap(HubJob(json: json))
        XCTAssertEqual(job.entry, "feed:j_1")
        XCTAssertTrue(job.state.isOver)
        XCTAssertEqual(try XCTUnwrap(job.started) - XCTUnwrap(job.created), 0.75, accuracy: 0.001)
        let failed = try XCTUnwrap(HubJob(json: ["job_id": "j", "status": "failed", "error": ["code": "DEVICE_BUSY", "message": "in use"]]))
        XCTAssertEqual([failed.code, failed.message], ["DEVICE_BUSY", "in use"])
        XCTAssertNil(failed.entry)
        XCTAssertEqual(HubJob(json: ["job_id": "j", "status": "resting"])?.state, .working, "a word from a later hub")
        XCTAssertNil(HubJob(json: ["ok": true]))
    }

    func testANamedCapture() throws {
        let capture = try XCTUnwrap(NamedCapture(json: [
            "capture": "cam/door", "name": "door", "take": "photo", "spec": ["take": "photo", "from": "cam"], "words": "a photo", "entries": 3, "flows": [],
        ]))
        XCTAssertEqual(capture, NamedCapture(name: "door", take: "photo", from: "cam"))
    }
}
