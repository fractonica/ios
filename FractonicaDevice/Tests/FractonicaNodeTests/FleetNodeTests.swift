import Foundation
import XCTest
import FractonicaClient
import FractonicaNode
import FractonicaRecords

/// The node against a private hub: a real session over loopback, never the lab hub. One node a
/// process, so the tests run one after the other (XCTest does).
@MainActor
final class FleetNodeTests: XCTestCase {
    private var hub: TestHub!
    private var api: HubAPI!
    private var folder: URL!
    private var node: FleetNode!
    private let block = NodeBlock(deviceID: "02a0b1c2d3e4", board: "apple-iphone", profile: "fractonica")

    override func setUp() async throws {
        hub = try TestHub()
        try await hub.op("network_set", ["ssid": "test-net"])
        api = try await hub.otherClient(name: "Test Phone", scopes: ["read", "write", "devices", "node"]).api
        folder = FileManager.default.temporaryDirectory.appendingPathComponent("fx-node-\(UUID().uuidString.prefix(8))")
        node = FleetNode(folder: folder, board: block.board, profile: block.profile, version: "0.1.0")
    }

    override func tearDown() async throws {
        await node?.stop(.shutdown)
        if let folder { try? FileManager.default.removeItem(at: folder) }
        hub?.remove()
    }

    private func board(_ link: FleetLink) async -> Board? { await link.status.fleet.boards[block.deviceID] }

    private func watching() async -> FleetLink {
        let api = api
        let link = FleetLink { api }
        await link.start()
        addTeardownBlock { await link.stop() }
        await eventually("the link opens") { await link.status.state == .open }
        return link
    }

    func testItIsThereWithItsBatteryAndGoesToSleep() async throws {
        let link = await watching()
        let runs = await node.start(with: try await api.enrol(block), battery: NodeBattery(percent: 71, charger: .unplugged))
        XCTAssertTrue(runs)
        await eventually("the node is linked") { self.node.isLinked }
        await eventually("the hub shows it") { await self.board(link)?.isHere == true }
        await eventually("its battery") { await self.board(link)?.values["battery"]?["percent"] == 71 }
        let battery = await board(link)?.instrument("battery")
        XCTAssertEqual(battery?.capability, "fr.battery")
        node.set(battery: NodeBattery(percent: 72, charger: .charging))
        await eventually("the battery's change") {
            let values = await self.board(link)?.values["battery"]
            return values?["percent"] == 72 && (values?["charger"] == "charging" || values?["charger"] == 2)
        }
        await node.stop(.sleep)
        XCTAssertFalse(node.isRunning)
        XCTAssertFalse(node.isLinked)
        await eventually("it said why it went", within: 3) { await self.board(link)?.isHere == false }
        let reason = await board(link)?.reason
        XCTAssertEqual(reason, "sleep")
        let excluded = try folder.resourceValues(forKeys: [.isExcludedFromBackupKey]).isExcludedFromBackup
        XCTAssertEqual(excluded, true)

        // It wakes: the same device, another boot.
        await node.start(with: try await api.enrol(block), battery: nil)
        await eventually("it is back") { await self.board(link)?.isHere == true }
    }

    func testIdentifyComesOnTheMainActor() async throws {
        let link = await watching()
        var asked = 0
        node.onIdentify = { asked += 1 }
        await node.start(with: try await api.enrol(block))
        await eventually("the hub shows it") { await self.board(link)?.isHere == true }
        let answer = await link.send("identify", to: "node", of: "test-phone")
        XCTAssertTrue(answer.ok, "\(answer)")
        await eventually("the app is asked") { asked == 1 }
        let none = await board(link)?.instrument("battery")
        XCTAssertNil(none, "a device without a battery shows none")
    }

    func testStartsAndStopsInTurn() async throws {
        let enrolment = try await api.enrol(block)
        for _ in 0..<3 {
            let first = await node.start(with: enrolment), second = await node.start(with: enrolment)
            XCTAssertTrue(first && second, "the second start finds it running")
            await node.stop(.sleep)
        }
        // Stopped before it had started: nothing is left running, and another start works.
        let node = node!
        async let starting = node.start(with: enrolment)
        await Task.yield()
        await node.stop(.sleep)
        _ = await starting
        XCTAssertFalse(node.isRunning)
        let again = await node.start(with: enrolment)
        XCTAssertTrue(again)
        await eventually("it is linked") { node.isLinked }
    }

    func testUnpairedItLosesItsPlace() async throws {
        await node.start(with: try await api.enrol(block))
        await eventually("it is linked") { self.node.isLinked }
        try await api.revokeSelf(timeout: 5)
        await eventually("the hub ends the session") { !self.node.isLinked }
    }

    func testNumbersNoNodeCanHaveAreRefused() async throws {
        let bad = try XCTUnwrap(NodeEnrolment(json: ["device_id": "nonsense", "alias": "x", "addr": 9, "net": 42, "host": "127.0.0.1", "ip": "127.0.0.1", "port": 1]))
        let runs = await node.start(with: bad)
        XCTAssertFalse(runs)
        XCTAssertFalse(node.isRunning)
    }

    func testABatteryIsAShare() {
        XCTAssertEqual(NodeBattery(percent: 140, charger: .unknown).percent, 100)
        XCTAssertEqual(NodeBattery(percent: -3, charger: .unknown).percent, 0)
        _ = SystemBattery.now                                     // whatever this Mac has, asking does not fail
    }
}
