import CoreGraphics
import Foundation
import ImageIO
import UniformTypeIdentifiers
import XCTest
@testable import FractonicaClient
import FractonicaRecords

/// Sync against a real hub: a private one, started for each test (``TestHub``). Never the lab
/// hub. Every test is skipped, and says so, where the `devices` checkout or Node is missing.
final class SyncTests: XCTestCase {
    private var hubs: [TestHub] = []
    private var devices: [Device] = []

    override func tearDown() {
        for hub in hubs { hub.remove() }
        for device in devices { device.remove() }
        hubs = []
        devices = []
    }

    private func hub(home: URL? = nil, port: Int = 0) throws -> TestHub {
        let hub = try TestHub(home: home, port: port)
        hubs.append(hub)
        return hub
    }

    private func device() throws -> Device {
        let device = try Device()
        devices.append(device)
        return device
    }

    /// A real JPEG, so the hub can make a thumbnail of it.
    private func jpeg(_ width: Int, _ height: Int, red: CGFloat) -> Data {
        let context = CGContext(
            data: nil, width: width, height: height, bitsPerComponent: 8, bytesPerRow: 0, space: CGColorSpaceCreateDeviceRGB(),
            bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue)!
        context.setFillColor(CGColor(red: red, green: 0.4, blue: 0.6, alpha: 1))
        context.fill(CGRect(x: 0, y: 0, width: width, height: height))
        let data = NSMutableData()
        let destination = CGImageDestinationCreateWithData(data, UTType.jpeg.identifier as CFString, 1, nil)!
        CGImageDestinationAddImage(destination, context.makeImage()!, nil)
        CGImageDestinationFinalize(destination)
        return data as Data
    }

    func testPairingThenTheFirstPullAndPush() async throws {
        let hub = try hub(), device = try device()
        let other = try await hub.otherClient()
        // What the hub holds before this device comes: two entries, and one already deleted.
        _ = try await other.api.put(entry("hub-1", "Saw the **moon** rise", time: 1791460800.25, emoji: "🌙"))
        _ = try await other.api.put(entry("hub-2", "Second", time: 1791460900))
        _ = try await other.api.put(entry("hub-gone", "x", time: 1791460950).tombstone(at: 1791460960))
        // What this device wrote before it had a hub.
        _ = try await device.store.write(entry("mine-1", "Written offline", time: 1791461000))
        _ = try await device.store.write(entry("mine-2", "Also offline", time: 1791461100))
        var status = await device.engine.sync()
        XCTAssertEqual(status.state, .unpaired)

        // The address answers without a token, and says who it is.
        let info = try await HubAPI(address: hub.address).info()
        XCTAssertEqual(info.api, 1)
        XCTAssertTrue(info.id.hasPrefix("h_"))
        XCTAssertNotNil(info.streamPort, "where the cameras of an app that is a device send their pictures")

        try await device.pair(with: hub)
        status = await device.engine.sync()
        XCTAssertEqual(status.state, .idle, status.problem ?? "")
        XCTAssertEqual(status.pending, 0)
        XCTAssertEqual(status.parked, [])
        XCTAssertEqual(status.link?.hub, info.id)
        XCTAssertNotNil(status.link?.synced)
        XCTAssertGreaterThan(status.link?.cursor ?? 0, 0)

        // The hub's records are here, with what the hub alone says of them.
        let here = try await device.store.records()
        XCTAssertEqual(here.map(\.id), ["mine-2", "mine-1", "hub-2", "hub-1"])
        let moon = try await device.store.record(id: "hub-1")!
        XCTAssertEqual(moon.source, other.id)
        XCTAssertEqual(moon.fx?.helion, Fx.Helion(number: 34, name: "Jesse"))      // vector A, in the hub's own words
        XCTAssertEqual(moon.fx?.clock, "34η 29ι 8λ")
        XCTAssertEqual(JournalEntry(moon.record)?.emoji, "🌙")
        let gone = try await device.store.record(id: "hub-gone")
        XCTAssertEqual(gone?.deleted, true)
        // This device's records are on the hub, as its own, and came back with their reading.
        let there = try await other.api.record(id: "mine-1")
        XCTAssertEqual(there.source, status.link?.client)
        XCTAssertEqual(JournalEntry(there.record)?.markdown, "Written offline")
        let mine = try await device.store.record(id: "mine-1")!
        XCTAssertEqual(mine.source, status.link?.client)
        XCTAssertNotNil(mine.fx?.stamp)
        XCTAssertEqual(mine.record.contentHash, there.record.contentHash)

        // A second pass has nothing to do, and a deletion here reaches the hub.
        let cursor = status.link?.cursor
        status = await device.engine.sync()
        XCTAssertEqual(status.state, .idle)
        _ = try await device.store.delete(id: "mine-2", at: 1791461200)
        status = await device.engine.sync()
        XCTAssertEqual(status.pending, 0)
        XCTAssertGreaterThan(status.link?.cursor ?? 0, cursor ?? 0)
        let deleted = try await other.api.record(id: "mine-2")
        XCTAssertTrue(deleted.deleted)

        // Unpairing forgets the token and keeps the records.
        let told = await device.engine.unpair()
        XCTAssertTrue(told)
        status = await device.engine.sync()
        XCTAssertEqual(status.state, .unpaired)
        let kept = try await device.store.count()
        XCTAssertEqual(kept, 3)
    }

    /// A video story: the video and its still as two files of one entry, the
    /// video kept and sent from disk, and fetched whole on another device.
    func testAStoryGoesToTheHubAndToAnotherDevice() async throws {
        let hub = try hub(), phone = try device(), tablet = try device()
        try await phone.pair(with: hub, name: "Phone")
        try await tablet.pair(with: hub, name: "Tablet")

        // A few megabytes that say they are an MP4 (the hub keeps bytes; it plays nothing).
        var bytes = Data([0, 0, 0, 24]) + Data("ftypmp42".utf8) + Data([0, 0, 0, 1]) + Data("isommp41mp42".utf8)
        bytes.append(Data((0 ..< 2_600_000).map { UInt8(truncatingIfNeeded: ($0 &* 2_654_435_761) >> 13) }))
        try FileManager.default.createDirectory(at: phone.folder, withIntermediateDirectories: true)
        let made = phone.folder.appendingPathComponent("story.mp4")
        try bytes.write(to: made)
        let still = try phone.files.add(jpeg(540, 960, red: 0.4), type: "image/jpeg", role: "poster", width: 540, height: 960)
        let video = try phone.files.add(fileAt: made, type: "video/mp4", width: 1080, height: 1920, duration: 12.5, poster: still.hash)
        XCTAssertEqual(video.role, "video")
        XCTAssertEqual(video.size, bytes.count)
        _ = try await phone.store.write(entry("a-story", "", blobs: [video, still]))

        var status = await phone.engine.sync()
        XCTAssertEqual(status.state, .idle, status.problem ?? "")
        XCTAssertEqual(status.pending, 0)
        let other = try await hub.otherClient()
        let missing = try await other.api.missingBlobs([video.hash, still.hash])
        XCTAssertEqual(missing, [])
        let onHub = try await other.api.record(id: "a-story")
        XCTAssertEqual(onHub.blobs, [video, still])                                   // the reference as written: role, size, duration, poster

        // The other device has the entry with the feed, and the files when it asks.
        status = await tablet.engine.sync()
        XCTAssertEqual(status.state, .idle, status.problem ?? "")
        let got = try await tablet.store.record(id: "a-story")
        XCTAssertEqual(got?.blobs, [video, still])
        XCTAssertNil(tablet.files.localURL(for: video))
        let fetched = try await tablet.engine.file(for: video)
        XCTAssertEqual(fetched.pathExtension, "mp4")
        XCTAssertEqual(try SHA256Text.hex(ofFileAt: fetched), video.hash)
        XCTAssertEqual(tablet.files.localURL(for: video), fetched)
        let poster = try await tablet.engine.file(for: still)
        XCTAssertEqual(try SHA256Text.hex(ofFileAt: poster), still.hash)
    }

    func testAFileGoesBothWays() async throws {
        let hub = try hub(), device = try device()
        let other = try await hub.otherClient()
        try await device.pair(with: hub)

        // From here to the hub.
        let photo = jpeg(640, 480, red: 0.9)
        let blob = try device.files.add(photo, type: "image/jpeg", width: 640, height: 480)
        _ = try await device.store.write(entry("with-photo", "A photo", blobs: [blob]))
        var status = await device.engine.sync()
        XCTAssertEqual(status.state, .idle, status.problem ?? "")
        XCTAssertEqual(status.pending, 0)
        let missing = try await other.api.missingBlobs([blob.hash])
        XCTAssertEqual(missing, [])
        let fetched = try await other.api.downloadBlob(hash: blob.hash)
        XCTAssertEqual(try Data(contentsOf: fetched), photo)
        let onHub = try await other.api.record(id: "with-photo")
        XCTAssertEqual(onHub.blobs, [blob])

        // From the hub to here: the record comes with the feed, the file when it is asked for.
        let theirs = jpeg(1600, 1200, red: 0.1)
        let hash = SHA256Text.hex(of: theirs)
        let file = device.folder.appendingPathComponent("upload.jpg")
        try FileManager.default.createDirectory(at: device.folder, withIntermediateDirectories: true)
        try theirs.write(to: file)
        try await other.api.uploadBlob(hash: hash, type: "image/jpeg", file: file)
        let theirBlob = BlobRef(hash: hash, type: "image/jpeg", size: theirs.count, role: "photo", width: 1600, height: 1200)
        _ = try await other.api.put(entry("their-photo", "From the other device", blobs: [theirBlob]))
        status = await device.engine.sync()
        let got = try await device.store.record(id: "their-photo")
        XCTAssertEqual(got?.blobs, [theirBlob])
        XCTAssertNil(device.files.localURL(for: theirBlob))                          // not fetched until asked for

        let thumbnail = try await device.engine.file(for: theirBlob, thumbnail: 512)
        let source = try XCTUnwrap(CGImageSourceCreateWithURL(thumbnail as CFURL, nil))
        let image = try XCTUnwrap(CGImageSourceCreateImageAtIndex(source, 0, nil))
        if device.files.localThumbnail(hash: hash, size: 512) != nil {
            XCTAssertEqual(max(image.width, image.height), 512)                       // the hub made it
            XCTAssertNil(device.files.localURL(for: theirBlob))
        } else {
            XCTAssertEqual(image.width, 1600)                                        // the hub could not: the image itself
        }
        let again = try await device.engine.file(for: theirBlob, thumbnail: 512)
        XCTAssertEqual(again, thumbnail)
        let original = try await device.engine.file(for: theirBlob)
        XCTAssertEqual(try Data(contentsOf: original), theirs)
        XCTAssertEqual(device.files.localURL(for: theirBlob), original)
        // A file made here is answered from here, whatever is asked.
        let own = try await device.engine.file(for: blob, thumbnail: 512)
        XCTAssertEqual(own, device.files.localURL(for: blob))

        // The hub refuses bytes that are not the hash they are sent under.
        do {
            try await other.api.uploadBlob(hash: String(repeating: "0", count: 64), type: "image/jpeg", file: file)
            XCTFail("wrong bytes were taken")
        } catch let error as HubError {
            XCTAssertEqual(error.status, 422)
        }
    }

    func testANewerVersionWinsOnBothSides() async throws {
        let hub = try hub(), device = try device()
        let other = try await hub.otherClient()
        try await device.pair(with: hub)
        _ = try await device.store.write(entry("r", "first", updated: 100))
        await device.engine.sync()

        // Edited there after it was edited here: theirs wins here too.
        _ = try await device.store.write(entry("r", "mine, earlier", updated: 150))
        _ = try await other.api.put(entry("r", "theirs, later", updated: 200))
        var status = await device.engine.sync()
        XCTAssertEqual(status.pending, 0)
        var here = try await device.store.record(id: "r")!
        XCTAssertEqual(JournalEntry(here.record)?.markdown, "theirs, later")
        XCTAssertEqual(here.editor, other.id)

        // Edited here after it was edited there: ours wins there too.
        _ = try await other.api.put(entry("r", "theirs again", updated: 300))
        _ = try await device.store.write(entry("r", "mine, latest", updated: 400))
        status = await device.engine.sync()
        var there = try await other.api.record(id: "r")
        XCTAssertEqual(JournalEntry(there.record)?.markdown, "mine, latest")
        XCTAssertEqual(there.editor, status.link?.client)

        // The hub's 409, met without having read the feed first: its version is taken.
        let theirs = try await other.api.put(entry("r", "theirs, unseen", updated: 600))
        try await device.store.setCursor(theirs.rev, epoch: nil)                     // as if the feed had been read to here
        _ = try await device.store.write(entry("r", "mine, but older", updated: 500))
        status = await device.engine.sync()
        XCTAssertEqual(status.state, .idle, status.problem ?? "")
        XCTAssertEqual(status.pending, 0)
        here = try await device.store.record(id: "r")!
        XCTAssertEqual(JournalEntry(here.record)?.markdown, "theirs, unseen")
        there = try await other.api.record(id: "r")
        XCTAssertEqual(there.record, here.record)

        // The API says the same when asked directly.
        do {
            _ = try await other.api.put(entry("r", "older still", updated: 1))
            XCTFail("an older version was taken")
        } catch let error as HubError {
            XCTAssertEqual(error.status, 409)
            XCTAssertEqual(error.code, "conflict")
            XCTAssertEqual(error.current?.record, here.record)
        }
        let answers = try await other.api.batch([entry("r", "older still", updated: 1), entry("fresh", "new", updated: 1)])
        XCTAssertEqual(answers.map(\.status), [409, 201])
        XCTAssertEqual(answers[0].error?.current?.record, here.record)
        XCTAssertEqual(answers[1].record?.id, "fresh")
    }

    /// The heart of it: on a tie of `updated` the hub and this package must pick the same
    /// version, which they do only if both write the same canonical JSON. Forty pairs of
    /// awkward records, each met from both sides.
    func testTiesEndTheSameOnBothSides() async throws {
        let hub = try hub(), device = try device()
        let other = try await hub.otherClient()
        try await device.pair(with: hub)
        await device.engine.sync()

        var generator = Generator(seed: 2026_12_21)
        var pairs: [(id: String, mine: Record, theirs: Record)] = []
        for index in 0..<40 {
            let id = "tie-\(index)"
            let updated = 1791460800 + Double(index) + [0, 0.25, 0.001, 0.8][index % 4]
            pairs.append((id, awkward(id, updated, &generator), awkward(id, updated, &generator)))
        }
        // Each side writes its own version of every record, unseen by the other.
        var last: Int64 = 0
        for pair in pairs {
            _ = try await device.store.write(pair.mine)
            last = try await other.api.put(pair.theirs).rev
        }
        try await device.store.setCursor(last, epoch: nil)                           // so the push meets the hub's versions
        let status = await device.engine.sync()
        XCTAssertEqual(status.state, .idle, status.problem ?? "")
        XCTAssertEqual(status.pending, 0)
        XCTAssertEqual(status.parked, [])

        var mineWon = 0
        for pair in pairs {
            let winner = pair.mine.contentHash > pair.theirs.contentHash ? pair.mine : pair.theirs
            if winner == pair.mine { mineWon += 1 }
            let here = try await device.store.record(id: pair.id)!
            let there = try await other.api.record(id: pair.id)
            XCTAssertEqual(there.record.canonicalJSON, winner.canonicalJSON, "the hub chose otherwise for \(pair.id)")
            XCTAssertEqual(here.record.canonicalJSON, winner.canonicalJSON, "this side chose otherwise for \(pair.id)")
            // And the rule says so too, from either side.
            XCTAssertEqual(LastWriter.decide(stored: pair.theirs, incoming: pair.mine), winner == pair.mine ? .replace : .keep)
        }
        // Both outcomes were met, so both paths (taken, and refused with 409) were walked.
        XCTAssertGreaterThan(mineWon, 5)
        XCTAssertLessThan(mineWon, 35)
    }

    /// A record whose canonical form is easy to get wrong: keys that sort differently by
    /// code point and by UTF-16 unit, numbers of every notation, nesting, text of many scripts.
    private func awkward(_ id: String, _ updated: Double, _ generator: inout Generator) -> Record {
        let numbers: [Double] = [0, -0.0, 1, 1.5, 1e21, 1e-7, 1.2345678901234568e20, 0.1 + 0.2, 5e-324, 1791460800.25, -2.5e-10, 9007199254740992, 1e300, 0.000001]
        let texts = ["plain", "Crème brûlée", "🌙 moon", "ё and é", "line\nbreak\ttab", "quote \" and \\ slash /", "\u{1F469}\u{200D}\u{1F680}", "e\u{301}", "\u{FF5E}", "\u{7F}\u{1}"]
        let keys = ["a", "Z", "é", "e\u{301}", "\u{1F319}", "\u{FF5E}", "aa", "_", "10", "9", "b.c"]
        func pick<T>(_ list: [T]) -> T { list[Int(generator.next() % UInt64(list.count))] }
        var inner = JSONObject()
        for _ in 0..<(2 + generator.next() % 5) { inner[pick(keys)] = .number(pick(numbers)) }
        var data: JSONObject = ["markdown": .string(pick(texts) + " \(generator.next() % 1000)"), "inner": .object(inner)]
        for _ in 0..<(1 + generator.next() % 4) {
            data[pick(keys)] = [.string(pick(texts)), .number(pick(numbers)), .bool(generator.next() % 2 == 0), .null, .object(inner)]
        }
        if generator.next() % 2 == 0 { data["emoji"] = "🌙" }
        return Record(
            id: id, kind: "journal.entry", time: 1791460800.25, end: generator.next() % 3 == 0 ? 1791460900.5 : nil,
            zone: generator.next() % 2 == 0 ? "Europe/Lisbon" : nil, data: data, text: generator.next() % 3 == 0 ? pick(texts) : nil,
            tags: generator.next() % 2 == 0 ? [pick(texts), "tag"] : [], created: updated, updated: updated)
    }

    func testWhatTheHubRefusesIsSetAsideAndSaid() async throws {
        let hub = try hub(), device = try device()
        let other = try await hub.otherClient()
        try await device.pair(with: hub, kinds: ["journal.*"])
        let lost = BlobRef(hash: SHA256Text.hex(of: Data("a photo that is nowhere yet".utf8)), type: "image/jpeg", size: 27, role: "photo")
        _ = try await device.store.write(entry("good", "fine"))
        _ = try await device.store.write(Record(id: "sensor", kind: "sensor.temperature", time: 1, data: ["c": 21.5], created: 1, updated: 1))
        _ = try await device.store.write(entry("ahead", "from a clock three days fast", updated: Date().timeIntervalSince1970 + 3 * 86400))
        _ = try await device.store.write(entry("no-file", "its photo is nowhere", blobs: [lost]))
        var status = await device.engine.sync()
        XCTAssertEqual(status.state, .idle, status.problem ?? "")                   // the pass ended; the refusals are no fault of the link
        XCTAssertEqual(status.pending, 0)
        XCTAssertEqual(Dictionary(uniqueKeysWithValues: status.parked.map { ($0.id, $0.code) }), ["sensor": "forbidden", "ahead": "bad_request", "no-file": "unprocessable"])
        XCTAssertTrue(status.parked.allSatisfy { !$0.message.isEmpty })
        let good = try await other.api.record(id: "good")
        XCTAssertEqual(good.id, "good")

        // Nothing is tried again by itself.
        status = await device.engine.sync()
        XCTAssertEqual(status.parked.count, 3)
        // A changed record is sent again; so is one whose file has turned up, when asked.
        _ = try await device.store.write(entry("ahead", "the clock was put right", updated: Date().timeIntervalSince1970 + 3 * 86400 + 1).tombstone(at: 0))
        _ = try device.files.add(Data("a photo that is nowhere yet".utf8), type: "image/jpeg")
        status = await device.engine.retry()
        XCTAssertEqual(Set(status.parked.map(\.id)), ["sensor", "ahead"])
        let found = try await other.api.record(id: "no-file")
        XCTAssertEqual(found.blobs, [lost])
        let missing = try await other.api.missingBlobs([lost.hash])
        XCTAssertEqual(missing, [])
    }

    func testALongFeedIsReadInPages() async throws {
        let hub = try hub(), device = try device()
        let other = try await hub.otherClient()
        for start in stride(from: 0, to: 1200, by: 400) {
            let answers = try await other.api.batch((start..<start + 400).map { entry("n-\($0)", "entry \($0)", time: 1791460800 + Double($0)) })
            XCTAssertTrue(answers.allSatisfy { $0.status == 201 })
        }
        try await device.pair(with: hub)
        let status = await device.engine.sync()
        XCTAssertEqual(status.state, .idle, status.problem ?? "")
        let count = try await device.store.count()
        XCTAssertEqual(count, 1200)
        let page = try await other.api.changes(after: 0, limit: 1)
        XCTAssertTrue(page.more)
        let end = try await other.api.changes(after: status.link?.cursor ?? 0)
        XCTAssertEqual(end.changes.count, 0)
        XCTAssertEqual(end.cursor, status.link?.cursor)
        let newest = try await device.store.records(RecordQuery(limit: 1))
        XCTAssertEqual(newest.first?.id, "n-1199")
    }

    func testOfflineAndBack() async throws {
        let first = try hub(), device = try device()
        try await device.pair(with: first)
        _ = try await device.store.write(entry("before", "while the hub was there"))
        var status = await device.engine.sync()
        XCTAssertEqual(status.state, .idle, status.problem ?? "")

        first.stop()
        _ = try await device.store.write(entry("during", "while it was away"))
        status = await device.engine.sync()
        XCTAssertEqual(status.state, .offline)
        XCTAssertNotNil(status.problem)
        XCTAssertEqual(status.pending, 1)

        // The same hub again: its data, its port.
        let second = try hub(home: first.home, port: first.clientPort)
        status = await device.engine.sync()
        XCTAssertEqual(status.state, .idle, status.problem ?? "")
        XCTAssertEqual(status.pending, 0)
        let other = try await second.otherClient()
        let there = try await other.api.changes(after: 0)
        XCTAssertEqual(Set(there.changes.map(\.id)), ["before", "during"])
    }

    func testARevokedTokenIsSaidSo() async throws {
        let hub = try hub(), device = try device()
        try await device.pair(with: hub)
        var status = await device.engine.sync()
        XCTAssertEqual(status.state, .idle, status.problem ?? "")
        let client = try XCTUnwrap(status.link?.client)

        try await hub.op("client_revoke", ["id": .string(client)])
        _ = try await device.store.write(entry("after", "written after the revoke"))
        status = await device.engine.sync()
        XCTAssertEqual(status.state, .revoked)
        XCTAssertEqual(status.pending, 1)

        // Pairing again mends it, and what waited is sent.
        try await device.pair(with: hub)
        status = await device.engine.sync()
        XCTAssertEqual(status.state, .idle, status.problem ?? "")
        XCTAssertEqual(status.pending, 0)
    }

    func testAnotherHubAtTheAddress() async throws {
        let first = try hub(), device = try device()
        try await device.pair(with: first)
        _ = try await device.store.write(entry("one", "for the first hub"))
        var status = await device.engine.sync()
        XCTAssertEqual(status.state, .idle, status.problem ?? "")
        let firstID = status.link?.hub
        first.stop()

        // A hub with other data answers at the same port.
        let second = try hub(port: first.clientPort)
        status = await device.engine.sync()
        XCTAssertEqual(status.state, .otherHub)
        XCTAssertEqual(status.link?.hub, firstID)

        // Pairing with it starts from nothing: everything here is sent to it.
        try await device.pair(with: second)
        status = await device.engine.sync()
        XCTAssertEqual(status.state, .idle, status.problem ?? "")
        XCTAssertNotEqual(status.link?.hub, firstID)
        let other = try await second.otherClient()
        let there = try await other.api.record(id: "one")
        XCTAssertEqual(JournalEntry(there.record)?.markdown, "for the first hub")
    }

    func testAHubThatLostItsDataIsFilledAgain() async throws {
        try await putBackFromACopy(epochKept: true)
    }

    func testTheSameWithNoEpochKept() async throws {
        // What a device holds from a hub that names no epoch (the journal hub): a cursor
        // alone. Then nothing is refused, and the first page, asked from one change before
        // the cursor, shows that the store went back.
        try await putBackFromACopy(epochKept: false)
    }

    private func putBackFromACopy(epochKept: Bool) async throws {
        let first = try hub(), device = try device()
        try await device.pair(with: first)
        _ = try await device.store.write(entry("a", "before the copy"))
        var status = await device.engine.sync()
        XCTAssertEqual(status.state, .idle, status.problem ?? "")
        first.stop()
        // A copy of the hub's data as it is now.
        let copy = first.home.deletingLastPathComponent().appendingPathComponent("copy")
        try FileManager.default.copyItem(at: first.home, to: copy)

        let second = try hub(home: first.home, port: first.clientPort)
        _ = try await device.store.write(entry("b", "after the copy"))
        _ = try await device.store.write(entry("c", "after the copy too"))
        status = await device.engine.sync()
        XCTAssertEqual(status.state, .idle, status.problem ?? "")
        let cursor = try XCTUnwrap(status.link?.cursor)
        XCTAssertGreaterThanOrEqual(cursor, 3)                                       // the cursor covers what this side sent
        second.stop()

        // The hub is put back from the copy: it has forgotten b and c.
        try FileManager.default.removeItem(at: first.home)
        try FileManager.default.copyItem(at: copy, to: first.home)
        let third = try hub(home: first.home, port: first.clientPort)
        if !epochKept { try await device.store.setCursor(cursor, epoch: nil) }
        status = await device.engine.sync()
        XCTAssertEqual(status.state, .idle, status.problem ?? "")
        XCTAssertEqual(status.pending, 0)
        XCTAssertLessThanOrEqual(status.link?.cursor ?? .max, cursor)
        let other = try await third.otherClient()
        let there = try await other.api.changes(after: 0)
        XCTAssertEqual(Set(there.changes.map(\.id)), ["a", "b", "c"])
    }

    func testAStoreThatWentBackAndMovedOnIsToldAndFilledAgain() async throws {
        // The case no cursor can show (spec 12 §12.6): the hub is put back from an older
        // copy, and then writes past the cursor this device holds.
        let first = try hub(), device = try device()
        try await device.pair(with: first)
        _ = try await device.store.write(entry("a", "before the copy"))
        var status = await device.engine.sync()
        XCTAssertEqual(status.state, .idle, status.problem ?? "")
        XCTAssertEqual(status.link?.epoch?.hasPrefix("e_"), true)                    // kept beside the cursor
        first.stop()
        let copy = first.home.deletingLastPathComponent().appendingPathComponent("copy")
        try FileManager.default.copyItem(at: first.home, to: copy)

        let second = try hub(home: first.home, port: first.clientPort)
        _ = try await device.store.write(entry("b", "after the copy"))
        _ = try await device.store.write(entry("c", "after the copy too"))
        status = await device.engine.sync()
        XCTAssertEqual(status.state, .idle, status.problem ?? "")
        let cursor = try XCTUnwrap(status.link?.cursor), epoch = try XCTUnwrap(status.link?.epoch)
        second.stop()

        // Put back from the copy: b and c are gone. Then another device writes four records,
        // under the change numbers b and c had and past them.
        try FileManager.default.removeItem(at: first.home)
        try FileManager.default.copyItem(at: copy, to: first.home)
        let third = try hub(home: first.home, port: first.clientPort)
        let other = try await third.otherClient()
        for index in 0..<4 {
            _ = try await other.api.put(entry("other-\(index)", "written after the copy came back", time: 1791470000 + Double(index)))
        }
        let whole = try await other.api.changes(after: 0)
        XCTAssertGreaterThan(whole.cursor, cursor)
        // Asked by the number alone the hub looks healthy, and tells only a part.
        let blind = try await other.api.changes(after: cursor)
        XCTAssertEqual(blind.changes.count, Int(whole.cursor - cursor))
        XCTAssertLessThan(blind.changes.count, 4)
        // Asked with the epoch of that number it says the store is another.
        do {
            _ = try await other.api.changes(after: cursor, epoch: epoch)
            XCTFail("a cursor the store no longer has was taken")
        } catch let error as HubError {
            XCTAssertTrue(error.isGone, "\(error)")
            XCTAssertEqual(error.code, "gone")
        }

        status = await device.engine.sync()
        XCTAssertEqual(status.state, .idle, status.problem ?? "")
        XCTAssertEqual(status.pending, 0)
        XCTAssertEqual(status.parked, [])
        // Both sides hold all seven: what the hub lost was sent again, what this device missed was read.
        let all: Set<String> = ["a", "b", "c", "other-0", "other-1", "other-2", "other-3"]
        let there = try await other.api.changes(after: 0)
        XCTAssertEqual(Set(there.changes.map(\.id)), all)
        let here = try await device.store.records()
        XCTAssertEqual(Set(here.map(\.id)), all)
        XCTAssertEqual(status.link?.cursor, there.cursor)
        XCTAssertNotEqual(status.link?.epoch, epoch)
        // And the next pass is an ordinary one.
        status = await device.engine.sync()
        XCTAssertEqual(status.state, .idle, status.problem ?? "")
        XCTAssertEqual(status.link?.cursor, there.cursor)
    }

    func testWhatTheHubAnsweredAndThenLostIsSentAgain() async throws {
        try await answeredThenLost(writtenSince: 0)
    }

    func testALostRecordIsSentAgainThoughAnotherTookItsNumber() async throws {
        // The same, and before this device looks again another client writes: its records
        // take the change numbers the lost one had, so the feed's cursor passes that number
        // without the record. Only the feed telling of the record itself makes it safe.
        try await answeredThenLost(writtenSince: 3)
    }

    /// Spec 12 §12.6: a record is safe once the feed has told of it, not when its PUT was
    /// answered. Here the hub answers, and is then put back from a copy made just before,
    /// in an epoch it still knows: no `410`, and nothing tells of the loss but the feed.
    private func answeredThenLost(writtenSince: Int) async throws {
        let first = try hub(), device = try device()
        try await device.pair(with: first)
        _ = try await device.store.write(entry("a", "before the copy"))
        var status = await device.engine.sync()
        XCTAssertEqual(status.state, .idle, status.problem ?? "")
        let link = try XCTUnwrap(status.link), epoch = try XCTUnwrap(link.epoch)
        first.stop()
        let copy = first.home.deletingLastPathComponent().appendingPathComponent("copy")
        try FileManager.default.copyItem(at: first.home, to: copy)

        // What a pass does up to the hub's answer and no further, as if the app ended there.
        let second = try hub(home: first.home, port: first.clientPort)
        let written = try await device.store.write(entry("x", "answered, then lost")).record
        let api = HubAPI(address: second.address, token: device.vault.token(for: link.hub))
        let answered = try await api.put(written.record)
        XCTAssertGreaterThan(answered.rev, link.cursor)
        try await device.store.settle(id: "x", sentHash: written.record.contentHash, hubRecord: answered)
        let toSend = try await device.store.pending(limit: 10)
        XCTAssertEqual(toSend.map(\.id), [])                                         // not sent twice in a row
        let waits = try await device.store.pendingCount()
        XCTAssertEqual(waits, 1)                                                     // but it still waits
        second.stop()

        try FileManager.default.removeItem(at: first.home)
        try FileManager.default.copyItem(at: copy, to: first.home)
        let third = try hub(home: first.home, port: first.clientPort)
        let other = try await third.otherClient()
        // The hub no longer has it, and takes this device's cursor as its own: no `410`.
        do {
            _ = try await other.api.record(id: "x")
            XCTFail("the copy was made before x")
        } catch let error as HubError {
            XCTAssertEqual(error.status, 404)
        }
        for index in 0..<writtenSince {
            _ = try await other.api.put(entry("other-\(index)", "written after the copy came back", time: 1791470000 + Double(index)))
        }
        let taken = try await other.api.changes(after: link.cursor, epoch: epoch)
        XCTAssertEqual(taken.cursor, link.cursor + Int64(writtenSince))
        if writtenSince > 0 { XCTAssertGreaterThanOrEqual(taken.cursor, answered.rev) }   // the number x had is passed

        status = await device.engine.sync()
        XCTAssertEqual(status.state, .idle, status.problem ?? "")
        XCTAssertEqual(status.pending, 0)
        let there = try await other.api.record(id: "x")
        XCTAssertEqual(JournalEntry(there.record)?.markdown, "answered, then lost")
        let here = try await device.store.count()
        XCTAssertEqual(here, 2 + writtenSince)
        // And it is not sent over and over: the next pass has nothing to do.
        let cursor = status.link?.cursor
        status = await device.engine.sync()
        XCTAssertEqual(status.pending, 0)
        XCTAssertEqual(status.link?.cursor, cursor)
    }

    func testARevokeIsSeenAtOnceAndUnpairingAfterItStillWorks() async throws {
        let hub = try hub(), device = try device()
        try await device.pair(with: hub)
        await device.engine.start()
        await eventually("the first pass") {
            let status = await device.engine.status
            return status.state == .idle && status.link?.synced != nil
        }
        let paired = await device.engine.status
        let client = try XCTUnwrap(paired.link?.client)
        try await Task.sleep(for: .milliseconds(600))                               // it now holds the feed open
        let began = Date()
        try await hub.op("client_revoke", ["id": .string(client)])
        // The hub ends the held request with 401; before, this took until the wait ran out (25 s).
        await eventually("the engine says revoked", within: 6) { await device.engine.status.state == .revoked }
        XCTAssertLessThan(Date().timeIntervalSince(began), 6)
        // Unpairing a client the hub has revoked: the hub knows already.
        let told = await device.engine.unpair()
        XCTAssertTrue(told)
        await eventually("unpaired", within: 6) { await device.engine.status.state == .unpaired }
        await device.engine.stop()
    }

    func testUnpairingTellsTheHub() async throws {
        let hub = try hub(), device = try device()
        try await device.pair(with: hub)
        _ = try await device.store.write(entry("kept", "stays on both sides"))
        var status = await device.engine.sync()
        XCTAssertEqual(status.state, .idle, status.problem ?? "")
        let client = try XCTUnwrap(status.link?.client)
        /// The client as `fr records clients` lists it.
        func listed(_ id: String) async throws -> JSONValue? {
            try await hub.op("client_list")["clients"]?.array?.first { $0["id"]?.string == id }
        }
        var row = try await listed(client)
        XCTAssertNotNil(row)
        XCTAssertNil(row?["revoked"]?.number)

        let told = await device.engine.unpair()
        XCTAssertTrue(told)
        status = await device.engine.status
        XCTAssertEqual(status.state, .unpaired)
        row = try await listed(client)
        XCTAssertNotNil(row?["revoked"]?.number, "the hub still lists the client as good: \(row?.text ?? "not listed")")
        // The token is of no use any more, and the records stay on both sides.
        let other = try await hub.otherClient()
        let there = try await other.api.record(id: "kept")
        XCTAssertEqual(there.source, client)
        let here = try await device.store.count()
        XCTAssertEqual(here, 1)

        // Pairing again: the hub makes a new client (the old one stays listed, revoked),
        // and nothing is lost or sent twice.
        try await device.pair(with: hub)
        status = await device.engine.sync()
        XCTAssertEqual(status.state, .idle, status.problem ?? "")
        XCTAssertEqual(status.pending, 0)
        let again = try XCTUnwrap(status.link?.client)
        XCTAssertNotEqual(again, client)
        _ = try await device.store.write(entry("kept", "corrected after pairing again", updated: 1791470000))
        status = await device.engine.sync()
        XCTAssertEqual(status.parked, [])                                            // a journal entry may be corrected by another client
        let corrected = try await other.api.record(id: "kept")
        XCTAssertEqual(corrected.source, client)
        XCTAssertEqual(corrected.editor, again)

        // With the hub away, unpairing still unpairs here, soon, and says the hub was not told.
        hub.stop()
        let began = Date()
        let toldAway = await device.engine.unpair()
        XCTAssertFalse(toldAway)
        XCTAssertLessThan(Date().timeIntervalSince(began), SyncEngine.unpairTimeout + 3)
        status = await device.engine.status
        XCTAssertEqual(status.state, .unpaired)
    }

    func testAPageWithHalfASurrogatePairIsStillRead() async throws {
        // A JavaScript client can write half a surrogate pair into a text, and the hub keeps
        // it. Foundation's JSON readers refuse a whole page for one such record; this
        // package's reader takes the page and reads that character as U+FFFD.
        let hub = try hub(), device = try device()
        try await device.pair(with: hub)
        let other = try await hub.otherClient()
        var request = URLRequest(url: URL(string: "http://127.0.0.1:\(hub.clientPort)/v1/records/half")!)
        request.httpMethod = "PUT"
        request.setValue("Bearer \(other.api.token ?? "")", forHTTPHeaderField: "Authorization")
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.httpBody = Data(#"{"id":"half","kind":"journal.entry","time":1791460800,"created":1791460800,"updated":1791460800,"data":{"note":"half \ud83c of a pair"}}"#.utf8)
        let (_, response) = try await URLSession.shared.data(for: request)
        let answer = (response as? HTTPURLResponse)?.statusCode ?? 0
        guard answer == 200 || answer == 201 else {
            throw XCTSkip("the hub refuses half a surrogate pair on write (\(answer)): there is no such page to read")
        }
        _ = try await other.api.put(entry("whole", "an ordinary neighbour on the same page"))
        let before = try await other.api.changes(after: 0).cursor

        var status = await device.engine.sync()
        XCTAssertEqual(status.state, .idle, status.problem ?? "")
        let half = try await device.store.record(id: "half")
        XCTAssertEqual(half?.record.data["note"]?.string, "half \u{FFFD} of a pair")
        let whole = try await device.store.record(id: "whole")
        XCTAssertNotNil(whole)
        // It is not this device's to send back, also when everything is offered again:
        // read the same way twice, it is the same record.
        XCTAssertEqual(status.pending, 0)
        try await device.store.restartLink()
        status = await device.engine.sync()
        XCTAssertEqual(status.state, .idle, status.problem ?? "")
        XCTAssertEqual(status.pending, 0)
        XCTAssertEqual(status.parked, [])
        let after = try await other.api.changes(after: 0).cursor
        XCTAssertEqual(after, before)                                                // the hub's copy was not touched
    }

    func testStayingTheSameWhileItRuns() async throws {
        let hub = try hub(), device = try device()
        let other = try await hub.otherClient()
        try await device.pair(with: hub)
        await device.engine.start()
        await eventually("the first pass") {
            let status = await device.engine.status
            return status.state == .idle && status.link?.synced != nil
        }

        // Written here: on the hub a moment later, without anyone asking.
        _ = try await device.store.write(entry("here", "written while it runs"))
        await eventually("the hub has what was written here") { (try? await other.api.record(id: "here")) != nil }
        // Written there: here as soon as the hub tells.
        _ = try await other.api.put(entry("there", "from the other device"))
        try await eventually("the store has what was written there") { try await device.store.record(id: "there") != nil }
        // And again, both at once.
        _ = try await device.store.write(entry("here-2", "second"))
        _ = try await other.api.put(entry("there-2", "second"))
        try await eventually("both seconds on both sides") {
            let here = try await device.store.record(id: "there-2") != nil
            let there = (try? await other.api.record(id: "here-2")) != nil
            return here && there
        }
        await eventually("nothing waits") {
            let status = await device.engine.status
            return status.pending == 0 && status.state == .idle
        }

        // Many at once from both sides, with passes asked for while the loop holds the feed
        // open: the feed may tell of a record before its own answer is settled. Everything
        // arrives, and then nothing waits and nothing is sent over and over.
        for index in 0..<40 {
            _ = try await device.store.write(entry("burst-\(index)", "from here", time: 1791480000 + Double(index)))
            if index % 4 == 0 { _ = try await other.api.put(entry("burst-there-\(index)", "from there", time: 1791490000 + Double(index))) }
            if index % 5 == 0 { Task { _ = await device.engine.sync() } }
        }
        try await eventually("the burst is on both sides", within: 20) {
            let here = try await device.store.count()
            let there = try await other.api.changes(after: 0, limit: 1000).changes.count
            return here == 54 && there == 54
        }
        await eventually("nothing waits after the burst") {
            let status = await device.engine.status
            return status.pending == 0 && status.state == .idle
        }
        try await Task.sleep(for: .seconds(2))
        let quiet = await device.engine.status
        XCTAssertEqual(quiet.pending, 0)
        XCTAssertEqual(quiet.state, .idle)
        let toSend = try await device.store.pending(limit: 10)
        XCTAssertEqual(toSend.map(\.id), [])

        // The hub goes away and comes back: the loop finds it again by itself.
        hub.stop()
        _ = try await device.store.write(entry("while-away", "written while the hub was off"))
        await eventually("the loop sees the hub is gone") {
            let status = await device.engine.status
            return status.state == .offline
        }
        let back = try self.hub(home: hub.home, port: hub.clientPort)
        let again = try await back.otherClient()
        await eventually("what waited was sent when the hub came back", within: 30) { (try? await again.api.record(id: "while-away")) != nil }
        await device.engine.stop()
    }
}

/// A small deterministic generator, so a failing case can be found again.
struct Generator {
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
