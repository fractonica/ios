import AVFAudio
import Foundation
import FractonicaInstruments

/// Where watched sound is played.
protocol WatchedSound: Sendable {
    /// Plays from the reserve at this rate, or (`nil`) is quiet.
    func play(_ reserve: SoundReserve?, rate: Int)
}

/// On a launch that plays nothing.
struct NoSound: WatchedSound {
    func play(_ reserve: SoundReserve?, rate: Int) {}
}

/// The device's speaker, or its headphones. It shares the app's one audio
/// session (`SoundSession`), and is up again by itself after the system took
/// the sound, or another output was plugged in.
final class SoundOutput: WatchedSound, @unchecked Sendable {
    private let queue = DispatchQueue(label: "org.fractonica.watch.sound", qos: .userInitiated)
    // The rest is touched on `queue` only.
    private var engine: AVAudioEngine?
    private var wanted: (reserve: SoundReserve, rate: Int)?
    private var watchers: [any NSObjectProtocol] = []

    init() {
        let centre = NotificationCenter.default
        watchers.append(centre.addObserver(forName: .AVAudioEngineConfigurationChange, object: nil, queue: nil) { [weak self] note in
            guard let self else { return }
            let changed = ObjectIdentifier(note.object as AnyObject)
            queue.async { if let engine = self.engine, ObjectIdentifier(engine) == changed { self.start() } }
        })
        #if os(iOS)
        watchers.append(centre.addObserver(forName: AVAudioSession.interruptionNotification, object: nil, queue: nil) { [weak self] note in
            let raw = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt
            guard let self, raw.flatMap(AVAudioSession.InterruptionType.init) == .ended else { return }
            queue.async {
                guard self.wanted != nil else { return }
                SoundSession.shared.again()
                self.start()
            }
        })
        #endif
    }

    deinit { watchers.forEach(NotificationCenter.default.removeObserver) }

    func play(_ reserve: SoundReserve?, rate: Int) {
        queue.async {
            let next = reserve.flatMap { rate > 0 ? (reserve: $0, rate: rate) : nil }
            if let next, let now = self.wanted, now.reserve === next.reserve, now.rate == next.rate { return }
            guard next != nil || self.wanted != nil else { return }
            let sounded = self.wanted != nil
            self.wanted = next
            #if os(iOS)
            if next != nil, !sounded { SoundSession.shared.begin(.listening) }
            #endif
            if next == nil { self.stop() } else { self.start() }
            #if os(iOS)
            if next == nil, sounded { SoundSession.shared.end(.listening) }
            #endif
        }
    }

    private func stop() {
        engine?.stop()
        engine = nil
    }

    private func start() {
        stop()
        guard let (reserve, rate) = wanted,
              let format = AVAudioFormat(standardFormatWithSampleRate: Double(rate), channels: 1) else { return }
        reserve.empty()
        let engine = AVAudioEngine()
        let source = AVAudioSourceNode(format: format) { _, _, count, buffers in
            for buffer in UnsafeMutableAudioBufferListPointer(buffers) {
                guard let room = buffer.mData?.assumingMemoryBound(to: Float.self) else { continue }
                reserve.take(into: UnsafeMutableBufferPointer(start: room, count: Int(count)))
            }
            return noErr
        }
        engine.attach(source)
        // The mixer turns it into what the output takes.
        engine.connect(source, to: engine.mainMixerNode, format: format)
        engine.prepare()
        // Refused (a phone call has the sound): the end of the interruption starts it.
        try? engine.start()
        self.engine = engine
    }
}
