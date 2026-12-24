#if os(iOS)
import CoreLocation
import CoreMotion
import FractonicaEarlier
import FractonicaNode
import UIKit

/// The phone's own sensors, lent to the hub (docs/design/device-app.md, §3).
/// Each runs only while the hub wants it. The light is not among them: a
/// camera tells it (``LiveCameras``).
@MainActor
final class PhoneSensors {
    private let motion: MotionSensors
    private let air: AirSensor
    private let near: NearSensor
    private let place: PlaceSensor

    init(feed: LiveFeed) {
        motion = MotionSensors(feed: feed)
        air = AirSensor(feed: feed)
        near = NearSensor(feed: feed)
        place = PlaceSensor(feed: feed)
    }

    /// Whether this phone has it. It is the same all its life.
    static func has(_ sensor: LiveInstrument) -> Bool {
        switch sensor {
        case .motion: return PhoneMotion.use(\.isDeviceMotionAvailable)
        case .compass:
            return PhoneMotion.use(\.isDeviceMotionAvailable) && CMMotionManager.availableAttitudeReferenceFrames().contains(.xMagneticNorthZVertical)
        case .air: return CMAltimeter.isRelativeAltitudeAvailable()
        case .near: return NearSensor.isThere
        case .light: return PhoneCamera.device(.front) != nil
        case .place: return true
        case .back, .front, .cam, .mic, .button, .haptic, .torch, .screen: return true
        }
    }

    nonisolated static func permission(for sensor: LiveInstrument) -> LivePermission {
        switch sensor {
        case .air:
            switch CMAltimeter.authorizationStatus() {
            case .authorized: return .allowed
            case .notDetermined: return .notAsked
            default: return .refused
            }
        case .place:
            switch CLLocationManager().authorizationStatus {
            case .authorizedWhenInUse, .authorizedAlways: return .allowed
            case .notDetermined: return .notAsked
            default: return .refused
            }
        default: return .allowed
        }
    }

    func ask(for sensor: LiveInstrument) async -> Bool {
        switch sensor {
        case .air: return await air.ask()
        case .place: return await place.ask()
        default: return true
        }
    }

    func measure(_ wishes: [LiveInstrument: SensorWish]) {
        motion.measure(wishes)
        air.measure(wishes[.air] != nil)
        near.measure(wishes[.near])
        place.measure(wishes[.place] != nil)
    }
}

/// The app's one motion manager: with a second one the system gives each fewer samples.
enum PhoneMotion {
    nonisolated(unsafe) private static let manager = CMMotionManager()
    private static let lock = NSLock()

    /// The cameras' level and the sensors run on queues of their own: one at a time.
    static func use<Result>(_ body: (CMMotionManager) -> Result) -> Result {
        lock.lock()
        defer { lock.unlock() }
        return body(manager)
    }

    /// Waits for the person's answer to a question of the system, two minutes
    /// at the most. The barometer has no word of its own for "answered".
    @MainActor
    static func answered(_ isAsked: @MainActor () -> Bool) async {
        let began = Tick.now
        while isAsked(), began.age < 120, !Task.isCancelled { try? await Task.pause(seconds: 0.2) }
    }
}

/// `motion` and `compass`: one source, which the system makes of its
/// accelerometer, gyroscope and magnetometer together.
final class MotionSensors: @unchecked Sendable {
    private let feed: LiveFeed
    private let queue = DispatchQueue(label: "org.fractonica.live.motion", qos: .userInitiated)
    private let samples = OperationQueue()
    // The rest is touched on `queue` only.
    private var rates: [LiveInstrument: Int] = [:]
    private var paces: [LiveInstrument: Pace] = [:]
    private var frame: CMAttitudeReferenceFrame?

    init(feed: LiveFeed) {
        self.feed = feed
        samples.underlyingQueue = queue
        samples.maxConcurrentOperationCount = 1
    }

    func measure(_ wishes: [LiveInstrument: SensorWish]) {
        let rates = wishes.filter { $0.key == .motion || $0.key == .compass }.mapValues(\.rate)
        queue.async {
            guard rates != self.rates else { return }
            self.rates = rates
            self.paces = [:]
            PhoneMotion.use(self.follow)
        }
    }

    private func follow(_ manager: CMMotionManager) {
        guard let most = rates.values.max(), most > 0 else {
            if frame != nil { manager.stopDeviceMotionUpdates() }
            frame = nil
            return
        }
        manager.deviceMotionUpdateInterval = 1 / Double(most)
        // `yaw` counts from magnetic north while the compass is on. Switched
        // off, nothing tells where north is: it counts from where the phone
        // pointed when it began.
        let wanted: CMAttitudeReferenceFrame = rates[.compass] != nil ? .xMagneticNorthZVertical : .xArbitraryZVertical
        guard wanted != frame else { return }
        if frame != nil { manager.stopDeviceMotionUpdates() }
        frame = wanted
        manager.startDeviceMotionUpdates(using: wanted, to: samples) { [weak self] motion, _ in
            if let motion { self?.took(motion) }
        }
    }

    /// On `queue`.
    private func took(_ motion: CMDeviceMotion) {
        let most = rates.values.max() ?? 0, age = max(0, ProcessInfo.processInfo.systemUptime - motion.timestamp)
        for (sensor, rate) in rates {
            // The one that sets the pace has everything that comes.
            guard rate == most || paces[sensor, default: Pace()].isDue(at: motion.timestamp, every: 1 / Double(rate)) else { continue }
            feed.give(sensor == .motion ? MotionSensors.motion(motion) : MotionSensors.compass(motion), of: sensor, age: age)
        }
    }

    private static func motion(_ motion: CMDeviceMotion) -> [Int32] {
        let gravity = motion.gravity, push = motion.userAcceleration, turn = motion.rotationRate, held = motion.attitude
        return Samples.motion(
            gravity: .init(x: gravity.x, y: gravity.y, z: gravity.z), push: .init(x: push.x, y: push.y, z: push.z),
            turn: .init(x: turn.x, y: turn.y, z: turn.z), roll: held.roll, pitch: held.pitch, yaw: held.yaw)
    }

    private static func compass(_ motion: CMDeviceMotion) -> [Int32] {
        let field = motion.magneticField
        return Samples.compass(
            heading: motion.heading, field: field.accuracy == .uncalibrated ? nil : .init(x: field.field.x, y: field.field.y, z: field.field.z))
    }
}

/// `air`: the barometer, which has a pace of its own, about one a second.
///
/// Its blocks run on `samples`, not on the main thread, and the system's
/// header does not say so: without `@Sendable` Swift takes them for the main
/// actor's, as this class is, and ends the app at the first value.
@MainActor
final class AirSensor {
    private let feed: LiveFeed
    private let make: () -> CMAltimeter
    private let altimeter: CMAltimeter
    private let samples = OperationQueue()
    private var isRunning = false

    /// `make`: for the tests, which have no barometer.
    init(feed: LiveFeed, make: @escaping () -> CMAltimeter = { CMAltimeter() }) {
        (self.feed, self.make, altimeter) = (feed, make, make())
        samples.maxConcurrentOperationCount = 1
    }

    /// The system asks when the barometer is first read, and only then.
    func ask() async -> Bool {
        let altimeter = make()
        altimeter.startRelativeAltitudeUpdates(to: samples) { @Sendable _, _ in }
        await PhoneMotion.answered { CMAltimeter.authorizationStatus() == .notDetermined }
        altimeter.stopRelativeAltitudeUpdates()
        return CMAltimeter.authorizationStatus() == .authorized
    }

    func measure(_ wanted: Bool) {
        guard wanted != isRunning else { return }
        isRunning = wanted
        guard wanted else { return altimeter.stopRelativeAltitudeUpdates() }
        let feed = feed
        altimeter.startRelativeAltitudeUpdates(to: samples) { @Sendable air, _ in
            guard let air else { return }
            feed.give(
                Samples.air(pressure: air.pressure.doubleValue, climbed: air.relativeAltitude.doubleValue), of: .air,
                age: max(0, ProcessInfo.processInfo.systemUptime - air.timestamp))
        }
    }
}

/// `near`: whether something is close to the screen. While it runs, the
/// system darkens the screen under a hand or an ear; no app can prevent that (D8).
@MainActor
final class NearSensor {
    private let feed: LiveFeed
    private var wish: SensorWish?
    private var watch: (any NSObjectProtocol)?
    private var again: Timer?

    init(feed: LiveFeed) { self.feed = feed }

    /// The system's way to tell: what cannot be switched on is not there.
    static let isThere: Bool = {
        let device = UIDevice.current, before = device.isProximityMonitoringEnabled
        device.isProximityMonitoringEnabled = true
        let isThere = device.isProximityMonitoringEnabled
        device.isProximityMonitoringEnabled = before
        return isThere
    }()

    func measure(_ wish: SensorWish?) {
        guard wish != self.wish else { return }
        self.wish = wish
        again?.invalidate()
        again = nil
        UIDevice.current.isProximityMonitoringEnabled = wish != nil
        guard let wish else {
            if let watch { NotificationCenter.default.removeObserver(watch) }
            watch = nil
            return
        }
        if watch == nil {
            watch = NotificationCenter.default.addObserver(forName: UIDevice.proximityStateDidChangeNotification, object: nil, queue: .main) { [weak self] _ in
                MainActor.assumeIsolated { self?.say() }
            }
        }
        say()
        // The system tells changes only. The state is said again at the pace
        // asked for: the first ones may come before the hub listens.
        again = Timer.scheduledTimer(withTimeInterval: 1 / Double(wish.rate), repeats: true) { [weak self] _ in
            MainActor.assumeIsolated { self?.say() }
        }
    }

    private func say() { feed.give(Samples.near(UIDevice.current.proximityState), of: .near, age: 0) }
}

/// `place`: where the phone is, while somebody asks for it or watches it (D9).
@MainActor
final class PlaceSensor: NSObject, CLLocationManagerDelegate {
    private let feed: LiveFeed
    private let manager = CLLocationManager()
    private var isRunning = false

    init(feed: LiveFeed) {
        self.feed = feed
        super.init()
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyBest
        // A phone that lies still is where it was, and says so.
        manager.pausesLocationUpdatesAutomatically = false
    }

    func ask() async -> Bool {
        manager.requestWhenInUseAuthorization()
        await PhoneMotion.answered { self.manager.authorizationStatus == .notDetermined }
        return PhoneSensors.permission(for: .place) == .allowed
    }

    func measure(_ wanted: Bool) {
        guard wanted != isRunning else { return }
        isRunning = wanted
        if wanted { manager.startUpdatingLocation() } else { manager.stopUpdatingLocation() }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard let now = locations.last else { return }
        let isKnown = now.horizontalAccuracy >= 0
        let sample = Samples.place(
            latitude: isKnown ? now.coordinate.latitude : nil, longitude: isKnown ? now.coordinate.longitude : nil,
            height: now.verticalAccuracy > 0 ? now.altitude : nil, speed: now.speed >= 0 ? now.speed : nil, accuracy: isKnown ? now.horizontalAccuracy : nil)
        let age = max(0, -now.timestamp.timeIntervalSinceNow)
        feed.give(sample, of: .place, age: age)
    }

    /// Nothing is known just now: the system goes on looking.
    nonisolated func locationManager(_ manager: CLLocationManager, didFailWithError error: any Error) {}
}
#endif
