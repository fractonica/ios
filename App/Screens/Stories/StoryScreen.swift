#if os(iOS)
import AVFoundation
import SwiftUI
import FractonicaInstruments
import FractonicaKit
import FractonicaRecords

/// The story camera: the picture as it will be in the file, a black strip
/// with the mirrored Earth, the Helion's name and the moment, and under it
/// the two cameras' squares; over its foot one button that films and stops
/// (docs/design/tabs-alarms-stories.md, D22 to D28, §8.6, §8.7). A story
/// runs until that button is pressed again, and for a Preon at the longest.
/// While it is written, a button that is held lets go of it.
///
/// Three words choose what is seen: the back camera, both at once (the
/// front one's picture above the back one's), or the front one. They work
/// while the story runs too, and so does a double press on the picture,
/// which turns the camera (the owner, 2026-12-21).
///
/// After Stop the story is written (`StoryWriter`), handed back with the
/// moment it began, and the screen closes; the journal then opens the
/// composer with the story in it. Nothing here shows a count of Earth
/// seconds: how long it runs is said in the core's words, and the ring round
/// the button fills in one Flavon and empties in the next.
struct StoryScreen: View {
    @Environment(AppModel.self) private var model
    @Environment(\.theme) private var theme
    @Environment(\.dismiss) private var dismiss
    /// The story as an entry lists it (the video, its still), and the
    /// moment its filming began.
    let made: ([BlobRef], Instant) -> Void
    @State private var stage = StoryStage()
    @State private var camera: StoryCamera?
    @State private var standIn: StoryStandIn?
    @State private var phase = Phase.asking
    /// What is seen, and what this device can show.
    @State private var cameras = StoryCameras.both
    @State private var offers: [StoryCameras] = []
    /// When the filming began, and how long its first Flavon is, for the ring.
    @State private var began: Instant?
    @State private var flavon = 20.0
    @State private var written = 0.0
    @State private var work: Task<Void, Never>?
    /// The clean footage, while a story is made of it.
    @State private var footage: URL?

    enum Phase: Equatable {
        case asking, ready, filming, writing, refused, none, failed

        var spoken: String {
            switch self {
            case .asking: return "Asking"
            case .ready: return "Ready"
            case .filming: return "Filming"
            case .writing: return "Writing"
            case .refused: return "Refused"
            case .none: return "No camera"
            case .failed: return "Failed"
            }
        }
    }

    var body: some View {
        let scribe = Scribe(sheet: theme)
        let isSeen = phase == .ready || phase == .filming || phase == .writing
        ZStack {
            StoryFinder(
                stage: stage, isSeen: isSeen, isResting: phase == .writing,
                hasBand: isSeen, moment: { model.isTimeFrozen ? model.now : .now }, doublePress: { turnRound() })
            words(scribe)
                .frame(maxWidth: 360)
            foot(scribe)
                .frame(maxHeight: .infinity, alignment: .bottom)
            Color.clear
                .frame(width: 1, height: 1)
                .accessibilityElement()
                .accessibilityLabel("Story")
                .accessibilityValue(phase.spoken)
                .accessibilityIdentifier("story.state")
        }
        // The system's status bar shows an Earth clock: hidden here as on
        // every screen (AGENTS.md, rule 3).
        .statusBarHidden(true)
        .persistentSystemOverlays(.hidden)
        .task { await open() }
        .onAppear { Awake.shared.set(.story, true) }
        .onDisappear {
            Awake.shared.set(.story, false)
            work?.cancel()
            Task { await rest() }
        }
        // A story that runs, or is being written, is not left by a swipe.
        .leavesBySwipe(phase != .filming && phase != .writing) { dismiss() }
    }

    // MARK: What stands over the picture

    /// What is said when there is no picture to show, or the last one.
    @ViewBuilder
    private func words(_ scribe: Scribe) -> some View {
        let palette = theme.palette
        VStack(spacing: 14) {
            if let said {
                scribe.letter(said, 13, palette.bone)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityIdentifier("story.words")
            }
            if phase == .writing {
                // How far the writing is: a line that fills.
                GeometryReader { line in
                    ZStack(alignment: .leading) {
                        Rectangle().fill(palette.etch2)
                        Rectangle().fill(palette.lumen).frame(width: line.size.width * written)
                    }
                }
                .frame(width: 160, height: 2)
                .accessibilityHidden(true)
                HoldButton(title: "Hold to discard", scribe: scribe, identifier: "story.discard") { discard() }
            }
            if phase == .refused {
                EngravedButton(title: "Open Settings", scribe: scribe, lit: true, identifier: "story.settings") {
                    if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
                }
            }
            if phase == .failed {
                EngravedButton(title: "Again", scribe: scribe, lit: true, identifier: "story.again") { work = Task { await open() } }
            }
        }
        .padding(28)
    }

    private var said: String? {
        switch phase {
        case .asking: return "The camera is being asked for."
        case .ready, .filming: return nil
        case .writing: return "The story is being written."
        case .refused: return "The camera is switched off for Fractonica. Allow it in Settings to film a story."
        case .none: return "This device has no camera to film a story with."
        case .failed: return model.journal.problem ?? "Nothing was filmed."
        }
    }

    private func foot(_ scribe: Scribe) -> some View {
        let palette = theme.palette
        let films = phase == .filming
        return VStack(spacing: 8) {
            if offers.count > 1 {
                HStack(spacing: 10) {
                    ForEach(offers, id: \.self) { choice in
                        EngravedButton(title: choice.word, scribe: scribe, lit: choice == cameras, overPicture: true, identifier: "story.\(choice.rawValue)") {
                            turn(to: choice)
                        }
                        .accessibilityAddTraits(choice == cameras ? .isSelected : [])
                    }
                }
                .disabled(!(phase == .ready || films))
                .opacity(phase == .ready || films ? 1 : 0.25)
            }
            HStack(spacing: 0) {
                EngravedButton(title: "Close", scribe: scribe, overPicture: true, identifier: "story.close") { dismiss() }
                    // A story being written is let go by holding, not by a touch.
                    .disabled(phase == .writing)
                    .opacity(phase == .writing ? 0 : 1)
                    .frame(maxWidth: .infinity)
                record(palette)
                // The button stands in the middle.
                Color.clear.frame(maxWidth: .infinity, maxHeight: 1)
            }
            TimelineView(.periodic(from: .now, by: 0.1)) { _ in
                HStack(spacing: 8) {
                    scribe.engraved(note, 7.5, palette.ash)
                    if films, let began { scribe.value(StoryFilming.ran(model.clock, from: began, to: .now), 11) }
                }
            }
            .frame(height: 16)
            .accessibilityElement(children: .combine)
            .accessibilityIdentifier("story.note")
        }
        .frame(maxWidth: 400)
        .padding(.bottom, 10)
    }

    private func record(_ palette: Palette) -> some View {
        let films = phase == .filming
        return Button(action: press) {
            ZStack {
                Circle().stroke(palette.bone, lineWidth: 3)
                if films, let began {
                    // The ring fills in one Flavon and empties in the next.
                    TimelineView(.animation) { timeline in
                        let turns = max(timeline.date.timeIntervalSince(began.date) / flavon, 0), part = turns.truncatingRemainder(dividingBy: 1)
                        let empties = Int(turns) % 2 == 1
                        Circle()
                            .trim(from: empties ? part : 0, to: empties ? 1 : part)
                            .stroke(palette.now, style: StrokeStyle(lineWidth: 3, lineCap: .round))
                            .rotationEffect(.degrees(-90))
                    }
                }
                if films {
                    RoundedRectangle(cornerRadius: 5).fill(palette.now).frame(width: 26, height: 26)
                } else {
                    Circle().fill(palette.now).padding(7)
                }
            }
            .frame(width: 68, height: 68)
            .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .disabled(!(phase == .ready || films))
        .opacity(phase == .ready || films ? 1 : 0.25)
        .accessibilityLabel(films ? "Stop" : "Film")
        .accessibilityIdentifier("story.record")
    }

    /// Under the button.
    private var note: String {
        switch phase {
        case .filming: return "Filming"
        case .writing: return "Writing"
        default: return "Films for a Preon at most"
        }
    }

    // MARK: What it does

    private func open() async {
        (began, written) = (nil, 0)
        phase = .asking
        cameras = model.storyCameras
        // The cameras and the microphone are the story's from here on: what
        // the hub shows of them waits (`LiveModel`).
        await model.live.take(.story)
        guard !Task.isCancelled else { return }
        if let movie = model.storyFilm {
            let source = standIn ?? StoryStandIn(stage: stage, movie: movie)
            standIn = source
            let runs = await source.start()
            // Left meanwhile: nobody else would stop what has just started.
            guard runs, !Task.isCancelled else {
                phase = .none
                return await rest()
            }
            take(StoryCameras.allCases)
            phase = .ready
            return
        }
        let source = camera ?? StoryCamera(stage: stage)
        camera = source
        let state = await source.start(cameras)
        // Left while the person was being asked, or while the cameras started:
        // nobody else would stop them.
        guard !Task.isCancelled else { return await rest() }
        switch state {
        case .ready(let offers):
            take(offers)
            phase = .ready
        case .refused:
            phase = .refused
            await rest()
        case .none:
            phase = .none
            await rest()
        }
    }

    /// What the device can show, and of it what is shown.
    private func take(_ offers: [StoryCameras]) {
        self.offers = offers
        if !offers.contains(cameras) { cameras = offers.first ?? .back }
        stage.turn(to: cameras)
    }

    /// Shows other cameras, in a story that runs too.
    private func turn(to choice: StoryCameras) {
        guard offers.contains(choice), choice != cameras, phase == .ready || phase == .filming else { return }
        cameras = choice
        model.storyCameras = choice
        if let camera { camera.turn(to: choice) } else { stage.turn(to: choice) }
    }

    /// The other camera, where one is seen.
    private func turnRound() {
        switch cameras {
        case .back: turn(to: .front)
        case .front: turn(to: .back)
        case .both: break
        }
    }

    /// The cameras rest, and the hub may have them again.
    private func rest() async {
        await camera?.stop()
        await standIn?.stop()
        model.live.giveBack(.story)
    }

    private func press() {
        switch phase {
        case .ready: film()
        case .filming: stage.stop()
        default: break
        }
    }

    /// Lets go of the story that is being written: nothing of it is kept.
    /// The screen does not wait for the writing to end.
    private func discard() {
        guard phase == .writing else { return }
        work?.cancel()
        if let footage { try? FileManager.default.removeItem(at: footage) }
        dismiss()
    }

    private func film() {
        phase = .filming
        let stage = stage, clock = model.clock, theme = theme
        // A pinned launch films at its own moment, not at the device's.
        let pinned = model.isTimeFrozen ? model.now : nil
        work = Task {
            flavon = StoryFilming.flavon(clock, from: pinned ?? .now)
            let film = await stage.film(lasts: { StoryFilming.longest(clock, from: pinned ?? $0) }) { start in
                Task { @MainActor in began = start }
            }
            guard let film else { return phase = .failed }
            defer { try? FileManager.default.removeItem(at: film.url) }
            guard !Task.isCancelled else { return }
            // The cameras rest while the story is written.
            (phase, footage) = (.writing, film.url)
            await rest()
            let start = pinned ?? film.start
            var blobs: [BlobRef]?
            // The app may be left in the middle of the writing: once more then,
            // whole. A film no story can be made of is kept as it is.
            for _ in 0 ..< 2 where blobs == nil && !Task.isCancelled {
                await untilActive()
                written = 0
                blobs = await model.journal.addStory(plain: film.url, start: start, clock: clock, theme: theme, keepsPlain: true) { part in
                    Task { @MainActor in written = part }
                }
            }
            if blobs == nil, !Task.isCancelled { blobs = await model.journal.addFilm(film.url, name: "reel") }
            // Let go just as it was done: its files go too.
            guard !Task.isCancelled else { return model.journal.forgetStory(in: blobs ?? []) }
            guard let blobs else { return phase = .failed }
            made(blobs, start)
            dismiss()
        }
    }

    /// The system writes no picture for an app that is not in front: a story
    /// a call has ended is written when the person comes back.
    private func untilActive() async {
        while UIApplication.shared.applicationState != .active, !Task.isCancelled {
            try? await Task.sleep(for: .milliseconds(200))
        }
    }
}

/// The picture as it is filmed: what the stage puts together, shown as it
/// comes. The story camera and a node's call show it.
struct StoryPicture: UIViewRepresentable {
    let stage: StoryStage

    func makeUIView(context: Context) -> StoryPictureView {
        let view = StoryPictureView()
        view.pictures.videoGravity = .resizeAspectFill
        let screen = Screen(renderer: view.pictures.sampleBufferRenderer)
        stage.onPicture { screen.show($0) }
        return view
    }

    func updateUIView(_ view: StoryPictureView, context: Context) {}

    /// Hands the pictures to the layer, on the stage's queue.
    private final class Screen: @unchecked Sendable {
        private let renderer: AVSampleBufferVideoRenderer

        init(renderer: AVSampleBufferVideoRenderer) { self.renderer = renderer }

        func show(_ picture: CVPixelBuffer) {
            // After the app was away the layer takes nothing until it is emptied.
            if renderer.status == .failed || renderer.requiresFlushToResumeDecoding { renderer.flush() }
            guard renderer.isReadyForMoreMediaData, let format = try? CMVideoFormatDescription(imageBuffer: picture),
                  let sample = try? CMSampleBuffer(
                      imageBuffer: picture, formatDescription: format,
                      sampleTiming: CMSampleTimingInfo(duration: .invalid, presentationTimeStamp: .zero, decodeTimeStamp: .invalid))
            else { return }
            // Shown as it comes, by no timeline.
            if let all = CMSampleBufferGetSampleAttachmentsArray(sample, createIfNecessary: true), CFArrayGetCount(all) > 0 {
                let first = unsafeBitCast(CFArrayGetValueAtIndex(all, 0), to: CFMutableDictionary.self)
                CFDictionarySetValue(
                    first, Unmanaged.passUnretained(kCMSampleAttachmentKey_DisplayImmediately).toOpaque(),
                    Unmanaged.passUnretained(kCFBooleanTrue).toOpaque())
            }
            renderer.enqueue(sample)
        }
    }
}

final class StoryPictureView: UIView {
    override class var layerClass: AnyClass { AVSampleBufferDisplayLayer.self }

    var pictures: AVSampleBufferDisplayLayer {
        // The layer is of `layerClass`, so the cast holds.
        layer as? AVSampleBufferDisplayLayer ?? AVSampleBufferDisplayLayer()
    }
}
#endif
