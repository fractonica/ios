import Foundation
import Observation
import FractonicaInstruments
import FractonicaKit

/// What the person has set about standby; kept on the device.
struct StandbySettings: Equatable, Sendable, Codable {
    /// Off until the person switches it on.
    var isOn = false
    /// The points of a Helion that are captured: at first the two that ring.
    var events: Set<NodeKind> = [.start, .node]
    /// The Mac's camera the switch was given to. No other takes its place:
    /// who pointed one at a room did not agree to be filmed by another.
    var camera: LiveCamera?

    init(isOn: Bool = false, events: Set<NodeKind> = [.start, .node], camera: LiveCamera? = nil) {
        (self.isOn, self.events, self.camera) = (isOn, events, camera)
    }

    /// What another version kept still holds; an event it does not know is left out.
    init(from decoder: any Decoder) throws {
        let kept = try decoder.container(keyedBy: CodingKeys.self)
        isOn = try kept.decodeIfPresent(Bool.self, forKey: .isOn) ?? false
        events = try kept.decodeIfPresent([String].self, forKey: .events).map { Set($0.compactMap(NodeKind.init(rawValue:))) } ?? [.start, .node]
        camera = try kept.decodeIfPresent(LiveCamera.self, forKey: .camera)
    }

    func encode(to encoder: any Encoder) throws {
        var kept = encoder.container(keyedBy: CodingKeys.self)
        try kept.encode(isOn, forKey: .isOn)
        try kept.encode(NodeKind.allCases.filter(events.contains).map(\.rawValue), forKey: .events)
        try kept.encodeIfPresent(camera, forKey: .camera)
    }

    private enum CodingKeys: String, CodingKey { case isOn, events, camera }
}

/// Why the last event was not captured, where nobody was there to be told.
enum StandbyTrouble: Equatable, Sendable {
    /// The system does not let the app use the camera or the microphone.
    case refused
    case noCamera
    /// It was filmed, but could not be written into the journal.
    case notKept
}

/// Standby (docs/design/standby.md): while it is on and the app is in front,
/// nothing rings. The chosen points of each Helion film themselves with the
/// front camera, a Flavon before and a Flavon after, and the screen saver
/// comes back. A Mac is in front as long as its window can be seen, and films
/// with the camera it was given.
///
/// It holds what the person set and which event is next; `CallModel` runs
/// them, since a capture is a call that nobody has to answer.
@MainActor
@Observable
final class StandbyModel {
    private(set) var settings: StandbySettings
    /// The next event that will be captured; `nil` while standby is off.
    private(set) var next: StandbyShot?
    private(set) var trouble: StandbyTrouble?
    /// Whether something here can film.
    let isOffered: Bool
    /// What is connected to a Mac, the one to begin with first, once someone
    /// looked (``found(_:)``); `nil` on a phone, which films with its front camera.
    private(set) var cameras: [LiveCamera]?

    private let clock: Catalogue
    private let keeps: Bool
    /// The event last filmed, or let pass: it is not begun again.
    @ObservationIgnored private var done: String?
    private static let key = "standby"

    /// - Parameters:
    ///   - keeps: whether what is set is kept for the next launch.
    ///   - shownOn: a pinned launch: it stands switched on.
    init(clock: Catalogue, isOffered: Bool, keeps: Bool, shownOn: Bool = false) {
        (self.clock, self.isOffered, self.keeps) = (clock, isOffered, keeps)
        let kept = keeps ? UserDefaults.standard.data(forKey: StandbyModel.key) : nil
        settings = kept.flatMap { try? JSONDecoder().decode(StandbySettings.self, from: $0) } ?? StandbySettings()
        if shownOn { settings.isOn = true }
    }

    var isOn: Bool { isOffered && settings.isOn }

    func setOn(_ on: Bool) {
        settings.isOn = on
        (trouble, done) = (nil, nil)
        settle()
        keep()
    }

    func set(_ kind: NodeKind, _ chosen: Bool) {
        if chosen { settings.events.insert(kind) } else { settings.events.remove(kind) }
        keep()
    }

    /// The Mac's camera that films, or would.
    var camera: LiveCamera? { settings.camera ?? cameras?.first }

    /// Whether that one is not connected now, or sees nothing.
    var isCameraGone: Bool { cameras.map { all in all.first { $0.id == camera?.id }?.isShut ?? true } ?? false }

    /// These cameras are connected to the Mac.
    func found(_ cameras: [LiveCamera]) {
        self.cameras = cameras
        if isOn, settings.camera == nil {
            settle()
            keep()
        }
    }

    /// Another of the Mac's cameras, by the person's hand.
    func use(_ camera: LiveCamera) {
        settings.camera = camera
        keep()
    }

    /// Switched on, it is given to one camera, the one its page names.
    private func settle() {
        if isOn, settings.camera == nil { settings.camera = cameras?.first }
    }

    /// The person was asked for the camera, and refused.
    func refused() { trouble = .refused }

    /// Finds the next event for the moment it is.
    func look(now: Instant, quiet: QuietHours, zone: TimeZone) {
        let found = isOn ? StandbyShots.next(clock, after: now, events: settings.events, quiet: quiet, zone: zone, done: done) : nil
        if found != next { next = found }
    }

    /// An event was filmed, or let pass, or could not be filmed.
    func finished(_ node: HelionNode, _ trouble: StandbyTrouble?) {
        done = node.id
        if next?.node.id == node.id { next = nil }
        self.trouble = trouble
    }

    private func keep() {
        guard keeps, let data = try? JSONEncoder().encode(settings) else { return }
        UserDefaults.standard.set(data, forKey: StandbyModel.key)
    }
}
