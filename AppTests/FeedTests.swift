import CoreGraphics
import FractonicaClient
import FractonicaKit
import FractonicaRecords
import ImageIO
import XCTest
@testable import Fractonica

/// What boards send to the hub's Feed, in JOURNAL: read in both modes, shown
/// among the journal's entries, chosen by the three words, and the same as
/// on a private hub that writes and deletes such entries.
@MainActor
final class FeedTests: XCTestCase {
    private let clock = Catalogue.saros141
    /// SPEC vector A.
    private let a = Instant(unixSeconds: 1_791_460_800)!
    private let utc = TimeZone(identifier: "UTC")!

    private func sent(_ type: String, _ data: JSONObject, lasts: Double? = nil, text: String? = nil) -> StoredRecord {
        let time = RecordTime.seconds(a)
        return StoredRecord(Record(id: type, kind: "feed.\(type)", time: time, end: lasts.map { time + $0 }, data: data, text: text, created: time, updated: time))
    }

    private func words(_ record: StoredRecord, _ mode: DisplayMode) -> EntryWords { EntryWords.read(record, clock: clock, mode: mode) }

    // MARK: Read

    func testAPhotoSaysWhoSentIt() throws {
        let photo = sent("photo", ["medium": "photo", "emoji": "🌿", "title": "The garden", "alias": "garden-cam", "instance": "cam", "cap": "fr.camera"], text: "Said by its capture")
        let reading = JournalReading.read([photo], clock: clock, mode: .pure, zone: utc)
        let row = try XCTUnwrap(reading.sections.first?.rows.first)
        XCTAssertEqual(reading.sections.first?.helion, "34η")
        XCTAssertEqual(row.source, "garden-cam · photo")
        XCTAssertEqual([row.emoji, row.title, row.text], ["🌿", "The garden", "Said by its capture"])
        XCTAssertEqual(JournalTimeline.spoken(row), "29ι 8λ, garden-cam · photo, 🌿, The garden, Said by its capture")
        let opened = EntryReading.read(photo, clock: clock, mode: .pure, zone: utc)
        XCTAssertEqual(opened.source, "garden-cam · cam · photo")
        // The hub refuses a device that changes what it did not write.
        XCTAssertFalse(opened.canEdit)
        XCTAssertFalse(opened.canDelete)
        let own = EntryReading.read(StoredRecord(JournalEntry(markdown: "Mine").record(time: 0, now: 0)), clock: clock, mode: .pure, zone: utc)
        XCTAssertTrue(own.canEdit && own.canDelete)
        XCTAssertNil(own.source)
    }

    func testAValueHasItsUnitInEarthModeOnly() throws {
        let value = sent("value", ["medium": "value", "alias": "scale", "instance": "scale", "cap": "fr.scale", "member": "weight_mg", "unit": "mg", "measures": "weight", "value": 412_500])
        let pure = try XCTUnwrap(words(value, .pure).feed?.measure), earth = try XCTUnwrap(words(value, .earth).feed?.measure)
        XCTAssertEqual(pure.name, "weight")
        XCTAssertEqual(pure.text, Fractonica.count(412_500))
        XCTAssertNil(pure.earth)
        XCTAssertEqual(earth.text, pure.text)
        XCTAssertEqual(earth.earth, "⊕ \(Fractonica.count(412_500)) mg")
        // A share is light and no number; a length of time is the core's span.
        let share = try XCTUnwrap(words(sent("value", ["medium": "value", "cap": "fr.battery", "member": "percent", "unit": "%", "value": 40]), .pure).feed?.measure)
        XCTAssertEqual(share.share, 0.4)
        XCTAssertNil(share.text)
        let long = try XCTUnwrap(words(sent("value", ["medium": "value", "cap": "fr.button", "member": "held_ms", "unit": "ms", "value": 60_000]), .pure).feed?.measure)
        XCTAssertEqual(long.text, ShimCoreGaps.span(ofMicroseconds: 60_000_000, clock, at: a)?.text(maxParts: 2))
        XCTAssertFalse(try XCTUnwrap(long.text).contains("s"))
        // A value nobody told is no number.
        XCTAssertNil(words(sent("value", ["medium": "value", "value": "high"]), .pure).feed?.measure)
    }

    func testACurveIsLaidFromItsLeastToItsGreatest() throws {
        let curve = sent("curve", ["medium": "curve", "cap": "fr.battery", "member": "mv", "unit": "mV", "measures": "battery voltage",
                                   "points": [[3_700, 3_750, 3_800, 4], .null, [3_800, 3_850, 3_900, 4]]], lasts: 3_600)
        let pure = try XCTUnwrap(words(curve, .pure).feed), measure = try XCTUnwrap(pure.measure)
        XCTAssertEqual(measure.curve, [.init(least: 0, mean: 0.25, greatest: 0.5), nil, .init(least: 0.5, mean: 0.75, greatest: 1)])
        XCTAssertEqual(measure.text, "\(Fractonica.count(3_700)) … \(Fractonica.count(3_900))")
        XCTAssertNil(measure.earth)
        XCTAssertEqual(pure.span, try clock.span(from: a, to: Instant(unixSeconds: 1_791_460_800 + 3_600)!).text(maxParts: 2))
        let earth = try XCTUnwrap(words(curve, .earth).feed?.measure)
        XCTAssertEqual(earth.earth, "⊕ \(Fractonica.count(3_700)) mV … \(Fractonica.count(3_900)) mV")
        // One that never moved is a level line in the middle, and says its value once.
        let level = try XCTUnwrap(words(sent("curve", ["medium": "curve", "cap": "fr.battery", "member": "mv", "unit": "mV", "points": [[5, 5, 5, 1]]]), .earth).feed?.measure)
        XCTAssertEqual(level.curve, [.init(least: 0.5, mean: 0.5, greatest: 0.5)])
        XCTAssertEqual(level.text, "5")
        XCTAssertEqual(level.earth, "⊕ 5 mV")
        // One with nothing heard has nothing to draw.
        XCTAssertNil(words(sent("curve", ["medium": "curve", "points": [.null, .null]]), .pure).feed?.measure)
    }

    func testAFilmAndADateOfThePersons() throws {
        let film = try XCTUnwrap(words(sent("sky_watch", ["medium": "timelapse", "alias": "roof", "frames": 1_200], lasts: 7_200), .pure).feed)
        XCTAssertEqual(film.source, "roof · sky watch")
        XCTAssertEqual(film.pictures, "\(Fractonica.count(1_200)) pictures")
        XCTAssertNotNil(film.span)
        // The hub's Feed shows every kind of the journal's: a date the person keeps too.
        let date = StoredRecord(Record(id: "d", kind: "journal.date", time: 0, data: ["emoji": "🎂", "title": "Born", "text": "At noon"], created: 0, updated: 0))
        let opened = EntryReading.read(date, clock: clock, mode: .pure, zone: utc)
        XCTAssertEqual([opened.source, opened.title, opened.text], ["date", "Born", "At noon"])
        XCTAssertFalse(opened.canEdit, "the composer writes journal entries")
        XCTAssertTrue(opened.canDelete)
    }

    // MARK: Chosen

    func testTheThreeWordsChooseWhoseEntriesAreShown() async throws {
        let journal = JournalModel(source: .demo, now: a)
        XCTAssertTrue(journal.hasSent)
        XCTAssertEqual(journal.entries.count, 13)
        journal.activate()
        journal.showing = .boards
        await eventually("the boards' alone") { journal.count == 5 }
        XCTAssertEqual(journal.entries.map(\.id), ["demo-photo", "demo-film", "demo-recording", "demo-value", "demo-curve"])
        journal.search = "garden"
        await eventually("found among them") { journal.entries.map(\.id) == ["demo-photo"] }
        XCTAssertEqual(journal.count, 5)
        journal.search = ""
        journal.showing = .journal
        await eventually("the journal's alone") { journal.entries.count == 8 && journal.count == 8 }
        // What is written while only the boards' are shown is seen.
        journal.showing = .boards
        await eventually("the boards' again") { journal.count == 5 }
        let saved = await journal.save(EntryDraft(text: "New"), at: a, zone: utc)
        XCTAssertTrue(saved)
        XCTAssertEqual(journal.showing, .all)
        await eventually("all") { journal.entries.count == 14 }
        // Without a board's entry there is nothing to choose.
        XCTAssertFalse(JournalModel(source: .empty, now: a).offersChoice)
    }

    // MARK: The same as on the hub

    func testTheHubsFeedIsHere() async throws {
        let hub = try TestHub()
        let home = FileManager.default.temporaryDirectory.appendingPathComponent("fx-feed-\(UUID().uuidString.prefix(8))")
        let journal = JournalModel(source: .live(home: home), now: a)
        journal.activate()
        defer {
            journal.rest()
            hub.remove()
            try? FileManager.default.removeItem(at: home)
        }
        // A picture that a board took, sent before the phone was paired.
        let picture = try jpeg(), file = home.appendingPathComponent("picture.jpg")
        try picture.write(to: file)
        let hash = SHA256Text.hex(of: picture)
        let (api, _) = try await hub.otherClient(name: "Uploads")
        try await api.uploadBlob(hash: hash, type: "image/jpeg", file: file)
        func send(_ id: String, _ type: String, _ data: JSONObject, before: Double, blobs: [JSONValue] = []) async throws {
            // The hub's own op: the record is `c_local`'s, as a capture's is.
            let answer = try await hub.op("record_put", [
                "id": .string(id), "kind": .string("feed.\(type)"), "time": .number(RecordTime.seconds(a) - before), "data": .object(data), "blobs": .array(blobs),
            ])
            XCTAssertEqual(answer["record"]?["source"]?.string, "c_local")
        }
        try await send(
            "photo", "photo", ["medium": "photo", "title": "The garden", "alias": "garden-cam", "instance": "cam", "cap": "fr.camera"], before: 60,
            blobs: [["hash": .string(hash), "type": "image/jpeg", "size": .number(Double(picture.count)), "role": "photo", "width": 80, "height": 60]])

        journal.pairing.address = hub.address.description
        journal.pairing.code = try await hub.pairingCode()
        await journal.pair()
        XCTAssertNil(journal.pairing.problem)
        await eventually("the photo is here") { journal.entries.map(\.id) == ["photo"] }
        XCTAssertTrue(journal.hasSent)
        let blob = try XCTUnwrap(journal.entries.first?.blobs.first)
        let small = await journal.loadPicture(blob, large: false), large = await journal.loadPicture(blob, large: true)
        XCTAssertNotNil(small)
        XCTAssertEqual(large?.width, 80)

        // One that is sent while the app is in front comes by itself, in its place among the rest.
        let own = await journal.save(EntryDraft(title: "Mine"), at: a, zone: utc)
        XCTAssertTrue(own)
        try await send("value", "value", ["medium": "value", "alias": "scale", "cap": "fr.scale", "member": "weight_mg", "unit": "mg", "value": 5], before: 30)
        await eventually("the value is here") { journal.entries.count == 3 && journal.entries[1].id == "value" }
        await eventually("mine is there") { journal.status.pending == 0 && journal.status.state == .idle }

        // The two lists are the same, in the same order.
        let feed = try await hub.op("feed_list", ["limit": 50])
        XCTAssertEqual(feed["records"]?.array?.compactMap { $0["id"]?.string }, journal.entries.map(\.id))

        // What is deleted there is gone here, and with the last of them the choice.
        for id in ["photo", "value"] { try await hub.op("record_delete", ["id": .string(id)]) }
        await eventually("they are gone") { journal.entries.count == 1 && !journal.offersChoice }
        XCTAssertTrue(journal.status.parked.isEmpty)
    }

    private func jpeg() throws -> Data {
        let context = try XCTUnwrap(CGContext(
            data: nil, width: 80, height: 60, bitsPerComponent: 8, bytesPerRow: 0, space: CGColorSpaceCreateDeviceRGB(),
            bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue))
        context.setFillColor(CGColor(red: 0.2, green: 0.5, blue: 0.3, alpha: 1))
        context.fill(CGRect(x: 0, y: 0, width: 80, height: 60))
        let data = NSMutableData()
        let destination = try XCTUnwrap(CGImageDestinationCreateWithData(data, "public.jpeg" as CFString, 1, nil))
        CGImageDestinationAddImage(destination, try XCTUnwrap(context.makeImage()), nil)
        XCTAssertTrue(CGImageDestinationFinalize(destination))
        return data as Data
    }
}
