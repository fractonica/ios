import Foundation
import XCTest
@testable import FractonicaClient
import FractonicaRecords

/// The picture of the fleet made from a hub's frames, and the catalog's rules. No hub is needed.
final class FleetTests: XCTestCase {
    /// A catalog as the hub sends it, cut down to what the rules need.
    static let catalog = Catalog(hash: 7, json: ["capabilities": [
        [
            "name": "fr.led", "summary": "A light.", "types": [:],
            "properties": [
                ["name": "on", "type": "bool"],
                ["name": "brightness", "type": "u8", "requires": ["trait": "dimmable"]],
                ["name": "color", "type": "rgb", "requires": ["trait": "color", "eq": "rgb"]],
            ],
            "commands": [
                ["name": "set", "visibility": "public", "fields": [
                    ["name": "on", "type": "bool", "optional": true], ["name": "brightness", "type": "u8", "optional": true],
                    ["name": "color", "type": "rgb", "optional": true],
                ]],
                ["name": "blink", "visibility": "public", "fields": [["name": "on_ms", "type": "u16", "unit": "ms", "default": 200, "range": [20, 5000]]]],
                ["name": "inject", "visibility": "test", "fields": []],
            ],
        ],
        [
            "name": "fr.buzzer", "types": ["Sound": ["melody": 2, "tone": 0, "beep": 1]],
            "properties": [["name": "volume", "type": "u8", "range": [0, 100], "unit": "%"], ["name": "sound", "type": "Sound"], ["name": "serial", "type": "u64"]],
            "commands": [["name": "set_volume", "visibility": "public", "fields": [["name": "volume", "type": "u8", "range": [0, 100], "unit": "%"]]]],
        ],
    ]])

    private func welcome(may: JSONValue? = nil) -> JSONValue {
        var frame: JSONObject = ["t": "welcome", "devices": [
            ["id": "02f200000002", "alias": "hall", "presence": "online", "caps": [
                ["port": 2, "name": "status", "cap": "fr.led", "v": "1.0", "traits": ["color": "mono", "dimmable": false]],
                ["port": 1, "name": "boot", "cap": "fr.button", "v": "1.0", "traits": .null],
            ], "props": ["status": ["on": false]]],
            ["id": "02f200000001", "alias": "attic", "presence": "offline", "caps": [], "props": [:]],
        ]]
        if let may { frame["may"] = ["commands": may] }
        return .object(frame)
    }

    func testTheWelcomeIsTheWholePicture() throws {
        var fleet = Fleet(boards: [Board(id: "gone", alias: "gone"), Board(id: "02f200000001", alias: "old", lastSeen: 5)])
        XCTAssertTrue(fleet.take(welcome(), now: 100))
        XCTAssertEqual(fleet.list.map(\.alias), ["hall", "attic"], "those that are there come first")
        XCTAssertEqual(fleet.boards["02f200000001"]?.lastSeen, 5, "the welcome does not say when, so what was known stays")
        let hall = try XCTUnwrap(fleet.boards["02f200000002"])
        XCTAssertEqual(hall.instruments.map(\.name), ["boot", "status"], "by port")
        XCTAssertNil(hall.instrument("boot")?.traits)
        XCTAssertEqual(hall.values["status"]?["on"], false)
    }

    func testStatesPresenceAndNames() {
        var fleet = Fleet()
        _ = fleet.take(welcome(), now: 100)
        XCTAssertTrue(fleet.take(["t": "state", "dev": "02f200000002", "inst": "status", "prop": "on", "value": true], now: 101))
        XCTAssertEqual(fleet.boards["02f200000002"]?.values["status"]?["on"], true)
        XCTAssertFalse(fleet.take(["t": "state", "dev": "02f200000002", "inst": "status", "prop": "on", "value": true], now: 102), "nothing changed")
        XCTAssertTrue(fleet.take(["t": "presence", "dev": "02f200000002", "state": "offline", "reason": "sleep"], now: 103))
        XCTAssertEqual(fleet.boards["02f200000002"]?.lastSeen, 103)
        XCTAssertEqual(fleet.boards["02f200000002"]?.reason, "sleep")
        XCTAssertTrue(fleet.take(["t": "registry.drift", "registry_rev": "x", "dev": "02f200000002", "alias": "lobby"], now: 104))
        XCTAssertEqual(fleet.boards["02f200000002"]?.alias, "lobby")
        XCTAssertTrue(fleet.take(["t": "device.removed", "dev": "02f200000001"], now: 105))
        XCTAssertEqual(fleet.boards.count, 1)
        for stray: JSONValue in [["t": "state", "dev": "nobody", "inst": "a", "prop": "b", "value": 1], ["t": "novelty"], ["t": "presence"], 4] {
            XCTAssertFalse(fleet.take(stray, now: 106))
        }
        fleet.take(list: ["devices": [["device_id": "02f200000002", "last_seen": "1970-01-01T00:01:44.500Z", "board": .null, "chip": "esp32c6"]]])
        XCTAssertEqual(fleet.boards["02f200000002"]?.lastSeen, 104.5)
        XCTAssertEqual(fleet.boards["02f200000002"]?.kind, "esp32c6")
    }

    func testWhatMayBeSent() {
        var fleet = Fleet(catalog: FleetTests.catalog)
        _ = fleet.take(welcome(may: ["fr.led": ["set"]]), now: 1)
        XCTAssertTrue(fleet.may("set", "fr.led"))
        XCTAssertFalse(fleet.may("blink", "fr.led"))
        XCTAssertFalse(fleet.may("set_volume", "fr.buzzer"), "a capability that is not named is closed")
        let light = fleet.boards["02f200000002"]!.instrument("status")!
        let members = fleet.members(of: light)
        XCTAssertEqual(members.properties.map(\.name), ["on"], "a light of one colour that cannot be dimmed")
        XCTAssertEqual(members.commands.map(\.name), ["set"])
        XCTAssertEqual(members.commands[0].fields.map(\.name), ["on"])
        // A hub that does not say: everything, until it refuses.
        _ = fleet.take(welcome(), now: 2)
        XCTAssertTrue(fleet.may("blink", "fr.led"))
        fleet.close("blink", "fr.led")
        XCTAssertFalse(fleet.may("blink", "fr.led"))
        // Traits not known: every value, and still no command of a debug build.
        let unknown = fleet.members(of: Instrument(name: "x", capability: "fr.led", port: 1))
        XCTAssertEqual(unknown.properties.count, 3)
        XCTAssertEqual(unknown.commands.map(\.name), ["set"])
        XCTAssertEqual(fleet.members(of: Instrument(name: "x", capability: "fr.new", port: 1)).properties.count, 0)
    }

    func testFieldsAreReadByKind() throws {
        let led = try XCTUnwrap(FleetTests.catalog.capabilities["fr.led"]), buzzer = try XCTUnwrap(FleetTests.catalog.capabilities["fr.buzzer"])
        XCTAssertEqual(led.property("on")?.kind, .bool)
        XCTAssertEqual(led.property("brightness")?.kind, .integer(0...255))
        XCTAssertEqual(led.property("color")?.kind, .colour)
        let time = try XCTUnwrap(led.command("blink")?.fields.first)
        XCTAssertEqual(time.kind, .integer(20...5000))
        XCTAssertTrue(time.hasRange)
        XCTAssertEqual(time.unit, "ms")
        XCTAssertEqual(time.standard, 200)
        let sound = try XCTUnwrap(buzzer.property("sound"))
        XCTAssertEqual(sound.kind, .choice([.init(name: "tone", number: 0), .init(name: "beep", number: 1), .init(name: "melody", number: 2)]))
        XCTAssertEqual(sound.choice(1), "beep")
        XCTAssertEqual(sound.choice("melody"), "melody")
        XCTAssertNil(sound.choice(9))
        XCTAssertEqual(buzzer.property("serial")?.kind, .other("u64"))
    }

    func testTheCommandThatSetsAValue() throws {
        let led = try XCTUnwrap(FleetTests.catalog.capabilities["fr.led"]), buzzer = try XCTUnwrap(FleetTests.catalog.capabilities["fr.buzzer"])
        let on = try XCTUnwrap(PropertySetter(for: led.property("on")!, among: led.commands, of: led.properties))
        XCTAssertEqual(on.command, "set")
        XCTAssertEqual(on.arguments(true, values: [:]), ["on": true])
        XCTAssertEqual(PropertySetter(for: buzzer.property("volume")!, among: buzzer.commands, of: buzzer.properties)?.command, "set_volume")
        XCTAssertNil(PropertySetter(for: buzzer.property("sound")!, among: buzzer.commands, of: buzzer.properties))
        // What else the command must have is taken from the board, once it has told.
        let pair = Capability(json: ["name": "x", "properties": [["name": "low", "type": "u8"], ["name": "high", "type": "u8"]], "commands": [
            ["name": "set", "visibility": "public", "fields": [["name": "low", "type": "u8"], ["name": "high", "type": "u8"]]],
        ]])!
        let low = try XCTUnwrap(PropertySetter(for: pair.property("low")!, among: pair.commands, of: pair.properties))
        XCTAssertEqual(low.fill, ["high"])
        XCTAssertNil(low.arguments(1, values: [:]))
        XCTAssertEqual(low.arguments(1, values: ["high": 9]), ["low": 1, "high": 9])
    }

    func testANodeIDIsMadeUpAndKept() {
        let vault = MemoryVault()
        let id = vault.nodeID()
        XCTAssertEqual(id, vault.nodeID())
        XCTAssertNotNil(id.wholeMatch(of: /[0-9a-f][26ae][0-9a-f]{10}/), "locally administered, not a group: \(id)")
        XCTAssertNotEqual(id, MemoryVault().nodeID())
    }

    func testANodeWithNumbersNoNodeCanHaveIsNoNode() {
        let good: JSONObject = ["device_id": "02a0b1c2d3e4", "alias": "phone", "alias_rev": 2, "addr": 9, "net": 42, "epoch_floor": 3, "host": "hub.local", "ip": "192.0.2.4", "port": 7421]
        XCTAssertEqual(NodeEnrolment(json: .object(good))?.address, 9)
        for (key, value) in [("addr", 70000), ("port", -1), ("net", .null), ("alias", 4)] as [(String, JSONValue)] {
            var bad = good
            bad[key] = value
            XCTAssertNil(NodeEnrolment(json: .object(bad)), key)
        }
        XCTAssertNil(NodeEnrolment(json: .null))
    }
}

/// The live link against a private hub.
final class FleetLinkTests: XCTestCase {
    private let block = NodeBlock(deviceID: "02a0b1c2d3e4", board: "apple-iphone", profile: "fractonica")

    private func hub() async throws -> TestHub {
        let hub = try TestHub()
        addTeardownBlock { hub.remove() }
        // A client can be a device only of a hub that has a network.
        try await hub.op("network_set", ["ssid": "test-net"])
        return hub
    }

    private func link(_ api: HubAPI?, catalog: URL? = nil) -> FleetLink {
        let link = FleetLink(catalogFile: catalog) { api }
        addTeardownBlock { await link.stop() }
        return link
    }

    func testPairingAsADevice() async throws {
        let hub = try await hub()
        let code = PairingCode.normalized(try await hub.pairingCode())!
        let pairing = try await HubAPI(address: hub.address).pair(code: code, name: "Test Phone", platform: "test", device: "d1", node: block)
        let node = try XCTUnwrap(pairing.node)
        XCTAssertEqual(node.deviceID, block.deviceID)
        XCTAssertEqual(node.alias, "test-phone")
        XCTAssertGreaterThan(node.address, 0)
        XCTAssertNil(pairing.nodeError)
        XCTAssertTrue(pairing.client.scopes.contains("devices"))
        let api = HubAPI(address: hub.address, token: pairing.token)
        let again = try await api.enrol(block)
        XCTAssertEqual(again.address, node.address, "the same block answers the same device")
        let me = try await api.me()
        XCTAssertEqual(me.node?.deviceID, block.deviceID)
        try await api.leaveFleet()
        let after = try await api.me()
        XCTAssertNil(after.node)
    }

    func testAHubWithoutANetworkPairsAllTheSame() async throws {
        let hub = try TestHub()
        addTeardownBlock { hub.remove() }
        let code = PairingCode.normalized(try await hub.pairingCode())!
        let pairing = try await HubAPI(address: hub.address).pair(code: code, name: "Test Phone", platform: "test", device: "d1", node: block)
        XCTAssertNil(pairing.node)
        XCTAssertFalse(try XCTUnwrap(pairing.nodeError).message.isEmpty)
        let records = try await HubAPI(address: hub.address, token: pairing.token).changes(after: 0, epoch: nil)
        XCTAssertEqual(records.changes.count, 0)
    }

    func testTheLinkShowsTheFleetAndWhatChanges() async throws {
        let hub = try await hub()
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("fx-fleet-\(UUID().uuidString.prefix(8))")
        addTeardownBlock { try? FileManager.default.removeItem(at: folder) }
        let catalog = folder.appendingPathComponent("catalog.json")
        let (api, _) = try await hub.otherClient(name: "Watcher", scopes: ["read", "devices", "node"])
        _ = try await api.enrol(block)
        let link = link(api, catalog: catalog)
        await link.start()
        await eventually("the link opens") { await link.status.state == .open }
        await eventually("the catalog comes") { await link.status.fleet.catalog != nil }
        let fleet = await link.status.fleet
        XCTAssertEqual(fleet.list.map(\.id), [block.deviceID])
        XCTAssertFalse(try XCTUnwrap(fleet.list.first).isHere, "it is enrolled and was never started")
        XCTAssertTrue(fleet.may("identify", "fr.node"))
        XCTAssertFalse(fleet.may("reboot", "fr.node"))
        let known = try XCTUnwrap(fleet.catalog?.capabilities["fr.led"])
        XCTAssertNotNil(known.command("set"))
        // A board that is away: the hub's own word, at once.
        let answer = await link.send("identify", to: "node", of: block.deviceID)
        XCTAssertFalse(answer.ok)
        XCTAssertEqual(answer.status, "offline")
        let closed = await link.send("reboot", to: "node", of: block.deviceID)
        XCTAssertEqual(closed.status, "forbidden")
        // A new name arrives by itself.
        try await hub.op("device_update", ["device": .string(block.deviceID), "alias": "renamed"])
        await eventually("the new name") { await link.status.fleet.list.first?.alias == "renamed" }
        // The catalog is kept: another link has it before it asks.
        XCTAssertTrue(FileManager.default.fileExists(atPath: catalog.path))
        let second = self.link(api, catalog: catalog)
        await second.start()
        await eventually("the second link opens") { await second.status.state == .open }
        let kept = await second.status.fleet.catalog
        XCTAssertEqual(kept, fleet.catalog)
    }

    func testAClientWithoutTheRightIsRefusedAndNotTriedAgain() async throws {
        let hub = try await hub()
        let (api, id) = try await hub.otherClient(name: "Reader", scopes: ["read"])
        let link = link(api)
        await link.start()
        await eventually("the hub refuses") { await link.status.state == .refused }
        do {
            _ = try await api.op("device_list")
            XCTFail("an op without the scope")
        } catch let error as HubError {
            XCTAssertEqual(error.status, 403)
        }
        // Given the right on the hub, a new start opens it.
        try await hub.op("client_update", ["id": .string(id), "scopes": ["read", "devices"]])
        await link.stop()
        await link.start()
        await eventually("the link opens") { await link.status.state == .open }
        // Taken away again: the hub ends the link.
        try await hub.op("client_revoke", ["id": .string(id)])
        await eventually("the link ends") { await link.status.state == .refused }
        let answer = await link.send("identify", to: "node", of: "x")
        XCTAssertEqual(answer.status, "away")
    }

    func testAHubThatGoesAndComesBack() async throws {
        let first = try await hub()
        let (api, _) = try await first.otherClient(name: "Watcher", scopes: ["devices"])
        let link = link(api)
        await link.start()
        await eventually("the link opens") { await link.status.state == .open }
        first.stop()
        await eventually("the hub is away") { await link.status.state == .away }
        let answer = await link.send("identify", to: "node", of: "x")
        XCTAssertEqual(answer.status, "away", "nothing is kept to be sent later")
        let second = try TestHub(home: first.home, port: first.clientPort)
        addTeardownBlock { second.stop() }
        await eventually("the link opens again", within: 20) { await link.status.state == .open }
    }

    func testNoHubNoLink() async throws {
        let link = link(nil)
        await link.start()
        await eventually("it says so") { await link.status.state == .unpaired }
    }
}
