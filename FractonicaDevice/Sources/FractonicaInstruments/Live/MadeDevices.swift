import CoreGraphics
import CoreVideo
import Foundation
import FractonicaEarlier
import FractonicaNode

/// Made pictures, a made tone and made measurements in the place of the
/// cameras, the microphone and the sensors (`--live made`), for a simulator,
/// which has no camera and whose microphone is the Mac's. The rest of the way is the phone's own: the encoder, the
/// node, the hub. The disc goes round once in four seconds; the back camera's
/// is green and the front one's blue. A Mac has two made cameras to choose
/// from, whose pictures lie: a green one and a blue one. The phone lies on its
/// back and is rocked a little, its top to the east; the air, the light and the
/// place are always the same.
final class MadeDevices: LiveDevices, @unchecked Sendable {
    static let equipment = LiveEquipment(
        cameras: [LiveCamera(id: "made-green", name: "Made camera"), LiveCamera(id: "made-blue", name: "Second made camera")], microphone: "Made microphone")

    private let feed: LiveFeed
    private let tell: @Sendable (LiveEvent) -> Void
    private let encoders: [LiveInstrument: PictureEncoder]
    private let queue = DispatchQueue(label: "org.fractonica.live.made", qos: .userInitiated)
    // The rest is touched on `queue` only.
    private var wishes: [LiveInstrument: CameraWish] = [:]
    private var chosen: String?
    private var pictures: (any DispatchSourceTimer)?
    private var tone: (any DispatchSourceTimer)?
    private var meter: (any DispatchSourceTimer)?
    private var measuring: [LiveInstrument: (wish: SensorWish, timer: any DispatchSourceTimer)] = [:]

    init(feed: LiveFeed, tell: @escaping @Sendable (LiveEvent) -> Void) {
        (self.feed, self.tell) = (feed, tell)
        encoders = Dictionary(uniqueKeysWithValues: feed.table.cameras.map { camera in
            (camera, PictureEncoder { feed.give(picture: $0, of: camera, age: $1) })
        })
    }

    var runsBoth: Bool { true }
    func has(_ instrument: LiveInstrument) -> Bool { true }
    func permission(for instrument: LiveInstrument) -> LivePermission { .allowed }
    func ask(for instrument: LiveInstrument) async -> Bool { true }

    func film(_ wishes: [LiveInstrument: CameraWish], light: Int) {
        queue.async {
            self.meter?.cancel()
            self.meter = light > 0 ? self.every(1 / Double(light)) { self.feed.give(MadeDevices.sample(of: .light, at: 0), of: .light, age: 0) } : nil
            self.wishes = wishes
            for (camera, encoder) in self.encoders { encoder.set(wishes[camera]) }
            if wishes.isEmpty {
                self.pictures?.cancel()
                self.pictures = nil
            } else if self.pictures == nil {
                self.pictures = self.every(1.0 / 30) { self.show() }
            }
        }
    }

    func hear(at rate: Int) {
        queue.async {
            self.tone?.cancel()
            self.tone = nil
            guard rate > 0 else { return }
            let began = Tick.now
            var at = 0
            self.tone = self.every(0.1) {
                let due = Int(began.age * Double(rate))
                let samples = (at ..< due).map { Int16(6000 * sin(2 * .pi * 440 * Double($0) / Double(rate))) }
                at = due
                samples.withUnsafeBufferPointer { self.feed.give(sound: $0) }
            }
        }
    }

    func measure(_ wishes: [LiveInstrument: SensorWish]) {
        queue.async {
            for (sensor, now) in self.measuring where wishes[sensor] != now.wish {
                now.timer.cancel()
                self.measuring[sensor] = nil
            }
            for (sensor, wish) in wishes where self.measuring[sensor] == nil {
                self.measuring[sensor] = (wish, self.every(1 / Double(wish.rate)) {
                    self.feed.give(MadeDevices.sample(of: sensor, at: ProcessInfo.processInfo.systemUptime), of: sensor, age: 0)
                })
            }
        }
    }

    /// What a made sensor says, by the way the real ones take (``Samples``).
    static func sample(of sensor: LiveInstrument, at time: Double) -> [Int32] {
        switch sensor {
        case .motion:
            // Rocked to its left and right by ten degrees, once in two seconds.
            let most = Double.pi / 18, phase = time * .pi, roll = most * sin(phase)
            return Samples.motion(
                gravity: .init(x: sin(roll), y: 0, z: -cos(roll)), push: .init(), turn: .init(x: 0, y: most * .pi * cos(phase), z: 0),
                roll: roll, pitch: 0, yaw: 0)
        case .compass: return Samples.compass(heading: 90, field: .init(x: -20, y: 0, z: -44))
        case .air: return Samples.air(pressure: 101.325, climbed: 1.5)
        // A hand over the screen for three seconds of every six.
        case .near: return Samples.near(Int(time / 3) % 2 == 1)
        case .light: return Samples.light(LightMeter.lux(aperture: 2.2, seconds: 1.0 / 60, sensitivity: 100, off: 0))
        case .place: return Samples.place(latitude: 51.4779, longitude: -0.0015, height: 47, speed: nil, accuracy: 5)
        case .back, .front, .cam, .mic, .button, .haptic, .torch, .screen: return []
        }
    }

    func look() {
        if feed.table == .mac { tell(.equipment(MadeDevices.equipment)) }
    }

    func use(camera: String?) { queue.async { self.chosen = camera } }

    func settled() async {
        await withCheckedContinuation { done in queue.async { done.resume() } }
    }

    private func every(_ seconds: Double, _ body: @escaping () -> Void) -> any DispatchSourceTimer {
        let timer = DispatchSource.makeTimerSource(queue: queue)
        timer.schedule(deadline: .now(), repeating: seconds, leeway: .milliseconds(2))
        timer.setEventHandler(handler: body)
        timer.resume()
        return timer
    }

    private func show() {
        let time = ProcessInfo.processInfo.systemUptime
        for camera in wishes.keys {
            // As a real one would: which camera it is has to be said first.
            if camera == .cam, chosen == nil { continue }
            let isBlue = camera == .front || chosen == "made-blue"
            guard let picture = MadeDevices.picture(isBlue: isBlue, lies: camera == .cam, at: time) else { continue }
            encoders[camera]?.offer(picture, at: time, age: 0)
        }
    }

    /// 720 by 1280 as a phone that is held upright sees it, or lying.
    static func picture(isBlue: Bool = false, lies: Bool = false, at time: Double) -> CVPixelBuffer? {
        let width = lies ? 1280 : 720, height = lies ? 720 : 1280
        var made: CVPixelBuffer?
        CVPixelBufferCreate(nil, width, height, kCVPixelFormatType_32BGRA, [kCVPixelBufferIOSurfacePropertiesKey: [String: Any]()] as CFDictionary, &made)
        guard let made, CVPixelBufferLockBaseAddress(made, []) == kCVReturnSuccess else { return nil }
        defer { CVPixelBufferUnlockBaseAddress(made, []) }
        guard let space = CGColorSpace(name: CGColorSpace.sRGB), let context = CGContext(
            data: CVPixelBufferGetBaseAddress(made), width: width, height: height, bitsPerComponent: 8, bytesPerRow: CVPixelBufferGetBytesPerRow(made),
            space: space, bitmapInfo: CGImageAlphaInfo.premultipliedFirst.rawValue | CGBitmapInfo.byteOrder32Little.rawValue)
        else { return nil }
        context.setFillColor(CGColor(srgbRed: 0.05, green: 0.06, blue: 0.08, alpha: 1))
        context.fill(CGRect(x: 0, y: 0, width: width, height: height))
        context.setFillColor(isBlue ? CGColor(srgbRed: 0.3, green: 0.5, blue: 0.9, alpha: 1) : CGColor(srgbRed: 0.2, green: 0.8, blue: 0.5, alpha: 1))
        let turn = time.truncatingRemainder(dividingBy: 4) / 4 * 2 * .pi
        context.fillEllipse(in: CGRect(x: Double(width) / 2 + 220 * cos(turn) - 90, y: Double(height) / 2 + 220 * sin(turn) - 90, width: 180, height: 180))
        return made
    }
}
