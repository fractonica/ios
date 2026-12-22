import Foundation
#if os(iOS)
import UIKit
#endif

/// The one place that keeps the screen on: while anyone needs it. The app
/// leaves the hub when the screen goes dark, so a stream needs it as a story
/// or a call does, and the end of one is not the end of the other.
@MainActor
final class Awake {
    enum Reason: Hashable { case story, live, call }

    static let shared = Awake()
    private(set) var reasons: Set<Reason> = []

    func set(_ reason: Reason, _ needed: Bool) {
        let before = reasons
        if needed { reasons.insert(reason) } else { reasons.remove(reason) }
        #if os(iOS)
        if before.isEmpty != reasons.isEmpty { UIApplication.shared.isIdleTimerDisabled = !reasons.isEmpty }
        #endif
    }
}
