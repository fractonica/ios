#if os(iOS)
import UIKit

/// The time the system gives an app that leaves the screen (about half a
/// minute), given back once.
@MainActor
public final class BackgroundTime {
    private var id = UIBackgroundTaskIdentifier.invalid

    public init() {}

    public func begin() {
        guard id == .invalid else { return }
        id = UIApplication.shared.beginBackgroundTask { [weak self] in
            MainActor.assumeIsolated { self?.end() }
        }
    }

    public func end() {
        guard id != .invalid else { return }
        UIApplication.shared.endBackgroundTask(id)
        id = .invalid
    }
}
#endif
