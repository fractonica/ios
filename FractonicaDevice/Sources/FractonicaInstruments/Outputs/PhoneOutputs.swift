#if os(iOS)
import AudioToolbox
import AVFoundation
import CoreHaptics
import FractonicaEarlier
import FractonicaNode
import UIKit

/// `torch`: the lamp beside the back camera. The system asks the person
/// nothing about it.
final class Torch: @unchecked Sendable {
    static let isThere = PhoneCamera.device(.back)?.hasTorch == true

    /// The cameras' own: both set the same device.
    private let queue: DispatchQueue
    /// It cannot be lit now.
    private let isOut: @Sendable () -> Void
    private let device = PhoneCamera.device(.back)
    /// The newest wish that `queue` has not seen yet. A blink may be faster than the lamp.
    private let next = Locked<Float?>(nil)
    // The rest is touched on `queue` only.
    private var level: Float = 0
    private var tries = 0
    private var watches: [NSKeyValueObservation] = []

    init(queue: DispatchQueue, isOut: @escaping @Sendable () -> Void) { (self.queue, self.isOut) = (queue, isOut) }

    /// So bright from now on, up to 1; 0 is out.
    func shine(_ brightness: Double) {
        let isWaiting = next.withLock { next in
            defer { next = Float(min(max(brightness, 0), 1)) }
            return next != nil
        }
        guard !isWaiting else { return }
        queue.async {
            guard let level = self.next.withLock({ next in
                defer { next = nil }
                return next
            }) else { return }
            self.level = level
            self.tries = 0
            self.follow()
        }
    }

    private func follow() {
        guard let device else { return }
        if watches.isEmpty {
            let changed: @Sendable () -> Void = { [weak self] in
                guard let self else { return }
                queue.async { self.look() }
            }
            watches = [
                device.observe(\.isTorchActive) { _, _ in changed() },
                device.observe(\.isTorchAvailable) { _, _ in changed() },
            ]
        }
        set()
        look()
    }

    private func set() {
        guard let device, (try? device.lockForConfiguration()) != nil else { return }
        defer { device.unlockForConfiguration() }
        if level > 0 {
            if device.isTorchAvailable { try? device.setTorchModeOn(level: min(level, AVCaptureDevice.maxAvailableTorchLevel)) }
        } else if device.torchMode != .off {
            device.torchMode = .off
        }
    }

    /// The system puts it out when a camera joins or leaves its session: then
    /// it is lit again. And when the phone is too hot: then it stays out.
    private func look() {
        guard let device, level > 0 else { return }
        guard !device.isTorchActive else { return tries = 0 }
        guard device.isTorchAvailable, tries < 10 else {
            level = 0
            return isOut()
        }
        tries += 1
        queue.asyncAfter(deadline: .now() + 0.2) { [weak self] in
            guard let self, self.level > 0, self.device?.isTorchActive == false else { return }
            set()
            look()
        }
    }
}

/// `haptic`: the phone's vibration, by what the phone has. Core Haptics runs
/// on an iPhone 8 and later. An iPhone 7 knocks, and a long step is many
/// knocks: the system's own buzz there has one strength and one length. One
/// before it has only that.
@MainActor
final class Vibrator {
    /// An iPad has none.
    static let isThere = hasCoreHaptics || UIDevice.current.userInterfaceIdiom == .phone
    private static let hasCoreHaptics = CHHapticEngine.capabilitiesForHardware().supportsHaptics
    private static let knocks = ThisDevice.model.hasPrefix("iPhone9,")

    private var engine: CHHapticEngine?
    private var player: (any CHHapticPatternPlayer)?
    private let knock = UIImpactFeedbackGenerator(style: .heavy)
    private var again: Timer?

    func play(_ step: VibrationStep?) {
        again?.invalidate()
        again = nil
        try? player?.stop(atTime: CHHapticTimeImmediate)
        player = nil
        let shape = VibrationShape(step)
        if Vibrator.hasCoreHaptics { return feel(shape) }
        switch shape {
        case .still: break
        case .tap(let level): beat(level)
        case .buzz(let level, _):
            beat(level)
            // Until the node says that it is over.
            again = Timer.scheduledTimer(withTimeInterval: Vibrator.knocks ? 0.05 : 0.5, repeats: true) { [weak self] _ in
                MainActor.assumeIsolated { self?.beat(level) }
            }
        }
    }

    private func beat(_ level: Double) {
        if Vibrator.knocks { knock.impactOccurred(intensity: level) } else { AudioServicesPlaySystemSound(kSystemSoundID_Vibrate) }
    }

    private func feel(_ shape: VibrationShape) {
        let event: CHHapticEvent
        func strength(_ level: Double) -> [CHHapticEventParameter] {
            [.init(parameterID: .hapticIntensity, value: Float(level)), .init(parameterID: .hapticSharpness, value: 0.5)]
        }
        switch shape {
        case .still: return
        case .tap(let level): event = CHHapticEvent(eventType: .hapticTransient, parameters: strength(level), relativeTime: 0)
        case .buzz(let level, let seconds):
            event = CHHapticEvent(eventType: .hapticContinuous, parameters: strength(level), relativeTime: 0, duration: seconds)
        }
        guard let engine = running(), let pattern = try? CHHapticPattern(events: [event], parameters: []) else { return }
        player = try? engine.makePlayer(with: pattern)
        try? player?.start(atTime: CHHapticTimeImmediate)
    }

    private func running() -> CHHapticEngine? {
        if engine == nil {
            engine = try? CHHapticEngine()
            engine?.playsHapticsOnly = true
            // Two idle minutes, and the system lets it rest.
            engine?.isAutoShutdownEnabled = true
        }
        // After a rest, or when the system's own service began anew. One that runs goes on.
        guard (try? engine?.start()) != nil else {
            engine = nil
            return nil
        }
        return engine
    }
}
#endif
