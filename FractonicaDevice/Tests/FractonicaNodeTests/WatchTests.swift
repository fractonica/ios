import CoreGraphics
import Foundation
import ImageIO
import os
import XCTest
import FractonicaClient
import FractonicaNode
import FractonicaRecords

/// A device's camera and microphone watched by another app of the same hub, over the client port
/// (WATCH-1): a private hub, made pictures and a tone.
@MainActor
final class WatchTests: XCTestCase {
    /// What a link told, in order: `welcome`, `started`, `waiting off`, …, and how much came.
    final class Told: Sendable {
        struct State: Sendable {
            var said: [String] = []
            var pictures = 0, samples = 0
            var picture: PictureBlock?
            var rate = 0
        }

        private let state = OSAllocatedUnfairLock(initialState: State())
        var now: State { state.withLock { $0 } }

        func take(_ event: StreamEvent) {
            state.withLock {
                switch event {
                case .picture(let picture): ($0.pictures, $0.picture) = ($0.pictures + 1, picture)
                case .sound(let sound): ($0.samples, $0.rate) = ($0.samples + sound.samples.count, sound.rate)
                case .welcome: $0.said.append("welcome")
                case .started: $0.said.append("started")
                case .ended(let reason, _, _): $0.said.append("ended \(reason)")
                case .waiting(let reason, _): $0.said.append("waiting \(reason)")
                case .gap: $0.said.append("gap")
                case .lost: $0.said.append("lost")
                case .refused(let code, _): $0.said.append("refused \(code)")
                case .unpaired: $0.said.append("unpaired")
                }
            }
        }
    }

    private var hubs: [TestHub] = []
    private var folder: URL!
    private var node: FleetNode!
    private var links: [StreamLink] = []
    private var makers: [Int: Task<Void, Never>] = [:]
    private var watcher: (api: HubAPI, id: String)!
    private let block = NodeBlock(deviceID: "02a0b1c2d3e6", board: "apple-iphone", profile: "fractonica")

    private var hub: TestHub { hubs.last! }

    override func setUp() async throws {
        hubs = [try TestHub()]
        try await hub.op("network_set", ["ssid": "test-net"])
        folder = FileManager.default.temporaryDirectory.appendingPathComponent("fx-watch-\(UUID().uuidString.prefix(8))")
        node = FleetNode(
            folder: folder, board: block.board, profile: block.profile, version: "0.1.0",
            instruments: [NodeInstrument(name: "cam", kind: .camera()), NodeInstrument(name: "mic", kind: .microphone())])
        node.onCamera = { [weak self] number, wish in self?.film(number, wish) }
        node.onMicrophone = { [weak self] number, rate in self?.sound(number, rate) }
        let device = try await hub.otherClient(name: "Lens", scopes: ["read", "write", "devices", "node"]).api
        let info = try await device.info()
        await node.start(with: try await device.enrol(block), streamPort: info.streamPort)
        await eventually("the node is linked") { self.node.isLinked }
        watcher = try await hub.otherClient(name: "Watcher", scopes: ["read", "write", "devices"])
    }

    override func tearDown() async throws {
        for link in links { await link.stop() }
        makers.values.forEach { $0.cancel() }
        await node?.stop(.shutdown)
        if let folder { try? FileManager.default.removeItem(at: folder) }
        hubs.reversed().forEach { $0.remove() }
    }

    private func film(_ number: Int, _ wish: CameraWish?) {
        makers[number]?.cancel()
        guard let wish else { return }
        let context = CGContext(
            data: nil, width: wish.longSide, height: wish.shortSide, bitsPerComponent: 8, bytesPerRow: 0, space: CGColorSpaceCreateDeviceRGB(),
            bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue)
        context?.setFillColor(red: 0.2, green: 0.6, blue: 0.5, alpha: 1)
        context?.fill(CGRect(x: 0, y: 0, width: wish.longSide, height: wish.shortSide / 2))
        let data = NSMutableData()
        guard let image = context?.makeImage(), let to = CGImageDestinationCreateWithData(data, "public.jpeg" as CFString, 1, nil) else { return }
        CGImageDestinationAddImage(to, image, nil)
        CGImageDestinationFinalize(to)
        let jpeg = data as Data, feed = node.feed
        makers[number] = Task.detached {
            while !Task.isCancelled {
                feed.give(picture: jpeg, of: number, age: 0.01)
                try? await Task.sleep(for: .milliseconds(60))
            }
        }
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

    private func watch(_ instrument: String, of device: String = "lens", as api: HubAPI? = nil) async -> Told {
        let told = Told(), api = api ?? watcher.api
        let link = StreamLink(device: device, instrument: instrument, api: { api }) { told.take($0) }
        links.append(link)
        await link.start()
        return told
    }

    func testAPictureAndASoundComeAndStop() async throws {
        for number in 0 ..< 2 { node.setAccess(.open, of: number) }
        let picture = await watch("cam"), sound = await watch("mic")
        await eventually("pictures come") { picture.now.pictures > 10 }
        await eventually("sound comes") { sound.now.samples > 48_000 }
        XCTAssertEqual(sound.now.rate, 48_000)
        let last = try XCTUnwrap(picture.now.picture)
        XCTAssertEqual([last.width, last.height], [1280, 720])
        XCTAssertEqual(last.jpeg.suffix(2), Data([0xFF, 0xD9]))
        // Longer than the six seconds after which the hub drops an app that answers no ping.
        try await Task.sleep(for: .seconds(8))
        let before = picture.now.pictures
        await eventually("they still come") { picture.now.pictures > before + 5 }
        XCTAssertFalse(picture.now.said.contains("lost"), "\(picture.now.said)")
        // Nobody watches any more: the device rests.
        for link in links { await link.stop() }
        await eventually("the camera rests") { self.makers.values.allSatisfy(\.isCancelled) }
        let end = picture.now.said
        try await Task.sleep(for: .seconds(1))
        XCTAssertEqual(picture.now.said, end, "a stopped link tells nothing")
    }

    func testItSaysWhyItWaits() async throws {
        let told = await watch("cam")
        await eventually("off") { told.now.said.last == "waiting off" }
        node.setAccess(.open, of: 0)
        await eventually("on") { told.now.pictures > 3 }
        node.setAccess(.taken, of: 0)
        await eventually("in use") { told.now.said.last == "waiting busy" }
        node.setAccess(.open, of: 0)
        let before = told.now.pictures
        await eventually("on again") { told.now.pictures > before + 3 }
        node.stopStream(of: 0)
        await eventually("stopped") { told.now.said.last == "waiting stopped" }
    }

    func testWhatTheHubRefusesIsNotAskedAgain() async throws {
        let blind = try await hub.otherClient(name: "Blind", scopes: ["read"]).api
        let scope = await watch("cam", as: blind), none = await watch("cam", of: "nobody"), other = await watch("node")
        let stranger = await watch("cam", as: HubAPI(address: hub.address, token: "wrong"))
        await eventually("no scope") { scope.now.said == ["refused 4403"] }
        await eventually("no such device") { none.now.said.last?.hasPrefix("refused") == true }
        await eventually("no such instrument") { other.now.said.last?.hasPrefix("refused") == true }
        await eventually("no such token") { stranger.now.said == ["refused 4401"] }
        print("The hub's refusals:", none.now.said, other.now.said)
        // Revoked while it watches.
        node.setAccess(.open, of: 0)
        let told = await watch("cam")
        await eventually("a picture") { told.now.pictures > 3 }
        try await hub.op("client_revoke", ["id": .string(watcher.id)])
        await eventually("revoked") { told.now.said.last == "refused 4401" }
    }

    func testItComesBackAfterTheHubWasRestarted() async throws {
        node.setAccess(.open, of: 0)
        let told = await watch("cam")
        await eventually("a picture") { told.now.pictures > 3 }
        let first = hub
        first.stop()
        await eventually("it is lost") { told.now.said.last == "lost" }
        hubs.append(try TestHub(home: first.home, port: first.clientPort, nodePorts: first.nodePorts))
        let before = told.now.pictures
        await eventually("the picture is back", within: 40) { told.now.pictures > before + 3 }
        print("Heard over the restart:", told.now.said)
    }
}
