import Foundation
import XCTest
import FractonicaClient
import FractonicaNode
import FractonicaRecords

/// Sensors and a button of the node, read, watched and pressed on a private hub. Nothing here
/// measures anything real.
@MainActor
final class NodeSensorTests: XCTestCase {
    private var hub: TestHub!
    private var api: HubAPI!
    private var folder: URL!
    private var node: FleetNode!
    private var viewers: [StreamViewer] = []
    private var makers: [Int: Task<Void, Never>] = [:]
    /// Every wish, in the order it came: `1 at 1`, `1 streams at 100`, `1 rests`.
    private var wishes: [String] = []
    private let block = NodeBlock(deviceID: "02a0b1c2d3e6", board: "apple-iphone", profile: "device")

    /// What each sensor says, always the same.
    private let samples: [Int: [Int32]] = [1: [0, 120, -9807, -45_000], 2: [515_000_000, -1_000_000, NodeChannel.noValue]]

    override func setUp() async throws {
        hub = try TestHub()
        try await hub.op("network_set", ["ssid": "test-net"])
        api = try await hub.otherClient(name: "Test Phone", scopes: ["node"]).api
        folder = FileManager.default.temporaryDirectory.appendingPathComponent("fx-sense-\(UUID().uuidString.prefix(8))")
        node = FleetNode(
            folder: folder, board: block.board, profile: block.profile, version: "0.1.0",
            instruments: [
                NodeInstrument(name: "button", kind: .button),
                NodeInstrument(name: "motion", kind: .sensor(
                    [.init("ax", .acceleration), .init("ay", .acceleration), .init("az", .acceleration), .init("turn", .turnRate)], most: 100)),
                NodeInstrument(name: "place", kind: .sensor([.init("lat", .position), .init("lon", .position), .init("height", .length)], isQuiet: true)),
            ])
        node.onSensor = { [weak self] number, wish in
            self?.wishes.append("\(number) " + (wish.map { "\($0.isStreaming ? "streams " : "")at \($0.rate)" } ?? "rests"))
            self?.measure(number, wish)
        }
    }

    override func tearDown() async throws {
        viewers.forEach { $0.close() }
        makers.values.forEach { $0.cancel() }
        await node?.stop(.shutdown)
        if let folder { try? FileManager.default.removeItem(at: folder) }
        hub?.remove()
    }

    private func measure(_ number: Int, _ wish: SensorWish?) {
        makers[number]?.cancel()
        guard let wish, let sample = samples[number] else { return }
        let feed = node.feed
        makers[number] = Task.detached {
            while !Task.isCancelled {
                feed.give(sample: sample, of: number)
                try? await Task.sleep(for: .seconds(1 / Double(wish.rate)))
            }
        }
    }

    private func start() async throws {
        await node.start(with: try await api.enrol(block), streamPort: try await api.info().streamPort)
        await eventually("the node is linked") { self.node.isLinked }
    }

    private func read(_ sensor: String) async throws -> JSONValue {
        try await hub.op("sensor_read", ["device": "test-phone", "instance": .string(sensor)])
    }

    func testASensorIsReadAndWatched() async throws {
        node.setAccess(.open, of: 1)
        try await start()
        await eventually("it tells a value a second by itself") { self.wishes == ["1 at 1"] }
        try await Task.sleep(for: .seconds(1))
        let channels = try await read("motion")["channels"]?.array ?? []
        XCTAssertEqual(channels.map { $0["name"]?.string }, ["ax", "ay", "az", "turn"])
        XCTAssertEqual(channels.map { $0["unit"]?.string }, ["m/s²", "m/s²", "m/s²", "°/s"])
        XCTAssertEqual(channels.map { $0["value"]?.number }, [0, 0.12, -9.807, -45])

        let viewer = try await StreamViewer(hub, device: "test-phone", instrument: "motion", measures: true, start: ["rate_hz": 100])
        viewers.append(viewer)
        await eventually("samples come") { viewer.seen.measured > 100 }
        XCTAssertEqual(wishes.last, "1 streams at 100")
        XCTAssertEqual(viewer.seen.values, samples[1])
        // STOP: it goes on telling its value a second, and the window waits.
        node.stopStream(of: 1)
        await eventually("it was stopped") { viewer.seen.said.last == "waiting stopped" }
        await eventually("no stream") { self.wishes.last == "1 at 1" }
        // Switched off it rests.
        node.setAccess(.off, of: 1)
        await eventually("it rests") { self.wishes.last == "1 rests" }
        XCTAssertFalse(node.feed.give(sample: samples[1]!, of: 1), "nobody wants one now")
    }

    func testAQuietSensorSpeaksOnlyWhenItIsAsked() async throws {
        node.setAccess(.open, of: 2)
        try await start()
        try await Task.sleep(for: .seconds(2))
        XCTAssertEqual(wishes, [], "nobody asked")
        let place = try await read("place")
        XCTAssertEqual(place["channels"]?.array?.map { $0["value"]?.number }, [51.5, -0.1, nil], "a value it cannot say is none")
        XCTAssertEqual(wishes, ["2 at 1"])
        let events = String(describing: try await hub.op("events_read", ["max_events": 500]))
        XCTAssertFalse(events.contains("515000000") || events.contains("51.5"), "the hub keeps nothing of it")
        await eventually("it rests again", within: 25) { self.wishes.last == "2 rests" }
    }

    func testAPressIsAClickAndALongOne() async throws {
        node.feed.press(true, of: 0)
        try await start()
        func heard(_ what: String) async throws -> Int {
            try await hub.op("events_read", ["types": "button.*", "max_events": 50])["events"]?.array?.filter { $0["type"]?.string == what }.count ?? 0
        }
        func pressed(_ milliseconds: Int, _ says: String) async throws {
            let before = try await heard(says)
            node.feed.press(true, of: 0)
            try await Task.sleep(for: .milliseconds(milliseconds))
            node.feed.press(false, of: 0)
            try await eventually("the hub hears of \(says)") { try await heard(says) == before + 1 }
        }
        try await pressed(80, "button.click")
        try await pressed(900, "button.long_press")
        // It has no switch at the node: nothing breaks, and it goes on.
        node.setAccess(.off, of: 0)
        try await pressed(80, "button.click")
        XCTAssertFalse(node.feed.give(sample: [1], of: 0), "a button measures nothing")
    }

    /// What still measures when the node ends is told to rest.
    func testTheEndLetsThemRest() async throws {
        node.setAccess(.open, of: 1)
        try await start()
        await eventually("it measures") { self.wishes == ["1 at 1"] }
        await node.stop(.sleep)
        await eventually("it rests") { self.wishes.last == "1 rests" }
        XCTAssertFalse(node.feed.give(sample: samples[1]!, of: 1))
    }
}
