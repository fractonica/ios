import FractonicaNode

/// How one step of a vibration is played (docs/design/device-app.md, §8).
enum VibrationShape: Equatable, Sendable {
    case still
    /// So short that the hand feels one knock.
    case tap(Double)
    case buzz(Double, seconds: Double)

    /// A step up to this long is a knock, a longer one is felt as lasting.
    static let longestTap = 0.04

    init(_ step: VibrationStep?) {
        guard let step, step.level > 0 else { self = .still; return }
        let level = min(step.level, 1)
        self = step.seconds <= VibrationShape.longestTap ? .tap(level) : .buzz(level, seconds: step.seconds)
    }
}
