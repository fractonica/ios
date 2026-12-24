import Foundation
#if os(iOS)
import AVFAudio
#endif

/// Who needs the app's sound, and what it must be like for all of them.
public enum SoundUse: Hashable, Sendable, CaseIterable {
    /// A story is filmed with its sound.
    case story
    /// The microphone streams to the hub.
    case stream
    /// A story is played.
    case playing
    /// A node's call rings.
    case ringing
    /// A board's microphone is listened to.
    case listening
    /// A spoken answer is recorded for the screen's page.
    case voice

    /// What one session must be to serve them.
    enum Kind: Equatable, Sendable {
        /// Nobody needs it: other apps have the sound to themselves.
        case none
        /// Plays, and others are quiet meanwhile.
        case plays
        /// Records and plays, and leaves others' music on.
        case recordsBesideOthers
        /// Records alone, as the system's camera does.
        case recordsAlone
        /// Records a voice, and others are quiet meanwhile.
        case recordsAVoice
    }

    static func kind(for uses: Set<SoundUse>) -> Kind {
        if uses.contains(.story) { return .recordsAlone }
        // A voice beside it changes nothing: the stream would begin anew.
        if uses.contains(.stream) { return .recordsBesideOthers }
        if uses.contains(.voice) { return .recordsAVoice }
        return uses.isEmpty ? .none : .plays
    }
}

#if os(iOS)
/// The one owner of the app's audio session. Whoever films, streams or plays
/// says so and says when it is over; capture sessions are told not to change
/// it. Its calls block for a moment: never on the main thread.
public final class SoundSession: @unchecked Sendable {
    public static let shared = SoundSession()
    private let queue = DispatchQueue(label: "org.fractonica.sound", qos: .userInitiated)
    /// Touched on the queue only.
    private var uses: Set<SoundUse> = []

    /// Answers whether the session is now what `use` needs.
    @discardableResult
    public func begin(_ use: SoundUse) -> Bool { queue.sync { change { $0.insert(use) } } }

    public func end(_ use: SoundUse) { queue.sync { _ = change { $0.remove(use) } } }

    /// The system's sound was started anew, and knows nothing of us any more,
    /// or another took it from us. Answers whether it is ours again.
    @discardableResult
    public func again() -> Bool { queue.sync { set(SoundUse.kind(for: uses)) } }

    private func change(_ body: (inout Set<SoundUse>) -> Void) -> Bool {
        let before = SoundUse.kind(for: uses)
        body(&uses)
        let kind = SoundUse.kind(for: uses)
        return kind == before || set(kind)
    }

    private func set(_ kind: SoundUse.Kind) -> Bool {
        let session = AVAudioSession.sharedInstance()
        do {
            switch kind {
            case .none:
                // Others take up again what this app interrupted.
                try session.setActive(false, options: .notifyOthersOnDeactivation)
                return true
            case .plays:
                try session.setCategory(.playback, mode: .moviePlayback)
            case .recordsBesideOthers:
                try session.setCategory(.playAndRecord, mode: .default, options: [.mixWithOthers, .defaultToSpeaker, .allowBluetoothA2DP])
            case .recordsAVoice:
                try session.setCategory(.playAndRecord, mode: .default, options: [.defaultToSpeaker, .allowBluetoothA2DP])
            case .recordsAlone:
                try session.setCategory(.playAndRecord, mode: .videoRecording, options: [.defaultToSpeaker, .allowBluetoothA2DP])
            }
            // The phone taps while it records too: "identify" is felt then.
            if kind != .plays { try session.setAllowHapticsAndSystemSoundsDuringRecording(true) }
            try session.setActive(true)
            return true
        } catch {
            return false
        }
    }
}
#endif
