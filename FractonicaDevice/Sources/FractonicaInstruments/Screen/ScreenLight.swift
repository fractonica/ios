#if os(iOS)
import UIKit
#endif

/// The brightness of the glass while something lies on it for the hub, and the
/// person's own again after it (docs/design/screen-s1.md, S11).
@MainActor
final class ScreenLight {
    private let read: () -> Double
    private let write: (Double) -> Void
    /// The person's own, while another holds.
    private var own: Double?

    init(read: @escaping () -> Double, write: @escaping (Double) -> Void) {
        (self.read, self.write) = (read, write)
    }

    /// So bright, up to 1, or (`nil`) as the person had it.
    func set(_ brightness: Double?) {
        if let brightness {
            if own == nil { own = read() }
            write(brightness)
        } else if let own {
            self.own = nil
            write(own)
        }
    }

    #if os(iOS)
    static var device: ScreenLight { ScreenLight(read: { UIScreen.main.brightness }, write: { UIScreen.main.brightness = $0 }) }
    #endif
    /// Changes nothing.
    static var none: ScreenLight { ScreenLight(read: { 1 }, write: { _ in }) }
}
