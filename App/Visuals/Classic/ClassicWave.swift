import SwiftUI
import FractonicaKit

/// WAVE as two things those phones had: the stocks' chart, which is dragged
/// through time, and under it the wheel a date was set with, a drum for each
/// of the stamp's nine terms.
struct ClassicWave: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        let reading = WaveReading.read(model.clock, at: model.instant, focus: model.focus, reach: 2, depth: 0)
        let earth = model.mode == .earth ? WaveEarth.read(reading, clock: model.clock, at: model.instant, zone: model.timeZone) : nil
        ClassicPage(title: "Wave", back: ("Clock", { model.screen = .clock })) {
            VStack(spacing: 0) {
                ClassicTable {
                    VStack(spacing: 8) {
                        ClassicLevelStepper(level: model.focus) { model.stepFocus(by: $0) }.padding(.horizontal, 4)
                        ClassicChart(reading: reading).frame(height: 170)
                    }
                    .padding(8)
                    .background(RoundedRectangle(cornerRadius: 10).fill(ClassicPaint.chart))
                    .padding(.horizontal, 10)
                    if let earth { Text(Ink.earth(earth.dateLine)).font(ClassicPaint.bold(15)).foregroundStyle(ClassicPaint.earth).frame(maxWidth: .infinity) }
                    ClassicGroup(heading: "Next") {
                        ForEach(Array((reading.live?.upcoming ?? []).enumerated()), id: \.offset) { index, next in
                            ClassicCell(
                                title: "\(next.level?.title ?? "Sun")", detail: next.threshold.quarter.name, value: next.span,
                                earth: earth.flatMap { $0.upcoming.indices.contains(index) ? $0.upcoming[index] : nil }, leads: true
                            ) { if let instant = next.threshold.instant { model.scrub(to: instant) } }
                        }
                    }
                }
                ClassicWheel()
            }
        }
    }
}

/// The wave of the level the app is turned to, the moment at its middle.
private struct ClassicChart: View {
    @Environment(AppModel.self) private var model
    let reading: WaveReading
    @State private var held: Instant?

    var body: some View {
        GeometryReader { box in
            let width = box.size.width / 1.6
            Canvas { context, size in draw(&context, size, width) }
                .contentShape(Rectangle())
                .gesture(DragGesture(minimumDistance: 3).onChanged { drag in
                    let from = held ?? model.instant
                    held = from
                    model.scrub(alongWaveOf: model.focus, from: from, cycles: -drag.translation.width / width)
                }.onEnded { drag in
                    held = nil
                    model.glide(alongWaveOf: model.focus, velocity: drag.velocity.width, cycleWidth: width)
                })
        }
        .accessibilityElement()
        .accessibilityLabel(reading.title)
        .accessibilityValue(reading.live.map { "\($0.date.text(.full)), \($0.next.quarter.name) in \($0.nextSpan)" } ?? reading.outOfCatalogue)
        .accessibilityIdentifier("wave.chart")
        .accessibilityAdjustableAction { model.stepThreshold(by: $0 == .increment ? 1 : -1) }
    }

    private func draw(_ context: inout GraphicsContext, _ size: CGSize, _ width: CGFloat) {
        let middle = size.width / 2, axis = size.height * 0.48, height = size.height * 0.36
        for row in [axis - height, axis, axis + height] {
            context.fill(Path(CGRect(x: 0, y: row, width: size.width, height: 1)), with: .color(ClassicPaint.chartGrid))
        }
        guard let live = reading.live else { return }
        let phase = live.cycle.phase.value
        for lap in live.laps {
            let x = middle + (CGFloat(lap.offset) - phase) * width
            context.fill(Path(CGRect(x: x, y: 0, width: 1, height: size.height - 16)), with: .color(ClassicPaint.chartGrid))
            context.draw(Text(lap.name).font(ClassicPaint.font(12)).foregroundStyle(ClassicPaint.white), at: CGPoint(x: x + 3, y: size.height), anchor: .bottomLeading)
        }
        // Only where the catalogue has cycles.
        let first = middle + (CGFloat(live.laps.first?.offset ?? 0) - phase) * width
        let last = middle + (CGFloat(live.laps.last?.offset ?? 0) + 1 - phase) * width
        var line = Path()
        for x in stride(from: max(first, 0), through: min(last, size.width), by: 2) {
            let at = CGPoint(x: x, y: axis - height * sin(2 * .pi * (phase + (x - middle) / width)))
            if line.isEmpty { line.move(to: at) } else { line.addLine(to: at) }
        }
        var filled = line
        if let end = line.currentPoint {
            filled.addLine(to: CGPoint(x: end.x, y: axis + height))
            filled.addLine(to: CGPoint(x: max(first, 0), y: axis + height))
            filled.closeSubpath()
        }
        context.fill(filled, with: .color(ClassicPaint.chartFill))
        context.stroke(line, with: .color(ClassicPaint.chartLine), lineWidth: 2)
        context.fill(Path(CGRect(x: middle - 0.75, y: 0, width: 1.5, height: size.height - 16)), with: .color(ClassicPaint.chartNow))
        let here = CGPoint(x: middle, y: axis - height * sin(2 * .pi * phase))
        context.fill(Path(ellipseIn: CGRect(x: here.x - 5, y: here.y - 5, width: 10, height: 10)), with: .color(ClassicPaint.chartNow))
        context.draw(Text("\(live.next.quarter.name) \(live.nextSpan)").font(ClassicPaint.bold(13)).foregroundStyle(ClassicPaint.chartNow),
                     at: CGPoint(x: size.width - 4, y: 2), anchor: .topTrailing)
    }
}

/// Nine drums in a case, the moment under the pane.
struct ClassicWheel: View {
    @Environment(AppModel.self) private var model
    static let row: CGFloat = 36
    static let rows = 5

    var body: some View {
        HStack(spacing: 1) {
            ForEach(FractonicaKit.Unit.allCases, id: \.self) { ClassicDrum(unit: $0) }
        }
        .padding(.horizontal, 6)
        .frame(height: ClassicWheel.row * CGFloat(ClassicWheel.rows))
        .overlay {
            Rectangle().fill(ClassicPaint.pane)
                .overlay(Rectangle().stroke(ClassicPaint.paneEdge, lineWidth: 1))
                .frame(height: ClassicWheel.row + 6)
                .allowsHitTesting(false)
        }
        .padding(.vertical, 8)
        .frame(maxWidth: ClassicMetrics.column)
        .frame(maxWidth: .infinity)
        .background(ClassicPaint.wheelCase)
    }
}

/// One term of the stamp: pulled down for the value before, up for the one after.
private struct ClassicDrum: View {
    @Environment(AppModel.self) private var model
    let unit: FractonicaKit.Unit
    /// Whole rows already turned in this pull, and what is left of a row.
    @State private var turned = 0
    @State private var rest: CGFloat = 0

    var body: some View {
        let reach = ClassicWheel.rows / 2 + 1
        let texts = (-reach ... reach).map { offset in
            (offset: offset, text: WaveStepping.instant(model.clock, from: model.instant, field: .unit(unit), by: offset, zone: nil)
                .flatMap { try? model.clock.date(at: $0) }?.term(unit) ?? "")
        }
        ZStack {
            ClassicPaint.drum
            ForEach(texts, id: \.offset) { row in
                Text(row.text)
                    .font(ClassicPaint.bold(16))
                    .foregroundStyle(ClassicPaint.drumText.opacity(row.offset == 0 ? 1 : 0.6))
                    .lineLimit(1)
                    .minimumScaleFactor(0.6)
                    .padding(.horizontal, 2)
                    .offset(y: CGFloat(row.offset) * ClassicWheel.row + rest)
            }
        }
        .frame(maxWidth: .infinity)
        .frame(height: ClassicWheel.row * CGFloat(ClassicWheel.rows))
        .clipped()
        .contentShape(Rectangle())
        .gesture(DragGesture(minimumDistance: 2).onChanged { drag in
            let steps = Int((-drag.translation.height / ClassicWheel.row).rounded())
            // Only the steps that were taken count: the catalogue has ends.
            if steps != turned, model.step(.unit(unit), by: steps - turned) { turned = steps }
            rest = min(max(drag.translation.height + CGFloat(turned) * ClassicWheel.row, -ClassicWheel.row / 2), ClassicWheel.row / 2)
        }.onEnded { _ in
            turned = 0
            withAnimation(.easeOut(duration: 0.15)) { rest = 0 }
        })
        .onScrollWheelStep { model.step(.unit(unit), by: $0) }
        .accessibilityElement()
        .accessibilityLabel(unit.name)
        .accessibilityValue(texts.first { $0.offset == 0 }?.text ?? "")
        .accessibilityIdentifier("wheel.\(unit.name)")
        .accessibilityAdjustableAction { model.step(.unit(unit), by: $0 == .increment ? 1 : -1) }
    }
}
