import XCTest
import CoreGraphics
import FractonicaClient
import FractonicaKit
import FractonicaRecords
@testable import Fractonica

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
        JournalDemo.records(around: a).map { StoredRecord($0) }.sorted { ($0.time, $0.id) > ($1.time, $1.id) }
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
        XCTAssertEqual(journal.entries.count, 8)
        journal.activate()
        try await eventually { journal.count == 8 }

        var draft = EntryDraft()
        XCTAssertTrue(draft.isEmpty)
        draft.emoji = " 🔭 "
        draft.text = "  Clear sky tonight.  "
        XCTAssertFalse(draft.isEmpty)
        let saved = await journal.save(draft, at: a, zone: utc)
        XCTAssertTrue(saved)
        try await eventually { journal.count == 9 }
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
        XCTAssertEqual(journal.count, 9)

        // Search narrows what is shown, not what is counted.
        journal.search = "clear SKY"
        try await eventually { journal.entries.count == 1 }
        XCTAssertEqual(journal.entries.first?.id, made.id)
        XCTAssertEqual(journal.count, 9)
        journal.search = ""
        try await eventually { journal.entries.count == 9 }

        await journal.delete(made.id, at: later)
        try await eventually { journal.count == 8 }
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

    func testSevenSigilsOnThePhoneAndEightInTheRail() {
        let phone = ChromePlaces(layout: .phone), desktop = ChromePlaces(layout: .desktop)
        XCTAssertEqual(phone.sigils, [.now, .ladder, .lens, .wave, .sequence, .nuclide, .journal])
        XCTAssertEqual(desktop.sigils, Screen.allCases)
        XCTAssertEqual(Screen.journal.word, "JOURNAL")
        XCTAssertEqual(Screen.hub.word, "HUB")
        // On the phone HUB lights the sigil it is reached from.
        XCTAssertTrue(phone.isLit(.journal, on: .hub))
        XCTAssertTrue(phone.isLit(.journal, on: .journal))
        XCTAssertFalse(phone.isLit(.now, on: .hub))
        XCTAssertFalse(desktop.isLit(.journal, on: .hub))
        XCTAssertTrue(desktop.isLit(.hub, on: .hub))
        XCTAssertEqual(phone.sigil(of: .hub), phone.sigil(of: .journal))
        // The rail's eight stay inside the design, clear of the mode control.
        let frames = desktop.sigils.map { desktop.hitFrame(of: $0) }
        XCTAssertGreaterThan(frames.first?.minY ?? 0, desktop.modeHitFrame(on: .now).maxY)
        XCTAssertLessThanOrEqual(frames.last?.maxY ?? 999, 800)
        for (upper, lower) in zip(frames, frames.dropFirst()) { XCTAssertLessThanOrEqual(upper.maxY, lower.minY) }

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
        let hub = HubPlaces(layout: .phone)
        XCTAssertFalse(hub.back.intersects(phone.modeHitFrame(on: .hub)))
        XCTAssertGreaterThanOrEqual(hub.back.height * 0.88, 38)
        XCTAssertLessThanOrEqual(hub.back.maxY, hub.content.minY + 4)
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
