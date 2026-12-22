import CryptoKit
import Foundation
import OSLog
import SwiftUI
#if os(iOS)
import AlarmKit
import AppIntents
#endif

/// Whether calls may ring as the system's alarms.
enum RingingPermission: String, Sendable {
    /// This system has none (before iOS 26, the Mac).
    case unsupported
    case notAsked, refused, allowed
}

/// The part of the system's alarms the calls use. An alarm rings like the
/// clock's own: through the silent switch and a Focus, on the locked screen,
/// until it is answered or stopped. The app's own is ``SystemRingingAlarms``;
/// a pinned launch and the tests have ``MemoryRingingAlarms``.
protocol RingingAlarms: Sendable {
    func permission() async -> RingingPermission
    @discardableResult func ask() async -> RingingPermission
    /// Makes what is set exactly `alarms`. One that rings now is left alone.
    func set(_ alarms: [QueuedAlarm]) async
    /// Ends the ringing of whatever rings now: the app rings it itself.
    func hush() async
}

/// How many calls ahead are set as the system's alarms; the ones after them
/// are notifications, as many as `NodeAlarms.budget` in all.
extension NodeAlarms {
    static let ringingBudget = 8

    /// An alarm's own name for the system, always the same for one node.
    static func ringingID(_ id: String) -> UUID {
        var bytes = Array(SHA256.hash(data: Data(id.utf8)).prefix(16))
        bytes[6] = bytes[6] & 0x0F | 0x80
        bytes[8] = bytes[8] & 0x3F | 0x80
        return bytes.withUnsafeBytes { UUID(uuid: $0.loadUnaligned(as: uuid_t.self)) }
    }
}

/// None, or a set kept in memory: what the tests have.
actor MemoryRingingAlarms: RingingAlarms {
    private(set) var alarms: [QueuedAlarm] = []
    private(set) var asked = 0
    private(set) var hushed = 0
    private var state: RingingPermission
    private let answer: RingingPermission

    init(permission: RingingPermission = .unsupported, answer: RingingPermission = .allowed) {
        (state, self.answer) = (permission, answer)
    }

    func permission() -> RingingPermission { state }

    func ask() -> RingingPermission {
        guard state == .notAsked else { return state }
        asked += 1
        state = answer
        return state
    }

    func set(_ alarms: [QueuedAlarm]) { self.alarms = alarms }
    func hush() { hushed += 1 }
}

/// What a press on an alarm says, brought to the app by the system. The
/// intents run before the app has built anything, so what they say waits
/// here until someone takes it.
@MainActor
enum RingingPresses {
    struct Press: Equatable {
        /// Microseconds; 0 for the test (whose kind is `node`).
        let node: Int64
        let kind: NodeKind
        let answers: Bool
        var id: String { "\(node).\(kind.rawValue)" }
    }

    static var take: ((Press) -> Void)? {
        didSet {
            guard let take else { return }
            let before = waiting
            waiting = []
            before.forEach(take)
        }
    }
    private static var waiting: [Press] = []
    private static var rule = PressRule()
    private static var declines: [String: Task<Void, Never>] = [:]

    /// An alarm's button was pressed. The system runs the stop's intent also
    /// where Answer opened the app and where the app itself ended the
    /// ringing, so a decline waits a moment and gives way to both.
    static func pressed(_ press: Press) {
        let now = Date.now.timeIntervalSince1970
        guard !press.answers else {
            rule.outweigh(press.id, at: now)
            declines.removeValue(forKey: press.id)?.cancel()
            return hand(press)
        }
        guard rule.declines(press.id, at: now) else { return }
        declines[press.id]?.cancel()
        declines[press.id] = Task {
            try? await Task.sleep(for: .seconds(PressRule.settle))
            guard !Task.isCancelled else { return }
            declines[press.id] = nil
            if rule.declines(press.id, at: Date.now.timeIntervalSince1970) { hand(press) }
        }
    }

    /// Whether a decline of this node's alarm waits to be sure: the app does
    /// not ring it once more meanwhile.
    static func isDeclining(_ node: HelionNode) -> Bool {
        declines[Press(node: node.isTest ? 0 : node.instant.microseconds, kind: node.kind, answers: false).id] != nil
    }

    /// The app ends the ringing itself: the decline that brings is none.
    static func hushed(node: Int64, kind: NodeKind) {
        rule.outweigh(Press(node: node, kind: kind, answers: false).id, at: Date.now.timeIntervalSince1970)
    }

    private static func hand(_ press: Press) {
        if let take { take(press) } else { waiting.append(press) }
    }
}

/// When a decline counts (the first Fractonica app's `AlarmPicks`): not for
/// two minutes after an answer of the same alarm, or after the app itself
/// ended its ringing.
struct PressRule {
    /// How long a decline waits for the answer that may follow it, seconds.
    static let settle = 1.5
    static let holds = 120.0
    private var outweighed: [String: Double] = [:]

    mutating func outweigh(_ id: String, at now: Double) {
        outweighed = outweighed.filter { now - $0.value < PressRule.holds }
        outweighed[id] = now
    }

    func declines(_ id: String, at now: Double) -> Bool {
        outweighed[id].map { now - $0 >= PressRule.holds } ?? true
    }
}

#if os(iOS)
/// The system's own alarms (AlarmKit, iOS 26 and later).
struct SystemRingingAlarms: RingingAlarms {
    /// What each alarm set was, by its name: the system tells only that it is there.
    private static let marksKey = "alarms.ringing"
    private static let log = Logger(subsystem: "org.fractonica.clock", category: "alarms")

    func permission() async -> RingingPermission {
        guard #available(iOS 26.0, *) else { return .unsupported }
        switch AlarmManager.shared.authorizationState {
        case .notDetermined: return .notAsked
        case .authorized: return .allowed
        default: return .refused
        }
    }

    func ask() async -> RingingPermission {
        guard #available(iOS 26.0, *) else { return .unsupported }
        if AlarmManager.shared.authorizationState == .notDetermined { _ = try? await AlarmManager.shared.requestAuthorization() }
        return await permission()
    }

    func set(_ alarms: [QueuedAlarm]) async {
        guard #available(iOS 26.0, *), AlarmManager.shared.authorizationState == .authorized else { return }
        let manager = AlarmManager.shared
        let wanted = Dictionary(alarms.map { (NodeAlarms.ringingID($0.id), $0) }, uniquingKeysWith: { first, _ in first })
        var marks = UserDefaults.standard.dictionary(forKey: SystemRingingAlarms.marksKey) as? [String: String] ?? [:]
        var stays = Set<UUID>()
        for alarm in (try? manager.alarms) ?? [] {
            if alarm.state == .alerting || (wanted[alarm.id].map { marks[alarm.id.uuidString] == $0.mark } ?? false) {
                stays.insert(alarm.id)
            } else {
                try? manager.cancel(id: alarm.id)
            }
        }
        for (id, alarm) in wanted where !stays.contains(id) {
            do {
                try await SystemRingingAlarms.schedule(alarm, id: id)
                marks[id.uuidString] = alarm.mark
            } catch {
                marks[id.uuidString] = nil
                SystemRingingAlarms.log.error("an alarm could not be set: \(error.localizedDescription)")
            }
        }
        marks = marks.filter { mark in UUID(uuidString: mark.key).map { wanted[$0] != nil } ?? false }
        UserDefaults.standard.set(marks, forKey: SystemRingingAlarms.marksKey)
    }

    func hush() async {
        guard #available(iOS 26.0, *), AlarmManager.shared.authorizationState == .authorized else { return }
        for alarm in (try? AlarmManager.shared.alarms) ?? [] where alarm.state == .alerting {
            try? AlarmManager.shared.stop(id: alarm.id)
        }
    }

    @available(iOS 26.0, *)
    private static func schedule(_ alarm: QueuedAlarm, id: UUID) async throws {
        let answer = AlarmButton(text: "Answer", textColor: .white, systemImageName: "phone.fill")
        let title = LocalizedStringResource(stringLiteral: "\(alarm.title), \(alarm.subtitle)")
        let alert: AlarmPresentation.Alert
        if #available(iOS 26.1, *) {
            alert = AlarmPresentation.Alert(title: title, secondaryButton: answer, secondaryButtonBehavior: .custom)
        } else {
            let decline = AlarmButton(text: "Decline", textColor: .white, systemImageName: "phone.down.fill")
            alert = AlarmPresentation.Alert(title: title, stopButton: decline, secondaryButton: answer, secondaryButtonBehavior: .custom)
        }
        let attributes = AlarmAttributes(
            presentation: AlarmPresentation(alert: alert), metadata: NodeCallAlarm(node: alarm.node), tintColor: Theme.astrolabe.palette.lumenMid)
        _ = try await AlarmManager.shared.schedule(id: id, configuration: AlarmManager.AlarmConfiguration(
            schedule: .fixed(Date(timeIntervalSinceNow: max(alarm.delay, 1))), attributes: attributes,
            stopIntent: DeclineNodeCallIntent(node: alarm.node, kind: alarm.kind),
            secondaryIntent: AnswerNodeCallIntent(node: alarm.node, kind: alarm.kind),
            sound: alarm.tone.map { .named($0.file) } ?? .default))
    }
}

/// What an alarm carries: its node.
@available(iOS 26.0, *)
struct NodeCallAlarm: AlarmMetadata {
    var node: Int64
}

/// The alarm's Answer: the app opens and films.
@available(iOS 26.0, *)
struct AnswerNodeCallIntent: LiveActivityIntent {
    static let title: LocalizedStringResource = "Answer the node"
    static let isDiscoverable = false
    static let supportedModes: IntentModes = .foreground(.immediate)

    @Parameter(title: "Node") var node: Int
    @Parameter(title: "Kind") var kind: String

    init() {}

    init(node: Int64, kind: String) {
        (self.node, self.kind) = (Int(node), kind)
    }

    @MainActor
    func perform() async throws -> some IntentResult {
        RingingPresses.pressed(.init(node: Int64(node), kind: NodeKind(rawValue: kind) ?? .node, answers: true))
        return .result()
    }
}

/// The alarm's own stop: the call is declined, and the app opens for a
/// photo from each camera.
@available(iOS 26.0, *)
struct DeclineNodeCallIntent: LiveActivityIntent {
    static let title: LocalizedStringResource = "Decline the node"
    static let isDiscoverable = false
    static let supportedModes: IntentModes = .foreground(.immediate)

    @Parameter(title: "Node") var node: Int
    @Parameter(title: "Kind") var kind: String

    init() {}

    init(node: Int64, kind: String) {
        (self.node, self.kind) = (Int(node), kind)
    }

    @MainActor
    func perform() async throws -> some IntentResult {
        RingingPresses.pressed(.init(node: Int64(node), kind: NodeKind(rawValue: kind) ?? .node, answers: false))
        return .result()
    }
}
#endif
