import AVFoundation
import FractonicaEarlier

/// Records a spoken answer for the page, which has no microphone of its own
/// over `http` (docs/design/screen-s1.md, S9 and S10). One at a time.
@MainActor
final class VoiceAnswer {
    /// What speech needs, and small enough for a page: ten minutes are under 5 MB.
    static let settings: [String: Any] = [
        AVFormatIDKey: kAudioFormatMPEG4AAC, AVSampleRateKey: 44_100, AVNumberOfChannelsKey: 1, AVEncoderBitRateKey: 64_000,
    ]

    /// The page's name for the one that is recorded.
    private var id: String?
    /// One that ended by itself: ten minutes were over, or a call took the microphone.
    /// What was said is kept until the page stops it, as if it still ran.
    private var ended: (id: String, recording: Task<VoiceRecording?, Never>)?
    /// One ended by itself.
    var onEnd: ((String) -> Void)?

    let recorder: any VoiceRecorder
    /// How long one may be, in seconds.
    private let longest: Double
    private var limit: Task<Void, Never>?

    init(_ recorder: any VoiceRecorder, longest: Double) {
        (self.recorder, self.longest) = (recorder, longest)
        recorder.onTaken = { [weak self] in self?.end() }
    }

    /// Begins one, in the place of the one before. The system asks the person the
    /// first time. Answers whether it runs.
    func begin(_ id: String) async -> Bool {
        drop()
        self.id = id
        guard await recorder.mayRecord(), self.id == id else {
            // Another began, or this one was dropped, while the person was asked.
            if self.id == id { self.id = nil }
            return false
        }
        let runs = await recorder.begin()
        guard self.id == id else {
            // Dropped while it began: the one after it runs now, if there is one.
            if self.id == nil { _ = await recorder.end() }
            return false
        }
        guard runs else {
            self.id = nil
            return false
        }
        limit = Task { [weak self, longest] in
            try? await Task.pause(seconds: longest)
            if !Task.isCancelled { self?.end() }
        }
        return true
    }

    /// What was said, or `nil` when there is no such one.
    func stop(_ id: String) async -> VoiceRecording? {
        if let ended, ended.id == id {
            self.ended = nil
            return await ended.recording.value
        }
        guard self.id == id else { return nil }
        forget()
        return await recorder.end()
    }

    /// Throws away one of the page's.
    func drop(_ id: String) {
        if self.id == id || ended?.id == id { drop() }
    }

    /// Throws away what there is.
    func drop() {
        ended = nil
        guard id != nil else { return }
        forget()
        let recorder = recorder
        Task { _ = await recorder.end() }
    }

    private func forget() {
        id = nil
        limit?.cancel()
        limit = nil
    }

    private func end() {
        guard let id else { return }
        forget()
        let recorder = recorder
        ended = (id, Task { await recorder.end() })
        onEnd?(id)
    }
}

/// The microphone behind ``VoiceAnswer``, or something in its place.
@MainActor
protocol VoiceRecorder: AnyObject {
    /// Another took the microphone while it ran (a call).
    var onTaken: (() -> Void)? { get set }
    func mayRecord() async -> Bool
    func begin() async -> Bool
    /// Ends it and answers what there is; `nil`: nothing.
    func end() async -> VoiceRecording?
}

/// A made tone in the place of a voice, for a simulator, whose microphone is the Mac's.
@MainActor
final class MadeVoice: VoiceRecorder {
    var onTaken: (() -> Void)?
    /// For the tests: the person is still asked, and what they say.
    var isAsking = false
    var allows = true
    private var began: Tick?

    func mayRecord() async -> Bool {
        while isAsking { try? await Task.pause(seconds: 0.02) }
        return allows
    }

    func begin() async -> Bool {
        began = .now
        return true
    }

    func end() async -> VoiceRecording? {
        guard let seconds = began?.age else { return nil }
        began = nil
        return MadeVoice.tone(seconds: max(0.1, min(seconds, 5)))
    }

    /// `level`: how loud, up to 1; 0 is silence.
    static func tone(seconds: Double, level: Float = 0.2) -> VoiceRecording? {
        let file = FileManager.default.temporaryDirectory.appendingPathComponent("fx-voice-\(UUID().uuidString).m4a")
        defer { try? FileManager.default.removeItem(at: file) }
        let rate = 44_100.0, count = AVAudioFrameCount(seconds * rate)
        do {
            // The file is whole when its writer has gone.
            let writer = try AVAudioFile(forWriting: file, settings: VoiceAnswer.settings)
            guard let block = AVAudioPCMBuffer(pcmFormat: writer.processingFormat, frameCapacity: count), let samples = block.floatChannelData?[0] else { return nil }
            for at in 0 ..< Int(count) { samples[at] = level * Float(sin(2 * .pi * 440 * Double(at) / rate)) }
            block.frameLength = count
            try writer.write(from: block)
        } catch { return nil }
        return (try? Data(contentsOf: file)).map { VoiceRecording(data: $0, milliseconds: Int(seconds * 1000)) }
    }
}

#if os(iOS)
/// The phone's microphone. The recording is made beside a stream that runs,
/// in the session that one has (``SoundSession``).
@MainActor
final class PhoneVoice: VoiceRecorder {
    var onTaken: (() -> Void)?
    private var recorder: AVAudioRecorder?
    private var watch: (any NSObjectProtocol)?

    func mayRecord() async -> Bool { await CaptureAccess.allowed(.audio) }

    func begin() async -> Bool {
        // The session blocks for a moment.
        guard await Task.detached(operation: { SoundSession.shared.begin(.voice) }).value else { return await giveBack() }
        let file = FileManager.default.temporaryDirectory.appendingPathComponent("fx-voice-\(UUID().uuidString).m4a")
        guard let recorder = try? AVAudioRecorder(url: file, settings: VoiceAnswer.settings), recorder.record() else {
            try? FileManager.default.removeItem(at: file)
            return await giveBack()
        }
        self.recorder = recorder
        if watch == nil {
            watch = NotificationCenter.default.addObserver(forName: AVAudioSession.interruptionNotification, object: nil, queue: .main) { [weak self] note in
                let kind = (note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt).flatMap(AVAudioSession.InterruptionType.init)
                guard kind == .began else { return }
                MainActor.assumeIsolated { if let self, self.recorder != nil { self.onTaken?() } }
            }
        }
        return true
    }

    func end() async -> VoiceRecording? {
        guard let recorder else { return nil }
        self.recorder = nil
        let seconds = recorder.currentTime, file = recorder.url
        recorder.stop()
        await giveBack()
        defer { try? FileManager.default.removeItem(at: file) }
        guard let data = try? Data(contentsOf: file), !data.isEmpty, seconds > 0 else { return nil }
        return VoiceRecording(data: data, milliseconds: Int(seconds * 1000))
    }

    @discardableResult
    private func giveBack() async -> Bool {
        await Task.detached { SoundSession.shared.end(.voice) }.value
        return false
    }
}
#endif
