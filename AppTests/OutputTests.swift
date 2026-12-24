import FractonicaClient
import FractonicaNode
import FractonicaRecords
import XCTest
@testable import FractonicaInstruments

/// The flashlight and the vibration of a phone, lent to the hub
/// (docs/design/device-app.md, §8): who may use them and when, what ends them,
/// and what the page says. No lamp shines and nothing shakes: the devices here
/// only write down what they are asked.
@MainActor
final class OutputTests: XCTestCase {
    private typealias FakeDevices = LiveTests.FakeDevices

    private let owner = LiveModel.Owner(hub: "one", client: "a")
    private let pulse = VibrationStep(level: 0.6, seconds: 0.5)
    private var hub: TestHub?
    private var node: FleetNode?
    private var folder: URL?

    override func tearDown() async throws {
        await node?.stop(.shutdown)
        hub?.remove()
        if let folder { try? FileManager.default.removeItem(at: folder) }
        Awake.shared.set(.live, false)
    }

    private func model(_ devices: FakeDevices, on: [LiveInstrument] = [.torch, .haptic]) async -> LiveModel {
        let model = LiveModel(source: .made, folder: nil, table: .phone, devices: devices)
        model.belongs(to: owner)
        for instrument in on { await model.setSwitch(true, of: instrument) }
        return model
    }

    // MARK: Who may, and when

    func testBothAreOffAtFirst() async {
        let devices = FakeDevices(), model = await model(devices, on: [])
        XCTAssertEqual([model.access(of: .torch), model.access(of: .haptic)], [.off, .off])
        // A wish that comes all the same does nothing.
        model.wantsLight(of: 1)
        model.wants(vibration: pulse)
        XCTAssertEqual(devices.shines, [])
        XCTAssertEqual(devices.shakes, [])
        XCTAssertEqual(model.live, [])
        XCTAssertEqual(devices.asked, [], "the system has no question for them")
    }

    func testTheLampFollowsTheHub() async {
        let devices = FakeDevices(), model = await model(devices)
        model.wantsLight(of: 0.5)
        model.wantsLight(of: 1)
        XCTAssertEqual(model.live, [.torch])
        XCTAssertEqual(LiveInstrument.words(model.live), ["Flashlight"])
        XCTAssertEqual(DeviceReading.read(model, isLent: true).lines.first { $0.instrument == .torch }?.state, "Lit by the hub")
        model.wantsLight(of: 0)
        XCTAssertEqual(devices.shines, [0.5, 1, 0])
    }

    /// Each step is played, also one like the one before: two taps are two.
    func testEachStepOfAVibrationIsPlayed() async {
        let devices = FakeDevices(), model = await model(devices)
        model.wants(vibration: pulse)
        model.wants(vibration: pulse)
        model.wants(vibration: nil)
        model.wants(vibration: pulse)
        XCTAssertEqual(devices.shakes, [pulse, pulse, nil, pulse])
        XCTAssertEqual(DeviceReading.read(model, isLent: true).lines.first { $0.instrument == .haptic }?.state, "Vibrates for the hub")
    }

    /// Nothing on the screen blinks: the line names a lamp that does until some time after its last light.
    func testTheLineDoesNotBlinkWithTheLamp() async throws {
        let devices = FakeDevices(), model = await model(devices)
        var said: [[LiveInstrument]] = []
        for _ in 0 ..< 4 {
            for brightness in [1.0, 0] {
                model.wantsLight(of: brightness)
                try await Task.sleep(for: .milliseconds(50))
                said.append(model.live)
            }
        }
        XCTAssertEqual(Set(said), [[.torch]])
        XCTAssertEqual(devices.shines, [1, 0, 1, 0, 1, 0, 1, 0])
        await eventually("the line goes", within: LiveModel.lingers + 3) { model.live.isEmpty }
        XCTAssertFalse(Awake.shared.reasons.contains(.live))
    }

    func testStopAndTheSwitchEndThem() async {
        let devices = FakeDevices(), model = await model(devices)
        model.wantsLight(of: 1)
        model.wants(vibration: pulse)
        model.stop()
        XCTAssertEqual(devices.shines.last, 0)
        XCTAssertEqual(devices.shakes, [pulse, nil])
        XCTAssertEqual(model.live, [], "at once")
        // The node says that both are over. The next wish is a new one.
        model.wantsLight(of: 0)
        model.wants(vibration: nil)
        model.wantsLight(of: 0.3)
        model.wants(vibration: pulse)
        XCTAssertEqual(devices.shines.last, 0.3)
        XCTAssertEqual(devices.shakes.last, pulse)
        for output in [LiveInstrument.torch, .haptic] { await model.setSwitch(false, of: output) }
        XCTAssertEqual(devices.shines.last, 0)
        XCTAssertEqual(devices.shakes.last, .some(nil))
        XCTAssertEqual(model.live, [])
    }

    /// STOP in the dark half of a blink: the lamp can be lit again later.
    func testStopBetweenTwoBlinks() async {
        let devices = FakeDevices(), model = await model(devices)
        model.wantsLight(of: 1)
        model.wantsLight(of: 0)
        XCTAssertEqual(model.live, [.torch])
        model.stop()
        XCTAssertEqual(model.live, [])
        model.wantsLight(of: 1)
        XCTAssertEqual(devices.shines.last, 1)
    }

    /// A film is not lit and not shaken by somebody at the hub, and a code is not read by their lamp.
    func testTheAppComesFirst() async {
        let devices = FakeDevices(), model = await model(devices)
        model.wantsLight(of: 1)
        model.wants(vibration: pulse)
        await model.take(.story)
        XCTAssertEqual([model.access(of: .torch), model.access(of: .haptic)], [.taken, .taken])
        XCTAssertEqual(devices.shines.last, 0)
        XCTAssertEqual(devices.shakes.last, .some(nil))
        model.wantsLight(of: 0)
        model.wants(vibration: nil)
        model.giveBack(.story)
        XCTAssertEqual(devices.shines.last, 0, "and it does not come back by itself")
        await model.take(.scanner)
        XCTAssertEqual([model.access(of: .torch), model.access(of: .haptic)], [.taken, .open])
    }

    func testAwayFromTheScreenBothEnd() async {
        let devices = FakeDevices(), model = await model(devices)
        model.wantsLight(of: 1)
        model.wants(vibration: pulse)
        model.rest()
        XCTAssertEqual(devices.shines.last, 0)
        XCTAssertEqual(devices.shakes.last, .some(nil))
        XCTAssertEqual(model.live, [])
    }

    /// The phone is too hot for its lamp. Later it must not come on by itself.
    func testTheSystemPutsTheLampOut() async {
        let devices = FakeDevices(), model = await model(devices)
        model.wantsLight(of: 1)
        model.took(.lampOut)
        XCTAssertEqual(devices.shines, [1, 0])
        XCTAssertEqual(model.live, [])
        XCTAssertEqual(model.access(of: .torch), .open)
        model.wantsLight(of: 0)
        model.wantsLight(of: 1)
        XCTAssertEqual(devices.shines.last, 1, "somebody asks for it anew")
    }

    // MARK: Words and shapes

    func testTheLineHasRoomForThree() {
        XCTAssertEqual(LiveInstrument.words([.mic, .motion, .torch]), ["Microphone", "Flashlight", "Motion"])
        XCTAssertEqual(LiveInstrument.words([.back, .front, .mic, .haptic, .torch]), ["Both cameras", "Microphone", "2 more"])
        XCTAssertEqual(LiveInstrument.words(LiveTable.phone.instruments.filter { $0 != .button }), ["Both cameras", "Microphone", "8 more"])
    }

    func testAShortStepIsAKnock() {
        XCTAssertEqual(VibrationShape(VibrationStep(level: 0.7, seconds: 0.015)), .tap(0.7))
        XCTAssertEqual(VibrationShape(VibrationStep(level: 1, seconds: 0.2)), .buzz(1, seconds: 0.2))
        XCTAssertEqual(VibrationShape(nil), .still)
    }

    // MARK: On a hub

    /// The commands a person has for them, on a private hub, down to what the phone is asked.
    func testTheHubLightsTheLampAndShakesThePhone() async throws {
        let hub = try TestHub()
        self.hub = hub
        try await hub.op("network_set", ["ssid": "test-net"])
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("fx-out-\(UUID().uuidString.prefix(8))")
        self.folder = folder
        let devices = FakeDevices(), model = await model(devices, on: [])
        let node = FleetNode(
            folder: folder, board: "apple-iphone", profile: "device", version: "1", instruments: model.instruments.map(\.entry))
        self.node = node
        model.lend(through: node)
        let api = try await hub.otherClient(name: "Pocket", scopes: ["node"]).api
        let block = NodeBlock(deviceID: "02a0b1c2d3e8", board: "apple-iphone", profile: "device")
        await node.start(with: try await api.enrol(block), streamPort: try await api.info().streamPort)
        await eventually("linked, and the hub counts it as there") {
            guard node.isLinked, let device = try? await hub.op("wait_for_device", ["selector": "pocket", "state": "online", "timeout_s": 5]) else { return false }
            return device["error"] == nil
        }

        /// What became of the command: `ok`, or why not.
        @discardableResult
        func send(_ instrument: String, _ command: String, _ args: JSONValue = [:]) async throws -> String {
            let answer = try await hub.op("command_send", [
                "selector": "pocket", "instance": .string(instrument), "command": .string(command), "args": args,
            ])
            let result = answer["results"]?.array?.first
            return result?["status"]?.string == "ok" ? "ok" : String(describing: result)
        }
        // What the hub offers for them: a brightness, a strength, and the person's switch.
        let told = try await hub.op("capability_list", ["device": "pocket"])["device"]?["instances"]?.array ?? []
        func traits(_ name: String) -> JSONValue? { told.first { $0["name"]?.string == name }?["traits"] }
        XCTAssertEqual(traits("torch"), ["color": "mono", "dimmable": true, "lent": true])
        XCTAssertEqual(traits("haptic"), ["pwm": true, "lent": true])
        // Off on the phone.
        let refused = try await [send("torch", "set", ["on": true]), send("haptic", "pulse", ["ms": 200])]
        for answer in refused { XCTAssertTrue(answer.contains("switched off on the device"), answer) }
        XCTAssertEqual(devices.shines, [])
        for output in [LiveInstrument.torch, .haptic] { await model.setSwitch(true, of: output) }
        await eventually("they may be used") { (try? await send("torch", "set", ["on": false])) == "ok" }

        let lit = try await send("torch", "set", ["on": true, "brightness": 51])
        XCTAssertEqual(lit, "ok")
        await eventually("it shines") { devices.shines.last == 0.2 }
        try await send("torch", "set", ["on": false])
        await eventually("it is out") { devices.shines.last == 0 }
        try await send("torch", "blink", ["on_ms": 100, "off_ms": 100, "count": 3])
        await eventually("it blinks, and ends dark") { devices.shines.filter { $0 > 0 }.count >= 3 && devices.shines.last == 0 }

        try await send("haptic", "pulse", ["ms": 300, "level": 60])
        await eventually("one step, and its end") { devices.shakes.count == 2 }
        let step = try XCTUnwrap(devices.shakes.first ?? nil)
        XCTAssertEqual(step.level, 0.6, accuracy: 0.01)
        XCTAssertEqual(step.seconds, 0.3, accuracy: 0.03)
        XCTAssertEqual(devices.shakes.last, .some(nil))
        // The node keeps the beat: a tap that a busy computer comes to after its end is left out, not played late.
        try await send("haptic", "tap", ["period_ms": 150, "ms": 30, "level": 80, "count": 4])
        func knocks() -> Int { devices.shakes.compactMap { $0 }.filter { VibrationShape($0) == .tap(0.8) }.count }
        await eventually("knocks") { knocks() >= 2 }
        try await Task.sleep(for: .milliseconds(700))
        XCTAssertLessThanOrEqual(knocks(), 4)

        // STOP on the phone reaches the hub: the train is over there too.
        try await send("haptic", "tap", ["period_ms": 100, "ms": 20, "count": 0])
        try await send("torch", "set", ["on": true])
        await eventually("both run") { model.live == [.haptic, .torch] }
        model.stop()
        await eventually("dark") { devices.shines.last == 0 }
        try await Task.sleep(for: .milliseconds(300))
        let steps = devices.shakes.count
        try await Task.sleep(for: .milliseconds(500))
        XCTAssertEqual(devices.shakes.count, steps, "no knock comes after STOP")
        XCTAssertEqual(model.live, [])
        // In use on the phone itself.
        await model.take(.story)
        await eventually("the hub knows it") { ((try? await send("torch", "set", ["on": false])) ?? "").contains("in use on the device itself") }
        let taken = try await send("haptic", "pulse", ["ms": 200])
        XCTAssertTrue(taken.contains("in use on the device itself"), taken)
        model.giveBack(.story)
        await eventually("they are back") { (try? await send("torch", "set", ["on": false])) == "ok" }
        // And it can be asked for again.
        try await send("torch", "set", ["on": true])
        await eventually("it shines again") { devices.shines.last ?? 0 > 0 }
        await node.stop(.sleep)
        await eventually("the node's end puts it out") { devices.shines.last == 0 }
    }
}
