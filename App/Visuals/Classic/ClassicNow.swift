import SwiftUI
import FractonicaKit

/// NOW as the lock screen: the reading where the clock was, the Earth as the
/// wallpaper it always was, what comes next as notices over it, and at the
/// foot a knob on a track. The track is the cycle the app is turned to and
/// the knob stands where the cycle stands; sliding it moves through time.
struct ClassicNow: View {
    @Environment(AppModel.self) private var model
    @Environment(\.designSpace) private var space
    @Environment(\.displayScale) private var displayScale
    @Environment(\.theme) private var theme

    var body: some View {
        let metrics = ClassicMetrics(space: space)
        let reading = NowReading.read(model.clock, at: model.instant, focus: model.focus)
        let earth = model.mode == .earth ? NowEarth.read(reading, at: model.instant, zone: model.timeZone) : nil
        VStack(spacing: 0) {
            head(reading, earth)
            ZStack(alignment: .top) {
                planet
                notices(reading, earth).padding(.top, 14)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .clipped()
            if let cycle = try? model.clock.cycle(model.focus, at: model.instant) { foot(cycle, reading) }
        }
        .padding(.bottom, metrics.bottom)
        .background(ClassicPaint.black)
    }

    private func head(_ reading: NowReading, _ earth: NowEarth?) -> some View {
        VStack(spacing: 3) {
            if let live = reading.live {
                Text(live.terms.dropFirst().prefix(2).joined(separator: " "))
                    .font(ClassicPaint.light(62))
                    .minimumScaleFactor(0.6)
                    .accessibilityLabel("Now")
                    .accessibilityValue(live.date.text(.full))
                    .accessibilityIdentifier("now.reading")
                Text((live.majors.compactMap { try? model.clock.cycle($0.level, at: model.instant).shortName } + live.terms.prefix(1)).joined(separator: "  "))
                    .font(ClassicPaint.font(18))
                Text([reading.pentad?.name, live.helionName].compactMap { $0 }.joined(separator: ", ")).font(ClassicPaint.bold(16))
                if let earth { Text(Ink.earth(earth.dateLine)).font(ClassicPaint.font(14)) }
            } else {
                Text(reading.outOfCatalogue).font(ClassicPaint.bold(16)).padding(.vertical, 30)
            }
        }
        .pressedIntoBar()
        .lineLimit(1)
        .frame(maxWidth: .infinity)
        .padding(.horizontal, 12)
        .padding(.bottom, 10)
        .padding(.top, space.safeArea.top + 6)
        .overlay(alignment: .bottomTrailing) { ClassicModeButton().padding(.trailing, 8).padding(.bottom, 2) }
        .background(ClassicPaint.tabs)
        .overlay(alignment: .bottom) { ClassicPaint.gloss.frame(height: 1) }
    }

    /// The Earth from the Moon, as large as the wallpaper it was; a touch
    /// turns it to its halves.
    private var planet: some View {
        GeometryReader { box in
            let radius = min(box.size.width * 0.47, box.size.height * 0.47)
            let side = radius * GlobeRenderer.box
            Button { model.showNextCentreEarth() } label: {
                Group {
                    if let image = GlobeRenderer.image(model.clock, at: model.instant, picture: model.centreEarth, radius: radius,
                                                       pixelsPerPoint: displayScale, theme: theme, ahead: !model.isTimeFrozen) {
                        Image(decorative: image, scale: 1).resizable()
                    } else {
                        Color.clear
                    }
                }
                .frame(width: side, height: side)
                .contentShape(Circle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Earth from the Moon")
            .accessibilityValue(model.centreEarth.spoken)
            .position(x: box.size.width / 2, y: box.size.height / 2)
        }
    }

    /// The next thresholds of the level and of the one under it.
    private func notices(_ reading: NowReading, _ earth: NowEarth?) -> some View {
        VStack(spacing: 0) {
            ForEach(Array((reading.live?.countdowns ?? []).enumerated()), id: \.offset) { index, next in
                HStack(spacing: 10) {
                    Text(next.level.name).font(ClassicPaint.bold(18)).frame(width: 28)
                    VStack(alignment: .leading, spacing: 1) {
                        Text("\(next.threshold.quarter.name) of \(next.level.title)").font(ClassicPaint.bold(15))
                        Text("in \(next.span)").font(ClassicPaint.font(14))
                    }
                    Spacer()
                    if let earth, earth.countdownTimes.indices.contains(index) {
                        Text(Ink.earth(earth.countdownTimes[index])).font(ClassicPaint.font(13))
                    }
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .overlay(alignment: .bottom) { ClassicPaint.gloss.frame(height: 1) }
                .accessibilityElement(children: .combine)
            }
        }
        .foregroundStyle(ClassicPaint.white)
        .background(ClassicPaint.black.opacity(0.62))
        .clipShape(RoundedRectangle(cornerRadius: 9))
        .overlay(RoundedRectangle(cornerRadius: 9).stroke(ClassicPaint.gloss, lineWidth: 1))
        .frame(maxWidth: 420)
        .padding(.horizontal, 14)
    }

    private func foot(_ cycle: Cycle, _ reading: NowReading) -> some View {
        VStack(spacing: 8) {
            ClassicLevelStepper(level: model.focus) { model.stepFocus(by: $0) }
            ClassicSlide(cycle: cycle, words: reading.live?.countdowns.first.map { "\($0.span) to \($0.threshold.quarter.name)" } ?? "")
            Button { model.returnToNow() } label: {
                Text(model.isAtNow ? cycle.placeText : "Return to now  \(offset)")
                    .font(ClassicPaint.bold(14))
                    .foregroundStyle(model.isAtNow ? ClassicPaint.tab : ClassicPaint.tabLit)
                    .frame(maxWidth: .infinity, minHeight: 28)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .disabled(model.isAtNow)
            .accessibilityIdentifier("return.now")
        }
        .padding(.horizontal, 20)
        .padding(.top, 8)
        .frame(maxWidth: ClassicMetrics.column)
        .frame(maxWidth: .infinity)
        .background(ClassicPaint.tabs)
    }

    private var offset: String { model.cursor.flatMap { try? model.clock.span(from: model.now, to: $0) }?.signedText() ?? "" }
}

/// The track and its knob.
private struct ClassicSlide: View {
    @Environment(AppModel.self) private var model
    let cycle: Cycle
    let words: String
    /// The cycle and the place in it the finger took hold at: the track
    /// stays that cycle's while it is held.
    @State private var held: (start: Instant, phase: Double)?

    private static let knob: CGFloat = 68, height: CGFloat = 50

    var body: some View {
        GeometryReader { box in
            let run = max(box.size.width - ClassicSlide.knob - 6, 1)
            ZStack(alignment: .leading) {
                RoundedRectangle(cornerRadius: 11).fill(ClassicPaint.black)
                    .overlay(RoundedRectangle(cornerRadius: 11).stroke(ClassicPaint.gloss, lineWidth: 1))
                Text(words)
                    .font(ClassicPaint.font(20))
                    .foregroundStyle(ClassicPaint.tab)
                    .lineLimit(1)
                    .minimumScaleFactor(0.6)
                    // On the side of the track the knob leaves free.
                    .padding(cycle.isInSecondHalf ? .trailing : .leading, ClassicSlide.knob + 12)
                    .padding(.horizontal, 10)
                    .frame(maxWidth: .infinity, alignment: cycle.isInSecondHalf ? .leading : .trailing)
                RoundedRectangle(cornerRadius: 9).fill(ClassicPaint.drum)
                    .overlay(Image(systemName: "arrow.right").font(ClassicPaint.bold(24)).foregroundStyle(ClassicPaint.quiet))
                    .frame(width: ClassicSlide.knob, height: ClassicSlide.height - 6)
                    .offset(x: 3 + run * cycle.phase.value)
            }
            .contentShape(Rectangle())
            .gesture(DragGesture(minimumDistance: 3).onChanged { drag in
                let from = held ?? (cycle.start, cycle.phase.value)
                held = from
                // Short of the very end, which is the next cycle's start.
                let phase = min(max(from.phase + drag.translation.width / run, 0), 0.9999)
                model.scrub(to: WaveTrack.instant(in: model.clock, level: cycle.level, from: from.start, movedBy: phase))
            }.onEnded { _ in held = nil })
        }
        .frame(height: ClassicSlide.height)
        .accessibilityElement()
        .accessibilityLabel("\(cycle.level.title), slide through it")
        .accessibilityValue(words)
        .accessibilityIdentifier("now.slide")
        .accessibilityAdjustableAction { model.stepThreshold(by: $0 == .increment ? 1 : -1) }
    }
}
