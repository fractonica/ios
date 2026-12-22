import CoreGraphics
import CoreVideo
import Foundation
import FractonicaNode

/// Made pictures and a made tone in the cameras' and the microphone's place
/// (`--live made`), for a simulator, which has no camera and whose microphone
/// is the Mac's. The rest of the way is the phone's own: the encoder, the
/// node, the hub. The disc goes round once in four seconds; the back camera's
/// is green and the front one's blue.
final class MadeDevices: LiveDevices, @unchecked Sendable {
    private let feed: NodeFeed
    private let encoders: [LiveInstrument: PictureEncoder]
    private let queue = DispatchQueue(label: "org.fractonica.live.made", qos: .userInitiated)
    // The rest is touched on `queue` only.
    private var wishes: [LiveInstrument: CameraWish] = [:]
    private var pictures: (any DispatchSourceTimer)?
    private var tone: (any DispatchSourceTimer)?

    init(feed: NodeFeed) {
        self.feed = feed
        encoders = Dictionary(uniqueKeysWithValues: LiveInstrument.cameras.map { camera in
            (camera, PictureEncoder { feed.give(picture: $0, of: camera.rawValue, age: $1) })
        })
    }

    var runsBoth: Bool { true }
    func has(_ instrument: LiveInstrument) -> Bool { true }
    func permission(for instrument: LiveInstrument) -> LivePermission { .allowed }
    func ask(for instrument: LiveInstrument) async -> Bool { true }

    func film(_ wishes: [LiveInstrument: CameraWish]) {
        queue.async {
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
            let began = ContinuousClock.now
            var at = 0
            self.tone = self.every(0.1) {
                let due = Int((ContinuousClock.now - began) / .seconds(1) * Double(rate))
                let samples = (at ..< due).map { Int16(6000 * sin(2 * .pi * 440 * Double($0) / Double(rate))) }
                at = due
                samples.withUnsafeBufferPointer { _ = self.feed.give(sound: $0, of: LiveInstrument.mic.rawValue) }
            }
        }
    }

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
            guard let picture = MadeDevices.picture(of: camera, at: time) else { continue }
            encoders[camera]?.offer(picture, at: time, age: 0)
        }
    }

    /// Upright, 720 by 1280.
    static func picture(of camera: LiveInstrument, at time: Double) -> CVPixelBuffer? {
        var made: CVPixelBuffer?
        CVPixelBufferCreate(nil, 720, 1280, kCVPixelFormatType_32BGRA, [kCVPixelBufferIOSurfacePropertiesKey: [String: Any]()] as CFDictionary, &made)
        guard let made, CVPixelBufferLockBaseAddress(made, []) == kCVReturnSuccess else { return nil }
        defer { CVPixelBufferUnlockBaseAddress(made, []) }
        guard let space = CGColorSpace(name: CGColorSpace.sRGB), let context = CGContext(
            data: CVPixelBufferGetBaseAddress(made), width: 720, height: 1280, bitsPerComponent: 8, bytesPerRow: CVPixelBufferGetBytesPerRow(made),
            space: space, bitmapInfo: CGImageAlphaInfo.premultipliedFirst.rawValue | CGBitmapInfo.byteOrder32Little.rawValue)
        else { return nil }
        context.setFillColor(CGColor(srgbRed: 0.05, green: 0.06, blue: 0.08, alpha: 1))
        context.fill(CGRect(x: 0, y: 0, width: 720, height: 1280))
        context.setFillColor(camera == .back ? CGColor(srgbRed: 0.2, green: 0.8, blue: 0.5, alpha: 1) : CGColor(srgbRed: 0.3, green: 0.5, blue: 0.9, alpha: 1))
        let turn = time.truncatingRemainder(dividingBy: 4) / 4 * 2 * .pi
        context.fillEllipse(in: CGRect(x: 360 + 220 * cos(turn) - 90, y: 640 + 220 * sin(turn) - 90, width: 180, height: 180))
        return made
    }
}
