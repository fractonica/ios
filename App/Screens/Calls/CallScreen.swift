import SwiftUI
import FractonicaInstruments
import FractonicaKit

/// A node that calls (docs/design/calls.md).
///
/// While it rings: the caller's picture (the emoji drawn for it), which node
/// it is and how far off, and three answers: slide to answer, Mute, Decline.
/// Answered, the cameras' picture as the story will have it, and one
/// button that hangs up. Nothing is asked after that: the story and the
/// entry are written, and the journal shows them.
///
/// In standby (docs/design/standby.md) nothing rings: the Blinks to the film
/// are counted over the darkened picture, which lights up as it begins. That
/// is all a Mac shows of it.
struct CallScreen: View {
    @Environment(AppModel.self) private var model
    @Environment(\.theme) private var theme
    let call: CallSession
    /// The cameras seen.
    @State private var cameras: StoryCameras?
    #if os(iOS)
    @State private var dimmer = Dimmer()
    #endif

    var body: some View {
        let scribe = Scribe(sheet: theme)
        ZStack {
            theme.palette.void.ignoresSafeArea()
            switch call.phase {
            case .ringing: ringing(scribe)
            case .counting: counting(scribe)
            // One view for both: the last picture stays under the writing.
            case .filming, .writing:
                if call.isMuted { dark(scribe) } else { filming(scribe) }
            case .ended(let outcome): over(outcome, scribe)
            case .failed: failed(scribe)
            }
            Color.clear
                .frame(width: 1, height: 1)
                .accessibilityElement()
                .accessibilityLabel("Call")
                .accessibilityValue(spoken)
                .accessibilityIdentifier("call.state")
        }
        .onAppear { Awake.shared.set(.call, true) }
        .onDisappear { Awake.shared.set(.call, false) }
        #if os(iOS)
        .statusBarHidden(true)
        .persistentSystemOverlays(.hidden)
        .onDisappear { dimmer.set(dark: false) }
        .onChange(of: isDark, initial: true) { _, dark in dimmer.set(dark: dark) }
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.willResignActiveNotification)) { _ in dimmer.set(dark: false) }
        // The phone taps once at the node itself; not in standby, where it
        // stands on something and the film would shake.
        .task(id: call.phase == .filming) {
            guard call.phase == .filming, !call.isStandby else { return }
            let left = Double(call.node.instant.microseconds - model.callNow.microseconds) / 1_000_000
            guard left > 0 else { return }
            try? await Task.sleep(for: .seconds(left), tolerance: .milliseconds(10))
            if !Task.isCancelled { UINotificationFeedbackGenerator().notificationOccurred(.success) }
        }
        #endif
    }

    /// A muted call stays dark until its entry is written.
    private var isDark: Bool { call.isMuted && (call.phase == .filming || call.phase == .writing) }

    private var spoken: String {
        switch call.phase {
        case .ringing: return "Ringing"
        case .counting: return "Counting"
        case .filming: return call.isMuted ? "Muted" : call.isFilming ? "Filming" : "Answered"
        case .writing: return "Writing"
        case .ended(let outcome): return outcome.title
        case .failed: return "Failed"
        }
    }

    // MARK: Ringing

    private func ringing(_ scribe: Scribe) -> some View {
        VStack(spacing: 0) {
            Spacer(minLength: 20)
            who(scribe)
            Spacer(minLength: 20)
            HStack(spacing: 72) {
                RoundButton(word: "Decline", mark: .cross, color: theme.palette.now, scribe: scribe, identifier: "call.decline") { call.decline() }
                RoundButton(word: "Mute", mark: .dark, color: theme.palette.ash, scribe: scribe, identifier: "call.mute") { call.mute() }
            }
            .padding(.bottom, 34)
            AnswerSlide(scribe: scribe) { call.answer() }
                .frame(maxWidth: 340)
                .padding(.horizontal, 28)
                .padding(.bottom, 28)
        }
        .frame(maxWidth: .infinity)
    }

    /// The caller: its picture, its name, and when it is.
    private func who(_ scribe: Scribe) -> some View {
        let palette = theme.palette, node = call.node
        return VStack(spacing: 12) {
            ZStack {
                Circle().fill(palette.plate)
                Circle().stroke(palette.lumenDim, lineWidth: 1)
                Circle().stroke(palette.etch2, lineWidth: 1).padding(-9)
                scribe.letter(call.emoji, 64, palette.bone)
            }
            .frame(width: 132, height: 132)
            .padding(.bottom, 18)
            .accessibilityElement(children: .ignore)
            .accessibilityLabel("Emoji")
            .accessibilityValue(call.emoji)
            .accessibilityIdentifier("call.emoji")
            VStack(spacing: 10) {
                scribe.engraved(node.isTest ? "Fractonica" : node.rank.rarity, 8, palette.etch3)
                scribe.value(node.title, 27)
                    .lineLimit(1)
                    .minimumScaleFactor(0.6)
                scribe.engraved(node.whatOfRank, 10, palette.lumen)
                scribe.value(node.stamp, 12, digits: palette.ash, letters: palette.etch3)
            }
            .accessibilityElement(children: .ignore)
            .accessibilityLabel("Node")
            .accessibilityValue("\(node.title), \(node.whatOfRank), \(node.stamp)")
            .accessibilityIdentifier("call.node")
            distance(scribe, 15)
        }
        .padding(.horizontal, 24)
    }

    /// How far the node is, in the core's words, before and after it.
    private func distance(_ scribe: Scribe, _ size: CGFloat) -> some View {
        TimelineView(.periodic(from: .now, by: 0.1)) { _ in
            scribe.value(CallReading.distance(model.clock, to: call.node.instant, from: model.callNow), size)
        }
        .accessibilityIdentifier("call.distance")
    }

    // MARK: Standby

    /// The Blinks to the film, one mark for each round the number, and the
    /// event they lead to.
    private func counting(_ scribe: Scribe) -> some View {
        let palette = theme.palette, node = call.node, all = Int(FractonicaKit.Unit.flavon.blinks)
        return ZStack {
            StoryFinder(
                stage: call.cameras.stage, isSeen: call.picture == .ready, isResting: true, hasBand: true, moment: { model.callNow })
            VStack(spacing: 22) {
                TimelineView(.periodic(from: .now, by: 0.05)) { _ in
                    let left = call.shot.map { StandbyShots.blinks(model.clock, to: $0.films, from: model.callNow) } ?? 0
                    ZStack {
                        CountRing(count: all, left: left)
                        VStack(spacing: 2) {
                            scribe.value("\(left)", 76, weight: theme.type.readingWeight)
                            scribe.engraved(FractonicaKit.Unit.blink.name(plural: left != 1), 8, palette.ash)
                        }
                    }
                    .frame(width: 232, height: 232)
                    .accessibilityElement(children: .ignore)
                    .accessibilityLabel("Blinks to the film")
                    .accessibilityValue("\(left)")
                    .accessibilityIdentifier("call.count")
                }
                VStack(spacing: 9) {
                    scribe.value(node.title, 24)
                        .lineLimit(1)
                        .minimumScaleFactor(0.6)
                    scribe.engraved(node.kind.way, 10, palette.lumen)
                }
                .accessibilityElement(children: .ignore)
                .accessibilityLabel("Event")
                .accessibilityValue("\(node.title), \(node.kind.way)")
                .accessibilityIdentifier("call.node")
            }
            .padding(.horizontal, 24)
            EngravedButton(title: "Not this one", scribe: scribe, overPicture: true, identifier: "call.pass") { call.letPass() }
                .padding(.bottom, 40)
                .frame(maxHeight: .infinity, alignment: .bottom)
        }
    }

    // MARK: Answered

    /// The picture as the story camera shows it, with what is said and done
    /// over it. A press keeps a photo of the camera it was on.
    private func filming(_ scribe: Scribe) -> some View {
        let hasPicture = call.picture == .ready, isResting = call.phase == .writing
        return ZStack {
            StoryFinder(
                stage: call.cameras.stage, isSeen: hasPicture, isResting: isResting,
                hasBand: hasPicture || isResting, moment: { model.callNow }, press: { keepPhoto(upper: $0) })
            if hasPicture, !isResting {
                Color.clear.speaksForPicture()
                    .accessibilityLabel("Keep a photo")
                    .accessibilityAction { keepPhoto(upper: false) }
                    .accessibilityIdentifier("call.picture")
            }
            words(scribe)
                .frame(maxWidth: 360)
            foot(scribe)
                .frame(maxHeight: .infinity, alignment: .bottom)
        }
    }

    private func words(_ scribe: Scribe) -> some View {
        let palette = theme.palette
        return VStack(spacing: 14) {
            if let said = CallReading.said(call) {
                scribe.letter(said, 13, palette.bone)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityIdentifier("call.words")
            }
            if call.phase == .writing {
                GeometryReader { line in
                    ZStack(alignment: .leading) {
                        Rectangle().fill(palette.etch2)
                        Rectangle().fill(palette.lumen).frame(width: line.size.width * call.written)
                    }
                }
                .frame(width: 160, height: 2)
                .accessibilityHidden(true)
                HoldButton(title: "Hold to discard", scribe: scribe, identifier: "call.discard") { call.discard() }
            }
        }
        .padding(28)
    }

    private func foot(_ scribe: Scribe) -> some View {
        let palette = theme.palette, films = call.phase == .filming
        // Standby films with the front camera alone.
        let offers = call.picture == .ready && !call.isStandby ? call.cameras.offers : []
        let seen = seen(offers)
        return VStack(spacing: 8) {
            if offers.count > 1 {
                HStack(spacing: 10) {
                    ForEach(offers, id: \.self) { choice in
                        EngravedButton(title: choice.word, scribe: scribe, lit: choice == seen, overPicture: true, identifier: "call.\(choice.rawValue)") {
                            cameras = choice
                            model.storyCameras = choice
                            call.turn(to: choice)
                        }
                        .accessibilityAddTraits(choice == seen ? .isSelected : [])
                    }
                }
                .disabled(!films)
                .opacity(films ? 1 : 0.25)
            }
            HangUp(color: palette.now, ring: palette.bone, full: { call.balance(at: model.callNow) }) { call.hangUp() }
                .disabled(!films)
                .opacity(films ? 1 : 0.25)
            HStack(spacing: 10) {
                if films || !call.photos.isEmpty {
                    scribe.engraved(CallReading.kept(call.photos.count), 7.5, palette.ash)
                        .accessibilityIdentifier("call.photos")
                }
                if films { distance(scribe, 11) }
            }
            .frame(height: 16)
        }
        .padding(.bottom, 10)
    }

    private func seen(_ offers: [StoryCameras]) -> StoryCameras {
        let wanted = cameras ?? model.storyCameras
        return offers.contains(wanted) ? wanted : offers.first ?? .back
    }

    private func keepPhoto(upper: Bool) {
        let side: StorySide
        switch call.isStandby ? .front : seen(call.cameras.offers) {
        case .back: side = .back
        case .front: side = .front
        case .both: side = upper ? .front : .back
        }
        Task { await call.takePhoto(side) }
    }

    // MARK: Muted, over, failed

    /// Muted: it films with the screen dark. A press in the lower half's
    /// middle still hangs up.
    private func dark(_ scribe: Scribe) -> some View {
        let palette = theme.palette, films = call.phase == .filming
        return VStack(spacing: 16) {
            Spacer()
            scribe.engraved("Muted", 8, palette.etch3)
            if films {
                HangUp(color: palette.etch2, ring: palette.etch1) { call.hangUp() }
            } else {
                HoldButton(title: "Hold to discard", scribe: scribe, identifier: "call.discard") { call.discard() }
                    .frame(height: 68)
            }
        }
        .padding(.bottom, 40)
    }

    private func over(_ outcome: CallOutcome, _ scribe: Scribe) -> some View {
        VStack(spacing: 0) {
            Spacer(minLength: 20)
            who(scribe)
            scribe.engraved(outcome == .standby ? model.deviceName : outcome.title, 12, theme.palette.ash)
                .padding(.top, 34)
            Spacer(minLength: 20)
        }
        .frame(maxWidth: .infinity)
    }

    private func failed(_ scribe: Scribe) -> some View {
        VStack(spacing: 18) {
            Spacer()
            scribe.letter(model.journal.problem ?? "The entry could not be kept.", 14, theme.palette.bone)
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityIdentifier("call.words")
            HStack(spacing: 12) {
                EngravedButton(title: "Again", scribe: scribe, lit: true, identifier: "call.again") { call.again() }
                EngravedButton(title: "Drop it", scribe: scribe, identifier: "call.drop") { call.giveUp() }
            }
            Spacer()
        }
        .padding(28)
    }
}

/// What a round button shows: a cross, or a disc half in the dark (a muted
/// call goes on with the screen dark).
private enum CallMark {
    case cross, dark

    func path(in rect: CGRect) -> Path {
        var path = Path()
        switch self {
        case .cross:
            path.move(to: CGPoint(x: rect.minX, y: rect.minY))
            path.addLine(to: CGPoint(x: rect.maxX, y: rect.maxY))
            path.move(to: CGPoint(x: rect.maxX, y: rect.minY))
            path.addLine(to: CGPoint(x: rect.minX, y: rect.maxY))
        case .dark:
            path.addEllipse(in: rect)
        }
        return path
    }
}

/// A round button with its word under it.
private struct RoundButton: View {
    let word: String
    let mark: CallMark
    let color: Color
    let scribe: Scribe
    let identifier: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            VStack(spacing: 10) {
                ZStack {
                    Circle().fill(scribe.palette.plate)
                    Circle().stroke(color, lineWidth: 1.5)
                    Canvas { context, size in
                        let side = mark == .cross ? 17.0 : 22.0
                        let rect = CGRect(x: (size.width - side) / 2, y: (size.height - side) / 2, width: side, height: side)
                        context.stroke(mark.path(in: rect), with: .color(color), style: StrokeStyle(lineWidth: 1.5, lineCap: .round))
                        if mark == .dark {
                            var half = Path()
                            half.addArc(
                                center: CGPoint(x: rect.midX, y: rect.midY), radius: side / 2, startAngle: .degrees(-90), endAngle: .degrees(90),
                                clockwise: false)
                            context.fill(half, with: .color(color))
                        }
                    }
                }
                .frame(width: 62, height: 62)
                scribe.engraved(word, 8, scribe.palette.ash)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(word)
        .accessibilityIdentifier(identifier)
    }
}

/// The button that ends the call: the square that ends a story's filming.
/// The ring round it is half full at the node and full once as much is
/// filmed after it as before: the node is then in the story's middle.
/// Nothing ends by itself there.
private struct HangUp: View {
    let color: Color
    let ring: Color
    /// How full the ring is, 0 ... 1; `nil`: it says nothing.
    var full: (@MainActor () -> Double?)?
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            ZStack {
                Circle().stroke(ring, lineWidth: 3)
                if let full {
                    TimelineView(.periodic(from: .now, by: 0.1)) { _ in
                        Circle()
                            .trim(from: 0, to: full() ?? 0)
                            .stroke(color, style: StrokeStyle(lineWidth: 3, lineCap: .butt))
                            .rotationEffect(.degrees(-90))
                    }
                }
                RoundedRectangle(cornerRadius: 5).fill(color).frame(width: 26, height: 26)
            }
            .frame(width: 68, height: 68)
            .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Hang up")
        .accessibilityIdentifier("call.hangup")
    }
}

/// A mark for each Blink of the countdown, the first at the top and the
/// others clockwise: those to come are lit, those gone engraved.
private struct CountRing: View {
    @Environment(\.theme) private var theme
    let count: Int
    let left: Int

    var body: some View {
        let palette = theme.palette
        Canvas { context, size in
            let center = CGPoint(x: size.width / 2, y: size.height / 2), radius = min(size.width, size.height) / 2 - 2
            var gone = Path(), lit = Path()
            for mark in 0 ..< count {
                let angle = -CGFloat.pi / 2 + 2 * .pi * (CGFloat(mark) + 0.5) / CGFloat(count)
                let line = Path { path in
                    path.move(to: center.polar(radius - 11, angle))
                    path.addLine(to: center.polar(radius, angle))
                }
                if mark < count - left { gone.addPath(line) } else { lit.addPath(line) }
            }
            let style = StrokeStyle(lineWidth: 2, lineCap: .round)
            context.stroke(gone, with: .color(palette.etch3), style: style)
            context.stroke(lit, with: .color(palette.lumen), style: style)
        }
        .accessibilityHidden(true)
    }
}

/// Slide to answer: a call in a pocket is not answered by a touch.
private struct AnswerSlide: View {
    let scribe: Scribe
    let answer: () -> Void
    @State private var travel: CGFloat = 0
    /// How far along it answers.
    private static let part: CGFloat = 0.75
    private static let height: CGFloat = 68

    var body: some View {
        let palette = scribe.palette, knob = AnswerSlide.height - 12
        GeometryReader { box in
            let way = max(box.size.width - knob - 12, 1)
            ZStack(alignment: .leading) {
                Capsule().fill(palette.plate)
                Capsule().stroke(palette.etch3, lineWidth: 1)
                scribe.engraved("Slide to answer", 9, palette.ash)
                    .frame(maxWidth: .infinity)
                    .padding(.leading, knob)
                    .opacity(1 - min(travel / way * 1.6, 1))
                ZStack {
                    Circle().fill(palette.lumenDim)
                    Circle().stroke(palette.lumen, lineWidth: 1.5)
                    scribe.letter("›", 26, palette.bone)
                }
                .frame(width: knob, height: knob)
                .offset(x: 6 + travel)
            }
            .contentShape(Capsule())
            .gesture(
                DragGesture(minimumDistance: 2)
                    .onChanged { travel = min(max($0.translation.width, 0), way) }
                    .onEnded { drag in
                        if drag.translation.width >= way * AnswerSlide.part {
                            answer()
                        } else {
                            withAnimation(.easeOut(duration: 0.2)) { travel = 0 }
                        }
                    })
        }
        .frame(height: AnswerSlide.height)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Slide to answer")
        .accessibilityAddTraits(.isButton)
        .accessibilityAction { answer() }
        .accessibilityIdentifier("call.answer")
    }
}

#if os(iOS)
/// The screen's light while a muted call films: as dark as it goes, and as
/// it was afterwards.
@MainActor
private final class Dimmer {
    /// The screen that was dimmed, and its light before.
    private var dimmed: (screen: UIScreen, light: CGFloat)?

    func set(dark: Bool) {
        if dark, dimmed == nil, let screen = CallWindow.shared.screen {
            dimmed = (screen, screen.brightness)
            screen.brightness = 0
        } else if !dark, let dimmed {
            dimmed.screen.brightness = dimmed.light
            self.dimmed = nil
        }
    }
}
#endif
