import CoreGraphics
import Foundation
import ImageIO
import XCTest
import FractonicaClient
import FractonicaNode
import FractonicaRecords

/// Two cameras and a microphone of the node, watched on a private hub as a window of its dashboard
/// watches them. Nothing here sees or hears anything real: the pictures and the tone are made.
@MainActor
final class NodeInstrumentTests: XCTestCase {
    private var hub: TestHub!
    /// The hub before it, where a test starts another on its data. The data is the first one's to remove.
    private var earlier: TestHub?
    private var api: HubAPI!
    private var folder: URL!
    private var node: FleetNode!
    private var viewers: [StreamViewer] = []
    private var makers: [Int: Task<Void, Never>] = [:]
    /// Every wish, in the order it came: `0 720x1280`, `0 rests`, `2 48000`, `2 rests`.
    private var wishes: [String] = []
    private let block = NodeBlock(deviceID: "02a0b1c2d3e5", board: "apple-iphone", profile: "fractonica")

    override func setUp() async throws {
        hub = try TestHub()
        try await hub.op("network_set", ["ssid": "test-net"])
        api = try await hub.otherClient(name: "Test Phone", scopes: ["read", "write", "devices", "node"]).api
        folder = FileManager.default.temporaryDirectory.appendingPathComponent("fx-node-\(UUID().uuidString.prefix(8))")
        node = FleetNode(
            folder: folder, board: block.board, profile: block.profile, version: "0.1.0",
            instruments: [
                NodeInstrument(name: "back", kind: .camera()), NodeInstrument(name: "front", kind: .camera()),
                NodeInstrument(name: "mic", kind: .microphone()),
            ])
        node.onCamera = { [weak self] number, wish in
            self?.wishes.append("\(number) " + (wish.map { "\($0.shortSide)x\($0.longSide)" } ?? "rests"))
            self?.film(number, wish)
        }
        node.onMicrophone = { [weak self] number, rate in
            self?.wishes.append("\(number) " + (rate > 0 ? "\(rate)" : "rests"))
            self?.sound(number, rate)
        }
    }

    override func tearDown() async throws {
        viewers.forEach { $0.close() }
        makers.values.forEach { $0.cancel() }
        await node?.stop(.shutdown)
        if let folder { try? FileManager.default.removeItem(at: folder) }
        hub?.remove()
        earlier?.remove()
    }

    // MARK: Made pictures and a tone

    private func film(_ number: Int, _ wish: CameraWish?) {
        makers[number]?.cancel()
        guard let wish, let jpeg = picture(wish) else { return }
        let feed = node.feed
        makers[number] = Task.detached {
            while !Task.isCancelled {
                feed.give(picture: jpeg, of: number, age: 0.01)
                try? await Task.sleep(for: .milliseconds(40))
            }
        }
    }

    private func picture(_ wish: CameraWish) -> Data? {
        let context = CGContext(
            data: nil, width: wish.shortSide, height: wish.longSide, bitsPerComponent: 8, bytesPerRow: 0, space: CGColorSpaceCreateDeviceRGB(),
            bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue)
        context?.setFillColor(red: 0.2, green: 0.6, blue: 0.5, alpha: 1)
        context?.fill(CGRect(x: 0, y: 0, width: wish.shortSide, height: wish.longSide / 2))
        let data = NSMutableData()
        guard let image = context?.makeImage(), let to = CGImageDestinationCreateWithData(data, "public.jpeg" as CFString, 1, nil) else { return nil }
        CGImageDestinationAddImage(to, image, [kCGImageDestinationLossyCompressionQuality: Double(wish.quality) / 100] as CFDictionary)
        return CGImageDestinationFinalize(to) ? data as Data : nil
    }

    private func sound(_ number: Int, _ rate: Int) {
        makers[number]?.cancel()
        guard rate > 0 else { return }
        let feed = node.feed
        makers[number] = Task.detached {
            let began = ContinuousClock.now
            var at = 0
            while !Task.isCancelled {
                let due = Int((ContinuousClock.now - began) / .seconds(1) * Double(rate))
                let samples = (at ..< due).map { Int16(9000 * sin(2 * .pi * 440 * Double($0) / Double(rate))) }
                at = due
                samples.withUnsafeBufferPointer { _ = feed.give(sound: $0, of: number) }
                try? await Task.sleep(for: .milliseconds(20))
            }
        }
    }

    private func start() async throws {
        let info = try await api.info()
        XCTAssertNotNil(info.streamPort, "the hub says where streams go")
        await node.start(with: try await api.enrol(block), streamPort: info.streamPort)
        await eventually("the node is linked") { self.node.isLinked }
    }

    private func watch(_ instrument: String, hears: Bool = false, start: JSONObject = [:]) async throws -> StreamViewer {
        let viewer = try await StreamViewer(hub, device: "test-phone", instrument: instrument, hears: hears, start: start)
        viewers.append(viewer)
        return viewer
    }

    private func flows(_ viewer: StreamViewer, _ what: String = "pictures come", file: StaticString = #filePath, line: UInt = #line) async {
        let before = viewer.seen
        await eventually(what, file: file, line: line) { viewer.seen.pictures > before.pictures + 5 || viewer.seen.samples > before.samples + 9600 }
    }

    // MARK: Tests

    func testBothCamerasAndTheMicrophoneAreSeenAndHeard() async throws {
        for number in 0 ..< 3 { node.setAccess(.open, of: number) }
        try await start()
        let back = try await watch("back"), front = try await watch("front", start: ["frame_size": "fhd"]), mic = try await watch("mic", hears: true)
        await flows(back)
        await flows(front)
        await flows(mic, "sound comes")
        XCTAssertEqual([back.seen.width, back.seen.height], [720, 1280], "upright")
        XCTAssertEqual([front.seen.width, front.seen.height], [1080, 1920])
        XCTAssertEqual(back.seen.jpeg.suffix(2), Data([0xFF, 0xD9]))
        XCTAssertEqual(mic.seen.rate, 48_000)
        XCTAssertGreaterThan(mic.seen.sound.map { abs(Int($0)) }.max() ?? 0, 8_000)

        // One window is closed: that camera rests, the other goes on.
        back.close()
        await eventually("the back camera rests") { self.wishes.last(where: { $0.hasPrefix("0") }) == "0 rests" }
        await flows(front)
        // The node ends: what still runs is told to rest, and nothing is taken any more.
        await node.stop(.sleep)
        await eventually("the others rest") { self.wishes.suffix(2).sorted() == ["1 rests", "2 rests"] }
        XCTAssertFalse(node.feed.give(picture: Data([0xFF, 0xD8, 0xFF, 0xD9]), of: 1))
    }

    func testTheSwitchTheAppsOwnUseAndStop() async throws {
        // Off until the person says so.
        try await start()
        let back = try await watch("back")
        await eventually("it says it is off") { back.seen.said.contains("waiting off") }
        XCTAssertTrue(wishes.isEmpty)
        node.setAccess(.open, of: 0)
        await flows(back)
        // The app takes it, and gives it back.
        node.setAccess(.taken, of: 0)
        await eventually("the camera rests") { self.wishes.last == "0 rests" }
        await eventually("the window waits") { back.seen.said.last == "waiting busy" }
        XCTAssertTrue(back.seen.said.contains("ended interrupted"), "\(back.seen.said)")
        node.setAccess(.open, of: 0)
        await flows(back)
        // STOP: it does not come back by itself.
        node.stopStream(of: 0)
        await eventually("it was stopped") { back.seen.said.last == "waiting stopped" }
        let stopped = wishes.count
        try await Task.sleep(for: .seconds(2))
        XCTAssertEqual(wishes.count, stopped)
    }

    /// The app is left and opened again: the window that stayed open has its picture back.
    func testAWindowComesBackAfterTheAppWasLeft() async throws {
        node.setAccess(.open, of: 0)
        try await start()
        let back = try await watch("back")
        await flows(back)
        await node.stop(.sleep)
        await eventually("the window says why it waits") { back.seen.said.last == "waiting sleep" }
        // Switched off while the app was away: it holds for the next start.
        node.setAccess(.off, of: 0)
        try await start()
        await eventually("still off") { back.seen.said.last == "waiting off" }
        node.setAccess(.open, of: 0)
        await flows(back)
    }

    /// Left for a moment only: the hub is still ending the stream (it settles that for two
    /// seconds) when the app is back. The window that stayed open has its picture again
    /// within the five seconds of the design (devices, phone-p1 §7).
    func testAWindowComesBackAfterAMomentAway() async throws {
        node.setAccess(.open, of: 0)
        try await start()
        let back = try await watch("back")
        await flows(back)
        for away in [0.0, 1.0] {
            await node.stop(.sleep)
            try await Task.sleep(for: .seconds(away))
            let before = back.seen.pictures, began = ContinuousClock.now
            try await start()
            await eventually("a picture again") { back.seen.pictures > before }
            let took = (ContinuousClock.now - began) / .seconds(1)
            XCTAssertLessThan(took, 5)
            print("Away for \(away) s: a picture \(took) s after it was opened; \(back.seen.said)")
            await flows(back)
        }
    }

    /// The hub is ended and started again while a window is open. The app does nothing: its node
    /// finds the hub by itself, and the window, which opens itself anew, has its picture again.
    func testAWindowComesBackAfterTheHubWasRestarted() async throws {
        node.setAccess(.open, of: 0)
        try await start()
        await flows(try await watch("back"))
        let first = hub!
        earlier = first
        first.stop()
        await eventually("the camera rests") { self.wishes.last == "0 rests" }
        await eventually("the node knows") { !self.node.isLinked }
        hub = try TestHub(home: first.home, port: first.clientPort, nodePorts: first.nodePorts)
        let began = ContinuousClock.now
        await eventually("the node is linked again", within: 40) { self.node.isLinked }
        await flows(try await watch("back"))
        print("A picture again \(ContinuousClock.now - began) after the hub's start")
    }

    /// The same install pairs again with a code that does not let it be a device. Nobody on this
    /// side does anything about it: the hub itself ends what streams, and answers the node no more.
    func testANewCodeWithoutTheRightEndsTheStreams() async throws {
        let device = UUID().uuidString
        func pair(_ scopes: [String]) async throws -> HubAPI {
            let code = try await hub.pairingCode(scopes: scopes)
            let pairing = try await HubAPI(address: hub.address).pair(code: PairingCode.normalized(code)!, name: "Test Phone", kind: "device", platform: "test", device: device)
            return HubAPI(address: hub.address, token: pairing.token)
        }
        api = try await pair(["read", "write", "devices", "node"])
        for number in [0, 2] { node.setAccess(.open, of: number) }
        try await start()
        let back = try await watch("back"), mic = try await watch("mic", hears: true)
        await flows(back)
        await flows(mic, "sound comes")
        api = try await pair(["read", "write"])
        await eventually("the windows wait", within: 5) { back.seen.said.last == "waiting offline" && mic.seen.said.last == "waiting offline" }
        await eventually("camera and microphone rest") { self.wishes.suffix(2).sorted() == ["0 rests", "2 rests"] }
        let seen = [back.seen.pictures, mic.seen.samples]
        try await Task.sleep(for: .seconds(5))
        XCTAssertEqual([back.seen.pictures, mic.seen.samples], seen, "nothing more comes")
        XCTAssertFalse(node.isLinked, "its node knocks and is not answered")
        // Allowed again and enrolled, the same node is let in, and the windows have it back.
        api = try await pair(["read", "write", "devices", "node"])
        _ = try await api.enrol(block)
        await eventually("the node is linked again", within: 40) { self.node.isLinked }
        await flows(back)
        await flows(mic, "sound comes again")
    }

    func testAWarmDeviceIsAskedForLess() async throws {
        node.setAccess(.open, of: 0)
        try await start()
        let back = try await watch("back")
        await flows(back)
        let before = back.seen.quality
        node.set(hot: true)
        await eventually("less is asked for", within: 40) { back.seen.quality != before || self.wishes.last != "0 720x1280" }
        await flows(back)
    }

    func testWhatNoStreamCarriesIsNotTaken() async throws {
        XCTAssertFalse(node.feed.give(picture: Data([1, 2, 3]), of: 0), "no node runs")
        try await start()
        XCTAssertFalse(node.feed.give(picture: Data(count: NodeFeed.largestPicture + 1), of: 0))
        XCTAssertFalse(node.feed.give(picture: Data([1, 2, 3]), of: 7), "there is no such instrument")
        // Numbers outside the table are nobody's.
        node.setAccess(.open, of: 9)
    }
}
