import FractonicaClient
import FractonicaKit
import FractonicaRecords
import XCTest
@testable import Fractonica
@testable import FractonicaInstruments

/// Watching and taking with a private hub (WATCH-1): one app lends made
/// pictures and a tone, another watches them with the app's own models, has a
/// photo, a film and a recording taken, finds them in its journal and
/// deletes them. No real camera or microphone, and no sound.
@MainActor
final class WatchHubTests: XCTestCase {
    /// An app as it is at launch, in a folder of its own.
    private final class Phone {
        let home = FileManager.default.temporaryDirectory.appendingPathComponent("fx-watching-\(UUID().uuidString.prefix(8))")
        let journal: JournalModel
        let live: LiveModel
        let fleet: FleetModel
        let watch: WatchModel

        @MainActor
        init() {
            let journal = JournalModel(source: .live(home: home), now: .now)
            live = LiveModel(source: .made, folder: FleetModel.folder(of: journal), table: .phone)
            let fleet = FleetModel(source: .live, journal: journal, live: live, now: .now)
            let engine = journal.engine
            watch = WatchModel(
                hub: PairedWatchHub { await engine.api() }, folder: FleetModel.folder(of: journal), clock: Catalogue.saros141,
                owner: { fleet.standing.map { ($0.hub, $0.client) } })
            (self.journal, self.fleet) = (journal, fleet)
            journal.activate()
            fleet.activate()
        }

        @MainActor
        func pair(with hub: TestHub, name: String, scopes: [String]? = nil) async throws {
            journal.pairing.address = hub.address.description
            journal.pairing.code = try await hub.pairingCode(name: name, scopes: scopes)
            await journal.pair()
            XCTAssertNil(journal.pairing.problem)
        }

        @MainActor
        func leave() async {
            watch.rest()
            await journal.unpair()
            await eventually("the node ends") { !self.fleet.isDevice }
            fleet.device.quit()
            journal.rest()
            try? FileManager.default.removeItem(at: home)
        }
    }

    private var hubs: [TestHub] = []
    private var lender: Phone!
    private var phone: Phone!

    override func setUp() async throws {
        hubs = [try TestHub()]
        try await hubs[0].op("network_set", ["ssid": "test-net"])
        lender = Phone()
        phone = Phone()
        try await lender.pair(with: hubs[0], name: "Lens")
        await eventually("the lender is a device") { self.lender.fleet.isDevice }
        // What an app needs to watch and to take is `devices`. (A process has room for one node only.)
        try await phone.pair(with: hubs[0], name: "Phone", scopes: ["read", "write", "devices"])
        await eventually("the phone sees the boards") { self.phone.fleet.showsTab }
        for instrument in [LiveInstrument.back, .mic] { await lender.live.setSwitch(true, of: instrument) }
        phone.watch.activate()
    }

    override func tearDown() async throws {
        await phone?.leave()
        await lender?.leave()
        hubs.reversed().forEach { $0.remove() }
    }

    private func target(_ instrument: String, _ capability: String) -> WatchTarget {
        WatchTarget(board: lender.fleet.deviceID, instrument: instrument, capability: capability)
    }

    /// What was taken is in the phone's journal, and can be deleted there and with it on the hub.
    private func isInTheJournalAndDeletable(_ entry: String?, medium: FeedEntry.Medium) async throws -> StoredRecord {
        let id = try XCTUnwrap(entry)
        await eventually("the \(medium) is in the journal") { self.phone.journal.entry(id) != nil }
        let record = try XCTUnwrap(phone.journal.entry(id)), client = phone.journal.status.link?.client
        XCTAssertEqual(FeedEntry(record.record)?.medium, medium)
        XCTAssertEqual(record.source, client)
        XCTAssertTrue(EntryReading.read(record, client: client, clock: .saros141, mode: .pure, zone: .gmt).canDelete)
        await phone.journal.delete(id, at: .now)
        try await eventually("the \(medium) is gone on the hub") {
            let answer = try await self.hubs[0].op("record_get", ["id": .string(id)])
            return answer["record"]?["deleted"]?.bool == true || answer["deleted"]?.bool == true
        }
        XCTAssertTrue(phone.journal.status.parked.isEmpty)
        return record
    }

    func testAPhotoAndAFilmOfWhatIsWatched() async throws {
        let camera = target("back", "fr.camera"), watch = phone.watch
        watch.show(camera)
        await eventually("the picture is live") { watch.frame.image != nil && watch.state.phase == .live }
        let image = try XCTUnwrap(watch.frame.image)
        XCTAssertGreaterThan(image.height, image.width, "it is held upright")
        watch.take("photo")
        await eventually("a photo", within: 30) { watch.outcomes[camera] != nil }
        XCTAssertNil(watch.outcomes[camera]?.problem)
        XCTAssertEqual(watch.state.phase, .live, "the picture goes on")
        let photo = try await isInTheJournalAndDeletable(watch.outcomes[camera]?.entry, medium: .photo)
        XCTAssertNotNil(FeedEntry(photo.record)?.emoji, "a random one")

        // The film goes on while the app is left, and is stopped on return.
        watch.take("video")
        await eventually("it films") { watch.recording(of: camera) != nil }
        try await Task.sleep(for: .seconds(2))
        watch.rest()
        try await Task.sleep(for: .seconds(2))
        watch.activate()
        let film = try XCTUnwrap(watch.recording(of: camera))
        await eventually("the picture is back") { watch.state.phase == .live }
        watch.finish(film)
        await eventually("a film", within: 40) { watch.outcomes[camera] != nil }
        XCTAssertNil(watch.outcomes[camera]?.problem)
        let record = try await isInTheJournalAndDeletable(watch.outcomes[camera]?.entry, medium: .video)
        let lasted = try XCTUnwrap(record.end) - record.time
        XCTAssertGreaterThan(lasted, 3, "also while the app was away")
        XCTAssertLessThan(lasted, 15)
    }

    func testARecordingOfWhatIsHeard() async throws {
        let microphone = target("mic", "fr.audio_in"), watch = phone.watch
        watch.show(microphone)
        try await Task.sleep(for: .seconds(1))
        XCTAssertFalse(lender.live.live.contains(.mic), "nobody asked for it")
        watch.listen(true)
        await eventually("it is heard") { watch.frame.heard > 5 && watch.state.phase == .live }
        XCTAssertGreaterThan(try XCTUnwrap(watch.frame.trace.levels.compactMap { $0 }.last), 0.5, "the tone is loud")
        watch.take("audio")
        await eventually("it records") { watch.recording(of: microphone) != nil }
        try await Task.sleep(for: .seconds(3))
        watch.finish(try XCTUnwrap(watch.recording(of: microphone)))
        await eventually("a recording", within: 30) { watch.outcomes[microphone] != nil }
        XCTAssertNil(watch.outcomes[microphone]?.problem)
        let id = try XCTUnwrap(watch.outcomes[microphone]?.entry)
        await eventually("it is in the journal") { self.phone.journal.entry(id) != nil }
        let entry = try XCTUnwrap(phone.journal.entry(id)), blob = try XCTUnwrap(entry.blobs.shown.first)
        XCTAssertTrue(blob.isVoice)
        let feed = try XCTUnwrap(EntryWords.read(entry, clock: .saros141, mode: .pure).feed)
        XCTAssertFalse(feed.levels.isEmpty)
        XCTAssertGreaterThan(feed.levels.max() ?? 0, 0.3)
        XCTAssertNotNil(feed.span)
        // It plays: its file comes from the hub.
        let file = await phone.journal.file(blob.blob)
        XCTAssertNotNil(file)
        print("The recording:", blob.blob.type, blob.blob.size, "bytes,", feed.span ?? "")
        _ = try await isInTheJournalAndDeletable(id, medium: .audio)
    }

    func testTheHubIsRestartedWhileItIsWatched() async throws {
        let camera = target("back", "fr.camera"), watch = phone.watch
        watch.show(camera)
        await eventually("the picture is live") { watch.state.phase == .live }
        watch.take("video")
        await eventually("it films") { watch.recording(of: camera) != nil }
        let first = hubs[0]
        first.stop()
        await eventually("it says so") { watch.state.phase == .lost }
        XCTAssertNotNil(watch.frame.image, "the last picture stays")
        hubs.append(try TestHub(home: first.home, port: first.clientPort, nodePorts: first.nodePorts))
        await eventually("the picture is back by itself", within: 40) { watch.state.phase == .live }
        // Nothing is left of the film: it is said, not waited for.
        await eventually("the film is over", within: 40) { watch.outcomes[camera]?.problem == TakingOutcome.thrownAway }
        XCTAssertNil(watch.recording(of: camera))
    }

    func testANamedCaptureIsRunFromItsPage() async throws {
        let camera = target("back", "fr.camera"), watch = phone.watch, alias = try XCTUnwrap(lender.fleet.standing?.alias)
        try await hubs[0].op("capture_set", ["name": "sky", "device": .string(alias), "take": "photo", "from": "back", "title": "The sky"])
        watch.show(camera)
        await eventually("it is offered") { watch.captures(of: camera).map(\.name) == ["sky"] }
        watch.run(try XCTUnwrap(watch.captures(of: camera).first))
        await eventually("it was taken", within: 30) { watch.outcomes[camera] != nil }
        XCTAssertNil(watch.outcomes[camera]?.problem)
        let id = try XCTUnwrap(watch.outcomes[camera]?.entry)
        await eventually("it is in the journal") { self.phone.journal.entry(id) != nil }
        let entry = try XCTUnwrap(phone.journal.entry(id))
        XCTAssertEqual(FeedEntry(entry.record)?.title, "The sky")
        // The owner's capture is the hub's own: it is deleted there.
        XCTAssertFalse(EntryReading.read(entry, client: phone.journal.status.link?.client, clock: .saros141, mode: .pure, zone: .gmt).canDelete)
    }
}
