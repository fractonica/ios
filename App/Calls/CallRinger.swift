#if os(iOS)
import AudioToolbox
import AVFAudio
import FractonicaInstruments

/// Rings a call while the app is in front: its sound round and round, and a
/// vibration at a pace of its own. The app's sound has one owner (`SoundSession`),
/// so the ringing goes on when the cameras start under it.
@MainActor
final class CallRinger {
    private var player: AVAudioPlayer?
    private var beats: Task<Void, Never>?
    private var isWanted = false
    /// A sound is only tried.
    private var isPreview = false
    private var tone = RingTone.helion
    /// Seconds from one vibration to the next, and how long a sound is heard
    /// that is only tried.
    private static let beat = 3.886, tried = 7.8
    /// The session's changes, one after the other.
    private var changing: Task<Void, Never>?

    /// Rings, or takes up again what a change of the app's sound has stopped.
    func ring(_ tone: RingTone) {
        if isPreview { stop() }
        (isWanted, self.tone) = (true, tone)
        change { [weak self] in
            await Task.detached { _ = SoundSession.shared.begin(.ringing) }.value
            guard let self, isWanted else { return }
            play(loops: -1)
            guard beats == nil else { return }
            beats = Task { [weak self] in
                while !Task.isCancelled, self?.isWanted == true {
                    AudioServicesPlaySystemSound(kSystemSoundID_Vibrate)
                    try? await Task.sleep(for: .seconds(CallRinger.beat))
                }
            }
        }
    }

    func stop() {
        (isWanted, isPreview) = (false, false)
        beats?.cancel()
        beats = nil
        player?.stop()
        player = nil
        change { [weak self] in
            guard self?.isWanted != true else { return }
            await Task.detached { SoundSession.shared.end(.ringing) }.value
        }
    }

    /// A few seconds of a sound, to hear it; pressed again, it stops.
    func preview(_ tone: RingTone) {
        let again = isPreview && self.tone == tone
        stop()
        guard !again else { return }
        (isWanted, isPreview, self.tone) = (true, true, tone)
        change { [weak self] in
            await Task.detached { _ = SoundSession.shared.begin(.ringing) }.value
            guard let self, isWanted else { return }
            play(loops: 0)
            beats = Task { [weak self] in
                try? await Task.sleep(for: .seconds(CallRinger.tried))
                if !Task.isCancelled { self?.stop() }
            }
        }
    }

    private func play(loops: Int) {
        if player == nil, let url = Bundle.main.url(forResource: tone.file, withExtension: nil) {
            player = try? AVAudioPlayer(contentsOf: url)
            player?.numberOfLoops = loops
        }
        if player?.isPlaying == false { player?.play() }
    }

    private func change(_ what: @escaping @MainActor () async -> Void) {
        let before = changing
        changing = Task {
            await before?.value
            await what()
        }
    }
}
#endif
