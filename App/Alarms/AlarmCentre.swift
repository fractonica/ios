import Foundation
import UserNotifications
import FractonicaKit
#if os(iOS)
import BackgroundTasks
#endif

/// Asks the system to wake the app in the background once half of the
/// alarms' queue has rung, so that the queue is filled without the app
/// being opened (`FractonicaApp`'s background task). The system promises
/// nothing: it may wake the app late or not at all, which is why the last
/// alarm of a queue says to open the app.
enum AlarmRefill {
    @MainActor static func ask(_ alarms: AlarmModel) {
        #if os(iOS)
        guard alarms.reachesSystem, alarms.rings, let half = alarms.half else { return }
        let request = BGAppRefreshTaskRequest(identifier: AlarmModel.refillTask)
        request.earliestBeginDate = half.date
        try? BGTaskScheduler.shared.submit(request)
        #endif
    }
}

/// What the system lets the app do about notifications.
enum AlarmPermission: String, Sendable {
    case notAsked, allowed, refused
}

/// One alarm, or one event told of, as it is handed to the system.
struct QueuedAlarm: Equatable, Sendable {
    let id: String
    let title: String
    let subtitle: String
    let body: String
    /// Seconds from the moment it is handed over until it rings.
    let delay: TimeInterval
    /// The node, in microseconds, and which it is: what a tap brings back.
    let node: Int64
    let kind: String
    /// The call's sound; `nil` rings with the system's own short one.
    var tone: RingTone?
    /// It comes without a sound: something is filmed then.
    var isQuiet = false

    /// An event that is told of and does not ring (`PeriodEvents`).
    var isEvent: Bool { QueuedAlarm.isEvent(id) }
    static func isEvent(_ id: String) -> Bool { id.hasPrefix(PeriodEvents.idPrefix) }

    /// What tells one alarm from another under the same name: its node, its
    /// words and its sound (not the delay, which is shorter every time it is
    /// asked).
    var mark: String { "\(node)|\(title)|\(subtitle)|\(body)" + (tone.map { "|\($0.rawValue)" } ?? "") + (isQuiet ? "|quiet" : "") }
}

/// The part of the system's notification centre the alarms use. The app's
/// own is ``SystemAlarmCentre``; a pinned launch and the tests have
/// ``MemoryAlarmCentre``, which keeps the queue in memory and reaches no
/// system (AGENTS.md, rule 11).
protocol AlarmCentre: Sendable {
    func permission() async -> AlarmPermission
    /// Asks the person; `true` when they allow it.
    func ask() async -> Bool
    /// The alarms waiting, each name with its mark.
    func waiting() async -> [String: String]
    func add(_ alarm: QueuedAlarm) async
    func remove(_ ids: [String]) async
}

/// The system's own centre.
struct SystemAlarmCentre: AlarmCentre {
    static let nodeKey = "node", kindKey = "kind", markKey = "mark"

    func permission() async -> AlarmPermission {
        switch await UNUserNotificationCenter.current().notificationSettings().authorizationStatus {
        case .notDetermined: return .notAsked
        case .denied: return .refused
        default: return .allowed
        }
    }

    func ask() async -> Bool {
        (try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound])) ?? false
    }

    func waiting() async -> [String: String] {
        var marks: [String: String] = [:]
        for request in await UNUserNotificationCenter.current().pendingNotificationRequests()
        where request.identifier.hasPrefix(NodeAlarms.idPrefix) || QueuedAlarm.isEvent(request.identifier) {
            marks[request.identifier] = request.content.userInfo[SystemAlarmCentre.markKey] as? String ?? ""
        }
        return marks
    }

    func add(_ alarm: QueuedAlarm) async {
        let content = UNMutableNotificationContent()
        content.title = alarm.title
        content.subtitle = alarm.subtitle
        content.body = alarm.body
        content.sound = alarm.isQuiet ? nil : alarm.tone.map { UNNotificationSound(named: UNNotificationSoundName($0.file)) } ?? .default
        content.threadIdentifier = alarm.isEvent ? "events" : "nodes"
        content.userInfo = [
            SystemAlarmCentre.nodeKey: NSNumber(value: alarm.node), SystemAlarmCentre.kindKey: alarm.kind,
            SystemAlarmCentre.markKey: alarm.mark,
        ]
        let trigger = UNTimeIntervalNotificationTrigger(timeInterval: max(alarm.delay, 1), repeats: false)
        try? await UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: alarm.id, content: content, trigger: trigger))
    }

    func remove(_ ids: [String]) async {
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: ids)
    }
}

/// A queue kept in memory: nothing reaches the system, and nothing is asked
/// of the person. What a pinned launch and the tests have.
actor MemoryAlarmCentre: AlarmCentre {
    private(set) var queue: [String: QueuedAlarm] = [:]
    private(set) var asked = 0
    private var state: AlarmPermission
    private let answer: Bool

    /// - Parameters:
    ///   - permission: how the system stands at first.
    ///   - answer: what the person says when asked.
    init(permission: AlarmPermission = .allowed, answer: Bool = true) {
        state = permission
        self.answer = answer
    }

    func permission() -> AlarmPermission { state }

    func ask() -> Bool {
        asked += 1
        state = answer ? .allowed : .refused
        return answer
    }

    func waiting() -> [String: String] { queue.mapValues(\.mark) }
    func add(_ alarm: QueuedAlarm) { queue[alarm.id] = alarm }
    func remove(_ ids: [String]) { for id in ids { queue[id] = nil } }

    /// What waits, soonest first.
    var alarms: [QueuedAlarm] { queue.values.sorted { $0.delay < $1.delay } }
}

/// Receives what the system tells about the app's notifications: one that
/// comes while the app is in front is shown unless the app rings the call
/// itself or stands by, and a tap on one brings its node back to the app. An event is
/// told of quietly while the person films; a tap on it opens the app.
final class AlarmReceiver: NSObject, UNUserNotificationCenterDelegate, @unchecked Sendable {
    /// Called on the main actor with the node (microseconds; 0 for the test)
    /// and its kind.
    private let opened: @MainActor (Int64, NodeKind) -> Void
    /// Whether the one of this name says nothing: the app, being in front,
    /// rings it itself, or standby lets it pass.
    private let hushes: @MainActor (String) -> Bool
    /// Whether something is filmed, or a call is on screen: nothing sounds into it.
    private let isFilming: @MainActor () -> Bool

    init(
        hushes: @escaping @MainActor (String) -> Bool, isFilming: @escaping @MainActor () -> Bool,
        opened: @escaping @MainActor (Int64, NodeKind) -> Void
    ) {
        (self.hushes, self.isFilming, self.opened) = (hushes, isFilming, opened)
    }

    func userNotificationCenter(
        _ center: UNUserNotificationCenter, willPresent notification: UNNotification
    ) async -> UNNotificationPresentationOptions {
        if QueuedAlarm.isEvent(notification.request.identifier) { return await isFilming() ? [.list] : [.banner, .list, .sound] }
        return await hushes(notification.request.identifier) ? [] : [.banner, .list, .sound]
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse) async {
        let info = response.notification.request.content.userInfo
        guard let node = (info[SystemAlarmCentre.nodeKey] as? NSNumber)?.int64Value else { return }
        let kind = (info[SystemAlarmCentre.kindKey] as? String).flatMap(NodeKind.init(rawValue:))
        guard kind != nil || node == 0 else { return }
        await opened(node, kind ?? .node)
    }
}
