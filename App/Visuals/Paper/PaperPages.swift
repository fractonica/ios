import SwiftUI
import FractonicaKit

/// The paper visual's sheet for each screen. The forms it does not type
/// itself are the instrument's, laid on its sheet.
struct PaperPages: View {
    @Environment(AppModel.self) private var model
    @Environment(\.designSpace) private var space
    let screen: Screen

    var body: some View {
        switch screen {
        case .now: PaperNow()
        case .clock: PaperContents()
        case .ladder: PaperLadder()
        case .lens: PaperLens()
        case .wave: PaperWave()
        case .sequence: PaperSequence()
        case .nuclide: PaperNuclide()
        case .journal: PaperJournal()
        case .settings: PaperSettings()
        case .hub, .alarms, .standby, .device, .boards, .board, .instrument: carried
        }
    }

    private var carried: some View {
        let behind: Screen? = switch screen {
        case .hub, .alarms, .standby, .device: .settings
        case .board: .boards
        case .instrument: .board
        default: nil
        }
        let size = PaperMetrics(space: space).sheet
        // A sheet is written in one column, in a window too: the phone's design.
        let sheet = CGSize(width: min(size.width, 460), height: size.height - PaperMetrics.head)
        return PaperSheet(screen: screen, back: behind.map { page in (page.word.capitalized, { model.screen = page }) }, showsMoment: false, isLoose: true) {
            CarriedPage(screen: screen, top: 0, bottom: 0)
                .environment(\.designSpace, DesignSpace(viewSize: sheet, layout: .phone))
                .frame(width: sheet.width, height: sheet.height)
                .clipped()
        }
    }
}

// MARK: - NOW

/// NOW as a report: the boxes of its form, what it says in sentences, the
/// photograph that came with it, and what is expected next.
struct PaperNow: View {
    @Environment(AppModel.self) private var model
    @Environment(\.displayScale) private var displayScale
    @Environment(\.theme) private var theme

    var body: some View {
        let reading = NowReading.read(model.clock, at: model.instant, focus: model.focus)
        let earth = model.mode == .earth ? NowEarth.read(reading, at: model.instant, zone: model.timeZone) : nil
        PaperSheet(screen: .now, title: "Situation report") {
            if let live = reading.live {
                VStack(alignment: .leading, spacing: 5) {
                    HStack(spacing: -1) {
                        ForEach(Array(zip(FractonicaKit.Unit.allCases.suffix(live.terms.count), live.terms)), id: \.0) { PaperBox(label: $0.name, value: $1) }
                    }
                    .accessibilityElement(children: .ignore)
                    .accessibilityLabel("Now")
                    .accessibilityValue(live.date.text(.full))
                    .accessibilityIdentifier("now.reading")
                    if let earth { PaperNote(earth.dateLine, size: 16) }
                }
                HStack(alignment: .top, spacing: 14) {
                    VStack(alignment: .leading, spacing: 10) {
                        subject("Subject", live.helionName, "“\(live.helionMeaning)”")
                        subject("Pentad", reading.pentad?.name ?? "", nil)
                        if let octant = live.octant { subject("Octant", octant.ordinal, "phase \(octant.phase)") }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    photograph
                }
                Text(account(live))
                    .font(PaperInk.typed(15))
                    .foregroundStyle(PaperInk.type)
                    .lineSpacing(4)
                    .fixedSize(horizontal: false, vertical: true)
                PaperSection(title: "1. Period under report") {
                    PaperLevels()
                    if let cycle = try? model.clock.cycle(model.focus, at: model.instant) {
                        PaperRuler(cycle: cycle)
                        HStack(alignment: .center) {
                            Text("\(cycle.level.title), \(cycle.placeText)").font(PaperInk.typed(14)).foregroundStyle(PaperInk.type)
                            Spacer()
                            PaperStamp(words: cycle.quarter.name)
                        }
                        .padding(.top, 6)
                    }
                }
                PaperSection(title: "2. Expected next") {
                    ForEach(Array(live.countdowns.enumerated()), id: \.offset) { index, next in
                        PaperLine(label: "\(next.level.title) \(next.threshold.quarter.name)", value: next.span,
                                  earth: earth.flatMap { $0.countdownTimes.indices.contains(index) ? $0.countdownTimes[index] : nil })
                    }
                    PaperButton(title: "See the card of \(model.focus.title)", identifier: "now.lens") { model.openLens() }
                }
            } else {
                PaperStamp(words: reading.outOfCatalogue, turn: -4, size: 14).padding(.vertical, 40).frame(maxWidth: .infinity)
            }
        }
    }

    private func subject(_ label: String, _ value: String, _ detail: String?) -> some View {
        VStack(alignment: .leading, spacing: 1) {
            Text("\(label):").font(PaperInk.typed(12)).foregroundStyle(PaperInk.faint)
            Text(value).font(PaperInk.heavy(17)).foregroundStyle(PaperInk.type)
            if let detail { Text(detail).font(PaperInk.typed(13)).foregroundStyle(PaperInk.type) }
        }
        .fixedSize(horizontal: false, vertical: true)
        .accessibilityElement(children: .combine)
    }

    /// Where the longer periods stand, in a sentence.
    private func account(_ live: NowReading.Live) -> String {
        let majors = live.majors.map { "\($0.name) is in its \($0.quarter.name)" }
        let all = majors.dropLast().joined(separator: ", ") + (majors.last.map { " and \($0)" } ?? "")
        return "At the time of writing \(all). The Helion \(live.helionName) is running."
    }

    private var photograph: some View {
        Button { model.showNextCentreEarth() } label: {
            VStack(spacing: 5) {
                let radius: CGFloat = 62, side = radius * GlobeRenderer.box
                Group {
                    if let image = GlobeRenderer.image(model.clock, at: model.instant, picture: model.centreEarth, radius: radius,
                                                       pixelsPerPoint: displayScale, theme: theme, ahead: !model.isTimeFrozen) {
                        Image(decorative: image, scale: 1).resizable()
                    } else {
                        Color.clear
                    }
                }
                .frame(width: side, height: side)
                .background(PaperInk.night)
                Text("Earth, from the Moon").font(PaperInk.hand(12)).foregroundStyle(PaperInk.pencil).lineLimit(1).minimumScaleFactor(0.7)
                    .frame(width: side)
            }
        }
        .buttonStyle(PhotoButton())
        .accessibilityLabel("Earth from the Moon")
        .accessibilityValue(model.centreEarth.spoken)
    }

    private struct PhotoButton: ButtonStyle {
        func makeBody(configuration: Configuration) -> some View { PaperPhoto { configuration.label } }
    }
}

/// The cycle as a ruler, a pen's stroke along it up to where it has run.
/// The pen can be drawn along.
struct PaperRuler: View {
    @Environment(AppModel.self) private var model
    let cycle: Cycle
    /// The cycle and the place in it the pen was taken up at.
    @State private var held: (start: Instant, phase: Double)?

    var body: some View {
        GeometryReader { box in
            let width = max(box.size.width - 12, 1)
            Canvas { context, size in
                let parts = max(cycle.level.child == nil ? 4 : cycle.level.factor, 1), axis = size.height - 22
                func x(_ part: Double) -> CGFloat { 6 + width * part }
                context.stroke(Path { $0.move(to: CGPoint(x: x(0), y: axis)); $0.addLine(to: CGPoint(x: x(1), y: axis)) },
                               with: .color(PaperInk.type), lineWidth: 1.2)
                for part in 0 ... parts {
                    let at = x(Double(part) / Double(parts))
                    context.stroke(Path { $0.move(to: CGPoint(x: at, y: axis)); $0.addLine(to: CGPoint(x: at, y: axis - 8)) },
                                   with: .color(PaperInk.type), lineWidth: 1)
                }
                for (index, quarter) in Quarter.allCases.enumerated() {
                    let at = x(Double(index + 1) / 4)
                    context.stroke(Path { $0.move(to: CGPoint(x: at, y: axis)); $0.addLine(to: CGPoint(x: at, y: axis - 17)) },
                                   with: .color(PaperInk.type), lineWidth: 1.6)
                    context.draw(Text(quarter.name).font(PaperInk.typed(11)).foregroundStyle(PaperInk.faint),
                                 at: CGPoint(x: at, y: size.height), anchor: index == 3 ? .bottomTrailing : .bottom)
                }
                // The pen: a hand's line is not straight.
                var stroke = Path()
                let end = x(cycle.phase.value)
                stroke.move(to: CGPoint(x: x(0), y: axis - 25))
                for at in stride(from: x(0), to: end, by: 6) { stroke.addLine(to: CGPoint(x: at, y: axis - 25 + 1.4 * sin(at * 0.11) + 0.7 * sin(at * 0.37))) }
                stroke.addLine(to: CGPoint(x: end, y: axis - 25))
                context.stroke(stroke, with: .color(PaperInk.pen), style: StrokeStyle(lineWidth: 2.4, lineCap: .round, lineJoin: .round))
                var arrow = Path()
                arrow.move(to: CGPoint(x: end - 5, y: axis - 9))
                arrow.addLine(to: CGPoint(x: end, y: axis - 2))
                arrow.addLine(to: CGPoint(x: end + 5, y: axis - 9))
                arrow.move(to: CGPoint(x: end, y: axis - 2))
                arrow.addLine(to: CGPoint(x: end, y: axis - 25))
                context.stroke(arrow, with: .color(PaperInk.pen), style: StrokeStyle(lineWidth: 2, lineCap: .round))
            }
            .contentShape(Rectangle())
            .gesture(DragGesture(minimumDistance: 6).onChanged { drag in
                let from = held ?? (cycle.start, cycle.phase.value)
                held = from
                // Short of the very end, which is the next cycle's start.
                let phase = min(max(from.phase + drag.translation.width / width, 0), 0.9999)
                model.scrub(to: WaveTrack.instant(in: model.clock, level: cycle.level, from: from.start, movedBy: phase))
            }.onEnded { _ in held = nil })
        }
        .frame(height: 58)
        .accessibilityElement()
        .accessibilityLabel("\(cycle.level.title), slide through it")
        .accessibilityValue(cycle.placeText)
        .accessibilityIdentifier("now.slide")
        .accessibilityAdjustableAction { model.stepThreshold(by: $0 == .increment ? 1 : -1) }
    }
}

// MARK: - CLOCK

/// CLOCK as the dossier's table of contents.
struct PaperContents: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        PaperSheet(screen: .clock, title: "Contents") {
            VStack(alignment: .leading, spacing: 6) {
                ForEach(Screen.pentagon, id: \.self) { screen in
                    let words = PaperContents.words(screen)
                    PaperLine(label: words.title, detail: words.what, value: screen.word.capitalized, identifier: "clock.\(screen.rawValue)") { model.screen = screen }
                }
            }
            HStack {
                Spacer()
                PaperStamp(words: "On file", turn: -12)
            }
            .padding(.top, 20)
            .accessibilityHidden(true)
        }
    }

    static func words(_ screen: Screen) -> (title: String, what: String) {
        switch screen {
        case .ladder: return ("A. Table of periods", "from the Alpha down")
        case .lens: return ("B. Card index", "a card for each period")
        case .wave: return ("C. Chart", "drawn on squared paper")
        case .sequence: return ("D. Register of names", "the Helions of the Nuclide")
        default: return ("E. Tally", "how far the Nuclide has run")
        }
    }
}

// MARK: - LADDER

struct PaperLadder: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        let reading = LadderReading.read(model.clock, at: model.instant, earth: model.mode == .earth)
        PaperSheet(screen: .ladder, title: "Table of periods", back: ("Contents", { model.screen = .clock }), start: model.lensLevel.index) {
            VStack(alignment: .leading, spacing: 0) {
                row(PaperTableHead())
                ForEach(ClassicLadder.sections(reading)) { section in
                    Text(section.band.name.uppercased())
                        .font(PaperInk.heavy(12))
                        .foregroundStyle(PaperInk.type)
                        .frame(maxWidth: .infinity, minHeight: 26)
                        .background(PaperInk.under)
                        .overlay(Rectangle().stroke(PaperInk.rule, lineWidth: 0.7))
                        .accessibilityAddTraits(.isHeader)
                    ForEach(section.rungs, id: \.level) { rung in
                        Button { model.openLens(on: rung.level) } label: { row(PaperTableRow(rung: rung, marked: rung.level == model.lensLevel)) }
                            .buttonStyle(.plain)
                            .accessibilityElement(children: .ignore)
                            .accessibilityLabel("\(rung.name), \(rung.unitName ?? rung.level.word)")
                            .accessibilityValue([rung.sizeWordings.last, rung.earth?.period].compactMap { $0 }.joined(separator: ", "))
                            .accessibilityAddTraits(rung.level == model.lensLevel ? [.isButton, .isSelected] : .isButton)
                            .accessibilityIdentifier("rung.\(rung.level.index)")
                            .id(rung.level.index)
                    }
                }
            }
            .overlay(Rectangle().stroke(PaperInk.type, lineWidth: 1.2))
        }
    }

    private func row(_ cells: some View) -> some View {
        cells.overlay(alignment: .bottom) { PaperInk.rule.frame(height: 0.7) }.contentShape(Rectangle())
    }
}

private struct PaperTableHead: View {
    var body: some View {
        HStack(spacing: 0) {
            Text("Sign").frame(width: 46)
            Text("Period").frame(maxWidth: .infinity, alignment: .leading).padding(.leading, 7)
            Text("Size").frame(maxWidth: .infinity, alignment: .trailing).padding(.trailing, 7)
        }
        .font(PaperInk.heavy(12))
        .foregroundStyle(PaperInk.faint)
        .frame(height: 24)
        .accessibilityHidden(true)
    }
}

private struct PaperTableRow: View {
    let rung: RungReading
    let marked: Bool

    var body: some View {
        HStack(spacing: 0) {
            Text(rung.name).font(PaperInk.heavy(17)).frame(width: 46)
            PaperInk.rule.frame(width: 0.7)
            VStack(alignment: .leading, spacing: 0) {
                Text(rung.unitName ?? rung.level.word).font(PaperInk.typed(14))
                if let part = rung.inParent { Text(part).font(PaperInk.typed(11)).foregroundStyle(PaperInk.faint) }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.leading, 7)
            VStack(alignment: .trailing, spacing: 0) {
                Text(rung.sizeWordings.last ?? "").font(PaperInk.typed(13))
                if let earth = rung.earth { PaperNote(earth.period, size: 13) }
            }
            .padding(.trailing, 7)
        }
        .foregroundStyle(rung.isVisibleLight ? PaperInk.red : PaperInk.type)
        .lineLimit(1)
        .minimumScaleFactor(0.7)
        .frame(minHeight: 44)
        .background { if marked { PaperMarker() } }
    }
}

// MARK: - LENS

/// LENS as a card drawn from a card index, the ones behind it showing.
struct PaperLens: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        let reading = LensReading.read(model.clock, at: model.instant, level: model.lensLevel, zone: model.mode == .earth ? model.timeZone : nil)
        let origin = model.lensOrigin
        PaperSheet(screen: .lens, title: "Card index", back: (origin == .clock ? "Contents" : origin.word.capitalized, { model.closeLens() })) {
            card(reading)
            HStack {
                PaperButton(title: "◂ Coarser", identifier: "lens.coarser") { model.step(by: -1) }
                Spacer()
                if model.canFocusOnRung {
                    PaperButton(title: "Report on it", identifier: "lens.focus") {
                        model.focusOnRung()
                        model.screen = .now
                    }
                    Spacer()
                }
                PaperButton(title: "Finer ▸", identifier: "lens.finer") { model.step(by: 1) }
            }
            if let ring = reading.ring {
                PaperSection(title: "Thresholds") {
                    ForEach(ring.thresholds, id: \.quarter) { row in
                        PaperLine(label: row.quarter.name, value: row.span ?? "", earth: row.earth, marked: row.isNext)
                    }
                }
            }
            PaperSection(title: reading.travelTitle) {
                ForEach(reading.media, id: \.name) { PaperLine(label: $0.name, value: "\($0.span) \($0.word)", earth: $0.earth) }
            }
        }
    }

    private func card(_ reading: LensReading) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(alignment: .firstTextBaseline) {
                Text(reading.rung.name).font(PaperInk.title(38))
                VStack(alignment: .leading, spacing: 0) {
                    Text(reading.rung.level.title).font(PaperInk.heavy(18))
                    Text(reading.ordinalLine).font(PaperInk.typed(12)).foregroundStyle(PaperInk.faint)
                }
                Spacer(minLength: 0)
                if let epithet = reading.epithet {
                    Text(epithet.text).font(PaperInk.hand(14)).foregroundStyle(epithet.tone == .visibleLight ? PaperInk.red : PaperInk.pen)
                        .multilineTextAlignment(.trailing).frame(maxWidth: 130, alignment: .trailing)
                }
            }
            .padding(.bottom, 6)
            .overlay(alignment: .bottom) { PaperInk.red.opacity(0.6).frame(height: 1.5).padding(.horizontal, -14) }
            ForEach(reading.rows, id: \.label) { row in
                VStack(alignment: .leading, spacing: 0) {
                    Text(row.label).font(PaperInk.typed(11)).foregroundStyle(PaperInk.faint)
                    if let pure = row.pure.first { Text(pure).font(PaperInk.heavy(14)) }
                    if let earth = row.earth.first { PaperNote(earth) }
                }
                .lineLimit(2)
                .minimumScaleFactor(0.7)
                .padding(.vertical, 5)
                .frame(maxWidth: .infinity, alignment: .leading)
                .overlay(alignment: .bottom) { PaperInk.cardLine.frame(height: 0.8).padding(.horizontal, -14) }
                .accessibilityElement(children: .combine)
            }
            Text("\(reading.prefixLabel) = \(reading.prefix.last ?? "")").font(PaperInk.typed(12)).foregroundStyle(PaperInk.faint).padding(.top, 8)
        }
        .foregroundStyle(PaperInk.type)
        .padding(14)
        .clipped()
        .background(RoundedRectangle(cornerRadius: 5).fill(PaperInk.card).shadow(color: PaperInk.shadow.opacity(0.35), radius: 3, x: 0, y: 2))
        // The cards behind it.
        .background(alignment: .top) {
            ForEach([12, 6], id: \.self) { step in
                RoundedRectangle(cornerRadius: 5).fill(PaperInk.card)
                    .overlay(RoundedRectangle(cornerRadius: 5).stroke(PaperInk.rule, lineWidth: 0.6))
                    .padding(.horizontal, CGFloat(step) * 0.5)
                    .offset(y: -CGFloat(step))
            }
        }
        .padding(.top, 10)
    }
}

// MARK: - WAVE

/// WAVE as a chart on squared paper, and the form a moment is put in with.
struct PaperWave: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        let reading = WaveReading.read(model.clock, at: model.instant, focus: model.focus, reach: 2, depth: 0)
        let earth = model.mode == .earth ? WaveEarth.read(reading, clock: model.clock, at: model.instant, zone: model.timeZone) : nil
        PaperSheet(screen: .wave, title: "Chart", back: ("Contents", { model.screen = .clock })) {
            PaperLevels()
            PaperChart(reading: reading).frame(height: 210)
            if let earth { PaperNote(earth.dateLine, size: 16) }
            PaperSection(title: "Moment charted") {
                let terms = reading.live?.terms ?? []
                VStack(spacing: -1) {
                    // The majors on one line of the form, the rest on the next.
                    HStack(spacing: -1) { ForEach(terms.prefix(4), id: \.unit) { entry($0) } }
                    HStack(spacing: -1) { ForEach(terms.dropFirst(4), id: \.unit) { entry($0) } }
                }
            }
            PaperSection(title: "Expected next") {
                ForEach(Array((reading.live?.upcoming ?? []).enumerated()), id: \.offset) { index, next in
                    PaperLine(
                        label: "\(next.level?.title ?? "Sun") \(next.threshold.quarter.name)", value: next.span,
                        earth: earth.flatMap { $0.upcoming.indices.contains(index) ? $0.upcoming[index] : nil }
                    ) { if let instant = next.threshold.instant { model.scrub(to: instant) } }
                }
            }
        }
    }

    /// One term in its box, and the two arrows that change it.
    private func entry(_ term: WaveReading.Term) -> some View {
        VStack(spacing: 0) {
            arrow("▴", term, 1)
            PaperBox(label: term.unit.name, value: term.text, size: 16)
            arrow("▾", term, -1)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(term.unit.name)
        .accessibilityValue(term.text)
        .accessibilityAdjustableAction { model.step(.unit(term.unit), by: $0 == .increment ? 1 : -1) }
        .accessibilityIdentifier("step.\(term.unit.name)")
    }

    private func arrow(_ mark: String, _ term: WaveReading.Term, _ by: Int) -> some View {
        Button { model.step(.unit(term.unit), by: by) } label: {
            Text(mark).font(PaperInk.heavy(19)).foregroundStyle(PaperInk.pen).frame(maxWidth: .infinity, minHeight: 40).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

/// The wave drawn with a pen on squared paper, the moment at its middle.
private struct PaperChart: View {
    @Environment(AppModel.self) private var model
    let reading: WaveReading
    @State private var held: Instant?

    var body: some View {
        GeometryReader { box in
            let width = box.size.width / 1.6
            Canvas { context, size in draw(&context, size, width) }
                .contentShape(Rectangle())
                .gesture(DragGesture(minimumDistance: 6).onChanged { drag in
                    let from = held ?? model.instant
                    held = from
                    model.scrub(alongWaveOf: model.focus, from: from, cycles: -drag.translation.width / width)
                }.onEnded { drag in
                    held = nil
                    model.glide(alongWaveOf: model.focus, velocity: drag.velocity.width, cycleWidth: width)
                })
        }
        .background(PaperInk.card)
        .clipped()
        .overlay(Rectangle().stroke(PaperInk.grid, lineWidth: 1.2))
        .accessibilityElement()
        .accessibilityLabel(reading.title)
        .accessibilityValue(reading.live.map { "\($0.date.text(.full)), \($0.next.quarter.name) in \($0.nextSpan)" } ?? reading.outOfCatalogue)
        .accessibilityIdentifier("wave.chart")
        .accessibilityAdjustableAction { model.stepThreshold(by: $0 == .increment ? 1 : -1) }
    }

    private func draw(_ context: inout GraphicsContext, _ size: CGSize, _ width: CGFloat) {
        let middle = size.width / 2, axis = size.height * 0.47, height = size.height * 0.32
        // The paper goes with the wave: it is the paper that is pulled past.
        let phase = reading.live?.cycle.phase.value ?? 0
        let cell: CGFloat = 7, origin = middle - phase * width
        func rule(_ from: CGPoint, _ to: CGPoint, heavy: Bool) {
            context.stroke(Path { $0.move(to: from); $0.addLine(to: to) }, with: .color(PaperInk.grid.opacity(heavy ? 0.6 : 0.28)), lineWidth: heavy ? 0.9 : 0.5)
        }
        for step in Int((-origin / cell).rounded(.up)) ... Int((size.width - origin) / cell) {
            let x = origin + CGFloat(step) * cell
            rule(CGPoint(x: x, y: 0), CGPoint(x: x, y: size.height), heavy: step % 5 == 0)
        }
        for step in 0 ... Int(size.height / cell) {
            rule(CGPoint(x: 0, y: CGFloat(step) * cell), CGPoint(x: size.width, y: CGFloat(step) * cell), heavy: step % 5 == 0)
        }
        guard let live = reading.live else { return }
        context.stroke(Path { $0.move(to: CGPoint(x: 0, y: axis)); $0.addLine(to: CGPoint(x: size.width, y: axis)) }, with: .color(PaperInk.pencil), lineWidth: 1)
        for lap in live.laps {
            let x = middle + (CGFloat(lap.offset) - phase) * width
            context.stroke(Path { $0.move(to: CGPoint(x: x, y: axis - 9)); $0.addLine(to: CGPoint(x: x, y: axis + 9)) }, with: .color(PaperInk.pencil), lineWidth: 1.6)
            context.draw(Text(lap.name).font(PaperInk.hand(16)).foregroundStyle(PaperInk.pencil), at: CGPoint(x: x + 5, y: size.height - 5), anchor: .bottomLeading)
        }
        // Only where the catalogue has cycles.
        let first = middle + (CGFloat(live.laps.first?.offset ?? 0) - phase) * width
        let last = middle + (CGFloat(live.laps.last?.offset ?? 0) + 1 - phase) * width
        var line = Path()
        for x in stride(from: max(first, 0), through: min(last, size.width), by: 2) {
            let at = CGPoint(x: x, y: axis - height * sin(2 * .pi * (phase + (x - middle) / width)))
            if line.isEmpty { line.move(to: at) } else { line.addLine(to: at) }
        }
        context.stroke(line, with: .color(PaperInk.pen), style: StrokeStyle(lineWidth: 2.2, lineCap: .round, lineJoin: .round))
        let here = CGPoint(x: middle, y: axis - height * sin(2 * .pi * phase))
        var cross = Path()
        cross.move(to: CGPoint(x: here.x - 6, y: here.y - 6))
        cross.addLine(to: CGPoint(x: here.x + 6, y: here.y + 6))
        cross.move(to: CGPoint(x: here.x + 6, y: here.y - 6))
        cross.addLine(to: CGPoint(x: here.x - 6, y: here.y + 6))
        context.stroke(cross, with: .color(PaperInk.red), style: StrokeStyle(lineWidth: 2.4, lineCap: .round))
        context.draw(Text("\(live.next.quarter.name) in \(live.nextSpan)").font(PaperInk.hand(16)).foregroundStyle(PaperInk.red),
                     at: CGPoint(x: size.width - 8, y: 6), anchor: .topTrailing)
    }
}

// MARK: - SEQUENCE

/// SEQUENCE as a register: the names that have run are struck out.
struct PaperSequence: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        let reading = SequenceReading.read(model.clock, at: model.instant)
        let groups = Dictionary(grouping: reading.entries.indices, by: { reading.entries[$0].group }).sorted { $0.key < $1.key }
        PaperSheet(screen: .sequence, title: "Register of names", back: ("Contents", { model.screen = .clock }), start: reading.running) {
            ForEach(groups, id: \.key) { _, indices in
                PaperSection(title: "\(reading.groupLetter) \(reading.entries[indices[0]].groupPlace)", isCapital: false) {
                    VStack(spacing: 0) {
                        ForEach(indices, id: \.self) { index in
                            let entry = reading.entries[index]
                            PaperLine(
                                label: entry.closing ?? entry.name, detail: entry.meaning, value: entry.term,
                                earth: model.mode == .earth ? EarthText.when(entry.start, from: model.instant, zone: model.timeZone, seconds: false) : nil,
                                marked: index == reading.running, struck: reading.running.map { index < $0 } ?? false, red: entry.isClosing,
                                identifier: "name.\(entry.number)")
                                .id(index)
                        }
                    }
                }
            }
        }
    }
}

// MARK: - NUCLIDE

/// NUCLIDE as a tally: a row of boxes for each period, crossed as they pass.
struct PaperNuclide: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        let reading = NuclideReading.read(model.clock, at: model.instant)
        PaperSheet(screen: .nuclide, title: "Tally", back: ("Contents", { model.screen = .clock })) {
            ForEach(reading.periods, id: \.letter) { period in
                VStack(alignment: .leading, spacing: 8) {
                    HStack(alignment: .firstTextBaseline) {
                        Text("\(period.letter)  \(period.word)").font(PaperInk.heavy(16))
                        Spacer()
                        Text(period.place).font(PaperInk.typed(14))
                    }
                    .foregroundStyle(PaperInk.type)
                    PaperTally(count: period.count, phase: period.phase).frame(height: 30)
                }
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(period.word)
                .accessibilityValue(period.place)
            }
            Text(reading.clearing ? "Remark: this ζ clears the fan." : "Remark: this ζ fills the fan.")
                .font(PaperInk.hand(17))
                .foregroundStyle(PaperInk.pencil)
        }
    }
}

/// Boxes in a row: those that have passed are crossed, the running one is
/// shaded with a pencil as far as it has run.
private struct PaperTally: View {
    let count: Int
    let phase: Double

    var body: some View {
        Canvas { context, size in
            guard count > 0 else { return }
            let run = phase * Double(count), step = min(size.width / CGFloat(count), 44), side = min(step - 4, size.height - 4)
            for index in 0 ..< count {
                let box = CGRect(x: 1 + CGFloat(index) * step, y: 2, width: side, height: side)
                if Double(index + 1) <= run {
                    var cross = Path()
                    let lean = CGFloat(index % 3) - 1
                    cross.move(to: CGPoint(x: box.minX + 2, y: box.minY + 3 + lean))
                    cross.addLine(to: CGPoint(x: box.maxX - 1, y: box.maxY - 2))
                    cross.move(to: CGPoint(x: box.maxX - 2 + lean, y: box.minY + 1))
                    cross.addLine(to: CGPoint(x: box.minX + 3, y: box.maxY - 3))
                    context.stroke(cross, with: .color(PaperInk.pen), style: StrokeStyle(lineWidth: 2, lineCap: .round))
                } else if Double(index) < run {
                    context.drawLayer { layer in
                        layer.clip(to: Path(CGRect(x: box.minX, y: box.minY, width: side * (run - Double(index)), height: side)))
                        for offset in stride(from: -side, to: side, by: 3) {
                            layer.stroke(Path { $0.move(to: CGPoint(x: box.minX + offset, y: box.maxY)); $0.addLine(to: CGPoint(x: box.minX + offset + side, y: box.minY)) },
                                         with: .color(PaperInk.pencil), lineWidth: 1.1)
                        }
                    }
                }
                context.stroke(Path(box), with: .color(PaperInk.type), lineWidth: 1.2)
            }
        }
    }
}

// MARK: - SETTINGS

/// SETTINGS as a form to fill in.
struct PaperSettings: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        PaperSheet(screen: .settings, title: "Instructions", showsMoment: false) {
            PaperSection(title: "1. Enclosures") {
                ForEach(SettingsLine.read(model), id: \.screen) { line in
                    PaperLine(label: line.screen.word.capitalized, value: line.state.capitalized, identifier: "settings.\(line.screen.rawValue)") { model.screen = line.screen }
                }
            }
            PaperSection(title: "2. Visual (tick one)") {
                VStack(alignment: .leading, spacing: 0) {
                    ForEach(Visual.allCases, id: \.self) { visual in
                        PaperTick(title: visual.word.capitalized, isOn: visual == model.visual, identifier: "visual.\(visual.rawValue)") { model.setVisual(visual) }
                    }
                }
            }
            Text("The box at the head of every sheet adds Earth's dates and units, by hand.")
                .font(PaperInk.typed(13))
                .foregroundStyle(PaperInk.faint)
                .fixedSize(horizontal: false, vertical: true)
        }
    }
}
