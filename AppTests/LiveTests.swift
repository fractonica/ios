import AVFAudio
import CoreGraphics
import CoreVideo
import ImageIO
import XCTest
import FractonicaNode
@testable import Fractonica
@testable import FractonicaInstruments

/// The phone's cameras and microphone, lent to the hub (a Mac's:
/// `MacDevicesTests`): who may use what and when, and what becomes of a picture and of a sound on the way. Nothing
/// here opens a real camera or a real microphone.
@MainActor
final class LiveTests: XCTestCase {
    /// Cameras and a microphone that only write down what they were asked for.
    final class FakeDevices: LiveDevices, @unchecked Sendable {
        var runsBoth = true
        var permissions: [LiveInstrument: LivePermission] = [:]
        var says = true
        private(set) var asked: [LiveInstrument] = []
        private(set) var films: [[LiveInstrument: CameraWish]] = []
        private(set) var lights: [Int] = []
        private(set) var measures: [[LiveInstrument: SensorWish]] = []
        private(set) var rates: [Int] = []
        private(set) var settledAfter = 0
        private(set) var looked = 0
        /// Which camera is the Mac's, as it was last said.
        private(set) var used: String?

        func has(_ instrument: LiveInstrument) -> Bool { true }
        func permission(for instrument: LiveInstrument) -> LivePermission { permissions[instrument] ?? .allowed }
        func ask(for instrument: LiveInstrument) async -> Bool {
            asked.append(instrument)
            permissions[instrument] = says ? .allowed : .refused
            return says
        }
        func film(_ wishes: [LiveInstrument: CameraWish], light: Int) {
            films.append(wishes)
            lights.append(light)
        }
        func measure(_ wishes: [LiveInstrument: SensorWish]) { measures.append(wishes) }
        private(set) var shines: [Double] = []
        private(set) var shakes: [VibrationStep?] = []
        func shine(_ brightness: Double) { shines.append(brightness) }
        func vibrate(_ step: VibrationStep?) { shakes.append(step) }
        func hear(at rate: Int) { rates.append(rate) }
        func settled() async { settledAfter = films.count }
        func look() { looked += 1 }
        func use(camera: String?) { used = camera }

        var running: Set<LiveInstrument> { Set(films.last?.keys.map { $0 } ?? []) }
    }

    /// A phone without its button and its sensors, which have tests of their own (`SensorTests`).
    private static let eyesAndEars = LiveTable(instruments: [.back, .front, .mic])

    private let hd = CameraWish(longSide: 1280, shortSide: 720, quality: 80)
    private var folders: [URL] = []

    override func tearDown() async throws {
        folders.forEach { try? FileManager.default.removeItem(at: $0) }
        Awake.shared.set(.live, false)
    }

    private func folder() -> URL {
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("fx-live-\(UUID().uuidString.prefix(8))")
        folders.append(folder)
        return folder
    }

    private func model(_ devices: FakeDevices, on: [LiveInstrument] = eyesAndEars.instruments) async -> LiveModel {
        let model = LiveModel(source: .made, folder: nil, table: LiveTests.eyesAndEars, devices: devices)
        for instrument in on { await model.setSwitch(true, of: instrument) }
        return model
    }

    // MARK: Who may, and when

    func testAllAreOffUntilThePersonSaysSo() async {
        let devices = FakeDevices(), model = LiveModel(source: .made, folder: nil, table: LiveTests.eyesAndEars, devices: devices)
        XCTAssertEqual(LiveTable.phone.instruments.prefix(3).map(\.name), ["back", "front", "mic"], "the order is the port")
        XCTAssertEqual(LiveTests.eyesAndEars.instruments.map(model.access), [.off, .off, .off])
        // A wish that comes all the same starts nothing.
        model.wants(.back, hd)
        model.wantsSound(at: 48_000)
        XCTAssertTrue(devices.films.isEmpty)
        XCTAssertTrue(devices.rates.isEmpty)
        await model.setSwitch(true, of: .back)
        XCTAssertEqual(model.access(of: .back), .open)
        XCTAssertEqual(devices.films, [[.back: hd]])
        XCTAssertEqual(model.live, [.back])
        await model.setSwitch(false, of: .back)
        XCTAssertEqual(devices.films.last, [:])
        XCTAssertEqual(model.live, [])
    }

    func testARefusalStandsAsOff() async {
        let devices = FakeDevices(), model = LiveModel(source: .made, folder: nil, table: LiveTests.eyesAndEars, devices: devices)
        devices.permissions = [.back: .notAsked, .mic: .refused]
        devices.says = false
        await model.setSwitch(true, of: .back)
        await model.setSwitch(true, of: .mic)
        XCTAssertEqual(devices.asked, [.back], "who refused once is not asked again")
        XCTAssertEqual(model.refused, [.back, .mic])
        XCTAssertTrue(model.switches.isEmpty)
        XCTAssertEqual(model.access(of: .back), .off)
        let reading = DeviceReading.read(model, isLent: true)
        XCTAssertEqual(reading.lines.map(\.state), ["Refused by the system", "Off", "Refused by the system"])
        XCTAssertTrue(reading.isRefused)
        // Allowed in the system's settings since: it may be switched on, and is not on by itself.
        devices.permissions = [:]
        model.activate()
        XCTAssertTrue(model.refused.isEmpty)
        XCTAssertTrue(model.switches.isEmpty)
    }

    func testAPermissionThatWasWithdrawnSwitchesOff() async {
        let devices = FakeDevices(), model = await model(devices)
        devices.permissions = [.mic: .refused]
        model.activate()
        XCTAssertEqual(model.switches, [.back, .front])
        devices.permissions = [:]
        model.activate()
        XCTAssertEqual(model.switches, [.back, .front], "it stays off when it is allowed again")
    }

    func testTheSwitchesBelongToOneHub() async {
        let folder = folder(), here = LiveModel.Owner(hub: "one", client: "a")
        let model = LiveModel(source: .made, folder: folder, table: LiveTests.eyesAndEars, devices: FakeDevices())
        model.belongs(to: here)
        await model.setSwitch(true, of: .front)
        await model.setSwitch(true, of: .mic)
        // Another start of the app.
        let again = LiveModel(source: .made, folder: folder, table: LiveTests.eyesAndEars, devices: FakeDevices())
        XCTAssertEqual(again.switches, [.front, .mic])
        again.belongs(to: here)
        XCTAssertEqual(again.switches, [.front, .mic])
        // The same hub after it revoked the app: another client, another pairing.
        again.belongs(to: LiveModel.Owner(hub: "one", client: "b"))
        XCTAssertTrue(again.switches.isEmpty)
        XCTAssertTrue(LiveModel(source: .made, folder: folder, table: LiveTests.eyesAndEars, devices: FakeDevices()).switches.isEmpty)
        // And unpaired there is nobody to lend to.
        await again.setSwitch(true, of: .back)
        again.belongs(to: nil)
        XCTAssertTrue(again.switches.isEmpty)
    }

    // MARK: The app comes first

    func testAStoryTakesAllAndGivesThemBack() async {
        let devices = FakeDevices(), model = await model(devices)
        model.wants(.back, hd)
        model.wantsSound(at: 48_000)
        XCTAssertEqual(model.live, [.back, .mic])
        await model.take(.story)
        XCTAssertEqual(LiveTests.eyesAndEars.instruments.map(model.access), [.taken, .taken, .taken])
        XCTAssertEqual(devices.films.last, [:])
        XCTAssertEqual(devices.rates, [48_000, 0])
        XCTAssertEqual(devices.settledAfter, devices.films.count, "it returns when the cameras rest")
        // The wish that crossed it, and the node's word that the stream is over.
        model.wants(.front, hd)
        XCTAssertEqual(devices.running, [])
        model.wants(.back, nil)
        model.wants(.front, nil)
        model.wantsSound(at: 0)
        model.giveBack(.story)
        XCTAssertEqual(LiveTests.eyesAndEars.instruments.map(model.access), [.open, .open, .open])
        XCTAssertEqual(devices.running, [])
        // The hub asks again.
        model.wants(.back, hd)
        XCTAssertEqual(devices.running, [.back])
    }

    func testTheScannerLeavesTheMicrophone() async {
        let devices = FakeDevices(), model = await model(devices)
        model.wantsSound(at: 48_000)
        await model.take(.scanner)
        XCTAssertEqual(LiveTests.eyesAndEars.instruments.map(model.access), [.taken, .taken, .open])
        XCTAssertEqual(model.live, [.mic])
    }

    func testStopRestsTheCamerasAtOnce() async {
        let devices = FakeDevices(), model = await model(devices)
        model.wants(.back, hd)
        model.wants(.front, hd)
        model.wantsSound(at: 16_000)
        model.stop()
        XCTAssertEqual(devices.running, [])
        XCTAssertEqual(devices.rates.last, 0)
        XCTAssertEqual(model.live, [])
        XCTAssertEqual(model.access(of: .back), .open, "it is stopped, not switched off")
        // Another quality of the stream that was stopped is no new stream.
        model.wants(.back, CameraWish(longSide: 640, shortSide: 360, quality: 60))
        XCTAssertEqual(devices.running, [])
        // The node says it is over; the next wish is a new one.
        model.wants(.back, nil)
        model.wants(.back, hd)
        XCTAssertEqual(devices.running, [.back])
    }

    func testAPhoneWithOneCameraAtATime() async {
        let devices = FakeDevices()
        devices.runsBoth = false
        let model = await model(devices)
        XCTAssertEqual(model.access(of: .front), .open)
        model.wants(.front, hd)
        XCTAssertEqual([model.access(of: .back), model.access(of: .front)], [.taken, .open])
        // Both windows were opened in the same moment: the first one keeps it.
        model.wants(.back, hd)
        XCTAssertEqual(devices.running, [.front])
        XCTAssertEqual(model.live, [.front])
        model.wants(.back, nil)
        model.wants(.front, nil)
        XCTAssertEqual([model.access(of: .back), model.access(of: .front)], [.open, .open])
    }

    func testTheAppLeavesTheScreen() async {
        let devices = FakeDevices(), model = await model(devices)
        model.wants(.back, hd)
        XCTAssertTrue(Awake.shared.reasons.contains(.live))
        model.rest()
        XCTAssertEqual(devices.running, [])
        XCTAssertFalse(Awake.shared.reasons.contains(.live))
        XCTAssertEqual(model.access(of: .back), .open, "the node says that it sleeps, not that the camera is taken")
        model.wants(.back, nil)
        model.activate()
        XCTAssertEqual(devices.running, [])
        model.wants(.back, hd)
        XCTAssertEqual(devices.running, [.back])
    }

    func testTheScreenStaysOnForWhoeverNeedsIt() {
        let awake = Awake()
        awake.set(.story, true)
        awake.set(.live, true)
        awake.set(.story, false)
        XCTAssertEqual(awake.reasons, [.live], "the end of a story is not the end of a stream")
        awake.set(.live, false)
        XCTAssertTrue(awake.reasons.isEmpty)
    }

    func testOneSoundForAll() {
        XCTAssertEqual(SoundUse.kind(for: []), .none)
        XCTAssertEqual(SoundUse.kind(for: [.playing]), .plays)
        XCTAssertEqual(SoundUse.kind(for: [.stream]), .recordsBesideOthers)
        XCTAssertEqual(SoundUse.kind(for: [.stream, .playing]), .recordsBesideOthers, "a story that is played does not end the stream")
        XCTAssertEqual(SoundUse.kind(for: Set(SoundUse.allCases)), .recordsAlone)
    }

    // MARK: What the launch says

    func testAPinnedLaunchNeverUsesTheRealOnes() {
        func source(_ arguments: [String], _ fleet: FleetSource) -> LiveSource { LiveSource(LaunchArguments(arguments), fleet: fleet) }
        XCTAssertEqual(source(["--t", "1791460800"], .demo), .demo)
        XCTAssertEqual(source(["--journal-home", "/tmp/x"], .live), .demo)
        XCTAssertEqual(source(["--journal-home", "/tmp/x", "--live", "made"], .live), .made)
        XCTAssertEqual(source(["--live", "shown"], .off), .shown)
        XCTAssertNil(LaunchArguments(["--live", "device"]).live)
        XCTAssertEqual(source([], .live), .device)
        XCTAssertEqual(source([], .off), .demo)
    }

    func testWhatIsSaidOfThem() async {
        XCTAssertEqual(LiveInstrument.words([.back, .front, .mic]), ["Both cameras", "Microphone"])
        XCTAssertEqual(LiveInstrument.words([.front]), ["Front camera"])
        let model = await model(FakeDevices(), on: [.back, .mic])
        XCTAssertEqual(DeviceReading.read(model, isLent: true).state, "ON")
        model.wants(.back, hd)
        await model.take(.scanner)
        XCTAssertEqual(DeviceReading.read(model, isLent: true).lines.map(\.state), ["Waits, it is in use here", "Off", "Ready"])
        model.giveBack(.scanner)
        let reading = DeviceReading.read(model, isLent: true)
        XCTAssertEqual(reading.state, "LIVE")
        XCTAssertEqual(reading.lines.map(\.state), ["Live", "Off", "Ready"])
        let alone = DeviceReading.read(LiveModel(source: .demo, folder: nil), isLent: false)
        XCTAssertEqual(alone.state, "NOT PAIRED")
        XCTAssertFalse(alone.lines.contains(where: \.canSwitch))
    }

    // MARK: Pictures

    func testThePictureHasTheWishsShapeAndIsNeverMadeLarger() {
        func size(_ width: Int, _ height: Int, _ long: Int, _ short: Int) -> [Int] {
            let size = PictureEncoder.size(of: (width, height), for: CameraWish(longSide: long, shortSide: short, quality: 80))
            return [size.width, size.height]
        }
        XCTAssertEqual(size(720, 1280, 1280, 720), [720, 1280], "held upright")
        XCTAssertEqual(size(1280, 720, 1280, 720), [1280, 720], "on its side")
        XCTAssertEqual(size(720, 1280, 640, 360), [360, 640])
        XCTAssertEqual(size(720, 1280, 640, 480), [480, 640])
        XCTAssertEqual(size(1080, 1920, 1280, 720), [720, 1280])
        XCTAssertEqual(size(720, 1280, 1920, 1080), [720, 1280], "no larger than the camera's")
        XCTAssertEqual(size(720, 1280, 1600, 1200), [720, 960], "another shape: cut, not stretched")
    }

    /// Everything the encoder makes of `count` pictures, a thirtieth of a second apart.
    private func encode(
        _ wishes: [CameraWish], count: Int, of picture: CVPixelBuffer, scaler: @escaping @Sendable () -> (any Scaler)? = Scalers.make
    ) async -> [Data] {
        let made = Made()
        let encoder = PictureEncoder(scaler: scaler) { data, _ in made.add(data) }
        var time = 100.0
        for wish in wishes {
            encoder.set(wish)
            for _ in 0 ..< count {
                let before = made.all.count
                if encoder.offer(picture, at: time, age: 0) {
                    for _ in 0 ..< 200 where made.all.count == before { try? await Task.sleep(for: .milliseconds(5)) }
                }
                time += 1.0 / 30
            }
        }
        encoder.set(nil)
        XCTAssertFalse(encoder.offer(picture, at: time, age: 0), "nobody wishes for any")
        return made.all
    }

    final class Made: @unchecked Sendable {
        private let lock = NSLock()
        private var pictures: [Data] = []
        var all: [Data] { lock.withLock { pictures } }
        func add(_ data: Data) { lock.withLock { pictures.append(data) } }
    }

    func testItMakesWholePicturesAndFollowsTheWish() async throws { try await makesWholePictures(with: Scalers.make) }

    /// What an iPhone with iOS 15 scales with. Its pictures are the same.
    func testAnOldPhonesPicturesAreTheSame() async throws { try await makesWholePictures { ImageScaler() } }

    private func makesWholePictures(with scaler: @escaping @Sendable () -> (any Scaler)?) async throws {
        let picture = try XCTUnwrap(MadeDevices.picture(at: 0))
        let made = await encode([hd, CameraWish(longSide: 640, shortSide: 360, quality: 40)], count: 3, of: picture, scaler: scaler)
        XCTAssertEqual(made.count, 6)
        for (index, data) in made.enumerated() {
            XCTAssertEqual(data.prefix(2), Data([0xFF, 0xD8]))
            XCTAssertEqual(data.suffix(2), Data([0xFF, 0xD9]), "the hub refuses a picture without its end")
            let source = try XCTUnwrap(CGImageSourceCreateWithData(data as CFData, nil))
            let image = try XCTUnwrap(CGImageSourceCreateImageAtIndex(source, 0, nil))
            XCTAssertEqual([image.width, image.height], index < 3 ? [720, 1280] : [360, 640])
            // The disc is where it was, and as green as it was made: 51, 204, 128.
            let colour = try XCTUnwrap(colour(of: image, x: 580.0 / 720, y: 0.5))
            for (got, made) in zip(colour, [51, 204, 128]) { XCTAssertEqual(got, made, accuracy: 14, "\(colour)") }
        }
    }

    /// Two cameras, thirty pictures a second each, with the system's own
    /// encoder. (A simulator has none, and makes about seven.)
    func testItKeepsUpWithBothCameras() async throws {
        let pictures = try LiveTable.phone.cameras.map { try XCTUnwrap(MadeDevices.picture(isBlue: $0 == .front, at: 0)) }
        let began = ContinuousClock.now
        for picture in pictures {
            let made = await encode([hd], count: 30, of: picture)
            XCTAssertEqual(made.count, 30)
        }
        // A second of both. One after the other here; side by side on a phone.
        XCTAssertLessThan(ContinuousClock.now - began, .seconds(1))
    }

    func testItKeepsThePaceItIsGiven() async throws {
        let picture = try XCTUnwrap(MadeDevices.picture(isBlue: true, at: 0))
        let made = await encode([CameraWish(longSide: 640, shortSide: 360, quality: 50, mostPerSecond: 10)], count: 30, of: picture)
        XCTAssertEqual(made.count, 10, "ten of a second's thirty")
    }

    func testAPictureTooLargeIsMadeCoarser() async throws {
        // Grain, two pixels wide and in every colour: worse than any camera's.
        var buffer: CVPixelBuffer?
        CVPixelBufferCreate(nil, 1080, 1920, kCVPixelFormatType_32BGRA, [kCVPixelBufferIOSurfacePropertiesKey: [String: Any]()] as CFDictionary, &buffer)
        let noise = try XCTUnwrap(buffer)
        CVPixelBufferLockBaseAddress(noise, [])
        var state: UInt64 = 7
        let row = CVPixelBufferGetBytesPerRow(noise)
        let base = try XCTUnwrap(CVPixelBufferGetBaseAddress(noise))
        for y in stride(from: 0, to: 1920, by: 2) {
            let line = (base + y * row).assumingMemoryBound(to: UInt32.self)
            for x in stride(from: 0, to: 1080, by: 2) {
                state = state &* 6_364_136_223_846_793_005 &+ 1_442_695_040_888_963_407
                (line[x], line[x + 1]) = (UInt32(state >> 32), UInt32(state >> 32))
            }
            memcpy(base + (y + 1) * row, base + y * row, row)
        }
        CVPixelBufferUnlockBaseAddress(noise, [])
        let made = await encode([CameraWish(longSide: 1920, shortSide: 1080, quality: 100)], count: 12, of: noise)
        XCTAssertFalse(made.isEmpty, "after a few it fits")
        XCTAssertLessThan(made.count, 12, "the first ones did not")
        XCTAssertTrue(made.allSatisfy { $0.count <= NodeFeed.largestPicture })
    }

    private func colour(of image: CGImage, x: Double, y: Double) -> [Int]? {
        guard let space = CGColorSpace(name: CGColorSpace.sRGB), let context = CGContext(
            data: nil, width: image.width, height: image.height, bitsPerComponent: 8, bytesPerRow: image.width * 4, space: space,
            bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue) else { return nil }
        context.draw(image, in: CGRect(x: 0, y: 0, width: image.width, height: image.height))
        guard let data = context.data?.assumingMemoryBound(to: UInt8.self) else { return nil }
        let at = (Int(Double(image.height) * y) * image.width + Int(Double(image.width) * x)) * 4
        return (0 ..< 3).map { Int(data[at + $0]) }
    }

    // MARK: Sound

    func testAnySoundBecomesOneChannelOfSixteenBits() throws {
        for (rate, channels, wanted) in [(48_000.0, 1, 48_000), (44_100, 2, 48_000), (48_000, 1, 16_000), (24_000, 1, 48_000)] {
            let format = try XCTUnwrap(AVAudioFormat(standardFormatWithSampleRate: rate, channels: AVAudioChannelCount(channels)))
            let turner = try XCTUnwrap(SoundTurner(from: format, rate: wanted))
            var heard: [Int16] = []
            let length = Int(rate / 10)
            for block in 0 ..< 50 {
                let buffer = try XCTUnwrap(AVAudioPCMBuffer(pcmFormat: format, frameCapacity: AVAudioFrameCount(length)))
                buffer.frameLength = AVAudioFrameCount(length)
                let samples = try XCTUnwrap(buffer.floatChannelData)
                for index in 0 ..< length {
                    samples[0][index] = Float(0.5 * sin(2 * .pi * 440 * Double(block * length + index) / rate))
                    if channels > 1 { samples[1][index] = 0 }
                }
                turner.turn(buffer) { heard.append(contentsOf: $0) }
            }
            // Less than a block is held back at the beginning, and nothing after it.
            XCTAssertEqual(Double(heard.count), 5 * Double(wanted), accuracy: Double(wanted) * 0.025, "five seconds: \(rate) to \(wanted)")
            let middle = heard[(heard.count / 4) ..< (heard.count * 3 / 4)]
            XCTAssertEqual(Double(middle.max() ?? 0), 16_384, accuracy: 500, "as loud as it was")
            let crossings = zip(middle, middle.dropFirst()).filter { $0 < 0 && $1 >= 0 }.count
            XCTAssertEqual(Double(crossings) / Double(middle.count) * Double(wanted), 440, accuracy: 1, "no gap from block to block")
        }
        XCTAssertNil(SoundTurner(from: AVAudioFormat(), rate: 48_000), "a microphone that is not there")
    }
}
