import XCTest
import FractonicaNode
@testable import Fractonica
@testable import FractonicaInstruments

/// A phone's sensors and its button, lent to the hub (docs/design/device-app.md):
/// what the hub knows them by, their units and signs, who may use what and
/// when. Nothing here measures anything real.
@MainActor
final class SensorTests: XCTestCase {
    private typealias FakeDevices = LiveTests.FakeDevices

    private let hd = CameraWish(longSide: 1280, shortSide: 720, quality: 80)
    private let idle = SensorWish(isStreaming: false, rate: 1)
    private let owner = LiveModel.Owner(hub: "one", client: "a")
    private var folder: URL!

    override func setUp() async throws {
        folder = FileManager.default.temporaryDirectory.appendingPathComponent("fx-sensors-\(UUID().uuidString.prefix(8))")
    }

    override func tearDown() async throws {
        try? FileManager.default.removeItem(at: folder)
        Awake.shared.set(.live, false)
    }

    /// A phone that is paired, with these switched on as well as those that are from the start.
    private func model(_ devices: FakeDevices, on: [LiveInstrument] = []) async -> LiveModel {
        let model = LiveModel(source: .made, folder: folder, table: .phone, devices: devices)
        model.belongs(to: owner)
        for instrument in on { await model.setSwitch(true, of: instrument) }
        return model
    }

    // MARK: What the hub knows them by

    /// The hub, its dashboard and people's flows go by these: a change here breaks them.
    func testNamesOrderAndUnitsStay() {
        XCTAssertEqual(
            LiveTable.phone.instruments.map(\.name), ["back", "front", "mic", "button", "motion", "compass", "air", "near", "light", "place", "haptic", "torch", "screen"],
            "the order is the port: new ones at the end")
        XCTAssertLessThanOrEqual(LiveTable.phone.instruments.count, 14, "the node takes no more")
        func channels(_ sensor: LiveInstrument) -> [String] { sensor.channels.map { "\($0.name) \($0.quantity)" } }
        XCTAssertEqual(channels(.motion), [
            "ax acceleration", "ay acceleration", "az acceleration", "gx turnRate", "gy turnRate", "gz turnRate", "roll angle", "pitch angle", "yaw angle",
        ])
        XCTAssertEqual(channels(.compass), ["heading angle", "mx magneticField", "my magneticField", "mz magneticField"])
        XCTAssertEqual(channels(.air), ["pressure pressure", "height length"])
        XCTAssertEqual(channels(.near), ["near near"])
        XCTAssertEqual(channels(.light), ["light illuminance"])
        XCTAssertEqual(channels(.place), ["lat position", "lon position", "height length", "speed speed", "accuracy length"])
        XCTAssertEqual(LiveTable.phone.instruments.filter { $0.kind == .sensor }.map(\.most), [100, 50, 1, 10, 5, 1])
        XCTAssertEqual(LiveTable.phone.instruments.filter(\.isQuiet), [.place], "where the person is, the hub is told only when it asks")
        XCTAssertEqual(LiveTable.mac.instruments, [.cam, .mic])
    }

    // MARK: Units and signs

    func testAPhoneOnItsBackReadsAsItShould() {
        let none = Samples.Vector(), down = Samples.Vector(x: 0, y: 0, z: -1)
        XCTAssertEqual(Samples.motion(gravity: down, push: none, turn: none, roll: 0, pitch: 0, yaw: 0), [0, 0, -9807, 0, 0, 0, 0, 0, 0])
        // Pushed upwards by half a g, turning a quarter turn a second, its right side down by a right angle.
        XCTAssertEqual(
            Samples.motion(gravity: .init(x: 1), push: .init(y: 0.5), turn: .init(z: .pi / 2), roll: .pi / 2, pitch: -.pi / 4, yaw: .pi),
            [9807, 4903, 0, 0, 0, 90_000, 90_000, -45_000, 180_000])
    }

    func testTheOthersUnits() {
        let none = NodeChannel.noValue
        XCTAssertEqual(Samples.compass(heading: 359.5, field: .init(x: 20, y: -1.5, z: -44)), [359_500, 20_000, -1500, -44_000])
        XCTAssertEqual(Samples.compass(heading: -1, field: nil), [none, none, none, none], "north is not known yet")
        XCTAssertEqual(Samples.air(pressure: 101.325, climbed: -2.5), [101_325_000, -2500], "1013 hPa, half a storey down")
        XCTAssertEqual([Samples.near(true), Samples.near(false)], [[1], [0]])
        XCTAssertEqual(Samples.light(200), [200_000])
        XCTAssertEqual(
            Samples.place(latitude: -33.8568, longitude: 151.2153, height: nil, speed: 1.4, accuracy: 4.7),
            [-338_568_000, 1_512_153_000, none, 1400, 4700])
        XCTAssertEqual(Samples.place(latitude: 0, longitude: -180, height: 8849, speed: nil, accuracy: nil), [0, -1_800_000_000, 8_849_000, none, none])
        // What no number of 32 bits holds is no value, not another one.
        XCTAssertEqual(Samples.light(1e9), [none])
        XCTAssertEqual(Samples.light(.nan), [none])
    }

    /// Dark, a lamp and daylight are told apart, each about where it should be.
    func testTheLightIsToldByTheCamerasSettings() throws {
        func lux(_ seconds: Double, _ sensitivity: Double, _ off: Double = 0) throws -> Double {
            try XCTUnwrap(LightMeter.lux(aperture: 2.2, seconds: seconds, sensitivity: sensitivity, off: off))
        }
        let sun = try lux(1.0 / 4000, 25), room = try lux(1.0 / 33, 200), night = try lux(1.0 / 15, 2000)
        XCTAssertTrue((50_000 ... 300_000).contains(sun), "\(sun)")
        XCTAssertTrue((100 ... 500).contains(room), "\(room)")
        XCTAssertLessThan(night, 20)
        // Too dark even for the longest and most sensitive picture: the camera says by how much.
        XCTAssertEqual(try lux(1.0 / 15, 2000, -3), night / 8, accuracy: 0.001)
        XCTAssertNil(LightMeter.lux(aperture: 2.2, seconds: 0, sensitivity: 100, off: 0), "a camera that has not looked yet")
    }

    func testSoManyASecondPass() {
        func passed(_ rate: Double, of given: Double, seconds: Double = 10) -> Int {
            var pace = Pace()
            return (0 ..< Int(given * seconds)).filter { pace.isDue(at: Double($0) / given, every: 1 / rate) }.count
        }
        XCTAssertEqual(passed(1, of: 100), 10)
        XCTAssertEqual(passed(50, of: 100), 500)
        XCTAssertEqual(passed(30, of: 100), 300, accuracy: 3)
        XCTAssertEqual(passed(50, of: 20), 200, "what comes slower comes all")
    }

    // MARK: The switches

    func testWhatIsOnAtFirst() async {
        let devices = FakeDevices(), model = LiveModel(source: .made, folder: folder, table: .phone, devices: devices)
        XCTAssertTrue(model.switches.isEmpty, "with nobody to lend to nothing is on")
        model.belongs(to: owner)
        XCTAssertEqual(model.switches, [.button, .motion, .compass])
        XCTAssertEqual(devices.asked, [], "the system is asked nothing for them")
        // What is switched off stays off, also when it is all of them.
        for instrument in [LiveInstrument.button, .motion, .compass] { await model.setSwitch(false, of: instrument) }
        let again = LiveModel(source: .made, folder: folder, table: .phone, devices: FakeDevices())
        again.belongs(to: owner)
        XCTAssertTrue(again.switches.isEmpty)
        // Another pairing begins as at first; without one all is off.
        again.belongs(to: LiveModel.Owner(hub: "two", client: "b"))
        XCTAssertEqual(again.switches, [.button, .motion, .compass])
        again.belongs(to: nil)
        XCTAssertTrue(again.switches.isEmpty)
    }

    /// The app was updated: its switches are as they were, and what is new is as at first.
    func testSwitchesKeptByTheVersionBefore() async throws {
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        try Data(#"{"owner":{"hub":"one","client":"a"},"instruments":["front"]}"#.utf8).write(to: folder.appendingPathComponent("lent.json"))
        let model = LiveModel(source: .made, folder: folder, table: .phone, devices: FakeDevices())
        model.belongs(to: owner)
        XCTAssertEqual(model.switches, [.front, .button, .motion, .compass])
        await model.setSwitch(false, of: .motion)
        XCTAssertEqual(LiveModel(source: .made, folder: folder, table: .phone, devices: FakeDevices()).switches, [.front, .button, .compass])
    }

    func testTheSystemIsAskedAndMayRefuse() async {
        let devices = FakeDevices(), model = await model(devices)
        devices.permissions = [.air: .notAsked, .place: .notAsked, .light: .refused]
        await model.setSwitch(true, of: .air)
        XCTAssertTrue(model.switches.contains(.air))
        devices.says = false
        for instrument in [LiveInstrument.place, .light] { await model.setSwitch(true, of: instrument) }
        XCTAssertEqual(devices.asked, [.air, .place])
        XCTAssertEqual(model.refused, [.place, .light])
        XCTAssertEqual(
            DeviceReading.refusedNote(model.refused, .device),
            "The system refuses Fractonica Device the camera and the location. Allow it in its settings, then switch it on here.")
        // Taken back in the system's settings.
        devices.permissions[.air] = .refused
        model.activate()
        XCTAssertFalse(model.switches.contains(.air))
        XCTAssertTrue(model.switches.contains(.motion), "for this one there is nothing to take back")
    }

    // MARK: What runs

    func testAValueASecondIsNoStream() async {
        let devices = FakeDevices(), model = await model(devices)
        model.wants(.motion, measured: idle)
        model.wants(.air, measured: idle)
        XCTAssertEqual(devices.measures.last, [.motion: idle], "the air is switched off")
        XCTAssertEqual(model.live, [], "nothing to show and to stop")
        XCTAssertFalse(Awake.shared.reasons.contains(.live))
        let fast = SensorWish(isStreaming: true, rate: 100)
        model.wants(.motion, measured: fast)
        XCTAssertEqual(devices.measures.last, [.motion: fast])
        XCTAssertEqual(model.live, [.motion])
        XCTAssertTrue(Awake.shared.reasons.contains(.live))
        XCTAssertEqual(DeviceReading.read(model, isLent: true).state, "LIVE")
        // STOP: nothing at all until the node says that the stream is over, then a value a second again.
        model.stop()
        XCTAssertEqual(devices.measures.last, [:])
        XCTAssertEqual(model.live, [])
        model.wants(.motion, measured: idle)
        XCTAssertEqual(devices.measures.last, [.motion: idle])
        // Off the screen everything rests.
        model.rest()
        XCTAssertEqual(devices.measures.last, [:])
        model.activate()
        XCTAssertEqual(devices.measures.last, [.motion: idle])
        await model.setSwitch(false, of: .motion)
        XCTAssertEqual(devices.measures.last, [:])
        XCTAssertEqual(model.access(of: .motion), .off)
    }

    func testThePageSaysWhenThePlaceIsAskedFor() async {
        let model = await model(FakeDevices(), on: [.place])
        func said() -> String? { DeviceReading.read(model, isLent: true).lines.first { $0.instrument == .place }?.state }
        XCTAssertEqual(said(), "Ready")
        model.wants(.place, measured: idle)
        XCTAssertEqual(said(), "Asked just now")
        XCTAssertEqual(model.live, [])
        model.wants(.place, measured: SensorWish(isStreaming: true, rate: 1))
        XCTAssertEqual(said(), "Live")
        model.wants(.place, measured: nil)
        XCTAssertEqual(said(), "Ready")
        // The one that tells a value each second by itself says nothing of it.
        model.wants(.motion, measured: idle)
        XCTAssertEqual(DeviceReading.read(model, isLent: true).lines.first { $0.instrument == .motion }?.state, "Ready")
    }

    func testTheFrontCameraTellsTheLight() async {
        let devices = FakeDevices(), model = await model(devices, on: [.light, .front, .back])
        model.wants(.light, measured: idle)
        XCTAssertEqual(devices.lights.last, 1)
        XCTAssertEqual(devices.running, [], "no picture is made for it")
        XCTAssertEqual(devices.measures, [], "it is no sensor of the phone's")
        // Both cameras run on this phone: a stream beside it changes nothing.
        model.wants(.back, hd)
        XCTAssertEqual(devices.lights.last, 1)
        XCTAssertEqual(model.live, [.back])
        // The app's own use of the cameras comes first, and it comes back after it.
        for taker in [LiveModel.Taker.story, .scanner] {
            await model.take(taker)
            XCTAssertEqual(devices.lights.last, 0)
            XCTAssertEqual(model.access(of: .light), .taken)
            model.giveBack(taker)
            XCTAssertEqual(devices.lights.last, 1)
        }
        // The system took the cameras: what was asked of them is left as it is, for it to come back by itself.
        let before = devices.films.count
        model.took(.camerasTaken(true))
        XCTAssertEqual(model.access(of: .light), .taken)
        XCTAssertEqual(devices.films.count, before)
        model.took(.camerasTaken(false))
        XCTAssertEqual(model.access(of: .light), .open)
        XCTAssertEqual(devices.films.count, before)
    }

    /// The light alone, while another app has the cameras.
    func testTheLightWaitsForTheSystemAlone() async {
        let devices = FakeDevices(), model = await model(devices, on: [.light])
        model.wants(.light, measured: idle)
        model.took(.camerasTaken(true))
        XCTAssertEqual(model.access(of: .light), .taken)
        await model.setSwitch(false, of: .light)
        XCTAssertEqual(devices.lights.last, 0, "switched off there is nothing to wait for")
        XCTAssertEqual(model.access(of: .light), .off)
    }

    /// An iPhone 7 runs one camera at a time: a picture somebody wants comes before the light.
    func testOnAnOldPhoneTheLightWaitsForTheBackCamera() async {
        let devices = FakeDevices(), model = await model(devices, on: [.light, .front, .back])
        devices.runsBoth = false
        model.wants(.light, measured: idle)
        XCTAssertEqual(devices.lights.last, 1)
        model.wants(.back, hd)
        XCTAssertEqual(devices.running, [.back])
        XCTAssertEqual(devices.lights.last, 0)
        XCTAssertEqual(DeviceReading.read(model, isLent: true).lines.first { $0.instrument == .light }?.state, "Waits, the camera is in use")
        model.wants(.back, nil)
        XCTAssertEqual(devices.lights.last, 1)
        // The front camera sees and tells the light at once.
        model.wants(.front, hd)
        XCTAssertEqual(devices.running, [.front])
        XCTAssertEqual(devices.lights.last, 1)
    }

    // MARK: The button

    func testTheButtonIsLetGoWhateverHappens() async {
        let model = await model(FakeDevices())
        func said() -> String? { DeviceReading.read(model, isLent: true).lines.first { $0.instrument == .button }?.state }
        model.press(true)
        XCTAssertTrue(model.isPressed)
        XCTAssertEqual(said(), "Pressed")
        XCTAssertEqual(model.live, [], "a press is no stream")
        await model.setSwitch(false, of: .button)
        XCTAssertFalse(model.isPressed)
        model.press(true)
        XCTAssertFalse(model.isPressed, "it is switched off")
        await model.setSwitch(true, of: .button)
        model.press(true)
        model.rest()
        XCTAssertFalse(model.isPressed, "the app left the screen under the finger")
        model.press(true)
        XCTAssertFalse(model.isPressed)
        model.activate()
        model.press(true)
        model.belongs(to: nil)
        XCTAssertFalse(model.isPressed)
    }

    // MARK: Words

    func testWhatIsSaidOfThem() async {
        XCTAssertEqual(LiveInstrument.words([.back, .mic, .motion]), ["Back camera", "Microphone", "Motion"])
        XCTAssertEqual(LiveInstrument.words([.back, .front, .mic, .motion, .compass, .place]), ["Both cameras", "Microphone", "3 sensors"])
        let phone = await model(FakeDevices()), mac = LiveModel(source: .made, folder: nil, table: .mac, devices: FakeDevices())
        XCTAssertTrue(DeviceReading.read(phone, isLent: true).what.contains("At first only button, motion and compass are on."))
        XCTAssertTrue(DeviceReading.read(mac, isLent: true).what.contains("Each is off until you switch it on"))
        XCTAssertTrue(DeviceReading.note(.phone).contains("The place it tells only when"))
        XCTAssertFalse(DeviceReading.note(.mac).contains("sensor"))
        // Paired with nobody, nothing is on, whatever a made-up device holds.
        let alone = DeviceReading.read(LiveModel(source: .demo, folder: nil, table: .phone), isLent: false)
        XCTAssertEqual(alone.state, "NOT PAIRED")
        XCTAssertFalse(alone.isLit)
        XCTAssertFalse(alone.lines.contains { $0.isOn || $0.canSwitch })
    }
}

private func XCTAssertEqual(_ one: Int, _ other: Int, accuracy: Int, file: StaticString = #filePath, line: UInt = #line) {
    XCTAssertTrue(abs(one - other) <= accuracy, "\(one) is not \(other) ± \(accuracy)", file: file, line: line)
}
