import AVFoundation
import FractonicaClient
import FractonicaKit
import FractonicaRecords
import ImageIO
import XCTest
@testable import Fractonica

/// The old journal (`fractonica/clock`) as it will come from the hub once it
/// is imported there: made-up records of its shape and in its numbers, on a
/// private hub. Nothing here reads the person's own.
@MainActor
final class OldJournalTests: XCTestCase {
    private var hub: TestHub!
    private var home: URL!
    private var journal: JournalModel!
    private let clock = Catalogue.saros141
    private let a = Instant(unixSeconds: 1_791_460_800)!
    private let utc = TimeZone(identifier: "UTC")!

    override func setUp() async throws {
        hub = try TestHub()
        home = FileManager.default.temporaryDirectory.appendingPathComponent("fx-old-\(UUID().uuidString.prefix(8))")
        journal = JournalModel(source: .live(home: home), now: a)
        journal.activate()
    }

    override func tearDown() async throws {
        journal?.rest()
        hub?.remove()
        if let home { try? FileManager.default.removeItem(at: home) }
    }

    func testTheOldJournalComesWholeAndIsKeptAsItWas() async throws {
        let old = try await OldJournal.make(clock: clock, before: a, in: home.appendingPathComponent("made"))
        let (api, _) = try await hub.otherClient(name: "Old journal")
        for (blob, file) in old.files { try await api.uploadBlob(hash: blob.hash, type: blob.type, file: file) }
        for start in stride(from: 0, to: old.records.count, by: 100) {
            let answers = try await api.batch(Array(old.records[start ..< min(start + 100, old.records.count)]))
            XCTAssertEqual(answers.filter { $0.error != nil }.map { "\($0.id): \($0.error?.message ?? "")" }, [])
        }
        XCTAssertEqual(old.records.count, 657)

        // An entry of the phone's own is here already.
        let own = await journal.save(EntryDraft(title: "Mine"), at: a, zone: utc)
        XCTAssertTrue(own)

        // The first pull.
        journal.pairing.address = hub.address.description
        journal.pairing.code = try await hub.pairingCode(scopes: ["read", "write", "search"])
        let started = Date()
        await journal.pair()
        XCTAssertNil(journal.pairing.problem)
        await eventually("the old entries are here", within: 60) { self.journal.count == 622 && self.journal.status.state == .idle && self.journal.status.pending == 0 }
        print("The first pull took \(Date().timeIntervalSince(started)) s")
        XCTAssertEqual(journal.count, 652 - 33 + 2 + 1, "what was deleted stays so; the two dates are shown")
        XCTAssertEqual(journal.entries.count, 622)
        XCTAssertTrue(journal.status.parked.isEmpty)
        // Nothing was fetched but the records: no film, no voice, no photo.
        XCTAssertEqual(fetched(), [])

        // The list, as JOURNAL reads it at every change.
        var reading = JournalReading.read(journal.entries, clock: clock, mode: .earth, zone: utc)
        let clocked = ContinuousClock().measure {
            for _ in 0 ..< 10 { reading = JournalReading.read(journal.entries, clock: clock, mode: .earth, zone: utc) }
        }
        print("Reading 622 entries takes \(clocked / 10)")
        XCTAssertEqual(reading.sections.flatMap(\.rows).count, 622)
        XCTAssertLessThan(clocked / 10, .milliseconds(120))
        XCTAssertFalse(reading.sections.flatMap(\.rows).contains { $0.id.hasPrefix("dispatch.") || $0.id.hasPrefix("worker.") })
        XCTAssertEqual(journal.reading(clock: clock, mode: .earth, zone: utc), reading)
        XCTAssertNotEqual(journal.reading(clock: clock, mode: .pure, zone: utc), reading, "Earth's words are in one of them only")
        // Every row has something to say or to show.
        XCTAssertTrue(reading.sections.flatMap(\.rows).allSatisfy { $0.emoji != nil || $0.title != nil || !$0.text.isEmpty || !$0.blobs.isEmpty })

        // A film's tile asks for its still's thumbnail and for nothing else.
        let film = try entry(old.film)
        let shown = try XCTUnwrap(film.blobs.shown.first)
        XCTAssertTrue(shown.isVideo)
        XCTAssertEqual(film.blobs.shown.count, 1)
        let still = await journal.loadPicture(try XCTUnwrap(shown.poster), large: false)
        XCTAssertNotNil(still)
        XCTAssertNil(journal.files.localURL(for: shown.blob), "a film is fetched when it is opened")
        let file = await journal.file(shown.blob)
        XCTAssertEqual(file?.pathExtension, "mov")
        XCTAssertNotNil(journal.files.localURL(for: shown.blob))

        // A voice, with what was said in it.
        let voice = try entry(old.voice)
        XCTAssertEqual(voice.blobs.shown.map(\.isVoice), [true])
        XCTAssertEqual(voice.blobs.shown.map(\.caption), [nil])
        XCTAssertEqual(voice.transcript, "What was said.")
        let sound = await journal.file(voice.blobs[0])
        XCTAssertGreaterThan(try AVAudioFile(forReading: try XCTUnwrap(sound)).length, 0)

        // A time-lapse: a film from each camera, told apart by name.
        let lapse = try entry(old.lapse)
        XCTAssertEqual(lapse.blobs.shown.map(\.isVideo), [true, true])
        XCTAssertEqual(lapse.blobs.shown.map(\.caption), ["cam-one", "cam-two"])
        XCTAssertTrue(lapse.blobs.shown.allSatisfy { $0.poster != nil })

        // The oldest captures: photos named by camera and Flavon.
        let photos = try entry(old.photos)
        XCTAssertEqual(photos.blobs.shown.map(\.caption), ["front", "back", "front", "back"])
        let photo = await journal.loadPicture(photos.blobs[0], large: false)
        XCTAssertNotNil(photo)

        // Corrected here, each keeps all this app knows nothing of, and the hub hears the rest.
        for id in [old.film, old.voice, old.lapse, old.photos] {
            let before = try XCTUnwrap(journal.entry(id)).record
            let read = try entry(id)
            let saved = await journal.save(
                EntryDraft(id: id, emoji: read.emoji ?? "", title: "Corrected", text: "Corrected here.", blobs: read.blobs), at: .now, zone: utc)
            XCTAssertTrue(saved)
            try await eventually("the hub has it") { try await api.record(id: id).record.data["title"]?.string == "Corrected" }
            let after = try await api.record(id: id).record
            for member in ["capture", "timelapse", "transcript", "emoji"] { XCTAssertEqual(after.data[member], before.data[member], "\(id) \(member)") }
            XCTAssertEqual(after.blobs, before.blobs)
            XCTAssertEqual([after.time, after.end ?? 0, after.created], [before.time, before.end ?? 0, before.created])
            XCTAssertEqual(after.tags, before.tags)
            XCTAssertEqual(after.zone, before.zone)
        }

        // What is no entry is as it was, on both sides.
        for record in old.records where record.kind != JournalEntry.kind {
            let there = try await api.record(id: record.id)
            XCTAssertEqual(there.record.data, record.data, record.kind)
            XCTAssertEqual(there.record.updated, record.updated)
        }
        // And the nodes the old entries tell of are known: none is written as missed again.
        let captured = await journal.captured(since: Instant(unixSeconds: 0)!)
        XCTAssertEqual(captured.count, 522 - 33)
    }

    private func entry(_ id: String) throws -> EntryReading {
        EntryReading.read(try XCTUnwrap(journal.entry(id), id), clock: clock, mode: .pure, zone: utc)
    }

    /// What is kept of the hub's files.
    private func fetched() -> [String] {
        let cache = home.appendingPathComponent("cache")
        return (FileManager.default.enumerator(at: cache, includingPropertiesForKeys: [.isRegularFileKey])?.allObjects ?? [])
            .compactMap { $0 as? URL }.filter { (try? $0.resourceValues(forKeys: [.isRegularFileKey]).isRegularFile) == true }.map(\.lastPathComponent)
    }
}

/// A made-up journal in the old one's shape (`fractonica/clock`,
/// hub/API.md) and in its numbers: 652 entries, of them 33 deleted, 27 with
/// no title, 522 at a node, 12 time-lapses, 51 with a voice; two dates; and
/// the three kinds this app does not show.
@MainActor
private struct OldJournal {
    var records: [Record] = []
    var files: [(BlobRef, URL)] = []
    /// One of each sort.
    var film = "", voice = "", lapse = "", photos = ""

    static func make(clock: Catalogue, before end: Instant, in folder: URL) async throws -> OldJournal {
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        var old = OldJournal()
        func add(_ name: String, _ type: String, width: Int? = nil, height: Int? = nil, duration: Double? = nil) throws -> BlobRef {
            let url = folder.appendingPathComponent(name), data = try Data(contentsOf: url)
            let blob = BlobRef(
                hash: SHA256Text.hex(of: data), type: type, size: data.count, role: BlobType.role(for: type), width: width, height: height,
                duration: duration)
            old.files.append((blob, url))
            return blob
        }
        try await Movie.make(at: folder.appendingPathComponent("reel.mov"), width: 360, height: 640, frames: 24, sound: true)
        try await Movie.make(at: folder.appendingPathComponent("one.mp4"), width: 640, height: 360, frames: 12, sound: false)
        try await Movie.make(at: folder.appendingPathComponent("two.mp4"), width: 640, height: 360, frames: 18, sound: false)
        try picture(folder.appendingPathComponent("reel.jpg"), "public.jpeg", 360, 640, 0.3)
        try picture(folder.appendingPathComponent("lapse.jpg"), "public.jpeg", 640, 360, 0.5)
        try picture(folder.appendingPathComponent("front.heic"), "public.heic", 960, 1280, 0.6)
        try picture(folder.appendingPathComponent("back.heic"), "public.heic", 1280, 960, 0.8)
        try voice(folder.appendingPathComponent("voice.m4a"))
        let reel = try add("reel.mov", "video/quicktime", width: 360, height: 640, duration: 1)
        let one = try add("one.mp4", "video/mp4", width: 640, height: 360, duration: 0.5), two = try add("two.mp4", "video/mp4", width: 640, height: 360, duration: 0.7)
        let reelStill = try add("reel.jpg", "image/jpeg", width: 360, height: 640), lapseStill = try add("lapse.jpg", "image/jpeg", width: 640, height: 360)
        let front = try add("front.heic", "image/heic", width: 960, height: 1280), back = try add("back.heic", "image/heic", width: 1280, height: 960)
        let said = try add("voice.m4a", "audio/mp4", duration: 1)

        func film(_ blob: BlobRef, _ still: BlobRef, _ name: String) -> [BlobRef] {
            var video = blob, poster = still
            (video.name, video.poster, poster.name, poster.role) = (name, still.hash, name, "poster")
            return [video, poster]
        }
        func named(_ blob: BlobRef, _ name: String) -> BlobRef {
            var blob = blob
            blob.name = name
            return blob
        }

        // The nodes before `end`, latest first: each entry stands at one.
        var nodes: [(instant: Instant, kind: String)] = []
        var helion = try clock.cycle(.helion, at: end).index
        while nodes.count < 652 {
            helion -= 1
            let points = try clock.points(.helion, index: helion)
            nodes += [(points.node!, "node"), (points.start!, "start")]
        }
        for index in 0 ..< 652 {
            let (node, kind) = nodes[index], time = RecordTime.seconds(node), made = time + 90
            let id = "00000000-0000-4000-8000-" + String(repeating: "0", count: 12 - "\(index)".count) + "\(index)"
            var record = Record(id: id, kind: JournalEntry.kind, time: time, zone: "Europe/Paris", created: made, updated: made)
            switch index {
            case 0 ..< 522:
                let outcome = index % 9 == 8 ? "missed" : index % 9 == 7 ? "declined" : "answered"
                var capture: JSONObject = [
                    "at": .number(time), "level": "helion", "boundary": .string(kind), "rarity": .string(outcome == "missed" ? "common" : "rare"),
                ]
                // The oldest have no outcome, and photos in place of a film.
                if index < 480 { capture["outcome"] = .string(outcome) }
                record.data = ["markdown": "", "title": .string(outcome.capitalized), "emoji": outcome == "missed" ? "🔴" : "🦑", "capture": .object(capture)]
                record.tags = index % 40 == 0 ? ["sky:full-moon"] : []
                if index >= 480 {
                    record.blobs = [named(front, "front@-1"), named(back, "back@-1"), named(front, "front@0"), named(back, "back@0")]
                    old.photos = id
                    if index >= 504 { record.data["title"] = nil }
                } else if outcome == "answered" {
                    record.blobs = film(reel, reelStill, "reel")
                    if index < 100 { old.film = id }
                } else if outcome == "declined" {
                    record.blobs = [named(front, "front"), named(back, "back")]
                }
            case 522 ..< 534:
                record.id = "timelapse.c_MADEUP.\(1_678_000_000 + index)"
                record.end = time + 18_190
                record.tags = ["timelapse"]
                record.data = [
                    "emoji": "🎞️", "title": "Timelapse", "markdown": "Frames from two cameras.",
                    "timelapse": [
                        "every": 2340, "start": .number(time), "end": .number(time + 18_190), "fps": 30,
                        "cameras": [["camera": "cam-one", "frames": 12, "missed": 0], ["camera": "cam-two", "frames": 18, "missed": 2]],
                    ],
                ]
                record.blobs = film(one, lapseStill, "cam-one") + film(two, lapseStill, "cam-two")
                old.lapse = record.id
            case 534 ..< 585:
                record.data = ["markdown": "", "title": "A voice", "transcript": "What was said."]
                record.blobs = [said]
                old.voice = id
            default:
                record.data = ["markdown": .string("Words **written** down, \(index)."), "emoji": "📝"]
                if index < 642 { record.data["title"] = "A note" }
            }
            // 33 were deleted: a tombstone says when, and nothing of what it was.
            if index < 522, index % 16 == 15 { record = deleted(record) }
            old.records.append(record)
        }
        // Those are 32; the last of the 33 is one that was missed.
        if let last = old.records.firstIndex(where: { !$0.deleted && $0.data["capture"] != nil && $0.blobs.isEmpty }) {
            old.records[last] = deleted(old.records[last])
        }
        let start = RecordTime.seconds(nodes[651].instant)
        func other(_ id: String, _ kind: String, _ data: JSONObject) -> Record {
            Record(id: id, kind: kind, time: start, data: data, created: start, updated: start)
        }
        old.records += [
            other("date-one", "journal.date", ["title": "A day", "emoji": "🎂", "every": "year"]),
            other("date-two", "journal.date", ["title": "Another"]),
            other("dispatch.calls", "dispatch.calls", ["devices": ["one": ["token": "made up"]]]),
            other("dispatch.status", "dispatch.status", ["apns": "ready", "seen": .number(start)]),
            other("worker.status.c_MADEUP", "worker.status", ["name": "Timelapse", "worker": "timelapse", "frames": 211]),
        ]
        return old
    }

    private static func deleted(_ record: Record) -> Record {
        Record(id: record.id, kind: record.kind, time: record.time, zone: record.zone, created: record.created, updated: record.updated + 5, deleted: true)
    }

    private static func picture(_ url: URL, _ type: String, _ width: Int, _ height: Int, _ grey: CGFloat) throws {
        let context = try XCTUnwrap(CGContext(
            data: nil, width: width, height: height, bitsPerComponent: 8, bytesPerRow: 0, space: CGColorSpaceCreateDeviceRGB(),
            bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue))
        context.setFillColor(CGColor(red: grey, green: grey * 0.9, blue: 1 - grey, alpha: 1))
        context.fill(CGRect(x: 0, y: 0, width: width, height: height))
        let file = try XCTUnwrap(CGImageDestinationCreateWithURL(url as CFURL, type as CFString, 1, nil))
        CGImageDestinationAddImage(file, try XCTUnwrap(context.makeImage()), nil)
        XCTAssertTrue(CGImageDestinationFinalize(file))
    }

    private static func voice(_ url: URL) throws {
        let file = try AVAudioFile(forWriting: url, settings: [AVFormatIDKey: kAudioFormatMPEG4AAC, AVSampleRateKey: 44_100, AVNumberOfChannelsKey: 1])
        let buffer = try XCTUnwrap(AVAudioPCMBuffer(pcmFormat: file.processingFormat, frameCapacity: 44_100))
        buffer.frameLength = 44_100
        for frame in 0 ..< 44_100 { buffer.floatChannelData?[0][frame] = sinf(Float(frame) * 0.06) * 0.2 }
        try file.write(from: buffer)
    }
}
