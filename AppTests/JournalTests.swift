import XCTest
import CoreGraphics
import CoreImage
import CoreImage.CIFilterBuiltins
import FractonicaClient
import FractonicaKit
import FractonicaRecords
@testable import Fractonica
@testable import FractonicaInstruments

/// JOURNAL and HUB: which journal a launch shows, the timeline's reading
/// (every Fractonica word the core's, no Earth text in pure mode), the
/// hub's words, the journal's model on a store in memory, and where the two
/// screens sit in the chrome.
///
/// Nothing here talks to a hub: the link itself is tested in the package
/// (Tools/test-link.sh), against a private hub.
@MainActor
final class JournalTests: XCTestCase {
    private let clock = Catalogue.saros141
    /// SPEC vector A: `… δ#2 ε#7 34η 29ι 8λ`, the Helion Jesse.
    private let a = Instant(unixSeconds: 1_791_460_800)!
    private let utc = TimeZone(identifier: "UTC")!

    private var demo: [StoredRecord] {
        // The journal's own: what the boards sent is FeedTests' matter.
        JournalDemo.records(around: a).filter { $0.kind == JournalEntry.kind }.map { StoredRecord($0) }.sorted { ($0.time, $0.id) > ($1.time, $1.id) }
    }

    // MARK: Which journal

    func testALaunchThatPinsAnythingNeverShowsThePersonsJournal() {
        XCTAssertEqual(JournalSource(.none, hostsTests: false), .live(home: nil))
        // The app that hosts these tests shows none.
        XCTAssertEqual(JournalSource(.none, hostsTests: true), .empty)
        XCTAssertEqual(JournalSource(.none), .empty)
        XCTAssertEqual(JournalSource(LaunchArguments(["--t", "1791460800"]), hostsTests: false), .demo)
        XCTAssertEqual(JournalSource(LaunchArguments(["--screen", "journal"]), hostsTests: false), .demo)
        XCTAssertEqual(JournalSource(LaunchArguments(["--journal", "empty"]), hostsTests: false), .empty)
        XCTAssertEqual(JournalSource(LaunchArguments(["--journal", "live"]), hostsTests: false), .live(home: nil))
        XCTAssertEqual(JournalSource(LaunchArguments(["--journal", "nonsense", "--mode", "earth"]), hostsTests: false), .demo)
        let home = JournalSource(LaunchArguments(["--journal-home", "/tmp/somewhere"]), hostsTests: false)
        XCTAssertEqual(home, .live(home: URL(fileURLWithPath: "/tmp/somewhere", isDirectory: true)))
        XCTAssertEqual(JournalSource(LaunchArguments(["--journal-home", "/tmp/somewhere", "--journal", "demo"]), hostsTests: false), .demo)
        XCTAssertEqual(LaunchArguments(["--screen", "hub"]).screen, .hub)
        XCTAssertEqual(LaunchArguments(["--screen", "journal"]).screen, .journal)
    }

    // MARK: The timeline

    func testTheTimelineIsReadByTheCore() throws {
        let reading = JournalReading.read(demo, clock: clock, mode: .pure, zone: utc)
        XCTAssertEqual(reading.sections.reduce(0) { $0 + $1.rows.count }, 8)
        // Newest first: the Helion of vector A leads, with its name.
        let first = try XCTUnwrap(reading.sections.first)
        let date = try clock.date(at: a)
        XCTAssertEqual(first.helion, "34η")
        XCTAssertEqual(first.helion, date.term(.helion))
        XCTAssertEqual(first.name, "Jesse")
        XCTAssertEqual(first.name, date.helionName)
        XCTAssertEqual(first.nuclide, "δ#2 ε#7")
        XCTAssertEqual(first.pentad, try clock.pentad(at: a).name)
        XCTAssertEqual(first.rows.map(\.id), ["demo-8", "demo-7", "demo-6"])
        // Every row's place is the core's reading of its own time.
        let entries = Dictionary(uniqueKeysWithValues: demo.map { ($0.id, $0) })
        for section in reading.sections {
            for row in section.rows {
                let instant = RecordTime.instant(try XCTUnwrap(entries[row.id]).time)
                let date = try clock.date(at: instant)
                XCTAssertEqual(row.place, "\(date.term(.preon)) \(date.term(.flavon))", row.id)
                XCTAssertEqual(section.helion, date.term(.helion), row.id)
                XCTAssertEqual(section.name, date.helionName, row.id)
            }
        }
        // Helions run downwards, and a band stands only where it changes.
        XCTAssertEqual(reading.sections.map(\.helion), ["34η", "33η", "31η", "29η", "24η"])
        XCTAssertNil(reading.sections[1].nuclide)
        XCTAssertNil(reading.sections[1].pentad)
        var pentad = ""
        for section in reading.sections {
            let entry = try XCTUnwrap(entries[try XCTUnwrap(section.rows.first).id])
            let name = try clock.pentad(at: RecordTime.instant(entry.time)).name
            XCTAssertEqual(section.pentad, name == pentad ? nil : name, section.helion)
            pentad = name
        }
        // What the rows carry of the entries.
        let walk = first.rows[0]
        XCTAssertEqual(walk.emoji, "🌙")
        XCTAssertEqual(walk.title, "Night walk")
        XCTAssertEqual(walk.blobs.count, 2)
        XCTAssertNil(first.rows[1].title)
    }

    func testPureModeCarriesNoEarthText() throws {
        let pure = JournalReading.read(demo, clock: clock, mode: .pure, zone: utc)
        for section in pure.sections {
            XCTAssertNil(section.earth)
            for row in section.rows {
                XCTAssertNil(row.earth)
                XCTAssertFalse(JournalTimeline.spoken(row).contains(":"), JournalTimeline.spoken(row))
            }
        }
        let earth = JournalReading.read(demo, clock: clock, mode: .earth, zone: utc)
        XCTAssertEqual(earth.sections.first?.earth, "THU 8 OCT 2026")
        XCTAssertEqual(earth.sections.first?.rows.first?.earth, "11:56")
        XCTAssertEqual(earth.sections.last?.earth, "TUE 6 OCT 2026")
        // The same Fractonica in both modes.
        XCTAssertEqual(earth.sections.map(\.helion), pure.sections.map(\.helion))
        XCTAssertEqual(earth.sections.flatMap(\.rows).map(\.place), pure.sections.flatMap(\.rows).map(\.place))

        let entry = StoredRecord(JournalEntry(emoji: "🌙", title: "At A", markdown: "Text").record(id: "at-a", time: RecordTime.seconds(a), now: 0))
        let opened = EntryReading.read(entry, clock: clock, mode: .pure, zone: utc)
        XCTAssertEqual(opened.stamp, "α#6 β#4 γ#4 δ#2 ε#7 34η 29ι 8λ")
        XCTAssertEqual(opened.name, "Jesse")
        XCTAssertEqual(opened.pentad, try clock.pentad(at: a).name)
        XCTAssertNil(opened.earth)
        let inEarth = EntryReading.read(entry, clock: clock, mode: .earth, zone: utc)
        XCTAssertEqual(inEarth.stamp, opened.stamp)
        XCTAssertEqual(inEarth.earth, EarthText.dateLine(a, zone: utc))
        XCTAssertTrue(try XCTUnwrap(inEarth.earth).contains("2026"))
    }

    func testAnEntryOutsideTheCatalogueIsSaidSo() {
        // A thousand years ago: before the catalogue's first eclipse.
        let old = StoredRecord(JournalEntry(markdown: "Long ago").record(id: "old", time: -30_000_000_000, now: 0))
        XCTAssertThrowsError(try clock.date(at: RecordTime.instant(old.time)))
        let reading = JournalReading.read([old], clock: clock, mode: .pure, zone: utc)
        XCTAssertEqual(reading.sections.count, 1)
        XCTAssertEqual(reading.sections[0].helion, "")
        XCTAssertTrue(reading.sections[0].name.hasPrefix("OUT OF CATALOGUE"), reading.sections[0].name)
        XCTAssertEqual(reading.sections[0].rows.first?.place, "")
        XCTAssertTrue(EntryReading.read(old, clock: clock, mode: .pure, zone: utc).stamp.hasPrefix("OUT OF CATALOGUE"))
    }

    // MARK: The hub's words

    func testTheHubsReading() throws {
        var status = SyncEngine.Status()
        let unpaired = HubReading.read(status, entries: [], clock: clock, now: a, mode: .pure, zone: utc)
        XCTAssertEqual(unpaired.state, "Not paired")
        XCTAssertFalse(unpaired.isPaired)
        XCTAssertTrue(unpaired.isTrouble)
        XCTAssertNil(unpaired.lastSync)
        XCTAssertEqual(unpaired.name, "")

        // In sync, last agreed one Flavon's worth of seconds before A.
        let before = try XCTUnwrap(Instant(unixSeconds: 1_791_460_800 - 3_600))
        status.state = .idle
        status.link = RemoteLink(hub: "h1", name: "study", address: "http://hub.test:7424", client: "c1", cursor: 9, synced: RecordTime.seconds(before))
        status.pending = 2
        status.parked = [ParkedRecord(id: "demo-8", hash: "x", code: "forbidden", message: "this client may not write journal.entry")]
        let pure = HubReading.read(status, entries: demo, clock: clock, now: a, mode: .pure, zone: utc)
        XCTAssertEqual(pure.state, "In sync")
        XCTAssertTrue(pure.isPaired)
        XCTAssertFalse(pure.isTrouble)
        XCTAssertEqual(pure.name, "study")
        XCTAssertEqual(pure.address, "http://hub.test:7424")
        XCTAssertEqual(pure.waiting, 2)
        // Pure: a span the core wrote, nothing of Earth.
        XCTAssertEqual(pure.lastSync, try clock.span(from: before, to: a).text(maxParts: 2))
        XCTAssertFalse(try XCTUnwrap(pure.lastSync).contains(":"))
        XCTAssertFalse(try XCTUnwrap(pure.lastSync).contains("⊕"))
        XCTAssertEqual(pure.refused.count, 1)
        XCTAssertEqual(pure.refused[0].what, "🌙 Night walk")
        XCTAssertEqual(pure.refused[0].why, "this client may not write journal.entry")
        let earth = HubReading.read(status, entries: demo, clock: clock, now: a, mode: .earth, zone: utc)
        XCTAssertEqual(earth.lastSync, "⊕ 11:00")

        for (state, word, trouble) in [
            (SyncEngine.State.syncing, "Syncing", false), (.offline, "Offline", true), (.revoked, "Revoked", true),
            (.otherHub, "Another hub", true),
        ] {
            status.state = state
            status.problem = "the hub's own words"
            let reading = HubReading.read(status, entries: [], clock: clock, now: a, mode: .pure, zone: utc)
            XCTAssertEqual(reading.state, word)
            XCTAssertEqual(reading.isTrouble, trouble, word)
            XCTAssertEqual(reading.problem, state == .offline || state == .revoked ? "the hub's own words" : nil, word)
        }
    }

    // MARK: The model, on a store in memory

    func testTheDemoJournalIsWrittenAndCorrectedInMemory() async throws {
        let journal = JournalModel(source: .demo, now: a)
        XCTAssertFalse(journal.isLive)
        // Shown at once, before the store has them.
        XCTAssertEqual(journal.entries.count, 13)
        journal.activate()
        try await eventually { journal.count == 13 }

        var draft = EntryDraft()
        XCTAssertTrue(draft.isEmpty)
        draft.emoji = " 🔭 "
        draft.text = "  Clear sky tonight.  "
        XCTAssertFalse(draft.isEmpty)
        let saved = await journal.save(draft, at: a, zone: utc)
        XCTAssertTrue(saved)
        try await eventually { journal.count == 14 }
        let made = try XCTUnwrap(journal.entries.first)
        XCTAssertEqual(made.time, RecordTime.seconds(a))
        XCTAssertEqual(made.zone, utc.identifier)
        XCTAssertEqual(JournalEntry(data: made.data), JournalEntry(emoji: "🔭", markdown: "Clear sky tonight."))

        // Correcting keeps the time and the id, and moves the version on.
        let later = try XCTUnwrap(Instant(unixSeconds: 1_791_460_800 + 600))
        let corrected = await journal.save(EntryDraft(id: made.id, emoji: "🔭", title: "Sky", text: "Clear sky tonight."), at: later, zone: utc)
        XCTAssertTrue(corrected)
        try await eventually { journal.entry(made.id)?.updated == RecordTime.seconds(later) }
        let now = try XCTUnwrap(journal.entry(made.id))
        XCTAssertEqual(now.time, made.time)
        XCTAssertEqual(JournalEntry(data: now.data).title, "Sky")
        XCTAssertEqual(journal.count, 14)

        // Search narrows what is shown, not what is counted.
        journal.search = "clear SKY"
        try await eventually { journal.entries.count == 1 }
        XCTAssertEqual(journal.entries.first?.id, made.id)
        XCTAssertEqual(journal.count, 14)
        journal.search = ""
        try await eventually { journal.entries.count == 14 }

        await journal.delete(made.id, at: later)
        try await eventually { journal.count == 13 }
        XCTAssertNil(journal.entry(made.id))
        // A made-up journal has no hub and asks for no network.
        XCTAssertEqual(journal.status.state, .unpaired)
        journal.lookNearby()
        XCTAssertTrue(journal.nearby.isEmpty)
        journal.rest()
    }

    func testAPhotoIsKeptSmallerAndWithoutItsData() async throws {
        let journal = JournalModel(source: .empty, now: a)
        let added = await journal.addPhoto(try picture(width: 3000, height: 1500))
        let blob = try XCTUnwrap(added)
        XCTAssertEqual(blob.role, "photo")
        XCTAssertEqual(blob.width, PhotoEncoder.longSide)
        XCTAssertEqual(blob.height, PhotoEncoder.longSide / 2)
        XCTAssertTrue(["image/heic", "image/jpeg"].contains(blob.type))
        let url = try XCTUnwrap(journal.files.localURL(for: blob))
        XCTAssertEqual(try SHA256Text.hex(ofFileAt: url), blob.hash)
        // Only pixels were kept: no place and no camera in the file.
        let source = try XCTUnwrap(CGImageSourceCreateWithURL(url as CFURL, nil))
        let properties = CGImageSourceCopyPropertiesAtIndex(source, 0, nil) as? [CFString: Any] ?? [:]
        XCTAssertNil(properties[kCGImagePropertyGPSDictionary])
        XCTAssertNil(properties[kCGImagePropertyTIFFDictionary].flatMap { ($0 as? [CFString: Any])?[kCGImagePropertyTIFFModel] })
        let shown = await journal.loadPicture(blob, large: false)
        XCTAssertNotNil(shown)
        let none = await journal.addPhoto(Data("not a picture".utf8))
        XCTAssertNil(none)
    }

    func testAHubsCodeIsReadFromAPicture() throws {
        let text = "fractonica://pair?hub=http%3A%2F%2Fhub.test%3A7424&code=W9SR-JDWZ"
        // Small and large, straight and askew, and light on dark as a dark
        // terminal shows it.
        let cases: [(scale: CGFloat, turn: CGFloat, inverted: Bool)] = [
            (4, 0, false), (12, 0, false), (6, 0.3, false), (6, -1.2, false), (6, 0, true), (5, 0.2, true),
        ]
        for (scale, turn, inverted) in cases {
            let picture = try qrPicture(text, scale: scale, turnedBy: turn, inverted: inverted)
            let read = PairingScan.payloads(in: picture)
            XCTAssertEqual(read, [text], "scale \(scale), turned \(turn), inverted \(inverted)")
            let link = try XCTUnwrap(PairingScan.link(in: read))
            XCTAssertEqual(link.address.description, "http://hub.test:7424")
            XCTAssertEqual(PairingCode.shown(link.code), "W9SR-JDWZ")
        }
        // A code that is not a hub's is read and passed over; a hub's is found among others.
        let other = PairingScan.payloads(in: try qrPicture("https://example.org/", scale: 6, turnedBy: 0, inverted: false))
        XCTAssertEqual(other, ["https://example.org/"])
        XCTAssertNil(PairingScan.link(in: other))
        XCTAssertNil(PairingScan.link(in: []))
        XCTAssertNil(PairingScan.link(in: ["fractonica://pair?code=W9SR-JDWZ", "code W9SR-JDWZ hub http://hub.test:7424"]))
        XCTAssertEqual(PairingScan.link(in: ["https://example.org/", " \(text)\n"]).map { PairingCode.shown($0.code) }, "W9SR-JDWZ")
        // A picture with no code in it says nothing.
        let blank = try XCTUnwrap(CIContext().createCGImage(CIImage(color: .white).cropped(to: CGRect(x: 0, y: 0, width: 200, height: 200)), from: CGRect(x: 0, y: 0, width: 200, height: 200)))
        XCTAssertEqual(PairingScan.payloads(in: blank), [])

        // What was read fills the form and pairs nothing.
        let journal = JournalModel(source: .empty, now: a)
        journal.pairing.problem = "an earlier try"
        journal.take(scanned: try XCTUnwrap(PairingScan.link(in: [text])))
        XCTAssertEqual(journal.pairing, PairingDraft(address: "http://hub.test:7424", code: "W9SR-JDWZ"))
        XCTAssertEqual(journal.status.state, .unpaired)
    }

    /// A QR code as a picture: `scale` pixels a module, a margin round it.
    private func qrPicture(_ text: String, scale: CGFloat, turnedBy angle: CGFloat, inverted: Bool) throws -> CGImage {
        let filter = CIFilter.qrCodeGenerator()
        filter.message = Data(text.utf8)
        filter.correctionLevel = "M"
        var code = try XCTUnwrap(filter.outputImage).samplingNearest()
            .transformed(by: CGAffineTransform(scaleX: scale, y: scale))
        if inverted { code = code.applyingFilter("CIColorInvert") }
        code = code.transformed(by: CGAffineTransform(rotationAngle: angle))
        let frame = code.extent.insetBy(dx: -8 * scale, dy: -8 * scale).integral
        let ground = CIImage(color: inverted ? .black : .white).cropped(to: frame)
        return try XCTUnwrap(CIContext().createCGImage(code.composited(over: ground), from: frame))
    }

    func testThePairingFormIsFilledAndNeverPairsByItself() async throws {
        let journal = JournalModel(source: .empty, now: a)
        let link = try XCTUnwrap(URL(string: "fractonica://pair?hub=http%3A%2F%2Fhub.test%3A7424&code=W9SR-JDWZ"))
        XCTAssertTrue(journal.take(link: link))
        XCTAssertEqual(journal.pairing.address, "http://hub.test:7424")
        XCTAssertEqual(journal.pairing.code, "W9SR-JDWZ")
        XCTAssertEqual(journal.status.state, .unpaired)
        XCTAssertFalse(journal.take(link: try XCTUnwrap(URL(string: "https://example.org/pair?code=W9SR-JDWZ"))))

        // What `fr records pair` prints, pasted whole.
        journal.pairing = PairingDraft()
        journal.take(pasted: "code 2345-6789 (good for 10 min)\n  hub  http://other.test:7424\n  link fractonica://pair?hub=http%3A%2F%2Fother.test%3A7424&code=2345-6789\n")
        XCTAssertEqual(journal.pairing.address, "http://other.test:7424")
        XCTAssertEqual(journal.pairing.code, "2345-6789")
        journal.take(pasted: "w9srjdwz")
        XCTAssertEqual(journal.pairing.code, "W9SR-JDWZ")
        journal.take(pasted: "what is this")
        XCTAssertNotNil(journal.pairing.problem)

        // A form that cannot be right says why and asks no hub.
        journal.pairing = PairingDraft(address: "", code: "W9SR-JDWZ")
        await journal.pair()
        XCTAssertEqual(journal.pairing.problem, "That is not an address")
        journal.pairing = PairingDraft(address: "hub.test", code: "123")
        await journal.pair()
        XCTAssertEqual(journal.pairing.problem, "A code is 8 letters and digits")
        XCTAssertFalse(journal.pairing.isBusy)
    }

    // MARK: The chrome

    func testTheJournalAndTheHubInTheChrome() {
        let phone = ChromePlaces(layout: .phone), desktop = ChromePlaces(layout: .desktop)
        XCTAssertEqual(Screen.journal.word, "JOURNAL")
        XCTAssertEqual(Screen.hub.word, "HUB")
        // JOURNAL is a tab; HUB is one of the things SETTINGS holds, and
        // lights its sigil (the tabs themselves: `TabsTests`).
        for places in [phone, desktop] {
            XCTAssertTrue(places.isLit(.journal, on: .journal))
            XCTAssertTrue(places.isLit(.settings, on: .hub))
            XCTAssertFalse(places.isLit(.journal, on: .hub))
            XCTAssertEqual(places.sigil(of: .hub), places.sigil(of: .settings))
        }

        // What is pressed on the two screens is clear of the mode control
        // and at least 44 view points each way on a phone drawn at 0.88.
        for layout in [LayoutClass.phone, .desktop] {
            let journal = JournalPlaces(layout: layout), mode = ChromePlaces(layout: layout).modeHitFrame(on: .journal)
            let compose = CGRect(x: journal.compose.x - 24, y: journal.compose.y - 24, width: 48, height: 48)
            for frame in [journal.hubFrame, journal.search.insetBy(dx: 0, dy: -8), compose] {
                XCTAssertFalse(frame.intersects(mode), "\(layout) \(frame)")
                if layout == .phone { XCTAssertGreaterThanOrEqual(min(frame.width, frame.height) * 0.88, 33, "\(frame)") }
            }
            XCTAssertFalse(journal.hubFrame.intersects(journal.search.insetBy(dx: 0, dy: -8)))
            XCTAssertLessThanOrEqual(journal.search.maxX, compose.minX)
            XCTAssertLessThanOrEqual(journal.search.insetBy(dx: 0, dy: -8).maxY, journal.timeline.minY + 4)
        }
        // HUB's way back to SETTINGS, on both arrangements.
        for layout in [LayoutClass.phone, .desktop] {
            let hub = HubPlaces(layout: layout)
            XCTAssertFalse(hub.back.intersects(ChromePlaces(layout: layout).modeHitFrame(on: .hub)), "\(layout)")
            XCTAssertGreaterThanOrEqual(hub.back.height * 0.88, 38)
            XCTAssertLessThanOrEqual(hub.back.maxY, hub.content.minY + 4)
            XCTAssertLessThanOrEqual(hub.back.maxX, hub.content.maxX)
        }
    }

    func testTheModelStepsNothingOnTheTwoScreens() {
        let model = AppModel(arguments: LaunchArguments(["--t", "1791460800", "--screen", "journal"]))
        XCTAssertEqual(model.screen, .journal)
        XCTAssertEqual(model.journal.source, .demo)
        let focus = model.focus, rung = model.lensLevel, cursor = model.cursor
        model.step(by: 1)
        model.screen = .hub
        model.step(by: -1)
        XCTAssertEqual(model.focus, focus)
        XCTAssertEqual(model.lensLevel, rung)
        XCTAssertEqual(model.cursor, cursor)
    }

    // MARK: Helpers

    private func eventually(_ what: @MainActor () -> Bool, file: StaticString = #filePath, line: UInt = #line) async throws {
        for _ in 0 ..< 400 {
            if what() { return }
            try await Task.sleep(nanoseconds: 10_000_000)
        }
        XCTFail("it did not come true in 4 s", file: file, line: line)
    }

    /// A PNG with a camera model and a place written into it.
    private func picture(width: Int, height: Int) throws -> Data {
        let context = try XCTUnwrap(CGContext(
            data: nil, width: width, height: height, bitsPerComponent: 8, bytesPerRow: 0, space: CGColorSpaceCreateDeviceRGB(),
            bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue))
        context.setFillColor(CGColor(red: 0.2, green: 0.5, blue: 0.7, alpha: 1))
        context.fill(CGRect(x: 0, y: 0, width: width, height: height))
        let image = try XCTUnwrap(context.makeImage())
        let data = NSMutableData()
        let destination = try XCTUnwrap(CGImageDestinationCreateWithData(data, "public.png" as CFString, 1, nil))
        let properties: [CFString: Any] = [
            kCGImagePropertyGPSDictionary: [kCGImagePropertyGPSLatitude: 10.0, kCGImagePropertyGPSLatitudeRef: "N"],
            kCGImagePropertyTIFFDictionary: [kCGImagePropertyTIFFModel: "Test Camera"],
        ]
        CGImageDestinationAddImage(destination, image, properties as CFDictionary)
        XCTAssertTrue(CGImageDestinationFinalize(destination))
        return data as Data
    }
}
