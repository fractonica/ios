import FractonicaClient
import FractonicaKit
import FractonicaNode
import FractonicaRecords
import XCTest
@testable import Fractonica
@testable import FractonicaInstruments

/// What the app lends ends with what its hub allows (PHONE-1 stage A): the
/// app's own models, a private hub, windows that watch, made pictures and a
/// tone. It is the Mac's app that runs the tests, so it lends what a Mac
/// lends: `cam` and `mic`. Nothing here opens a real camera or a real microphone.
@MainActor
final class PairingEndsTests: XCTestCase {
    private var hubs: [TestHub] = []
    private var home: URL!
    private var journal: JournalModel!
    private var live: LiveModel!
    private var fleet: FleetModel!
    private var viewers: [StreamViewer] = []

    override func setUp() async throws {
        home = FileManager.default.temporaryDirectory.appendingPathComponent("fx-ends-\(UUID().uuidString.prefix(8))")
        journal = JournalModel(source: .live(home: home), now: .now)
        live = LiveModel(source: .made, folder: FleetModel.folder(of: journal))
        fleet = FleetModel(source: .live, journal: journal, live: live, now: .now)
        journal.activate()
        fleet.activate()
    }

    override func tearDown() async throws {
        viewers.forEach { $0.close() }
        await journal?.unpair()
        await eventually("the node ends") { !self.fleet.isDevice }
        fleet?.device.quit()
        journal?.rest()
        hubs.forEach { $0.remove() }
        if let home { try? FileManager.default.removeItem(at: home) }
    }

    private func startHub() async throws -> TestHub {
        let hub = try TestHub()
        hubs.append(hub)
        try await hub.op("network_set", ["ssid": "test-net"])
        return hub
    }

    private func pair(with hub: TestHub) async throws {
        journal.pairing.address = hub.address.description
        journal.pairing.code = try await hub.pairingCode()
        await journal.pair()
        XCTAssertNil(journal.pairing.problem)
        await eventually("the app is a device") { self.fleet.isDevice }
    }

    /// Both switched on, and a window of each that shows and hears something.
    private func stream(to hub: TestHub) async throws {
        for instrument in [LiveInstrument.cam, .mic] { await live.setSwitch(true, of: instrument) }
        let alias = try XCTUnwrap(fleet.standing?.alias)
        let cam = try await StreamViewer(hub, device: alias, instrument: "cam"), mic = try await StreamViewer(hub, device: alias, instrument: "mic", hears: true)
        viewers = [cam, mic]
        await eventually("a picture and a sound come") { cam.seen.pictures > 3 && mic.seen.samples > 9600 }
        XCTAssertEqual(live.live, [.cam, .mic])
        XCTAssertTrue(Awake.shared.reasons.contains(.live), "the screen stays on")
    }

    private var client: JSONValue { .string(fleet.standing?.client ?? "") }
    private var kept: URL { FleetModel.folder(of: journal)!.appendingPathComponent("lent.json") }

    /// Nothing is lent any more: no switch, no live line, nothing kept, nothing sent.
    private func nothingIsLent(file: StaticString = #filePath, line: UInt = #line) async throws {
        await eventually("the live line goes", file: file, line: line) { self.live.live.isEmpty }
        await eventually("the switches are off", file: file, line: line) { self.live.switches.isEmpty }
        XCTAssertFalse(Awake.shared.reasons.contains(.live), file: file, line: line)
        XCTAssertFalse(FileManager.default.fileExists(atPath: kept.path), file: file, line: line)
        let seen = viewers.map { $0.seen.pictures + $0.seen.samples }
        try await Task.sleep(for: .seconds(1))
        XCTAssertEqual(viewers.map { $0.seen.pictures + $0.seen.samples }, seen, "the windows get nothing more", file: file, line: line)
        // Nobody to lend to: DEVICE says so, and its switches cannot be turned.
        let reading = DeviceReading.read(live, isLent: fleet.standing?.mayBeDevice == true)
        XCTAssertEqual(reading.state, "NOT PAIRED", file: file, line: line)
        XCTAssertFalse(reading.lines.contains { $0.canSwitch }, file: file, line: line)
    }

    func testTheHubRevokesTheAppWhileItIsLive() async throws {
        let hub = try await startHub()
        try await pair(with: hub)
        try await stream(to: hub)
        try await hub.op("client_revoke", ["id": client])
        try await nothingIsLent()
        XCTAssertEqual(journal.status.state, .revoked)
        XCTAssertFalse(fleet.isDevice)
        await eventually("the windows wait") { self.viewers.allSatisfy { $0.seen.said.last == "waiting offline" } }
        print("The windows heard", viewers.map(\.seen.said))
        // Paired anew it is a device again, and lends nothing by itself.
        try await pair(with: hub)
        XCTAssertTrue(live.switches.isEmpty)
        try await stream(to: hub)
    }

    func testTheHubTakesTheRightToBeADeviceWhileItIsLive() async throws {
        let hub = try await startHub()
        try await pair(with: hub)
        try await stream(to: hub)
        try await hub.op("client_update", ["id": client, "scopes": ["read", "write", "search", "devices"]])
        try await nothingIsLent()
        XCTAssertEqual(fleet.standing?.mayBeDevice, false)
        XCTAssertTrue(fleet.showsTab, "it still sees the boards")
        // Given back, it is a device again as soon as the hub is asked (Sync now).
        try await hub.op("client_update", ["id": client, "scopes": ["read", "write", "search", "devices", "node"]])
        fleet.askAgain()
        await eventually("it is a device again") { self.fleet.isDevice }
        XCTAssertTrue(live.switches.isEmpty)
    }

    func testUnpairedInTheAppWhileItIsLive() async throws {
        let hub = try await startHub()
        try await pair(with: hub)
        try await stream(to: hub)
        await journal.unpair()
        try await nothingIsLent()
        XCTAssertFalse(fleet.isDevice)
    }

    /// PAIR ANEW with the same hub keeps the client: what was lent goes on.
    /// Only what the new code allows is another matter.
    func testPairedAnewWithTheSameHubWhileItIsLive() async throws {
        let hub = try await startHub()
        try await pair(with: hub)
        try await stream(to: hub)
        let before = fleet.standing?.client
        try await pair(with: hub)
        XCTAssertEqual(fleet.standing?.client, before)
        XCTAssertEqual(live.switches, [.cam, .mic])
        let seen = viewers[0].seen.pictures
        await eventually("pictures go on") { self.viewers[0].seen.pictures > seen + 10 }
        // A code that allows the journal only.
        journal.pairing.address = hub.address.description
        journal.pairing.code = try await hub.pairingCode(scopes: ["read", "write"])
        await journal.pair()
        try await nothingIsLent()
        XCTAssertFalse(fleet.showsTab)
        XCTAssertFalse(fleet.isDevice)
    }

    /// PAIR ANEW with another one: the node leaves the one hub for the other.
    func testPairedWithAnotherHubWhileItIsLive() async throws {
        let one = try await startHub(), other = try await startHub()
        try await pair(with: one)
        try await stream(to: one)
        let before = fleet.standing?.client
        journal.pairing.address = other.address.description
        journal.pairing.code = try await other.pairingCode()
        await journal.pair()
        await eventually("nothing is lent") { self.live.switches.isEmpty && self.live.live.isEmpty }
        await eventually("the other hub knows it") { self.fleet.standing.map { $0.client != before && $0.alias != nil } ?? false }
        let alias = try XCTUnwrap(fleet.standing?.alias)
        try await eventually("it is a device of the other hub") {
            try await other.op("device_get", ["device": .string(alias)])["presence"]?.string == "online"
        }
        try await stream(to: other)
    }
}
