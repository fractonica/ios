import AVFAudio
import CoreMedia
import FractonicaClient
import FractonicaKit
import FractonicaNode
import FractonicaRecords
import ImageIO
import XCTest
@testable import Fractonica
@testable import FractonicaInstruments

/// A Mac's camera and microphone, lent to its hub (docs/design/mac-devices.md):
/// which camera it is, what happens when it is pulled out, and what becomes of
/// a sound on the way. Nothing here opens a real camera or a real microphone,
/// or asks the Mac which ones it has.
@MainActor
final class MacDevicesTests: XCTestCase {
    private let hd = CameraWish(longSide: 1280, shortSide: 720, quality: 80)
    private let own = LiveCamera(id: "own", name: "Built-in camera"), desk = LiveCamera(id: "desk", name: "Desk camera")
    private var folder: URL!

    override func setUp() async throws {
        folder = FileManager.default.temporaryDirectory.appendingPathComponent("fx-mac-\(UUID().uuidString.prefix(8))")
    }

    override func tearDown() async throws {
        try? FileManager.default.removeItem(at: folder)
        Awake.shared.set(.live, false)
    }

    private func model(_ devices: LiveTests.FakeDevices, _ cameras: [LiveCamera]? = nil, microphone: String? = "Built-in microphone") -> LiveModel {
        let model = LiveModel(source: .made, folder: folder, table: .mac, devices: devices)
        model.belongs(to: LiveModel.Owner(hub: "one", client: "a"))
        if let cameras { model.took(.equipment(LiveEquipment(cameras: cameras, microphone: microphone))) }
        return model
    }

    private func line(_ model: LiveModel, _ instrument: LiveInstrument) -> DeviceReading.Line? {
        DeviceReading.read(model, isLent: true).lines.first { $0.instrument == instrument }
    }

    // MARK: What a Mac has

    func testAMacLendsOneCameraAndAMicrophoneAllOffAtFirst() async {
        XCTAssertEqual(LiveTable.here(.device), .mac, "these tests run in the Mac's app")
        XCTAssertEqual(LiveTable.mac.instruments.map(\.name), ["cam", "mic"], "the order is the port")
        XCTAssertEqual(LiveTable.phone.instruments.prefix(3).map(\.name), ["back", "front", "mic"], "a phone's are what they were")
        let devices = LiveTests.FakeDevices(), model = model(devices, [own, desk])
        XCTAssertEqual(model.instruments.map(model.access), [.off, .off])
        model.wants(.cam, hd)
        model.wantsSound(at: 48_000)
        XCTAssertTrue(devices.films.isEmpty && devices.rates.isEmpty)
        XCTAssertNil(devices.used, "none is chosen before the switch")
        XCTAssertEqual(line(model, .cam)?.which, own.name)
        await model.setSwitch(true, of: .cam)
        XCTAssertEqual(devices.used, own.id)
        XCTAssertEqual(devices.running, [.cam])
        XCTAssertEqual(LiveInstrument.words(model.live), ["Camera"])
    }

    func testNobodyLooksBeforeSomethingIsLentOrDeviceIsShown() async {
        let devices = LiveTests.FakeDevices(), model = model(devices)
        XCTAssertEqual(devices.looked, 0)
        await model.setSwitch(true, of: .cam)
        XCTAssertEqual(devices.looked, 1)
        XCTAssertNil(model.chosen)
        // The Mac answers a moment later: the switch goes to the first one.
        model.took(.equipment(LiveEquipment(cameras: [own, desk])))
        XCTAssertEqual(model.chosen, own)
        XCTAssertEqual(devices.used, own.id)
    }

    // MARK: Pulled out, and in again

    func testNoOtherCameraTakesThePlaceOfOneThatIsPulledOut() async {
        let devices = LiveTests.FakeDevices(), model = model(devices, [own, desk])
        model.choose(desk)
        await model.setSwitch(true, of: .cam)
        model.wants(.cam, hd)
        XCTAssertEqual(model.live, [.cam])
        model.took(.equipment(LiveEquipment(cameras: [own], microphone: nil)))
        XCTAssertEqual(devices.used, desk.id, "the Mac's own does not show what the person did not lend")
        XCTAssertEqual(devices.running, [])
        XCTAssertEqual(model.live, [])
        XCTAssertEqual(model.access(of: .cam), .taken, "whoever watches waits")
        XCTAssertEqual(line(model, .cam)?.state, "Waits, it is not connected")
        XCTAssertEqual(line(model, .cam)?.which, desk.name)
        XCTAssertEqual(line(model, .cam)?.others, [own], "the person may take the other one")
        model.took(.equipment(LiveEquipment(cameras: [own, desk])))
        XCTAssertEqual(devices.running, [.cam])
        XCTAssertEqual(model.access(of: .cam), .open)
        // A lid that is closed.
        var shut = desk
        shut.isShut = true
        model.took(.equipment(LiveEquipment(cameras: [own, shut])))
        XCTAssertEqual(devices.running, [])
        XCTAssertEqual(line(model, .cam)?.state, "Waits, its lid is closed")
    }

    func testAnotherCameraByThePersonsHand() async {
        let devices = LiveTests.FakeDevices(), model = model(devices, [own, desk])
        await model.setSwitch(true, of: .cam)
        model.wants(.cam, hd)
        model.choose(desk)
        XCTAssertEqual(devices.used, desk.id)
        XCTAssertEqual(model.live, [.cam], "the stream goes on")
        model.choose(LiveCamera(id: "gone", name: "Gone"))
        XCTAssertEqual(model.chosen, desk, "one that is not there cannot be taken")
    }

    func testAMacWithoutAny() async {
        let model = model(LiveTests.FakeDevices(), [], microphone: nil)
        for instrument in model.instruments {
            XCTAssertEqual(line(model, instrument)?.state, "None is connected")
            XCTAssertEqual(line(model, instrument)?.canSwitch, false)
        }
        model.took(.equipment(LiveEquipment(cameras: [desk], microphone: "Headset")))
        XCTAssertEqual(line(model, .mic)?.which, "Headset")
        await model.setSwitch(true, of: .mic)
        model.wantsSound(at: 16_000)
        XCTAssertEqual(model.live, [.mic])
        // Pulled out while it is on: it waits, and can still be switched off.
        model.took(.equipment(LiveEquipment(cameras: [desk])))
        XCTAssertEqual(model.live, [])
        XCTAssertEqual(line(model, .mic)?.canSwitch, true)
    }

    // MARK: Kept

    func testTheChoiceIsKeptAndEndsWithTheHub() async {
        let first = model(LiveTests.FakeDevices(), [own, desk])
        first.choose(desk)
        await first.setSwitch(true, of: .cam)
        let devices = LiveTests.FakeDevices()
        let again = LiveModel(source: .made, folder: folder, table: .mac, devices: devices)
        XCTAssertEqual(again.chosen, desk)
        XCTAssertEqual(again.switches, [.cam])
        // Started without it: the other one stays dark.
        again.took(.equipment(LiveEquipment(cameras: [own])))
        XCTAssertEqual(again.chosen, desk)
        XCTAssertEqual(again.access(of: .cam), .taken)
        again.belongs(to: LiveModel.Owner(hub: "two", client: "b"))
        XCTAssertNil(again.chosen)
        XCTAssertTrue(again.switches.isEmpty)
        let third = LiveModel(source: .made, folder: folder, table: .mac, devices: LiveTests.FakeDevices())
        XCTAssertNil(third.chosen, "nothing of the first hub's is kept")
        XCTAssertTrue(third.switches.isEmpty)
        third.belongs(to: nil)
        XCTAssertFalse(FileManager.default.fileExists(atPath: folder.appendingPathComponent("lent.json").path))
    }

    // MARK: What is said

    func testDeviceSpeaksOfAMac() {
        let model = LiveModel(source: .demo, folder: nil, table: .mac), reading = DeviceReading.read(model, isLent: true)
        XCTAssertTrue(reading.what.contains("while Fractonica runs"), reading.what)
        XCTAssertTrue(DeviceReading.note(.mac).contains("while the window is closed"))
        XCTAssertEqual(reading.lines.map(\.which), LiveEquipment.demo.cameras.prefix(1).map(\.name) + [LiveEquipment.demo.microphone])
        let phone = DeviceReading.read(LiveModel(source: .demo, folder: nil, table: .phone), isLent: true)
        XCTAssertTrue(phone.what.contains("while Fractonica is on screen"), phone.what)
        XCTAssertFalse(DeviceReading.note(.phone).contains("window is closed"))
        XCTAssertTrue(phone.lines.allSatisfy { $0.which == nil && $0.others.isEmpty })
    }

    // MARK: Pictures

    func testThirtyPicturesASecondWhereTheCameraMakesMore() {
        func pace(_ least: Double, _ most: Double) -> MacCamera.Pace {
            MacCamera.Pace(least: least, most: most, shortest: CMTime(seconds: 1 / most, preferredTimescale: 1_000_000))
        }
        XCTAssertNil(MacCamera.Pace.step(of: [pace(1, 30)]), "nothing to ask for")
        XCTAssertNil(MacCamera.Pace.step(of: []))
        XCTAssertEqual(MacCamera.Pace.step(of: [pace(1, 60)]), CMTime(value: 1, timescale: 30))
        // Fixed paces: only its own number, to the last digit, is taken.
        let near = pace(30.00003, 30.00003)
        XCTAssertEqual(MacCamera.Pace.step(of: [pace(60.0002, 60.0002), near]), near.shortest)
        XCTAssertNil(MacCamera.Pace.step(of: [pace(60, 60)]), "it has no slower one")
    }

    func testTheFirstPictureWaitsForTheLight() {
        var quick = FirstLight()
        XCTAssertEqual((0 ..< 6).map { quick.isGood(at: Double($0) / 30, adjusts: false) }, [false, false, false, false, true, true])
        // One that does not tell that it adjusts.
        var quiet = FirstLight(least: 0.5)
        XCTAssertEqual((0 ..< 40).firstIndex { quiet.isGood(at: Double($0) / 30, adjusts: false) }, 15)
        // One that never comes to rest.
        var restless = FirstLight(least: 0.5)
        XCTAssertEqual((0 ..< 40).firstIndex { restless.isGood(at: Double($0) / 30, adjusts: true) }, 30)
    }

    // MARK: Sound

    /// A capture session's block of a 440 Hz tone, in that format.
    private func sample(_ format: AVAudioFormat, from start: Int, count: Int) throws -> CMSampleBuffer {
        let plain = try XCTUnwrap(AVAudioFormat(commonFormat: .pcmFormatFloat32, sampleRate: format.sampleRate, channels: format.channelCount, interleaved: false))
        let made = try XCTUnwrap(AVAudioPCMBuffer(pcmFormat: plain, frameCapacity: AVAudioFrameCount(count)))
        made.frameLength = AVAudioFrameCount(count)
        for channel in 0 ..< Int(format.channelCount) {
            // The first one has the tone, the others are silent.
            for frame in 0 ..< count { made.floatChannelData![channel][frame] = channel == 0 ? 0.5 * Float(sin(2 * .pi * 440 * Double(start + frame) / format.sampleRate)) : 0 }
        }
        let block = try XCTUnwrap(AVAudioPCMBuffer(pcmFormat: format, frameCapacity: AVAudioFrameCount(count)))
        try XCTUnwrap(AVAudioConverter(from: plain, to: format)).convert(to: block, from: made)
        var sample: CMSampleBuffer?
        var timing = CMSampleTimingInfo(duration: CMTime(value: 1, timescale: CMTimeScale(format.sampleRate)), presentationTimeStamp: CMTime(value: CMTimeValue(start), timescale: CMTimeScale(format.sampleRate)), decodeTimeStamp: .invalid)
        XCTAssertEqual(CMSampleBufferCreate(
            allocator: nil, dataBuffer: nil, dataReady: false, makeDataReadyCallback: nil, refcon: nil, formatDescription: format.formatDescription,
            sampleCount: count, sampleTimingEntryCount: 1, sampleTimingArray: &timing, sampleSizeEntryCount: 0, sampleSizeArray: nil, sampleBufferOut: &sample), noErr)
        let whole = try XCTUnwrap(sample)
        XCTAssertEqual(CMSampleBufferSetDataBufferFromAudioBufferList(whole, blockBufferAllocator: nil, blockBufferMemoryAllocator: nil, flags: 0, bufferList: block.audioBufferList), noErr)
        return whole
    }

    private func crossings(_ heard: some Collection<Int16>) -> Int { zip(heard, heard.dropFirst()).filter { $0 < 0 && $1 >= 0 }.count }

    func testTheSoundOfACaptureSessionWhateverItIsMadeOf() throws {
        func format(_ common: AVAudioCommonFormat, _ rate: Double, _ channels: AVAudioChannelCount, _ interleaved: Bool) throws -> AVAudioFormat {
            try XCTUnwrap(AVAudioFormat(commonFormat: common, sampleRate: rate, channels: channels, interleaved: interleaved))
        }
        let kinds = try [
            format(.pcmFormatFloat32, 48_000, 1, true), format(.pcmFormatInt16, 44_100, 2, true), format(.pcmFormatInt32, 96_000, 1, true),
            format(.pcmFormatFloat32, 48_000, 2, false), format(.pcmFormatInt16, 16_000, 1, true),
        ]
        for kind in kinds {
            for wanted in [48_000, 16_000] {
                let reader = SoundReader()
                var heard: [Int16] = []
                // Blocks as short as a Mac's: about a hundredth of a second.
                let size = 512, blocks = Int(kind.sampleRate) * 2 / size
                for block in 0 ..< blocks { reader.read(try sample(kind, from: block * size, count: size), at: wanted) { heard += $0 } }
                let lasted = Double(blocks * size) / kind.sampleRate
                XCTAssertEqual(Double(heard.count), lasted * Double(wanted), accuracy: Double(wanted) * 0.03, "\(kind) at \(wanted)")
                let middle = heard[(heard.count / 4) ..< (heard.count * 3 / 4)]
                XCTAssertEqual(Double(middle.max() ?? 0), 16_384, accuracy: 700, "as loud as it was: \(kind)")
                XCTAssertEqual(Double(crossings(middle)) / Double(middle.count) * Double(wanted), 440, accuracy: 3, "no gap from block to block: \(kind)")
            }
        }
    }

    /// Another microphone, or another wish, while it runs.
    func testTheSoundFollowsAnotherMicrophoneAndAnotherRate() throws {
        let reader = SoundReader()
        let one = try XCTUnwrap(AVAudioFormat(commonFormat: .pcmFormatFloat32, sampleRate: 48_000, channels: 1, interleaved: true))
        let other = try XCTUnwrap(AVAudioFormat(commonFormat: .pcmFormatInt16, sampleRate: 24_000, channels: 1, interleaved: true))
        for (kind, wanted) in [(one, 48_000), (other, 48_000), (other, 16_000)] {
            var heard = 0
            for block in 0 ..< 50 { reader.read(try sample(kind, from: block * 480, count: 480), at: wanted) { heard += $0.count } }
            XCTAssertEqual(Double(heard), 50 * 480 / kind.sampleRate * Double(wanted), accuracy: Double(wanted) * 0.03)
        }
    }

    // MARK: With a private hub

    /// A window on the hub sees the camera the person chose, and waits while it is pulled out.
    func testAWindowOnTheHubSeesTheChosenCamera() async throws {
        let hub = try TestHub()
        defer { hub.remove() }
        try await hub.op("network_set", ["ssid": "test-net"])
        let journal = JournalModel(source: .live(home: folder), now: .now)
        let live = LiveModel(source: .made, folder: FleetModel.folder(of: journal))
        let fleet = FleetModel(source: .live, journal: journal, live: live, now: .now)
        journal.activate()
        fleet.activate()
        journal.pairing.address = hub.address.description
        journal.pairing.code = try await hub.pairingCode(name: "Desk Mac")
        await journal.pair()
        await eventually("the app is a device") { fleet.isDevice }
        let alias = try XCTUnwrap(fleet.standing?.alias)
        let device = try await hub.op("device_get", ["device": .string(alias)])
        XCTAssertTrue(device.text.contains(ThisDevice.mac), "the hub knows that it is a Mac")
        // It asks a device it is newly linked with what it has: that takes a moment longer.
        await eventually("the hub knows what it lends") {
            guard let known = try? await hub.op("device_get", ["device": .string(alias)]).text else { return false }
            return known.contains("\"cam\"") && known.contains("\"mic\"")
        }

        live.look()
        await eventually("the cameras are known") { live.equipment != nil }
        for instrument in live.instruments { await live.setSwitch(true, of: instrument) }
        let window = try await StreamViewer(hub, device: alias, instrument: "cam"), ear = try await StreamViewer(hub, device: alias, instrument: "mic", hears: true)
        await eventually("a picture and a sound come") { window.seen.pictures > 3 && ear.seen.samples > 9600 }
        XCTAssertEqual([window.seen.width, window.seen.height], [1280, 720], "it lies")
        XCTAssertEqual(try colour(of: window.seen.jpeg), "green")
        live.choose(MadeDevices.equipment.cameras[1])
        await eventually("the other one is seen") { (try? self.colour(of: window.seen.jpeg)) == "blue" }

        live.took(.equipment(LiveEquipment(cameras: [MadeDevices.equipment.cameras[0]], microphone: "Made microphone")))
        XCTAssertEqual(live.live, [.mic])
        await eventually("the window waits") { window.seen.said.last?.hasPrefix("waiting") == true }
        let seen = window.seen.pictures, heard = ear.seen.samples
        try await Task.sleep(for: .seconds(1))
        XCTAssertEqual(window.seen.pictures, seen, "nothing of the Mac's other camera is sent")
        XCTAssertGreaterThan(ear.seen.samples, heard, "the sound goes on")
        live.took(.equipment(MadeDevices.equipment))
        await eventually("the picture comes back") { window.seen.pictures > seen + 3 }
        XCTAssertEqual(try colour(of: window.seen.jpeg), "blue")
        print("The window heard", window.seen.said)

        live.stop()
        await eventually("nothing is live") { live.live.isEmpty }
        window.close()
        ear.close()
        await journal.unpair()
        await eventually("the node ends") { !fleet.isDevice }
        fleet.device.quit()
        XCTAssertNil(live.chosen)
        journal.rest()
    }

    /// Of the disc, wherever it is: the made cameras' ones differ in it.
    private func colour(of jpeg: Data) throws -> String {
        let source = try XCTUnwrap(CGImageSourceCreateWithData(jpeg as CFData, nil)), image = try XCTUnwrap(CGImageSourceCreateImageAtIndex(source, 0, nil))
        var bytes = [UInt8](repeating: 0, count: 64 * 36 * 4)
        let context = try XCTUnwrap(CGContext(
            data: &bytes, width: 64, height: 36, bitsPerComponent: 8, bytesPerRow: 64 * 4, space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue))
        context.draw(image, in: CGRect(x: 0, y: 0, width: 64, height: 36))
        let pixels = stride(from: 0, to: bytes.count, by: 4).map { (green: Int(bytes[$0 + 1]), blue: Int(bytes[$0 + 2])) }
        let brightest = try XCTUnwrap(pixels.max { $0.green + $0.blue < $1.green + $1.blue })
        return brightest.green > brightest.blue ? "green" : "blue"
    }
}
