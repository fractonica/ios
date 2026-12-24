import Foundation
#if os(iOS)
import UIKit
#endif

/// The one place that keeps the screen on: while anyone needs it. The app
/// leaves the hub when the screen goes dark, so a stream needs it as a story
/// or a call does, and the end of one is not the end of the other.
///
/// A Mac's screen may go dark. The Mac itself, which would fall asleep after
/// a while, stays awake under a stream.
@MainActor
public final class Awake {
    public enum Reason: Hashable { case story, live, call, watch, device, screen }

    public static let shared = Awake()
    public private(set) var reasons: Set<Reason> = []
    #if os(macOS)
    private var activity: (any NSObjectProtocol)?
    #endif

    public func set(_ reason: Reason, _ needed: Bool) {
        #if os(iOS)
        let before = reasons
        #endif
        if needed { reasons.insert(reason) } else { reasons.remove(reason) }
        #if os(iOS)
        if before.isEmpty != reasons.isEmpty { UIApplication.shared.isIdleTimerDisabled = !reasons.isEmpty }
        #else
        guard reasons.contains(.live) != (activity != nil) else { return }
        if let activity { ProcessInfo.processInfo.endActivity(activity) }
        activity = reasons.contains(.live) ? ProcessInfo.processInfo.beginActivity(options: .userInitiated, reason: "A camera or the microphone is live to the hub") : nil
        #endif
    }
}
