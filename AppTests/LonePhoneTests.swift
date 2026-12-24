import FractonicaClient
import FractonicaNode
import FractonicaRecords
import XCTest
@testable import FractonicaInstruments

/// The small app as a phone on a private hub, with everything a phone may lend
/// (docs/design/device-app.md, §3): what is read there, in the units people
/// read. The cameras, the tone and what the sensors measure are made up; they
/// take the way of the real ones (`MadeDevices`, `Samples`).
@MainActor
final class LonePhoneTests: XCTestCase {
    private var hub: TestHub!
    private var home: URL!
    private var app: LoneDevice!
    private var alias: JSONValue = .null
    private var viewers: [StreamViewer] = []

    override func setUp() async throws {
        hub = try TestHub()
        try await hub.op("network_set", ["ssid": "test-net"])
        home = FileManager.default.temporaryDirectory.appendingPathComponent("fx-phone-\(UUID().uuidString.prefix(8))")
        app = LoneDevice(folder: home, vault: MemoryVault(), source: .made, table: .phone, looks: false)
        app.activate()
        app.pairing.draft = PairingDraft(address: hub.address.description, code: try await hub.pairingCode(name: "Old phone"))
        await app.pairing.pair()
        await eventually("the app is a device") { self.app.device.isDevice }
        alias = .string(try XCTUnwrap(app.device.standing?.alias))
    }

    override func tearDown() async throws {
        viewers.forEach { $0.close() }
        app?.rest()
        app?.device.quit()
        hub?.remove()
        if let home { try? FileManager.default.removeItem(at: home) }
    }

    private func watch(_ instrument: String, hears: Bool = false, measures: Bool = false, start: JSONObject = [:]) async throws -> StreamViewer {
        let viewer = try await StreamViewer(
            hub, device: alias.string ?? "", instrument: instrument, hears: hears, measures: measures, start: start)
        viewers.append(viewer)
        return viewer
    }

    /// What `fr sensor read` shows: `az -9.81 m/s²`.
    private func read(_ sensor: LiveInstrument) async throws -> [String: Double] {
        let channels = try await hub.op("sensor_read", ["device": alias, "instance": .string(sensor.name)])["channels"]?.array ?? []
        XCTAssertEqual(channels.map { $0["name"]?.string }, sensor.channels.map(\.name))
        return Dictionary(uniqueKeysWithValues: channels.compactMap { channel in
            guard let name = channel["name"]?.string, let value = channel["value"]?.number else { return nil }
            return (name, value)
        })
    }

    private func refuses(_ sensor: LiveInstrument) async -> Bool {
        do {
            _ = try await hub.op("sensor_read", ["device": alias, "instance": .string(sensor.name)])
            return false
        } catch { return true }
    }

    /// Also on a hub from before sensors, which leaves out what it does not know.
    func testItsCamerasAndItsMicrophone() async throws {
        for instrument in [LiveInstrument.back, .front, .mic] { await app.live.setSwitch(true, of: instrument) }
        let back = try await watch("back"), front = try await watch("front"), mic = try await watch("mic", hears: true)
        await eventually("both are seen, and it is heard") { back.seen.pictures > 3 && front.seen.pictures > 3 && mic.seen.samples > 8000 }
        XCTAssertEqual(app.live.live, [.back, .front, .mic])
        app.live.stop()
        await eventually("nothing is live") { self.app.live.live.isEmpty }
        XCTAssertTrue(app.device.isDevice)
    }

    func testWhatItsSensorsSay() async throws {
        // From the start on, without a switch: how it moves and which way it points.
        await eventually("it measures", within: 10) { (try? await self.read(.motion)) != nil }
        let motion = try await read(.motion)
        XCTAssertEqual(motion["az"] ?? 0, -9.8, accuracy: 0.2, "it lies on its back")
        XCTAssertEqual(motion["ay"], 0)
        XCTAssertLessThanOrEqual(abs(motion["roll"] ?? 99), 10)
        // Its right side down: gravity pulls to the right.
        XCTAssertEqual(motion["ax"] ?? 0, 9.807 * sin((motion["roll"] ?? 0) * .pi / 180), accuracy: 0.05)
        let compass = try await read(.compass)
        XCTAssertEqual(compass, ["heading": 90, "mx": -20, "my": 0, "mz": -44])
        // What the system would ask about waits for its switch.
        for sensor in [LiveInstrument.air, .near, .light, .place] {
            let isRefused = await refuses(sensor)
            XCTAssertTrue(isRefused, sensor.name)
            await app.live.setSwitch(true, of: sensor)
        }
        await eventually("they measure", within: 10) {
            for sensor in [LiveInstrument.air, .near, .light] where await self.refuses(sensor) { return false }
            return true
        }
        let air = try await read(.air), light = try await read(.light), near = try await read(.near)
        XCTAssertEqual(air["pressure"] ?? 0, 1013.25, accuracy: 0.01)
        XCTAssertEqual(air["height"] ?? 0, 1.5, accuracy: 0.001)
        XCTAssertEqual(light["light"] ?? 0, 726, accuracy: 1)
        XCTAssertTrue([0, 1].contains(near["near"]))
        XCTAssertEqual(app.live.asked, [], "nobody asked for the place yet")
        let place = try await read(.place)
        XCTAssertEqual(place["lat"] ?? 0, 51.4779, accuracy: 1e-6)
        XCTAssertEqual(place["lon"] ?? 0, -0.0015, accuracy: 1e-6)
        XCTAssertEqual([place["height"], place["accuracy"]], [47, 5])
        XCTAssertNil(place["speed"], "it stands: there is none to say")
        XCTAssertEqual(app.live.asked, [.place], "the page says so")
        XCTAssertEqual(app.live.live, [], "and nothing streams")
    }

    /// The hub takes the right to be a device away and gives it back: nobody
    /// to lend to in between, and after it the switches are as at first, and
    /// what the person switches then is kept.
    func testTheRightIsTakenAndGivenBack() async throws {
        await app.live.setSwitch(true, of: .near)
        let client: JSONValue = .string(app.pairing.link?.client ?? ""), kept = home.appendingPathComponent("lent.json").path
        try await hub.op("client_update", ["id": client, "scopes": ["read"]])
        app.rest()
        app.activate()
        await eventually("it is no device") { self.app.device.standing?.mayBeDevice == false }
        await eventually("nothing is on") { self.app.live.switches.isEmpty }
        // Coming to the front once more changes nothing.
        app.rest()
        app.activate()
        try await Task.sleep(for: .seconds(1))
        XCTAssertTrue(app.live.switches.isEmpty)
        XCTAssertFalse(FileManager.default.fileExists(atPath: kept))
        try await hub.op("client_update", ["id": client, "scopes": ["node"]])
        app.rest()
        app.activate()
        await eventually("it is one again") { self.app.device.isDevice }
        XCTAssertEqual(app.live.switches, [.button, .motion, .compass, .screen])
        await app.live.setSwitch(true, of: .near)
        XCTAssertTrue(FileManager.default.fileExists(atPath: kept))
        app.rest()
        app.activate()
        try await Task.sleep(for: .seconds(1))
        XCTAssertTrue(app.live.switches.contains(.near), "it stays as the person left it")
    }

    func testItsMotionIsWatchedAndStopped() async throws {
        let viewer = try await watch("motion", measures: true, start: ["rate_hz": 100])
        await eventually("samples come") { viewer.seen.measured > 150 }
        XCTAssertEqual(app.live.live, [.motion])
        XCTAssertEqual(viewer.seen.values.count, 9)
        app.live.stop()
        await eventually("it was stopped") { viewer.seen.said.last == "waiting stopped" }
        XCTAssertEqual(app.live.live, [])
        // Switched off it says nothing more.
        await app.live.setSwitch(false, of: .motion)
        await eventually("the hub knows", within: 10) { await self.refuses(.motion) }
    }

    /// `near` changes seldom: its state is there from the stream's first moment on.
    func testSomethingNearIsWatched() async throws {
        await app.live.setSwitch(true, of: .near)
        let viewer = try await watch("near", measures: true)
        await eventually("it says something") { viewer.seen.measured > 0 }
        let first = viewer.seen.values
        await eventually("and something else", within: 10) { viewer.seen.values != first }
    }

    func testItsButtonIsAClickThere() async throws {
        func heard(_ what: String) async throws -> Int {
            try await hub.op("events_read", ["types": "button.*", "max_events": 50])["events"]?.array?.filter { $0["type"]?.string == what }.count ?? 0
        }
        XCTAssertTrue(app.live.switches.contains(.button))
        app.live.press(true)
        try await Task.sleep(for: .milliseconds(60))
        app.live.press(false)
        try await eventually("the hub hears it") { try await heard("button.click") == 1 }
        // Held while its switch goes off: let go. After that it says nothing.
        app.live.press(true)
        try await Task.sleep(for: .milliseconds(800))
        await app.live.setSwitch(false, of: .button)
        try await eventually("a long press") { try await heard("button.long_press") == 1 }
        app.live.press(true)
        app.live.press(false)
        try await Task.sleep(for: .seconds(1))
        let clicks = try await heard("button.click")
        XCTAssertEqual(clicks, 1)
    }
}
