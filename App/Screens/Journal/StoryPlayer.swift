import AVFoundation
import SwiftUI
import FractonicaRecords

/// A story in an opened entry: its still, under a mark that says it plays.
/// Pressed, it plays over the whole screen (``StoryCover``).
struct StoryTile: View {
    @Environment(AppModel.self) private var model
    let story: WatchedStory
    let scribe: Scribe

    var body: some View {
        BlobTile(blob: story.blob, poster: story.poster, large: true, scribe: scribe)
            .contentShape(Rectangle())
            .onTapGesture { watch() }
            .accessibilityElement(children: .ignore)
            .accessibilityAddTraits(.isButton)
            .accessibilityLabel("Story")
            .accessibilityValue("Still")
            .accessibilityAction { watch() }
            .accessibilityIdentifier("entry.story")
    }

    private func watch() {
        if !model.drawsStill { model.watched = story }
    }
}

/// A voice in an opened entry: a mark that plays and stops it, and a line
/// that fills as it is heard. Like a story it says no Earth minutes, and one
/// only the hub has is fetched when it is first pressed.
struct VoicePlayer: View {
    @Environment(AppModel.self) private var model
    let blob: BlobRef
    let scribe: Scribe
    @State private var playback = StoryPlayback()
    @State private var isFetching = false
    @State private var isMissing = false

    var body: some View {
        let palette = scribe.palette, radius = scribe.length(15)
        HStack(spacing: scribe.length(12)) {
            if playback.isPlaying {
                ZStack {
                    Circle().stroke(palette.lumen, lineWidth: 1)
                    Rectangle().fill(palette.bone).frame(width: radius * 0.62, height: radius * 0.62)
                }
                .frame(width: radius * 2, height: radius * 2)
            } else {
                PlayMark(radius: radius, palette: palette)
            }
            VStack(alignment: .leading, spacing: scribe.length(6)) {
                scribe.engraved(said, 6.8, palette.ash)
                GeometryReader { line in
                    ZStack(alignment: .leading) {
                        Rectangle().fill(palette.etch2)
                        Rectangle().fill(palette.lumen).frame(width: line.size.width * playback.part)
                    }
                }
                .frame(height: 2)
            }
        }
        .padding(.horizontal, scribe.length(12))
        .frame(minHeight: max(scribe.length(54), 44))
        .background(RoundedRectangle(cornerRadius: scribe.length(3)).fill(palette.plate))
        .overlay(RoundedRectangle(cornerRadius: scribe.length(3)).stroke(palette.etch2, lineWidth: 1))
        .contentShape(Rectangle())
        .onTapGesture { press() }
        .accessibilityElement(children: .ignore)
        .accessibilityAddTraits(.isButton)
        .accessibilityLabel("Voice")
        .accessibilityValue(playback.isPlaying ? "Playing" : said == "Voice" ? "Still" : said)
        .accessibilityIdentifier("entry.voice")
        .onDisappear { playback.close() }
        .onChange(of: model.calls.session?.id) { _, call in
            if call != nil, playback.isPlaying { playback.toggle() }
        }
    }

    private var said: String {
        if isFetching { return "Fetching" }
        if isMissing { return "Not here, and the hub is away" }
        return playback.hasFailed ? "It cannot be played here" : "Voice"
    }

    private func press() {
        guard !model.drawsStill, !isFetching else { return }
        if playback.player != nil { return playback.toggle() }
        (isFetching, isMissing) = (true, false)
        Task {
            let url = await model.journal.file(blob)
            isFetching = false
            guard let url else { return isMissing = true }
            playback.open(url)
            playback.toggle()
        }
    }
}

/// The playing of one story: the player, whether it plays, and how far.
@MainActor
@Observable
final class StoryPlayback {
    private(set) var player: AVPlayer?
    private(set) var isPlaying = false
    /// How far the story is, 0 ... 1.
    private(set) var part = 0.0
    /// The file could not be played.
    private(set) var hasFailed = false
    @ObservationIgnored private var state: NSKeyValueObservation?
    @ObservationIgnored private var ticks: Any?
    @ObservationIgnored private var end: (any NSObjectProtocol)?
    /// Whether the app's sound was asked for, and the asking that runs.
    @ObservationIgnored private var hasSound = false
    @ObservationIgnored private var sounding: Task<Void, Never>?

    func open(_ url: URL) {
        close()
        let item = AVPlayerItem(url: url)
        let player = AVPlayer(playerItem: item)
        player.actionAtItemEnd = .pause
        ticks = player.addPeriodicTimeObserver(forInterval: CMTime(value: 1, timescale: 20), queue: .main) { [weak self] time in
            let seconds = time.seconds
            Task { @MainActor in self?.tell(seconds) }
        }
        end = NotificationCenter.default.addObserver(forName: AVPlayerItem.didPlayToEndTimeNotification, object: item, queue: .main) { [weak self] _ in
            Task { @MainActor in self?.ended() }
        }
        state = item.observe(\.status) { [weak self] item, _ in
            let failed = item.status == .failed
            Task { @MainActor in self?.told(failed: failed) }
        }
        self.player = player
    }

    private func told(failed: Bool) {
        guard failed else { return }
        (hasFailed, isPlaying) = (true, false)
    }

    func toggle() {
        guard let player, !hasFailed else { return }
        isPlaying.toggle()
        if isPlaying {
            // A story is played with its sound, as a pressed video is.
            sound(true) { [weak self] in
                if self?.isPlaying == true { player.play() }
            }
        } else {
            player.pause()
            sound(false)
        }
    }

    /// Says to the owner of the app's sound that a story plays, or no longer.
    private func sound(_ plays: Bool, then: @escaping @MainActor () -> Void = {}) {
        guard plays != hasSound else { return then() }
        hasSound = plays
        #if os(iOS)
        let before = sounding
        sounding = Task {
            await before?.value
            await Task.detached { if plays { SoundSession.shared.begin(.playing) } else { SoundSession.shared.end(.playing) } }.value
            then()
        }
        #else
        then()
        #endif
    }

    func close() {
        player?.pause()
        sound(false)
        if let ticks { player?.removeTimeObserver(ticks) }
        if let end { NotificationCenter.default.removeObserver(end) }
        state?.invalidate()
        (player, ticks, end, state, isPlaying, part, hasFailed) = (nil, nil, nil, nil, false, 0, false)
    }

    private func tell(_ seconds: Double) {
        guard let length = player?.currentItem?.duration.seconds, length.isFinite, length > 0 else { return }
        part = min(max(seconds / length, 0), 1)
    }

    /// At its end the story stands at its beginning again.
    private func ended() {
        isPlaying = false
        sound(false)
        player?.seek(to: .zero)
        part = 0
    }
}

#if os(iOS)
/// The video's picture.
struct PlayerPicture: UIViewRepresentable {
    let player: AVPlayer

    func makeUIView(context: Context) -> PlayerView {
        let view = PlayerView()
        view.picture.player = player
        view.picture.videoGravity = .resizeAspect
        return view
    }

    func updateUIView(_ view: PlayerView, context: Context) {
        if view.picture.player !== player { view.picture.player = player }
    }
}

final class PlayerView: UIView {
    override class var layerClass: AnyClass { AVPlayerLayer.self }

    var picture: AVPlayerLayer {
        // The layer is of `layerClass`, so the cast holds.
        layer as? AVPlayerLayer ?? AVPlayerLayer()
    }
}
#else
/// The video's picture.
struct PlayerPicture: NSViewRepresentable {
    let player: AVPlayer

    func makeNSView(context: Context) -> NSView {
        let view = NSView()
        let picture = AVPlayerLayer(player: player)
        picture.videoGravity = .resizeAspect
        view.layer = picture
        view.wantsLayer = true
        return view
    }

    func updateNSView(_ view: NSView, context: Context) {
        if let picture = view.layer as? AVPlayerLayer, picture.player !== player { picture.player = player }
    }
}
#endif
