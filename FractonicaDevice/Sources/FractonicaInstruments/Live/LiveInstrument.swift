import Foundation
import FractonicaNode

/// What the app lends its hub (PHONE-1 stage A,
/// docs/design/phone-p1-stage-a.md; a Mac's, docs/design/mac-devices.md; the
/// button and the sensors, docs/design/device-app.md, §3).
/// Its raw value is its name on the hub.
public enum LiveInstrument: String, CaseIterable, Sendable {
    /// A phone's two cameras.
    case back, front
    /// A Mac's camera, whichever of those connected to it the person chose.
    case cam
    case mic
    /// A field on the screen that the person presses.
    case button
    /// How the phone moves and is held.
    case motion
    case compass
    /// The barometer: the pressure, and how far the phone went up or down.
    case air
    /// Whether something is close to the screen.
    case near
    /// How bright it is, estimated by the front camera (``LightMeter``).
    case light
    /// Where the phone is.
    case place
    /// The phone shakes when the hub says so.
    case haptic
    /// The lamp beside the back camera.
    case torch
    /// Whatever the hub puts on the glass (``ScreenModel``).
    case screen

    public enum Kind: Sendable { case camera, microphone, button, sensor, vibration, lamp, screen }

    public var kind: Kind {
        switch self {
        case .back, .front, .cam: return .camera
        case .mic: return .microphone
        case .button: return .button
        case .motion, .compass, .air, .near, .light, .place: return .sensor
        case .haptic: return .vibration
        case .torch: return .lamp
        case .screen: return .screen
        }
    }

    /// The hub does something with it, and learns nothing from it.
    public var isOutput: Bool { kind == .vibration || kind == .lamp }

    public var name: String { rawValue }

    /// Its name in the app.
    public var word: String {
        switch self {
        case .back: return "Back camera"
        case .front: return "Front camera"
        case .cam: return "Camera"
        case .mic: return "Microphone"
        case .button: return "Button"
        case .motion: return "Motion"
        case .compass: return "Compass"
        case .air: return "Air pressure"
        case .near: return "Something near"
        case .light: return "Light"
        case .place: return "Place"
        case .haptic: return "Vibration"
        case .torch: return "Flashlight"
        case .screen: return "Screen"
        }
    }

    public var isCamera: Bool { kind == .camera }

    /// On from the pairing on: what the system asks the person nothing about,
    /// and what they would not notice (D6). Everything else waits for its switch,
    /// but for what an app adds that is made for it (``LiveModel/firstOn``).
    public static let harmless: Set<LiveInstrument> = [.button, .motion, .compass]

    /// As the node lists it.
    @MainActor
    public var entry: NodeInstrument {
        switch kind {
        case .camera: return NodeInstrument(name: name, kind: .camera())
        case .microphone: return NodeInstrument(name: name, kind: .microphone())
        case .button: return NodeInstrument(name: name, kind: .button)
        case .vibration: return NodeInstrument(name: name, kind: .vibration)
        case .lamp: return NodeInstrument(name: name, kind: .lamp)
        case .screen: return NodeInstrument(name: name, kind: .screen(width: ThisDevice.glass.width, height: ThisDevice.glass.height))
        case .sensor: return NodeInstrument(name: name, kind: .sensor(channels, most: most, isQuiet: isQuiet))
        }
    }

    /// Those that are live, said shortly: `Both cameras`, `Microphone`, `3 sensors`.
    /// A line has room for three: after two of more, the rest is counted (`5 more`).
    public static func words(_ live: [LiveInstrument]) -> [String] {
        func some(_ kinds: [Kind], _ all: (Int) -> String) -> [(word: String, count: Int)] {
            let some = live.filter { kinds.contains($0.kind) }
            return some.count > 1 ? [(all(some.count), some.count)] : some.map { ($0.word, 1) }
        }
        let words = some([.camera]) { _ in "Both cameras" } + some([.microphone]) { _ in "" }
            + some([.lamp]) { _ in "" } + some([.vibration]) { _ in "" } + some([.sensor]) { "\($0) sensors" }
        guard words.count > 3 else { return words.map(\.word) }
        return words.prefix(2).map(\.word) + ["\(words.dropFirst(2).reduce(0) { $0 + $1.count }) more"]
    }
}

/// The instruments a device has, in the order its node lists them. The place
/// in it is an instrument's port on the hub: the order stays, and new ones
/// are added at the end.
public struct LiveTable: Equatable, Sendable {
    public let instruments: [LiveInstrument]

    /// A phone's, with everything a phone may have.
    public static let phone = LiveTable(instruments: [
        .back, .front, .mic, .button, .motion, .compass, .air, .near, .light, .place, .haptic, .torch, .screen,
    ])
    public static let mac = LiveTable(instruments: [.cam, .mic])

    /// This device's. A sensor, a lamp or a vibration that it lacks is not in it: that never changes, so the order holds.
    @MainActor
    public static func here(_ source: LiveSource) -> LiveTable {
        #if os(macOS)
        return mac
        #else
        return source == .device ? LiveTable(instruments: phone.instruments.filter(PhoneDevices.isThere)) : phone
        #endif
    }

    public var cameras: [LiveInstrument] { instruments.filter(\.isCamera) }
    public func place(of instrument: LiveInstrument) -> Int? { instruments.firstIndex(of: instrument) }
    public subscript(place: Int) -> LiveInstrument? { instruments.indices.contains(place) ? instruments[place] : nil }
}

/// Where the instruments hand over what they see, hear and measure.
struct LiveFeed: Sendable {
    let feed: NodeFeed
    let table: LiveTable

    func give(picture: Data, of camera: LiveInstrument, age: Double) {
        if let place = table.place(of: camera) { feed.give(picture: picture, of: place, age: age) }
    }

    func give(sound: UnsafeBufferPointer<Int16>) {
        if let place = table.place(of: .mic) { feed.give(sound: sound, of: place) }
    }

    func give(_ sample: [Int32], of sensor: LiveInstrument, age: Double) {
        if let place = table.place(of: sensor) { feed.give(sample: sample, of: place, age: age) }
    }
}

/// A camera connected to the Mac.
public struct LiveCamera: Codable, Equatable, Sendable, Identifiable {
    /// The system's own, the same whenever it is connected.
    public let id: String
    /// As its maker, or its owner, calls it.
    public let name: String
    /// It sees nothing now: the lid is closed, or its cover.
    public var isShut = false

    private enum CodingKeys: CodingKey { case id, name }
}

/// What is connected to the Mac now.
public struct LiveEquipment: Equatable, Sendable {
    /// The one to begin with first.
    public var cameras: [LiveCamera] = []
    /// The microphone the system's settings name; `nil`: there is none.
    public var microphone: String?

    /// For a launch that shows made-up boards.
    public static let demo = LiveEquipment(
        cameras: [LiveCamera(id: "demo-1", name: "Built-in camera"), LiveCamera(id: "demo-2", name: "Desk camera")], microphone: "Built-in microphone")
}

/// Whether the system lets the app use an instrument.
enum LivePermission: Sendable, Equatable {
    case notAsked, allowed, refused
}

/// What the cameras and the microphone tell by themselves.
enum LiveEvent: Sendable, Equatable {
    /// The system took the cameras (another app has them, the phone is too warm), or gave them back.
    case camerasTaken(Bool)
    /// The system took the microphone (a call), or gave it back.
    case microphoneTaken(Bool)
    /// A camera is too warm for what it does, or no longer.
    case warm(Bool)
    /// The system put the lamp out, and it cannot be lit now (the phone is too hot).
    case lampOut
    /// What is connected, once someone looks, and at every change (a Mac).
    case equipment(LiveEquipment)
}

/// The cameras, the microphone, the sensors and the outputs behind the instruments. What
/// is asked of the first two is done one after the other, away from the main thread.
protocol LiveDevices: AnyObject, Sendable {
    /// Whether both cameras can run at once.
    var runsBoth: Bool { get }
    func has(_ instrument: LiveInstrument) -> Bool
    func permission(for instrument: LiveInstrument) -> LivePermission
    /// Asks the person, where they were not asked yet.
    func ask(for instrument: LiveInstrument) async -> Bool
    /// Runs these cameras so and lets the others rest. `light`: tells so many
    /// times a second how bright it is, for which the front camera runs as well.
    func film(_ wishes: [LiveInstrument: CameraWish], light: Int)
    /// Runs the microphone at this rate, or (0) lets it rest.
    func hear(at rate: Int)
    /// Runs these sensors so and lets the others rest; ``LiveInstrument/light``
    /// is not among them (``film(_:light:)``).
    @MainActor func measure(_ wishes: [LiveInstrument: SensorWish])
    /// Lets the lamp shine so brightly, up to 1, or (0) puts it out.
    func shine(_ brightness: Double)
    /// Shakes the phone so, in the place of the step before, or (`nil`) lets it be still.
    @MainActor func vibrate(_ step: VibrationStep?)
    /// Returns when all that was asked before has been done.
    func settled() async
    /// Tells from now on what is connected (a Mac).
    func look()
    /// Which of the connected cameras ``LiveInstrument/cam`` is.
    func use(camera: String?)
}

extension LiveDevices {
    // A Mac has no sensors, no lamp and no vibration.
    func measure(_ wishes: [LiveInstrument: SensorWish]) {}
    func shine(_ brightness: Double) {}
    func vibrate(_ step: VibrationStep?) {}
    // A phone's cameras are the same all its life.
    func look() {}
    func use(camera: String?) {}
}

/// What stands behind the instruments of this launch (`--live`).
public enum LiveSource: Equatable, Sendable {
    /// The device's own cameras, microphone and sensors.
    case device
    /// Made pictures, a tone and made values, sent as the real ones are: a
    /// simulator has no camera, and its microphone is the Mac's.
    case made
    /// Switches kept in memory, with nothing behind them.
    case demo
    /// The same, and all of them shown as live.
    case shown
}
