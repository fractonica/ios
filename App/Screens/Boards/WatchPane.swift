import SwiftUI
import FractonicaClient
import FractonicaInstruments
import FractonicaKit

/// The live part of an instrument's page: a camera's picture or a
/// microphone's trace, how it stands, and what can be taken of it (WATCH-1,
/// docs/design/watch-w1.md). For any other instrument: the board's captures
/// of it, where the owner made some.
struct WatchPane: View {
    @Environment(AppModel.self) private var model
    let target: WatchTarget
    let board: Board
    let scribe: Scribe

    var body: some View {
        let watch = model.watch, captures = watch.captures(of: target)
        VStack(alignment: .leading, spacing: scribe.length(6)) {
            if let medium = target.medium {
                let words = WatchWords.read(watch.state, of: medium, board: board)
                switch medium {
                case .picture: picture(isLive: words.isLive)
                case .sound:
                    SoundTraceView(frame: watch.frame, isLive: words.isLive, palette: scribe.palette)
                        .frame(height: scribe.length(74))
                }
                WatchStanding(target: target, board: board, words: words, scribe: scribe)
                if medium == .sound, watch.isListening, model.live.live.contains(.mic) {
                    note("This device's own microphone is live: it hears what is played here.")
                }
                WatchControls(target: target, board: board, words: words, scribe: scribe)
            }
            if !captures.isEmpty { self.captures(captures) }
            WatchOutcome(target: target, scribe: scribe)
        }
        .padding(.bottom, scribe.length(target.medium == nil && captures.isEmpty && watch.outcomes[target] == nil ? 0 : 12))
    }

    private func picture(isLive: Bool) -> some View {
        Button { model.watch.isFull = true } label: {
            WatchedPicture(frame: model.watch.frame, isLive: isLive, usual: board.watchedOn.usualShape, palette: scribe.palette)
                .frame(maxHeight: scribe.length(380))
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Picture of \(target.instrument)")
        .accessibilityValue(isLive ? "Live" : "Still")
        .accessibilityHint("Fills the screen")
        .accessibilityIdentifier("watch.picture")
    }

    /// The captures the owner made for the board and gave names.
    private func captures(_ captures: [NamedCapture]) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            scribe.engraved("Its captures", 6.5, scribe.palette.etch3)
            FlowLayout(spacing: scribe.length(8)) {
                ForEach(captures) { capture in
                    EngravedButton(title: capture.name, scribe: scribe, identifier: "capture.\(capture.name)") { model.watch.run(capture) }
                        .disabled(capture.problem != nil || !model.fleet.canReach(board) || model.watch.isRunning(capture, of: target))
                        .accessibilityHint(capture.problem ?? "Takes a \(Taking.word(capture.take).lowercased())")
                }
            }
            ForEach(captures.filter { $0.problem != nil }) { capture in note("\(capture.name): \(capture.problem ?? "")") }
        }
        .padding(.top, scribe.length(6))
    }

    private func note(_ words: String) -> some View {
        scribe.letter(words, 10.5, scribe.palette.ash).fixedSize(horizontal: false, vertical: true)
    }
}

/// How the stream stands: one word, since when, and a sentence where the
/// word does not say enough.
struct WatchStanding: View {
    @Environment(AppModel.self) private var model
    let target: WatchTarget
    let board: Board
    let words: WatchWords
    let scribe: Scribe

    var body: some View {
        let palette = scribe.palette, since = since
        let less = words.isLive ? WatchLess.words(board.values[target.instrument]?["less"]?.string, on: board.watchedOn) : nil
        VStack(alignment: .leading, spacing: scribe.length(3)) {
            HStack(alignment: .center, spacing: scribe.length(8)) {
                PresenceBead(isHere: words.isLive, scribe: scribe)
                scribe.engraved(words.word, 7.5, words.isLive ? palette.lumen : palette.ash)
                if let since {
                    scribe.value(since.span, 10, digits: palette.ash, letters: palette.etch3)
                    if let earth = since.earth { scribe.earth(earth, 8.5) }
                }
                Spacer(minLength: 0)
            }
            .lineLimit(1)
            if let line = words.line ?? less {
                scribe.letter(line, 10.5, palette.ash).fixedSize(horizontal: false, vertical: true)
            }
        }
        .frame(minHeight: scribe.length(22))
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Stream")
        .accessibilityValue([words.word, since?.span, since?.earth, words.line ?? less].compactMap { $0 }.joined(separator: ", "))
        .accessibilityIdentifier("watch.state")
    }

    /// How long ago the last picture or sound came.
    private var since: (span: String, earth: String?)? {
        guard words.hasSince, let last = model.watch.state.last, last < model.now,
              let span = try? model.clock.span(from: last, to: model.now) else { return nil }
        return (
            span.text(maxParts: 1),
            model.mode == .earth ? Ink.earth(EarthText.when(last, from: model.now, zone: model.timeZone, seconds: false)) : nil)
    }
}

/// LISTEN, PHOTO, RECORD and STOP: under the page's picture, and over the one
/// that fills the screen.
struct WatchControls: View {
    @Environment(AppModel.self) private var model
    let target: WatchTarget
    let board: Board
    let words: WatchWords
    let scribe: Scribe
    var overPicture = false

    var body: some View {
        let watch = model.watch, recording = watch.recording(of: target), takes = target.medium == .sound ? "audio" : "video"
        let canTake = model.fleet.canReach(board)
        VStack(alignment: .leading, spacing: scribe.length(2)) {
            FlowLayout(spacing: scribe.length(8)) {
                if target.medium == .sound {
                    EngravedButton(
                        title: watch.isListening ? "Stop listening" : "Listen", scribe: scribe, lit: true, overPicture: overPicture, identifier: "watch.listen"
                    ) { watch.listen(!watch.isListening) }
                }
                if words.canStart, target.medium == .picture || watch.isListening {
                    EngravedButton(title: "Start", scribe: scribe, lit: true, overPicture: overPicture, identifier: "watch.start") { watch.startAgain() }
                }
                if target.medium == .picture {
                    // The hub takes one thing at a time of a camera: a photo would wait for the film's end.
                    EngravedButton(title: "Photo", scribe: scribe, overPicture: overPicture, identifier: "watch.photo") { watch.take("photo") }
                        .disabled(!canTake || recording != nil || watch.isTaking("photo", of: target))
                }
                if let recording {
                    EngravedButton(
                        title: watch.ending.contains(recording.id) ? "Being kept" : "Stop", scribe: scribe, lit: true, overPicture: overPicture,
                        identifier: "watch.stop"
                    ) { watch.finish(recording) }
                    .disabled(watch.ending.contains(recording.id))
                    .accessibilityHint("Ends the \(Taking.word(recording.medium).lowercased()) and keeps it")
                } else {
                    EngravedButton(title: "Record", scribe: scribe, overPicture: overPicture, identifier: "watch.record") { watch.take(takes) }
                        .disabled(!canTake || watch.isTaking(takes, of: target))
                }
            }
            if let recording { RecordingLine(taking: recording, isQueued: watch.queued.contains(recording.id), scribe: scribe) }
        }
    }
}

/// `● FILM 1λ 12ν`: what is recorded, and how long it runs. The length is the
/// core's in both modes, as in the story camera.
private struct RecordingLine: View {
    @Environment(AppModel.self) private var model
    let taking: Taking
    /// It waits for another that has the camera or the microphone.
    let isQueued: Bool
    let scribe: Scribe

    var body: some View {
        let palette = scribe.palette, word = taking.capture ?? Taking.word(taking.medium)
        HStack(alignment: .firstTextBaseline, spacing: scribe.length(8)) {
            Circle().fill(palette.now).frame(width: scribe.length(6), height: scribe.length(6))
            scribe.engraved(isQueued ? "\(word) waits for its turn" : word, 7.5, palette.bone)
            if !isQueued {
                TimelineView(.periodic(from: .now, by: 0.2)) { _ in
                    scribe.value(StoryFilming.ran(model.clock, from: RecordTime.instant(taking.began), to: .now), 10.5)
                }
            }
        }
        .lineLimit(1)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(isQueued ? "\(word) waits for its turn" : "\(word) runs")
        .accessibilityIdentifier("watch.recording")
    }
}

/// What came of the last thing taken: the way to its entry, or why there is none.
struct WatchOutcome: View {
    @Environment(AppModel.self) private var model
    let target: WatchTarget
    let scribe: Scribe
    var overPicture = false

    var body: some View {
        let palette = scribe.palette
        if let outcome = model.watch.outcomes[target] {
            if let entry = outcome.entry {
                Button { model.open(entry: entry) } label: {
                    scribe.engraved("\(outcome.word) · in journal  ›", 7.5, palette.lumen)
                        .frame(minHeight: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("\(outcome.word), in the journal")
                .accessibilityIdentifier("watch.entry")
            } else if let problem = outcome.problem {
                scribe.letter("\(outcome.word): \(problem)", 11, overPicture ? palette.bone : palette.ash)
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityIdentifier("watch.problem")
            }
        } else if model.watch.isTaking("photo", of: target) {
            scribe.engraved("Taking the photo", 7.5, overPicture ? palette.bone : palette.ash)
        }
    }
}

/// A camera's last picture: whole, and dimmed when it is not live.
struct WatchedPicture: View {
    let frame: WatchFrame
    let isLive: Bool
    /// Width over height, as long as no picture came.
    let usual: CGFloat
    let palette: Palette

    var body: some View {
        let shape = frame.image.map { CGFloat($0.width) / CGFloat(max($0.height, 1)) } ?? usual
        ZStack {
            palette.plate
            if let image = frame.image {
                Image(decorative: image, scale: 1)
                    .resizable()
                    .interpolation(.medium)
                    .opacity(isLive ? 1 : 0.35)
            }
        }
        .aspectRatio(shape, contentMode: .fit)
        .clipShape(RoundedRectangle(cornerRadius: 3))
        .overlay(RoundedRectangle(cornerRadius: 3).stroke(palette.etch2, lineWidth: frame.image == nil ? 1 : 0))
        .frame(maxWidth: .infinity)
    }
}

/// How loud it was over the last Flavon, the newest at the right: a stroke
/// about a hairline for each moment, none where nothing was heard.
struct SoundTraceView: View {
    let frame: WatchFrame
    let isLive: Bool
    let palette: Palette

    var body: some View {
        let grows = frame.heard, trace = frame.trace, color = isLive ? palette.lumen : palette.etch3
        Canvas { context, size in
            _ = grows
            let levels = trace.levels, most = trace.most, middle = size.height / 2
            context.fill(Path(CGRect(x: 0, y: middle - 0.5, width: size.width, height: 1)), with: .color(palette.etch2))
            // More moments than a line has room for: the loudest of each few.
            let room = max(1, Int(size.width / 2)), each = max(1, (most + room - 1) / room)
            var strokes = Path()
            let step = size.width / CGFloat(most) * CGFloat(each)
            // Counted from the beginning, so that a stroke stays the same as it moves on.
            for end in stride(from: levels.count, to: 0, by: -each) {
                guard let level = levels[max(0, end - each) ..< end].compactMap({ $0 }).max() else { continue }
                let x = size.width - CGFloat(levels.count - end) / CGFloat(most) * size.width - step / 2, half = max(CGFloat(level) * middle, 0.5)
                strokes.addRect(CGRect(x: x - 0.5, y: middle - half, width: 1, height: half * 2))
            }
            context.fill(strokes, with: .color(color))
        }
        .accessibilityHidden(true)
    }
}

extension Board {
    /// A board, or this app on somebody's phone or Mac.
    var watchedOn: WatchedOn { profile != FleetNodeProfile.app ? .board : kind == ThisDevice.mac ? .mac : .phone }
}

extension WatchWords {
    static func read(_ state: WatchState, of medium: WatchTarget.Medium, board: Board) -> WatchWords {
        // Before LISTEN nothing is asked of a microphone, and nothing is wrong.
        if medium == .sound, state.phase == .off { return WatchWords(word: "Not listening", hasSince: false) }
        return read(state, of: medium, on: board.watchedOn, isAway: !board.isHere)
    }
}
