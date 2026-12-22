import SwiftUI
import FractonicaRecords

/// A story that is watched: the file, and what its entry says of it.
struct WatchedStory: Identifiable, Equatable, Sendable {
    let blob: BlobRef
    var poster: BlobRef?
    var emoji: String?
    var title: String?
    /// Which camera's it is, where the entry says so.
    var caption: String?

    var id: String { blob.hash }

    /// Its picture's size, when the record says.
    var shape: CGSize? {
        guard let width = blob.width, let height = blob.height, width > 0, height > 0 else { return nil }
        return CGSize(width: width, height: height)
    }
}

/// A story played over the whole screen, with what is said and pressed over
/// it (the owner, 2026-12-22). It plays as it opens; a press on it stops it
/// and plays it on, and a hairline shows how far it is. No count of Earth
/// minutes anywhere, which is why this is not the system's player
/// (docs/design/tabs-alarms-stories.md, D30).
///
/// A story filmed in this display's shape fills it; any other is shown
/// whole. One that only the hub has is fetched first.
struct StoryCover: View {
    @Environment(AppModel.self) private var model
    @Environment(\.theme) private var theme
    let story: WatchedStory
    let close: () -> Void
    @State private var playback = StoryPlayback()
    @State private var isFetching = false
    @State private var isMissing = false

    var body: some View {
        let scribe = Scribe(sheet: theme), palette = theme.palette
        ZStack {
            Button(action: press) { picture(scribe) }
                .buttonStyle(Bare())
                .keyboardShortcut(.space, modifiers: [])
                .ignoresSafeArea()
                .accessibilityHidden(true)
            Color.clear.speaksForPicture(foot: 110)
                .accessibilityLabel("Story")
                .accessibilityValue(spoken)
                .accessibilityAction { press() }
                .accessibilityIdentifier("player.story")
            PictureFoot(palette: palette, height: 190)
                .ignoresSafeArea()
            Group {
                if let said {
                    scribe.engraved(said, 8, palette.bone)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 9)
                        .background(Capsule().fill(palette.void.opacity(0.6)))
                } else if playback.player != nil, !playback.isPlaying {
                    PlayMark(radius: 30, palette: palette)
                }
            }
            .allowsHitTesting(false)
            .accessibilityHidden(true)
            foot(scribe)
                .frame(maxHeight: .infinity, alignment: .bottom)
        }
        .background(palette.void.ignoresSafeArea())
        #if os(iOS)
        // No Earth clock over it (AGENTS.md, rule 3).
        .statusBarHidden(true)
        .persistentSystemOverlays(.hidden)
        #endif
        .task { await open() }
        .onDisappear { playback.close() }
        // A node's call rings over it.
        .onChange(of: model.calls.session?.id) { _, call in
            if call != nil, playback.isPlaying { playback.toggle() }
        }
    }

    /// The still, and the video over it from its first picture on.
    private func picture(_ scribe: Scribe) -> some View {
        GeometryReader { box in
            let place = StoryFrame.place(story.shape ?? box.size, on: box.size)
            ZStack {
                BlobTile(blob: story.blob, poster: story.poster, large: true, wordless: true, scribe: scribe)
                if let player = playback.player { PlayerPicture(player: player) }
            }
            .frame(width: place.width, height: place.height)
            .position(x: place.midX, y: place.midY)
        }
        .clipped()
        .contentShape(Rectangle())
    }

    private func foot(_ scribe: Scribe) -> some View {
        let palette = theme.palette
        return VStack(spacing: 10) {
            // How far the story is.
            GeometryReader { line in
                ZStack(alignment: .leading) {
                    Rectangle().fill(palette.etch3)
                    Rectangle().fill(palette.lumen).frame(width: line.size.width * playback.part)
                }
            }
            .frame(height: 2)
            .accessibilityHidden(true)
            HStack(spacing: 14) {
                EngravedButton(title: "Close", scribe: scribe, overPicture: true, identifier: "player.close", action: close)
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    if let emoji = story.emoji { Text(emoji).font(scribe.font(20)) }
                    if let title = story.title {
                        scribe.letter(title, 15, palette.bone, weight: theme.type.readingWeight)
                            .lineLimit(2)
                    }
                }
                .accessibilityElement(children: .combine)
                .accessibilityIdentifier("player.title")
                Spacer(minLength: 0)
                if let caption = story.caption { scribe.engraved(caption, 7, palette.ash) }
            }
        }
        .padding(.horizontal, 20)
        .padding(.bottom, 10)
    }

    /// Why there is nothing to see move.
    private var said: String? {
        if isFetching { return "Fetching" }
        if isMissing { return "Not here, and the hub is away" }
        return playback.hasFailed ? "It cannot be played here" : nil
    }

    private var spoken: String {
        if isFetching { return "Fetching" }
        if isMissing { return "Not here" }
        guard playback.player != nil else { return "Still" }
        if playback.hasFailed { return "Cannot be played" }
        return playback.isPlaying ? "Playing" : "Stopped"
    }

    private func press() {
        if playback.player != nil { return playback.toggle() }
        Task { await open() }
    }

    private func open() async {
        guard !model.drawsStill, !isFetching, playback.player == nil else { return }
        (isFetching, isMissing) = (true, false)
        let url = await model.journal.file(story.blob)
        isFetching = false
        // Closed while it was fetched.
        guard !Task.isCancelled else { return }
        guard let url else { return isMissing = true }
        playback.open(url)
        // A call that rings now is not played over.
        if model.calls.session == nil { playback.toggle() }
    }

    /// The whole picture is the button: it does not dim when it is pressed.
    private struct Bare: ButtonStyle {
        func makeBody(configuration: Configuration) -> some View { configuration.label }
    }
}
