import Foundation
#if os(iOS)
import UIKit
#endif

/// The one place that keeps the screen on: while anyone needs it. The app
/// leaves the hub when the screen goes dark, so a stream needs it as a story
/// or a call does, and the end of one is not the end of the other.
///
/// A Mac's screen may go dark. The Mac itself, which would fall asleep after
/// a while, stays awake under a stream, and as long as standby waits for an
/// event; its screen stays on under the screen saver, which is there to be
/// seen, and while an event is counted down to and filmed.
@MainActor
public final class Awake {
    public enum Reason: Hashable { case story, live, call, watch, device, screen, saver, standby }

    public static let shared = Awake()
    public private(set) var reasons: Set<Reason> = []
    #if os(macOS)
    private var activity: (any NSObjectProtocol)?
    private var showing: (any NSObjectProtocol)?
    #endif

    public func set(_ reason: Reason, _ needed: Bool) {
        #if os(iOS)
        let before = reasons
        #endif
        if needed { reasons.insert(reason) } else { reasons.remove(reason) }
        #if os(iOS)
        if before.isEmpty != reasons.isEmpty { UIApplication.shared.isIdleTimerDisabled = !reasons.isEmpty }
        #else
        let shows = !reasons.isDisjoint(with: [.saver, .call]), works = !reasons.isDisjoint(with: [.live, .standby])
        if shows != (showing != nil) {
            if let showing { ProcessInfo.processInfo.endActivity(showing) }
            showing = shows ? ProcessInfo.processInfo.beginActivity(
                options: [.userInitiated, .idleDisplaySleepDisabled], reason: "The clock's screen saver is shown, or an event is filmed") : nil
        }
        guard works != (activity != nil) else { return }
        if let activity { ProcessInfo.processInfo.endActivity(activity) }
        activity = works ? ProcessInfo.processInfo.beginActivity(
            options: .userInitiated, reason: "A camera or the microphone is live to the hub, or an event is waited for") : nil
        #endif
    }
}
