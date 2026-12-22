import Foundation
import FractonicaNode

/// What the phone lends its hub (PHONE-1 stage A,
/// docs/design/phone-p1-stage-a.md). The number is the instrument's place in
/// the node's table, and that is its port on the hub: the order stays, and
/// new ones are added at the end.
enum LiveInstrument: Int, CaseIterable, Sendable {
    case back, front, mic

    /// Its name on the hub.
    var name: String {
        switch self {
        case .back: return "back"
        case .front: return "front"
        case .mic: return "mic"
        }
    }

    /// Its name in the app.
    var word: String {
        switch self {
        case .back: return "Back camera"
        case .front: return "Front camera"
        case .mic: return "Microphone"
        }
    }

    var isCamera: Bool { self != .mic }
    static let cameras: [LiveInstrument] = [.back, .front]

    /// As the node lists it.
    var entry: NodeInstrument { NodeInstrument(name: name, kind: isCamera ? .camera() : .microphone()) }

    /// Those that stream, said shortly: `Both cameras`, `Microphone`.
    static func words(_ live: [LiveInstrument]) -> [String] {
        let cameras = live.filter(\.isCamera)
        return (cameras.count > 1 ? ["Both cameras"] : cameras.map(\.word)) + live.filter { !$0.isCamera }.map(\.word)
    }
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
}

/// The cameras and the microphone behind the instruments. What is asked is
/// done one after the other, away from the main thread.
protocol LiveDevices: AnyObject, Sendable {
    /// Whether both cameras can run at once.
    var runsBoth: Bool { get }
    func has(_ instrument: LiveInstrument) -> Bool
    func permission(for instrument: LiveInstrument) -> LivePermission
    /// Asks the person, where they were not asked yet.
    func ask(for instrument: LiveInstrument) async -> Bool
    /// Runs these cameras so and lets the others rest.
    func film(_ wishes: [LiveInstrument: CameraWish])
    /// Runs the microphone at this rate, or (0) lets it rest.
    func hear(at rate: Int)
    /// Returns when all that was asked before has been done.
    func settled() async
}

/// What stands behind the instruments of this launch (`--live`).
enum LiveSource: Equatable, Sendable {
    /// The device's own cameras and microphone.
    case device
    /// Made pictures and a tone, sent as the real ones are: a simulator has
    /// no camera, and its microphone is the Mac's.
    case made
    /// Switches kept in memory, with nothing behind them.
    case demo
    /// The same, and all three shown as live.
    case shown
    /// The device lends nothing (a Mac).
    case none

    /// A launch that pins anything never uses the real ones, whatever it asks for.
    init(_ arguments: LaunchArguments, fleet: FleetSource) {
        switch arguments.live {
        case "made": self = .made
        case "shown": self = .shown
        default:
            #if os(iOS)
            self = fleet == .live && !arguments.pinsState ? .device : .demo
            #else
            self = arguments.pinsState ? .demo : .none
            #endif
        }
    }
}
