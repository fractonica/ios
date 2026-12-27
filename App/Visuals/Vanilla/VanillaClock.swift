import Charts
import SwiftUI
import FractonicaKit

// The clock's pages in the vanilla visual: NOW and CLOCK's five.

// MARK: - NOW

struct VanillaNow: View {
    @Environment(AppModel.self) private var model
    @Environment(\.displayScale) private var displayScale
    @Environment(\.theme) private var theme

    var body: some View {
        let reading = NowReading.read(model.clock, at: model.instant, focus: model.focus)
        let earth = model.mode == .earth ? NowEarth.read(reading, at: model.instant, zone: model.timeZone) : nil
        Form {
            Section { hero(reading, earth) }
            if let live = reading.live {
                Section {
                    VanillaLevelPicker()
                    if let cycle = try? model.clock.cycle(model.focus, at: model.instant) {
                        VanillaFact(label: cycle.quarter.name, value: cycle.placeText)
                        VanillaSlide(cycle: cycle)
                    }
                    Button("Show in Lens") { model.openLens() }.accessibilityIdentifier("now.lens")
                }
                Section("Up Next") {
                    ForEach(Array(live.countdowns.enumerated()), id: \.offset) { index, next in
                        VanillaFact(label: "\(next.level.title) \(next.threshold.quarter.name)", value: next.span,
                                    earth: earth.flatMap { $0.countdownTimes.indices.contains(index) ? $0.countdownTimes[index] : nil })
                    }
                }
                Section("Date") {
                    ForEach(live.majors, id: \.level) { VanillaFact(label: $0.name, value: $0.quarter.name) }
                    if let pentad = reading.pentad { VanillaFact(label: "Pentad", value: pentad.name) }
                }
                if let octant = live.octant {
                    Section("Octant") {
                        VanillaFact(label: "Number", value: octant.ordinal, earth: earth?.octantStart)
                        VanillaFact(label: "Phase", value: octant.phase, earth: earth?.octantEnd)
                        VanillaFact(label: "Slip", value: octant.slip, earth: earth?.octantSlip)
                    }
                }
            }
        }
        .formStyle(.grouped)
        .vanillaMoment(model)
    }

    private func hero(_ reading: NowReading, _ earth: NowEarth?) -> some View {
        VStack(spacing: 6) {
            Button { model.showNextCentreEarth() } label: {
                let radius: CGFloat = 104, side = radius * GlobeRenderer.box
                Group {
                    if let image = GlobeRenderer.image(model.clock, at: model.instant, picture: model.centreEarth, radius: radius,
                                                       pixelsPerPoint: displayScale, theme: theme, ahead: !model.isTimeFrozen) {
                        Image(decorative: image, scale: 1).resizable()
                    } else {
                        Color.clear
                    }
                }
                .frame(width: side, height: side)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Earth from the Moon")
            .accessibilityValue(model.centreEarth.spoken)
            if let live = reading.live {
                Text(live.terms.joined(separator: " "))
                    .font(.system(.largeTitle, design: .rounded, weight: .semibold))
                    .monospacedDigit()
                    .lineLimit(1)
                    .minimumScaleFactor(0.5)
                    .accessibilityLabel("Now")
                    .accessibilityValue(live.date.text(.full))
                    .accessibilityIdentifier("now.reading")
                Text(live.helionName).font(.title3)
                Text(live.helionMeaning).font(.subheadline).foregroundStyle(.secondary)
                if let earth { Text(Ink.earth(earth.dateLine)).font(.footnote).foregroundStyle(.secondary).multilineTextAlignment(.center) }
            } else {
                Text(reading.outOfCatalogue).foregroundStyle(.secondary)
            }
        }
        .frame(maxWidth: .infinity)
        .listRowBackground(Color.clear)
        .listRowInsets(EdgeInsets())
    }
}

// MARK: - CLOCK

struct VanillaClock: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        Form {
            ForEach(Screen.pentagon, id: \.self) { screen in
                VanillaLink(identifier: "clock.\(screen.rawValue)", action: { model.screen = screen }) {
                    HStack(spacing: 14) {
                        VanillaIcon(screen: screen)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(screen.word.capitalized)
                            Text(VanillaClock.what(screen)).font(.footnote).foregroundStyle(.secondary)
                        }
                    }
                }
            }
        }
        .formStyle(.grouped)
        .vanillaMoment(model)
    }

    /// One line on what the screen is for.
    private static func what(_ screen: Screen) -> String {
        switch screen {
        case .ladder: return "All the periods, from the Alpha down"
        case .lens: return "Everything about one period"
        case .wave: return "Move through time"
        case .sequence: return "The names of the Helions"
        default: return "How far the Nuclide has run"
        }
    }
}

private extension View {
    /// A long list opens at one of its rows. The list measures only the rows
    /// it has shown, so its first jump lands near the row and the second on it.
    func opens(at row: Int?, _ reader: ScrollViewProxy) -> some View {
        task {
            guard let row else { return }
            for _ in 0 ..< 3 {
                try? await Task.sleep(for: .milliseconds(30))
                reader.scrollTo(row, anchor: .center)
            }
        }
    }
}

// MARK: - LADDER

struct VanillaLadder: View {
    @Environment(AppModel.self) private var model
    @State private var search = ""
    @State private var searches = false

    var body: some View {
        let reading = LadderReading.read(model.clock, at: model.instant, earth: model.mode == .earth)
        let sections = ClassicLadder.sections(reading)
        ScrollViewReader { reader in
            List {
                ForEach(sections) { section in
                    let rungs = section.rungs.filter { VanillaLadder.matches($0, search) }
                    if !rungs.isEmpty {
                        Section(section.band.name.capitalized) {
                            ForEach(rungs, id: \.level) { rung in row(rung).id(rung.level.index) }
                        }
                    }
                }
            }
            .opens(at: model.lensLevel.index, reader)
        }
        .searchable(text: $search, isPresented: $searches, prompt: "Name, letter or kind")
        .onChange(of: searches) { _, searches in model.isTyping = searches }
        .onDisappear { model.isTyping = false }
        .vanillaMoment(model)
    }

    static func matches(_ rung: RungReading, _ search: String) -> Bool {
        let words = search.trimmingCharacters(in: .whitespaces)
        return words.isEmpty || [rung.name, rung.unitName ?? rung.level.word, rung.caption].contains { $0.localizedCaseInsensitiveContains(words) }
    }

    private func row(_ rung: RungReading) -> some View {
        VanillaLink(identifier: "rung.\(rung.level.index)", action: { model.openLens(on: rung.level) }) {
            HStack(spacing: 14) {
                Text(rung.name).font(.title3.weight(.medium)).frame(minWidth: 34, alignment: .leading)
                    .foregroundStyle(rung.level == model.focus ? AnyShapeStyle(.tint) : AnyShapeStyle(.primary))
                VStack(alignment: .leading, spacing: 2) {
                    Text(rung.unitName ?? rung.level.word)
                    Text(rung.inParent ?? rung.caption).font(.footnote).foregroundStyle(.secondary)
                }
                Spacer(minLength: 4)
                VStack(alignment: .trailing, spacing: 2) {
                    Text(rung.sizeWordings.last ?? "").font(.subheadline).monospacedDigit()
                    if let earth = rung.earth { Text(Ink.earth(earth.period)).font(.caption) }
                }
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.trailing)
            }
        }
    }
}

// MARK: - LENS

struct VanillaLens: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        let reading = LensReading.read(model.clock, at: model.instant, level: model.lensLevel, zone: model.mode == .earth ? model.timeZone : nil)
        Form {
            Section {
                VStack(spacing: 4) {
                    Text(reading.rung.name).font(.system(size: 64, weight: .semibold, design: .rounded)).foregroundStyle(.tint)
                    Text(reading.rung.level.title).font(.title2.weight(.semibold))
                    Text(reading.ordinalLine).foregroundStyle(.secondary)
                    if let epithet = reading.epithet { Text(epithet.text).font(.subheadline) }
                }
                .frame(maxWidth: .infinity)
                .accessibilityElement(children: .combine)
                .listRowBackground(Color.clear)
            }
            Section {
                ForEach(reading.rows, id: \.label) { VanillaFact(label: $0.label, value: $0.pure.last ?? "", earth: $0.earth.last) }
            } footer: { Text("\(reading.prefixLabel) = \(reading.prefix.first ?? "")") }
            if let ring = reading.ring {
                Section("Thresholds") {
                    ForEach(ring.thresholds, id: \.quarter) { row in
                        VanillaFact(label: row.quarter.name, value: row.span ?? "", earth: row.earth)
                            .fontWeight(row.isNext ? .semibold : nil)
                    }
                }
            }
            Section(reading.travelTitle) {
                ForEach(reading.media, id: \.name) { VanillaFact(label: $0.name, value: "\($0.span) \($0.word)", earth: $0.earth) }
            }
            if model.canFocusOnRung {
                Section {
                    Button("Show on Now") {
                        model.focusOnRung()
                        model.screen = .now
                    }
                    .accessibilityIdentifier("lens.focus")
                }
            }
        }
        .formStyle(.grouped)
        .vanillaInlineTitle()
        .toolbar {
            ToolbarItemGroup(placement: .primaryAction) {
                Button { model.step(by: -1) } label: { Label("Coarser", systemImage: "chevron.up") }
                    .accessibilityIdentifier("lens.coarser")
                Button { model.step(by: 1) } label: { Label("Finer", systemImage: "chevron.down") }
                    .accessibilityIdentifier("lens.finer")
            }
        }
    }
}

// MARK: - WAVE

struct VanillaWave: View {
    @Environment(AppModel.self) private var model
    @State private var typed = ""
    @State private var refused = false
    @FocusState private var types: Bool

    var body: some View {
        let reading = WaveReading.read(model.clock, at: model.instant, focus: model.focus, reach: 2, depth: 0)
        let earth = model.mode == .earth ? WaveEarth.read(reading, clock: model.clock, at: model.instant, zone: model.timeZone) : nil
        Form {
            Section {
                VanillaLevelPicker()
                if let live = reading.live {
                    VanillaChart(reading: reading, live: live).frame(height: 200)
                    if let cycle = try? model.clock.cycle(model.focus, at: model.instant) { VanillaSlide(cycle: cycle) }
                } else {
                    Text(reading.outOfCatalogue).foregroundStyle(.secondary)
                }
            }
            Section("Moment") {
                ForEach(reading.live?.terms ?? [], id: \.unit) { term in
                    Stepper { VanillaFact(label: term.unit.name, value: term.text) } onIncrement: {
                        model.step(.unit(term.unit), by: 1)
                    } onDecrement: {
                        model.step(.unit(term.unit), by: -1)
                    }
                    .accessibilityIdentifier("step.\(term.unit.name)")
                }
                if model.mode == .earth {
                    DatePicker(selection: Binding(get: { model.instant.date }, set: { model.scrub(to: Instant($0)) }),
                               in: model.clock.first.date ... model.clock.last.date) { Text(Ink.earth("Earth")) }
                        .environment(\.timeZone, model.timeZone)
                }
            }
            Section {
                TextField("34η 29ι", text: $typed)
                    .focused($types)
                    .autocorrectionDisabled()
                    .onSubmit { go() }
                    .accessibilityLabel("Go to")
                    .accessibilityIdentifier("wave.goto")
                Button("Go", action: go).disabled(typed.isEmpty)
            } header: { Text("Go To") } footer: { if refused { Text("That is no moment this clock can read.") } }
            Section("Up Next") {
                ForEach(Array((reading.live?.upcoming ?? []).enumerated()), id: \.offset) { index, next in
                    Button { if let instant = next.threshold.instant { model.scrub(to: instant) } } label: {
                        VanillaFact(label: "\(next.level?.title ?? "Sun") \(next.threshold.quarter.name)", value: next.span,
                                    earth: earth.flatMap { $0.upcoming.indices.contains(index) ? $0.upcoming[index] : nil })
                    }
                    .foregroundStyle(.primary)
                }
            }
        }
        .formStyle(.grouped)
        .onChange(of: types) { _, types in model.isTyping = types }
        .onDisappear { model.isTyping = false }
        .vanillaMoment(model)
    }

    private func go() {
        switch GoTo.resolve(typed, clock: model.clock, at: model.instant, earthZone: model.mode == .earth ? model.timeZone : nil) {
        case .moment(let moment), .outOfCatalogue(let moment):
            model.scrub(to: moment)
            (typed, refused, types) = ("", false, false)
        case .unreadable: refused = true
        }
    }
}

/// The wave of the level on the system's chart, the moment at its middle.
private struct VanillaChart: View {
    @Environment(AppModel.self) private var model
    let reading: WaveReading
    let live: WaveReading.Live
    @State private var held: Instant?

    /// Cycles on either side of the moment.
    private static let reach = 0.9

    var body: some View {
        let phase = live.cycle.phase.value, reach = VanillaChart.reach
        // Only where the catalogue has cycles.
        let first = max(Double(live.laps.first?.offset ?? 0) - phase, -reach)
        let last = min(Double(live.laps.last?.offset ?? 0) + 1 - phase, reach)
        let places = first < last ? Array(stride(from: first, to: last, by: 0.02)) + [last] : []
        let laps = live.laps.filter { (-reach ... reach).contains(Double($0.offset) - phase) }
        Chart {
            ForEach(places, id: \.self) { x in
                let y = sin(2 * .pi * (phase + x))
                AreaMark(x: .value("Place", x), yStart: .value("Foot", -1), yEnd: .value("Wave", y))
                    .foregroundStyle(.linearGradient(colors: [.accentColor.opacity(0.35), .accentColor.opacity(0.02)], startPoint: .top, endPoint: .bottom))
                LineMark(x: .value("Place", x), y: .value("Wave", y)).foregroundStyle(.tint)
            }
            RuleMark(x: .value("Moment", 0)).foregroundStyle(.secondary).lineStyle(StrokeStyle(lineWidth: 1, dash: [3, 3]))
            PointMark(x: .value("Moment", 0), y: .value("Wave", sin(2 * .pi * phase)))
                .symbolSize(90)
                .annotation(position: phase < 0.5 ? .bottom : .top, spacing: 8) {
                    Text("\(live.next.quarter.name) in \(live.nextSpan)").font(.caption.weight(.medium)).monospacedDigit()
                        .padding(.horizontal, 8).padding(.vertical, 4)
                        .background(SystemColor.background, in: Capsule())
                        .overlay(Capsule().stroke(.separator, lineWidth: 0.5))
                }
        }
        .chartXScale(domain: -reach ... reach)
        .chartYScale(domain: -1.25 ... 1.25)
        .chartYAxis(.hidden)
        .chartXAxis {
            AxisMarks(values: laps.map { Double($0.offset) - phase }) { mark in
                AxisGridLine()
                AxisValueLabel(anchor: .topLeading) { if laps.indices.contains(mark.index) { Text(laps[mark.index].name) } }
            }
        }
        .chartOverlay { _ in
            GeometryReader { box in
                let width = box.size.width / (2 * reach)
                Color.clear.contentShape(Rectangle())
                    .gesture(DragGesture(minimumDistance: 8).onChanged { drag in
                        let from = held ?? model.instant
                        held = from
                        model.scrub(alongWaveOf: model.focus, from: from, cycles: -drag.translation.width / width)
                    }.onEnded { drag in
                        held = nil
                        model.glide(alongWaveOf: model.focus, velocity: drag.velocity.width, cycleWidth: width)
                    })
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(reading.title)
        .accessibilityValue("\(live.date.text(.full)), \(live.next.quarter.name) in \(live.nextSpan)")
        .accessibilityIdentifier("wave.chart")
        .accessibilityAdjustableAction { model.stepThreshold(by: $0 == .increment ? 1 : -1) }
    }
}

// MARK: - SEQUENCE

struct VanillaSequence: View {
    @Environment(AppModel.self) private var model
    @State private var search = ""
    @State private var searches = false

    var body: some View {
        let reading = SequenceReading.read(model.clock, at: model.instant)
        let words = search.trimmingCharacters(in: .whitespaces)
        let found = reading.entries.indices.filter { index in
            let entry = reading.entries[index]
            return words.isEmpty || [entry.closing ?? entry.name, entry.meaning, entry.term].contains { $0.localizedCaseInsensitiveContains(words) }
        }
        let groups = Dictionary(grouping: found, by: { reading.entries[$0].group }).sorted { $0.key < $1.key }
        ScrollViewReader { reader in
            List {
                ForEach(groups, id: \.key) { _, indices in
                    Section("\(reading.groupLetter) \(reading.entries[indices[0]].groupPlace)") {
                        ForEach(indices, id: \.self) { index in row(reading.entries[index], running: index == reading.running).id(index) }
                    }
                }
            }
            .opens(at: reading.running, reader)
        }
        .overlay { if found.isEmpty, !words.isEmpty { ContentUnavailableView.search(text: words) } }
        .searchable(text: $search, isPresented: $searches, prompt: "Name or meaning")
        .onChange(of: searches) { _, searches in model.isTyping = searches }
        .onDisappear { model.isTyping = false }
        .vanillaMoment(model)
    }

    private func row(_ entry: SequenceReading.Entry, running: Bool) -> some View {
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text(entry.closing ?? entry.name)
                    .fontWeight(running ? .semibold : .regular)
                    .foregroundStyle(entry.isClosing ? AnyShapeStyle(.red) : running ? AnyShapeStyle(.tint) : AnyShapeStyle(.primary))
                Text(entry.meaning).font(.footnote).foregroundStyle(.secondary)
            }
            Spacer()
            VStack(alignment: .trailing, spacing: 2) {
                Text(entry.term).monospacedDigit()
                if model.mode == .earth {
                    Text(Ink.earth(EarthText.when(entry.start, from: model.instant, zone: model.timeZone, seconds: false))).font(.caption)
                }
            }
            .foregroundStyle(.secondary)
            if running { Image(systemName: "checkmark").foregroundStyle(.tint).accessibilityLabel("Running") }
        }
        .accessibilityElement(children: .combine)
        .accessibilityIdentifier("name.\(entry.number)")
    }
}

// MARK: - NUCLIDE

struct VanillaNuclide: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        let reading = NuclideReading.read(model.clock, at: model.instant)
        Form {
            if reading.stops > 0 {
                Section { ring(reading).listRowBackground(Color.clear) } footer: {
                    Text(reading.clearing ? "This ζ clears the fan." : "This ζ fills the fan.")
                }
                Section("Periods") {
                    ForEach(reading.periods, id: \.letter) { period in
                        VStack(alignment: .leading, spacing: 8) {
                            VanillaFact(label: "\(period.letter)  \(period.word)", value: period.place)
                            VanillaProgress(part: period.phase, place: period.place)
                        }
                        .padding(.vertical, 2)
                    }
                }
            }
        }
        .formStyle(.grouped)
        .vanillaMoment(model)
    }

    /// The Nuclides of the Delta round the outer ring, the Helions of the ζ
    /// round the inner one: what has run is tinted.
    private func ring(_ reading: NuclideReading) -> some View {
        ZStack {
            circle(reading.stops, running: reading.stop, from: 0.8, to: 1)
            circle(reading.regions, running: reading.region, from: 0.68, to: 0.88).padding(28)
            VStack(spacing: 2) {
                Text(reading.periods.first?.word ?? "").font(.footnote).foregroundStyle(.secondary)
                Text(reading.periods.first?.place ?? "").font(.title2.weight(.semibold)).monospacedDigit()
            }
        }
        .frame(height: 240)
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Nuclides of the Delta")
        .accessibilityValue(reading.periods.first?.place ?? "")
    }

    private func circle(_ count: Int, running: Int, from: Double, to: Double) -> some View {
        Chart(0 ..< count, id: \.self) { index in
            SectorMark(angle: .value("Part", 1), innerRadius: .ratio(from), outerRadius: .ratio(to), angularInset: 1.5)
                .cornerRadius(4)
                .foregroundStyle(index == running ? AnyShapeStyle(.tint) : index < running ? AnyShapeStyle(.tint.opacity(0.45)) : AnyShapeStyle(.quaternary))
        }
        .chartLegend(.hidden)
    }
}
