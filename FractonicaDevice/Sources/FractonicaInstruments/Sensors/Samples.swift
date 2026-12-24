import Foundation
import FractonicaNode

extension LiveInstrument {
    /// What each of a sensor's samples holds. The hub, its dashboard and the
    /// flows know these names, and draw some by them (devices,
    /// docs/design/phone-p1.md, D2): they stay, in this order.
    var channels: [NodeChannel] {
        switch self {
        case .motion:
            return [
                .init("ax", .acceleration), .init("ay", .acceleration), .init("az", .acceleration),
                .init("gx", .turnRate), .init("gy", .turnRate), .init("gz", .turnRate),
                .init("roll", .angle), .init("pitch", .angle), .init("yaw", .angle),
            ]
        case .compass:
            return [.init("heading", .angle), .init("mx", .magneticField), .init("my", .magneticField), .init("mz", .magneticField)]
        case .air: return [.init("pressure", .pressure), .init("height", .length)]
        case .near: return [.init("near", .near)]
        case .light: return [.init("light", .illuminance)]
        case .place:
            return [.init("lat", .position), .init("lon", .position), .init("height", .length), .init("speed", .speed), .init("accuracy", .length)]
        case .back, .front, .cam, .mic, .button, .haptic, .torch, .screen: return []
        }
    }

    /// Samples a second at the most.
    var most: UInt16 {
        switch self {
        case .motion: return 100
        case .compass: return 50
        case .near: return 10
        case .light: return 5
        default: return 1
        }
    }

    /// Where the person is goes out only when somebody asks for it, and the hub keeps none of it (D9).
    var isQuiet: Bool { self == .place }
}

/// What the system measures, as the whole numbers the hub takes
/// (``NodeChannel/Quantity``), in the order of ``LiveInstrument/channels``.
/// The system's own units go in: every sensor of the device passes through
/// here, and the made ones do too, so a sign or a scale is written once.
enum Samples {
    struct Vector: Equatable, Sendable {
        var x = 0.0, y = 0.0, z = 0.0
    }

    /// One metre a second squared for each g, in mm/s².
    private static let g = 9806.65
    /// A radian, in thousandths of a degree.
    private static let radian = 180_000 / Double.pi

    /// `gravity` and `push` (the person's own acceleration) in g, `turn` in
    /// radians a second, how it is held in radians. Lying on its back, `az` is
    /// -9807, and `roll` and `pitch` are 0.
    static func motion(gravity: Vector, push: Vector, turn: Vector, roll: Double, pitch: Double, yaw: Double) -> [Int32] {
        [
            whole(gravity.x + push.x, g), whole(gravity.y + push.y, g), whole(gravity.z + push.z, g),
            whole(turn.x, radian), whole(turn.y, radian), whole(turn.z, radian),
            whole(roll, radian), whole(pitch, radian), whole(yaw, radian),
        ]
    }

    /// `heading` in degrees from magnetic north, under 0 while it is not
    /// known; `field` in µT, `nil` until the system knows the device's own
    /// magnetism from the Earth's.
    static func compass(heading: Double, field: Vector?) -> [Int32] {
        [whole(heading >= 0 ? heading : nil, 1000), whole(field?.x, 1000), whole(field?.y, 1000), whole(field?.z, 1000)]
    }

    /// `pressure` in kPa, `climbed` in metres since it began.
    static func air(pressure: Double, climbed: Double) -> [Int32] { [whole(pressure, 1_000_000), whole(climbed, 1000)] }

    static func near(_ isNear: Bool) -> [Int32] { [isNear ? 1 : 0] }

    /// In lux.
    static func light(_ lux: Double?) -> [Int32] { [whole(lux, 1000)] }

    /// Degrees, metres and metres a second, `nil` where the system does not know.
    static func place(latitude: Double?, longitude: Double?, height: Double?, speed: Double?, accuracy: Double?) -> [Int32] {
        [whole(latitude, 1e7), whole(longitude, 1e7), whole(height, 1000), whole(speed, 1000), whole(accuracy, 1000)]
    }

    /// A value in its small unit; none where there is none, or where it does not fit.
    private static func whole(_ value: Double?, _ scale: Double) -> Int32 {
        guard let value, value.isFinite else { return NodeChannel.noValue }
        return Int32(exactly: (value * scale).rounded()) ?? NodeChannel.noValue
    }
}

/// How bright it is, told by how a camera had to be set to see well: an
/// estimate, right for dark, lamp and daylight and not for a measurement
/// (docs/design/device-app.md, D7). Apple gives apps no light sensor.
enum LightMeter {
    /// The light on the scene in lux, with a light meter's usual constant (ISO 2720, 250).
    /// `off` is how far the picture is from the brightness the camera aims
    /// at, in stops: under 0 where it is too dark even for its longest and
    /// most sensitive picture.
    static func lux(aperture: Double, seconds: Double, sensitivity: Double, off: Double) -> Double? {
        guard aperture > 0, seconds > 0, sensitivity > 0, off.isFinite else { return nil }
        return 250 * aperture * aperture / (seconds * sensitivity) * pow(2, off)
    }
}

/// Lets through so many a second of what comes faster.
struct Pace: Sendable {
    /// When the next one is due, by the clock of what comes.
    private var due = -Double.infinity

    /// Asked with each one that comes, at `time` in seconds, for one every `step`.
    mutating func isDue(at time: Double, every step: Double) -> Bool {
        // A little early counts: no device's own pace is exactly even.
        guard time >= due - 0.004 else { return false }
        due = time - due > step ? time + step : due + step
        return true
    }
}
