import SwiftUI
import FractonicaKit

/// The classic visual's page for each screen. What it does not build itself
/// it carries from the instrument, under its own bar.
struct ClassicPages: View {
    @Environment(AppModel.self) private var model
    @Environment(\.designSpace) private var space
    let screen: Screen

    var body: some View {
        switch screen {
        case .now: ClassicNow()
        case .clock: ClassicSpringboard()
        case .ladder: ClassicLadder()
        case .lens: ClassicLens()
        case .wave: ClassicWave()
        case .sequence: ClassicSequence()
        case .nuclide: ClassicNuclide()
        case .journal: ClassicJournal()
        case .settings: ClassicSettings()
        case .hub, .alarms, .standby, .device, .boards, .board, .instrument: carried
        }
    }

    private var carried: some View {
        // The page behind this one, whichever is in front (a swipe back shows both).
        let behind: Screen? = switch screen {
        case .hub, .alarms, .standby, .device: .settings
        case .board: .boards
        case .instrument: .board
        default: nil
        }
        let metrics = ClassicMetrics(space: space)
        return ClassicPage(
            title: screen.word.capitalized, back: behind.map { page in (page.word.capitalized, { model.screen = page }) },
            showsMoment: false, carries: true, trailing: { ClassicModeButton() }
        ) {
            CarriedPage(screen: screen, top: metrics.top(strip: false), bottom: metrics.bottom)
        }
    }
}

// MARK: - CLOCK

/// CLOCK as a springboard: every screen of the app is an icon on it.
struct ClassicSpringboard: View {
    @Environment(AppModel.self) private var model
    @Environment(\.designSpace) private var space

    var body: some View {
        let metrics = ClassicMetrics(space: space)
        let screens = Screen.pentagon + [.now, .journal] + (model.fleet.showsTab ? [.boards] : []) + [.alarms, .standby, .hub, .device, .settings]
        // Rows of four, by hand: a still picture draws no lazy grid.
        let rows = stride(from: 0, to: screens.count, by: 4).map { Array(screens[$0 ..< min($0 + 4, screens.count)]) }
        VStack(spacing: 24) {
            ForEach(rows, id: \.self) { row in
                HStack(spacing: 0) {
                    ForEach(0 ..< 4, id: \.self) { column in
                        Group {
                            if row.indices.contains(column) { icon(row[column]) } else { Color.clear.frame(height: 1) }
                        }
                        .frame(maxWidth: .infinity)
                    }
                }
            }
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 10)
        .padding(.top, max(space.safeArea.top, 20) + 24)
        .padding(.bottom, metrics.bottom)
        .frame(maxWidth: ClassicMetrics.column)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(ClassicPaint.board)
    }

    private func icon(_ screen: Screen) -> some View {
        Button { model.screen = screen } label: {
            VStack(spacing: 6) {
                ClassicIcon(screen: screen).shadow(color: ClassicPaint.black.opacity(0.6), radius: 3, y: 2)
                Text(screen.word.capitalized)
                    .font(ClassicPaint.bold(12))
                    .foregroundStyle(ClassicPaint.white)
                    .shadow(color: ClassicPaint.black, radius: 1, y: 1)
                    .lineLimit(1)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(screen.word.capitalized)
        .accessibilityIdentifier("icon.\(screen.rawValue)")
        .help(screen.hint)
    }
}

// MARK: - LADDER

/// LADDER as a plain table: the 63 rungs under the headings of their bands.
struct ClassicLadder: View {
    @Environment(AppModel.self) private var model

    /// Rungs that follow one another in the same band.
    struct Section: Identifiable {
        let id: Int
        let band: Band
        var rungs: [RungReading]
    }

    static func sections(_ reading: LadderReading) -> [Section] {
        reading.rungs.reduce(into: []) { sections, rung in
            if sections.last?.band == rung.band {
                sections[sections.count - 1].rungs.append(rung)
            } else {
                sections.append(Section(id: rung.level.index, band: rung.band, rungs: [rung]))
            }
        }
    }

    var body: some View {
        let reading = LadderReading.read(model.clock, at: model.instant, earth: model.mode == .earth)
        let sections = ClassicLadder.sections(reading)
        ClassicPage(title: "Ladder", back: ("Clock", { model.screen = .clock })) {
            ClassicList(start: model.drawsStill ? nil : model.lensLevel.index) {
                ForEach(sections) { section in
                    SwiftUI.Section {
                        ForEach(section.rungs, id: \.level) { rung in
                            ClassicCell(
                                title: [rung.name, rung.unitName].compactMap { $0 }.joined(separator: "  "), detail: rung.caption,
                                value: rung.sizeWordings.last ?? "", earth: rung.earth?.period, leads: true, chosen: rung.level == model.lensLevel,
                                identifier: "rung.\(rung.level.index)"
                            ) { model.openLens(on: rung.level) }
                                .id(rung.level.index)
                        }
                    } header: { ClassicSectionHead(words: section.band.name.capitalized) }
                }
            }
        }
    }
}

/// A plain table on white that opens at one of its rows, its headings
/// staying at the top while their rows pass under them.
struct ClassicList<Content: View>: View {
    @Environment(AppModel.self) private var model
    /// The id of the row to open at.
    let start: Int?
    @ViewBuilder let content: () -> Content

    var body: some View {
        Group {
            if model.drawsStill {
                Scroll { VStack(spacing: 0) { content() } }
            } else {
                ScrollViewReader { reader in
                    ScrollView { LazyVStack(spacing: 0, pinnedViews: .sectionHeaders) { content() } }
                        .onAppear { if let start { reader.scrollTo(start, anchor: .center) } }
                }
            }
        }
        .frame(maxWidth: ClassicMetrics.column)
        .background(ClassicPaint.white)
        .frame(maxWidth: .infinity)
        .background(ClassicStripes())
    }
}

struct ClassicSectionHead: View {
    let words: String
    var trailing = ""

    var body: some View {
        HStack {
            Text(words)
            Spacer()
            Text(trailing)
        }
        .font(ClassicPaint.bold(16))
        .pressedIntoBar()
        .lineLimit(1)
        .padding(.horizontal, 12)
        .frame(height: 24)
        .background(ClassicPaint.section)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel([words, trailing].filter { !$0.isEmpty }.joined(separator: ", "))
        .accessibilityAddTraits(.isHeader)
    }
}

// MARK: - LENS

/// LENS as a card of the address book: the rung's name, then its facts in groups.
struct ClassicLens: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        let reading = LensReading.read(model.clock, at: model.instant, level: model.lensLevel, zone: model.mode == .earth ? model.timeZone : nil)
        let origin = model.lensOrigin
        ClassicPage(title: reading.rung.level.title, back: (origin.word.capitalized, { model.closeLens() }), trailing: {
            ClassicBarButton(mark: "chevron.up", identifier: "lens.coarser", spoken: "Coarser") { model.step(by: -1) }
            ClassicBarButton(mark: "chevron.down", identifier: "lens.finer", spoken: "Finer") { model.step(by: 1) }
        }) {
            ClassicTable {
                head(reading)
                ClassicGroup(note: "\(reading.prefixLabel) = \(reading.prefix.last ?? "")") {
                    ForEach(reading.rows, id: \.label) { row in
                        ClassicCell(title: row.label, value: row.pure.first ?? "", earth: row.earth.first, stacks: true)
                    }
                }
                if let ring = reading.ring {
                    ClassicGroup(heading: "Thresholds") {
                        ForEach(ring.thresholds, id: \.quarter) { row in
                            ClassicCell(title: row.quarter.name, value: row.span ?? "", earth: row.earth, checked: row.isNext)
                        }
                    }
                }
                ClassicGroup(heading: reading.travelTitle) {
                    ForEach(reading.media, id: \.name) { medium in
                        ClassicCell(title: medium.name, value: "\(medium.span) \(medium.word)", earth: medium.earth)
                    }
                }
                if model.canFocusOnRung {
                    ClassicButton(title: "Show on Now", identifier: "lens.focus") {
                        model.focusOnRung()
                        model.screen = .now
                    }
                    .padding(.horizontal, 10)
                }
            }
        }
    }

    private func head(_ reading: LensReading) -> some View {
        HStack(spacing: 14) {
            Text(reading.rung.name)
                .font(ClassicPaint.bold(30))
                .foregroundStyle(ClassicPaint.value)
                .minimumScaleFactor(0.5)
                .lineLimit(1)
                .frame(width: 66, height: 66)
                .background(RoundedRectangle(cornerRadius: 6).fill(ClassicPaint.white))
                .overlay(RoundedRectangle(cornerRadius: 6).stroke(ClassicPaint.rule, lineWidth: 1))
            VStack(alignment: .leading, spacing: 3) {
                Text(reading.rung.level.title).font(ClassicPaint.bold(22)).foregroundStyle(ClassicPaint.text)
                Text(reading.ordinalLine).font(ClassicPaint.font(14))
                Text(reading.kindLine).font(ClassicPaint.font(14))
                if let epithet = reading.epithet { Text(epithet.text).font(ClassicPaint.bold(14)) }
            }
            .foregroundStyle(ClassicPaint.heading)
            .shadow(color: ClassicPaint.white, radius: 0, y: 1)
        }
        .padding(.horizontal, 20)
        .accessibilityElement(children: .combine)
    }
}

// MARK: - SEQUENCE

/// SEQUENCE as the address book: the Helions of a Nuclide by name, under
/// their ζ, with the strip of the ζ at the right edge.
struct ClassicSequence: View {
    @Environment(AppModel.self) private var model
    /// The ζ the strip was last touched at.
    @State private var wanted: Int?

    var body: some View {
        let reading = SequenceReading.read(model.clock, at: model.instant)
        let running = reading.running
        let groups = Dictionary(grouping: reading.entries.indices, by: { reading.entries[$0].group }).sorted { $0.key < $1.key }
        ClassicPage(title: "Sequence", back: ("Clock", { model.screen = .clock })) {
            ScrollViewReader { reader in
                ClassicList(start: model.drawsStill ? nil : running) {
                    ForEach(groups, id: \.key) { _, indices in
                        SwiftUI.Section {
                            ForEach(indices, id: \.self) { index in
                                let entry = reading.entries[index]
                                ClassicCell(
                                    title: entry.closing ?? entry.name, detail: entry.meaning, value: entry.term,
                                    earth: model.mode == .earth ? EarthText.when(entry.start, from: model.instant, zone: model.timeZone, seconds: false) : nil,
                                    chosen: index == running, identifier: "name.\(entry.number)")
                                    .padding(.trailing, 18)
                                    .background(ClassicPaint.white)
                                    .id(index)
                            }
                        } header: { ClassicSectionHead(words: "\(reading.groupLetter) \(reading.entries[indices[0]].groupPlace)") }
                    }
                }
                .overlay(alignment: .trailing) { strip(groups.map(\.value)) { reader.scrollTo($0, anchor: .top) } }
            }
        }
    }

    /// The ζ as the letters down the edge of an address book: a finger that
    /// slides along them turns the list.
    private func strip(_ groups: [[Int]], _ turn: @escaping (Int) -> Void) -> some View {
        GeometryReader { box in
            VStack(spacing: 0) {
                ForEach(groups.indices, id: \.self) { group in
                    Text("\(group + 1)")
                        .font(ClassicPaint.bold(12))
                        .foregroundStyle(ClassicPaint.heading)
                        .frame(maxHeight: .infinity)
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .contentShape(Rectangle())
            .gesture(DragGesture(minimumDistance: 0).onChanged { touch in
                guard !groups.isEmpty, box.size.height > 0 else { return }
                let group = min(max(Int(touch.location.y / box.size.height * CGFloat(groups.count)), 0), groups.count - 1)
                guard group != wanted, let first = groups[group].first else { return }
                wanted = group
                turn(first)
            }.onEnded { _ in wanted = nil })
        }
        .frame(width: 24)
        .padding(.vertical, 40)
        .frame(maxWidth: ClassicMetrics.column, alignment: .trailing)
        .accessibilityHidden(true)
    }
}

// MARK: - NUCLIDE

/// NUCLIDE as a page of downloads: each period with the bar of how far it has run.
struct ClassicNuclide: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        let reading = NuclideReading.read(model.clock, at: model.instant)
        ClassicPage(title: "Nuclide", back: ("Clock", { model.screen = .clock })) {
            ClassicTable {
                stops(reading).frame(height: 230).frame(maxWidth: .infinity)
                ClassicGroup(note: reading.clearing ? "This ζ clears the fan" : "This ζ fills the fan") {
                    ForEach(reading.periods, id: \.letter) { period in
                        VStack(alignment: .leading, spacing: 7) {
                            HStack {
                                Text("\(period.letter)  \(period.word)").font(ClassicPaint.bold(17)).foregroundStyle(ClassicPaint.text)
                                Spacer()
                                Text(period.place).font(ClassicPaint.font(16)).foregroundStyle(ClassicPaint.value)
                            }
                            ClassicProgress(part: period.phase)
                        }
                        .padding(.horizontal, 11)
                        .padding(.vertical, 10)
                        .overlay(alignment: .bottom) { ClassicPaint.rule.opacity(0.7).frame(height: 1) }
                        .accessibilityElement(children: .ignore)
                        .accessibilityLabel(period.word)
                        .accessibilityValue(period.place)
                    }
                }
            }
        }
    }

    /// The Nuclides of the Delta round a dial, the running one lit, and the
    /// Helions of its ζ as the petals inside.
    private func stops(_ reading: NuclideReading) -> some View {
        Canvas { context, size in
            guard reading.stops > 0 else { return }
            let centre = CGPoint(x: size.width / 2, y: size.height / 2), radius = min(size.width, size.height) / 2 - 16
            func place(_ index: Int, of count: Int, _ radius: CGFloat) -> CGPoint {
                let turn = 2 * CGFloat.pi * CGFloat(index) / CGFloat(count)
                return CGPoint(x: centre.x + radius * sin(turn), y: centre.y - radius * cos(turn))
            }
            func ball(_ at: CGPoint, _ radius: CGFloat, _ paint: GraphicsContext.Shading) {
                let circle = Path(ellipseIn: CGRect(x: at.x - radius, y: at.y - radius, width: 2 * radius, height: 2 * radius))
                context.fill(circle, with: paint)
                context.stroke(circle, with: .color(ClassicPaint.rule), lineWidth: 1)
                // The light a glass ball has at its top.
                context.fill(Path(ellipseIn: CGRect(x: at.x - radius * 0.6, y: at.y - radius * 0.85, width: radius * 1.2, height: radius * 0.8)),
                             with: .color(ClassicPaint.white.opacity(0.45)))
            }
            for stop in 0 ..< reading.stops {
                let lit = stop == reading.stop
                ball(place(stop, of: reading.stops, radius), lit ? 14 : 10, .color(lit ? ClassicPaint.earth : ClassicPaint.white))
            }
            for region in 0 ..< reading.regions {
                let lit = reading.wholeRegions.contains(region) || region == reading.region
                ball(place(region, of: reading.regions, radius * 0.55), 7, .color(lit ? ClassicPaint.value : ClassicPaint.white))
            }
        }
        .accessibilityElement()
        .accessibilityLabel("Nuclides of the Delta")
        .accessibilityValue(reading.periods.first?.place ?? "")
    }
}

/// How far something has run, as a glossy bar.
struct ClassicProgress: View {
    let part: Double

    var body: some View {
        GeometryReader { box in
            ZStack(alignment: .leading) {
                Capsule().fill(ClassicPaint.white)
                Capsule().fill(ClassicPaint.buttonLit).frame(width: max(box.size.width * min(max(part, 0), 1), 9))
            }
            .overlay(Capsule().stroke(ClassicPaint.rule, lineWidth: 1))
        }
        .frame(height: 9)
        .accessibilityHidden(true)
    }
}

// MARK: - SETTINGS

struct ClassicSettings: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        ClassicPage(title: "Settings", showsMoment: false, trailing: { EmptyView() }) {
            ClassicTable {
                ClassicGroup {
                    ClassicSwitch(title: "Earth", isOn: model.mode == .earth, identifier: "mode") { model.setMode($0 ? .earth : .pure) }
                }
                ClassicGroup {
                    ForEach(SettingsLine.read(model), id: \.screen) { line in
                        ClassicCell(icon: line.screen, title: line.screen.word.capitalized, value: line.state, leads: true,
                                    identifier: "settings.\(line.screen.rawValue)") { model.screen = line.screen }
                    }
                }
                ClassicGroup(heading: "Visual") {
                    ForEach(Visual.allCases, id: \.self) { visual in
                        ClassicCell(title: visual.word.capitalized, checked: visual == model.visual,
                                    identifier: "visual.\(visual.rawValue)") { model.setVisual(visual) }
                    }
                }
            }
        }
    }
}
