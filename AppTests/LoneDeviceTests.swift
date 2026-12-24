import FractonicaClient
import FractonicaNode
import FractonicaRecords
import XCTest
@testable import FractonicaInstruments

/// The model of the small app Fractonica Device (docs/design/device-app.md):
/// its own pairing, kept without a record store, and the device it is. A
/// private hub, made pictures and a tone; on a Mac, which lends `cam` and `mic`.
@MainActor
final class LoneDeviceTests: XCTestCase {
    private var hub: TestHub!
    private var home: URL!
    private var vault: MemoryVault!
    private var app: LoneDevice!
    private var viewer: StreamViewer?

    override func setUp() async throws {
        hub = try TestHub()
        try await hub.op("network_set", ["ssid": "test-net"])
        home = FileManager.default.temporaryDirectory.appendingPathComponent("fx-lone-\(UUID().uuidString.prefix(8))")
        vault = MemoryVault()
        app = launch()
    }

    override func tearDown() async throws {
        viewer?.close()
        if let app { close(app) }
        XCTAssertFalse(Awake.shared.reasons.contains(.device))
        hub?.remove()
        if let home { try? FileManager.default.removeItem(at: home) }
    }

    /// The app as it is at launch: it looks for no hub on the network.
    private func launch() -> LoneDevice {
        let app = LoneDevice(folder: home, vault: vault, source: .made, looks: false)
        app.activate()
        return app
    }

    /// The program ends; what it keeps stays.
    private func close(_ app: LoneDevice) {
        app.rest()
        app.device.quit()
    }

    private func pair(scopes: [String]? = nil) async throws {
        app.pairing.draft = PairingDraft(address: hub.address.description, code: try await hub.pairingCode(name: "Old phone", scopes: scopes))
        await app.pairing.pair()
        XCTAssertNil(app.pairing.draft.problem)
    }

    private func isDevice() async throws -> String {
        await eventually("the app is a device") { self.app.device.isDevice }
        return try XCTUnwrap(app.device.standing?.alias)
    }

    private var client: JSONValue { .string(app.pairing.link?.client ?? "") }
    private var files: [String] { (try? FileManager.default.subpathsOfDirectory(atPath: home.path)) ?? [] }

    /// Nothing of a pairing is left on the device but its id among the devices.
    private func isForgotten(of hub: String, file: StaticString = #filePath, line: UInt = #line) async {
        XCTAssertNil(app.pairing.link, file: file, line: line)
        XCTAssertNil(vault.read("token." + hub), file: file, line: line)
        await eventually("it is no device", file: file, line: line) { !self.app.device.isDevice && self.app.live.live.isEmpty }
        XCTAssertTrue(app.live.switches.isEmpty, file: file, line: line)
        XCTAssertNil(app.device.standing, file: file, line: line)
        for name in ["link.json", "standing.json", "lent.json"] { XCTAssertFalse(files.contains(name), name, file: file, line: line) }
        XCTAssertFalse(Awake.shared.reasons.contains(.device), file: file, line: line)
    }

    func testPairedItIsADeviceThatLendsNothingYet() async throws {
        XCTAssertNil(app.pairing.link)
        XCTAssertFalse(Awake.shared.reasons.contains(.device), "an app that is no device lets the screen go dark")
        try await pair()
        let alias = try await isDevice()
        XCTAssertEqual(app.pairing.draft, PairingDraft(), "the code is used and gone")
        XCTAssertTrue(Awake.shared.reasons.contains(.device))
        let device = try await hub.op("device_get", ["device": .string(alias)])
        let said = String(describing: device)
        XCTAssertTrue(said.contains(LoneDevice.profile), said)
        XCTAssertEqual(app.live.instruments.map(app.live.access), [.off, .off])
        // The link is kept in a file, the token is not in it, nor in any other.
        let token = try XCTUnwrap(vault.read("token." + (try XCTUnwrap(app.pairing.link?.hub))))
        XCTAssertTrue(files.contains("link.json"))
        for name in files {
            guard let data = try? Data(contentsOf: home.appendingPathComponent(name)) else { continue }
            XCTAssertNil(data.range(of: Data(token.utf8)), "\(name) holds the token")
        }
    }

    func testItComesBackByItself() async throws {
        try await pair()
        let alias = try await isDevice(), id = app.device.deviceID, link = app.pairing.link
        await app.live.setSwitch(true, of: .mic)
        close(app)
        app = launch()
        XCTAssertEqual(app.pairing.link, link)
        let again = try await isDevice()
        XCTAssertEqual(again, alias)
        XCTAssertEqual(app.device.deviceID, id)
        XCTAssertEqual(app.live.switches, [.mic], "a switch stays as it was left")
        // A copy of its files alone, as a phone set up from a backup has them, is not the device.
        close(app)
        vault = MemoryVault()
        app = launch()
        XCTAssertNil(app.pairing.link)
    }

    func testItsCameraIsWatchedAndStopped() async throws {
        try await pair()
        let alias = try await isDevice()
        await app.live.setSwitch(true, of: .cam)
        let viewer = try await StreamViewer(hub, device: alias, instrument: "cam")
        self.viewer = viewer
        await eventually("pictures come") { viewer.seen.pictures > 3 }
        XCTAssertEqual(app.live.live, [.cam])
        app.live.stop()
        await eventually("nothing is live") { self.app.live.live.isEmpty }
        XCTAssertEqual(app.live.switches, [.cam], "STOP ends what streams, not the leave to")
        await app.live.setSwitch(false, of: .cam)
        XCTAssertEqual(app.live.access(of: .cam), .off)
    }

    func testForgettingTellsTheHub() async throws {
        try await pair()
        _ = try await isDevice()
        await app.live.setSwitch(true, of: .cam)
        let link = try XCTUnwrap(app.pairing.link), api = try XCTUnwrap(app.pairing.api())
        await app.pairing.forget()
        await isForgotten(of: link.hub)
        XCTAssertNil(app.pairing.ending, "the hub knows: nothing to say")
        do {
            _ = try await api.me()
            XCTFail("the hub still knows the token")
        } catch let error as HubError {
            XCTAssertTrue(error.isUnauthorized)
        }
    }

    func testForgottenWhileTheHubIsAway() async throws {
        try await pair()
        _ = try await isDevice()
        let link = try XCTUnwrap(app.pairing.link)
        hub.stop()
        await app.pairing.forget()
        await isForgotten(of: link.hub)
        XCTAssertEqual(app.pairing.ending?.contains("could not be told"), true)
    }

    func testTheHubRemovesIt() async throws {
        try await pair()
        _ = try await isDevice()
        await app.live.setSwitch(true, of: .cam)
        let link = try XCTUnwrap(app.pairing.link)
        try await hub.op("client_revoke", ["id": client])
        await eventually("it notices") { self.app.pairing.link == nil }
        await isForgotten(of: link.hub)
        XCTAssertEqual(app.pairing.ending?.contains("removed this device"), true)
        // Paired anew it is a device again, lends nothing, and the page has nothing old to say.
        try await pair()
        _ = try await isDevice()
        XCTAssertNil(app.pairing.ending)
        XCTAssertTrue(app.live.switches.isEmpty)
    }

    func testACodeThatDoesNotLetItBeADevice() async throws {
        try await pair(scopes: ["read"])
        await eventually("the hub says what it may do") { self.app.device.standing != nil }
        XCTAssertEqual(app.device.standing?.mayBeDevice, false)
        XCTAssertFalse(app.device.isDevice)
        // Given the right, it is a device when the app comes to the front again.
        try await hub.op("client_update", ["id": client, "scopes": ["node"]])
        app.rest()
        app.activate()
        _ = try await isDevice()
    }

    func testWhatIsWrongWithTheFormIsSaid() async throws {
        app.pairing.draft = PairingDraft(address: hub.address.description, code: "nothing")
        await app.pairing.pair()
        XCTAssertEqual(app.pairing.draft.problem, "A code is 8 letters and digits")
        app.pairing.draft.code = "ABCD-EFGH"
        await app.pairing.pair()
        XCTAssertNotNil(app.pairing.draft.problem)
        XCTAssertFalse(app.pairing.draft.isBusy)
        XCTAssertNil(app.pairing.link)
        XCTAssertTrue(files.filter { $0.hasSuffix("link.json") }.isEmpty)
        // A pasted link fills the form and pairs nothing.
        let code = try await hub.pairingCode()
        app.pairing.takeIfPasted("ABCD")
        XCTAssertEqual(app.pairing.draft.code, "ABCD-EFGH")
        app.pairing.takeIfPasted("fractonica://pair?hub=\(hub.address.description)&code=\(code)")
        XCTAssertEqual(PairingCode.normalized(app.pairing.draft.code), PairingCode.normalized(code))
        XCTAssertNil(app.pairing.link)
    }

    /// Both apps may be on one phone: the hub has two devices then (D5).
    func testTheBigAppBesideItIsAnotherDevice() async throws {
        try await pair()
        _ = try await isDevice()
        let other = MemoryVault()
        let (link, _) = try await HubLink.pair(
            address: hub.address, code: try await hub.pairingCode(name: "Old phone"), name: "Old phone", platform: "test", vault: other)
        let enrolled = try await XCTUnwrap(link.api(vault: other)).enrol(
            NodeBlock(deviceID: other.nodeID(), board: ThisDevice.board, profile: "fractonica"))
        XCTAssertNotEqual(enrolled.alias, app.device.standing?.alias)
        XCTAssertNotEqual(link.client, app.pairing.link?.client)
        XCTAssertTrue(app.device.isDevice, "the first goes on being there")
    }
}
