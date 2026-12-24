/// Which edge of the phone is down.
enum Hold: Sendable {
    case upright, upsideDown, leftDown, rightDown

    /// From where down is felt (in g; to the screen's right and to its top is
    /// positive). Lying flat, or half-way between two, it stays as it was.
    static func felt(x: Double, y: Double, before: Hold) -> Hold {
        guard max(abs(x), abs(y)) > 0.5, abs(abs(x) - abs(y)) > 0.2 else { return before }
        if abs(y) > abs(x) { return y < 0 ? .upright : .upsideDown }
        return x < 0 ? .leftDown : .rightDown
    }
}

#if os(iOS)
import AVFoundation
import CoreMotion
import FractonicaEarlier

/// How the phone is held, for the pictures of one camera: they are sent
/// upright, however that is.
protocol Level: AnyObject {
    /// Turns the pictures of a connection upright.
    func turn(_ connection: AVCaptureConnection)
}

enum Levels {
    /// `changed` is called on no thread in particular.
    static func level(of device: AVCaptureDevice, changed: @escaping @Sendable () -> Void) -> any Level {
        if #available(iOS 17.0, *) { SystemLevel(device, changed) } else { GravityLevel(changed) }
    }
}

/// The system's own word for it.
@available(iOS 17.0, *)
private final class SystemLevel: Level {
    private let coordinator: AVCaptureDevice.RotationCoordinator
    private let watch: NSKeyValueObservation

    init(_ device: AVCaptureDevice, _ changed: @escaping @Sendable () -> Void) {
        coordinator = AVCaptureDevice.RotationCoordinator(device: device, previewLayer: nil)
        watch = coordinator.observe(\.videoRotationAngleForHorizonLevelCapture) { _, _ in changed() }
    }

    deinit { watch.invalidate() }

    func turn(_ connection: AVCaptureConnection) {
        let angle = coordinator.videoRotationAngleForHorizonLevelCapture
        if connection.videoRotationAngle != angle, connection.isVideoRotationAngleSupported(angle) { connection.videoRotationAngle = angle }
    }
}

/// Before iOS 17: which way is down, felt. The system's word for how a phone is
/// held stands still while its rotation is locked, as it may be on a stand.
final class GravityLevel: Level {
    /// Felt once for all cameras: the app has one motion manager (``PhoneMotion``).
    private struct Felt {
        var held = Hold.upright
        var listeners: [ObjectIdentifier: @Sendable () -> Void] = [:]
    }

    private static let felt = Locked(Felt())
    private static let queue: OperationQueue = {
        let queue = OperationQueue()
        queue.maxConcurrentOperationCount = 1
        return queue
    }()

    init(_ changed: @escaping @Sendable () -> Void) {
        let id = ObjectIdentifier(self)
        GravityLevel.felt.withLock { felt in
            felt.listeners[id] = changed
            guard felt.listeners.count == 1 else { return }
            PhoneMotion.use { manager in
                manager.accelerometerUpdateInterval = 0.25
                manager.startAccelerometerUpdates(to: GravityLevel.queue) { data, _ in
                    if let down = data?.acceleration { GravityLevel.feels(x: down.x, y: down.y) }
                }
            }
        }
    }

    deinit {
        let id = ObjectIdentifier(self)
        GravityLevel.felt.withLock { felt in
            felt.listeners[id] = nil
            if felt.listeners.isEmpty { PhoneMotion.use { $0.stopAccelerometerUpdates() } }
        }
    }

    private static func feels(x: Double, y: Double) {
        let told = felt.withLock { felt in
            let next = Hold.felt(x: x, y: y, before: felt.held)
            defer { felt.held = next }
            return next == felt.held ? [] : Array(felt.listeners.values)
        }
        told.forEach { $0() }
    }

    func turn(_ connection: AVCaptureConnection) {
        // The system names a lying picture after the side the home button is on.
        let now: AVCaptureVideoOrientation = switch GravityLevel.felt.withLock({ $0.held }) {
        case .upright: .portrait
        case .upsideDown: .portraitUpsideDown
        case .leftDown: .landscapeRight
        case .rightDown: .landscapeLeft
        }
        if connection.isVideoOrientationSupported, connection.videoOrientation != now { connection.videoOrientation = now }
    }

}
#endif
