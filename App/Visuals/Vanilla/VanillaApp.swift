import SwiftUI
import FractonicaInstruments
import FractonicaKit

// The vanilla visual: nothing here is drawn that the system has. Tabs,
// stacks, forms, charts, sliders, search fields and swipes are SwiftUI's
// own, so the app looks as the installed system does (glass from iOS 26 on)
// and follows its light, its tint and its text size.

/// Where a screen of the app stands among the tabs and their stacks.
struct VanillaPlace: Equatable {
    let tab: Screen
    /// What is pushed over the tab's own page, in order.
    let path: [Screen]

    /// The lens belongs to the stack it was opened from, so that its back
    /// button leads there.
    static func of(_ screen: Screen, lensOrigin: Screen) -> VanillaPlace {
        switch screen {
        case .lens:
            if lensOrigin == .now { return VanillaPlace(tab: .now, path: [.lens]) }
            let under = lensOrigin.isOfPentagon && lensOrigin != .lens ? [lensOrigin] : []
            return VanillaPlace(tab: .clock, path: under + [.lens])
        case .instrument: return VanillaPlace(tab: .boards, path: [.board, .instrument])
        default: return VanillaPlace(tab: screen.tab, path: screen == screen.tab ? [] : [screen])
        }
    }
}

/// The whole app in this visual: the system's tab bar, a stack in each tab.
struct VanillaApp: View {
    @Environment(AppModel.self) private var model
    /// What each tab had pushed when it was last in front.
    @State private var left: [Screen: [Screen]] = [:]

    var body: some View {
        let place = VanillaPlace.of(model.screen, lensOrigin: model.lensOrigin)
        TabView(selection: Binding(get: { place.tab }, set: { choose($0, from: place) })) {
            ForEach(Screen.tabs(boards: model.fleet.showsTab), id: \.self) { tab in
                stack(tab, place)
                    .tabItem { Label(tab.word.capitalized, systemImage: tab.symbol) }
                    .tag(tab)
            }
        }
        .onChange(of: place, initial: true) { _, place in left[place.tab] = place.path }
    }

    /// A tab that is pressed shows what it had pushed; pressed again, its own page.
    private func choose(_ tab: Screen, from place: VanillaPlace) {
        guard tab != place.tab, tab == .clock, let last = left[tab]?.last, last != .lens else { return model.screen = tab }
        model.screen = last
    }

    @ViewBuilder private func stack(_ tab: Screen, _ place: VanillaPlace) -> some View {
        Group {
            if tab == .journal {
                VanillaJournal()
            } else {
                NavigationStack(path: Binding(
                    get: { place.tab == tab ? place.path : left[tab] ?? [] },
                    set: { path in
                        // Only the stack in front is turned by a person.
                        if place.tab == tab, path != place.path { model.screen = path.last ?? tab }
                    }
                )) {
                    VanillaPage(screen: tab).navigationDestination(for: Screen.self) { VanillaPage(screen: $0) }
                }
            }
        }
        .safeAreaInset(edge: .bottom, spacing: 0) { VanillaLive() }
    }
}

/// What streams to the hub now, and STOP, over every tab bar.
private struct VanillaLive: View {
    @Environment(AppModel.self) private var model
    @Environment(\.theme) private var theme

    var body: some View {
        if !model.live.live.isEmpty {
            LiveLine(words: LiveInstrument.words(model.live.live), scribe: Scribe(sheet: theme), open: { model.screen = .device }, stop: { model.live.stop() })
                .padding(.horizontal)
                .frame(height: 44)
                .background(.bar)
        }
    }
}

private struct VanillaPage: View {
    let screen: Screen

    var body: some View {
        page.navigationTitle(screen.word.capitalized)
    }

    @ViewBuilder private var page: some View {
        switch screen {
        case .now: VanillaNow()
        case .clock: VanillaClock()
        case .ladder: VanillaLadder()
        case .lens: VanillaLens()
        case .wave: VanillaWave()
        case .sequence: VanillaSequence()
        case .nuclide: VanillaNuclide()
        case .journal: VanillaJournal()
        case .settings: VanillaSettings()
        case .hub: VanillaHub()
        case .alarms: VanillaAlarms()
        case .standby: VanillaStandby()
        case .device: VanillaDevice()
        case .boards: VanillaBoards()
        case .board: VanillaBoard()
        case .instrument: VanillaInstrument()
        }
    }
}

// MARK: - Pieces

extension Screen {
    /// The system's symbol for the screen.
    var symbol: String {
        switch self {
        case .now: return "globe.europe.africa.fill"
        case .journal: return "book.pages.fill"
        case .clock: return "clock.fill"
        case .settings: return "gear"
        case .ladder: return "list.number"
        case .lens: return "magnifyingglass"
        case .wave: return "water.waves"
        case .sequence: return "person.2.fill"
        case .nuclide: return "atom"
        case .hub: return "point.3.connected.trianglepath.dotted"
        case .alarms: return "alarm.fill"
        case .standby: return "moon.stars.fill"
        case .device: return "iphone"
        case .boards, .board, .instrument: return "cpu.fill"
        }
    }
}

/// A row that leads on, with the system's chevron.
struct VanillaLink<Content: View>: View {
    let identifier: String
    let action: () -> Void
    @ViewBuilder let content: () -> Content

    var body: some View {
        Button(action: action) {
            HStack {
                content()
                Spacer(minLength: 8)
                Image(systemName: "chevron.forward").font(.footnote.weight(.semibold)).foregroundStyle(.tertiary).accessibilityHidden(true)
            }
            .contentShape(Rectangle())
        }
        .foregroundStyle(.primary)
        .accessibilityIdentifier(identifier)
    }
}

/// A symbol in white on its rounded square, as the system's Settings sets them.
struct VanillaIcon: View {
    let screen: Screen

    var body: some View {
        Image(systemName: screen.symbol)
            .font(.system(size: 15, weight: .medium))
            .foregroundStyle(SystemColor.onIcon)
            .frame(width: 30, height: 30)
            .background(SystemColor.icon(screen).gradient, in: RoundedRectangle(cornerRadius: 7, style: .continuous))
            .accessibilityHidden(true)
    }
}

/// A word and its value; in Earth mode the translation under it.
struct VanillaFact: View {
    let label: String
    let value: String
    var earth: String?
    var identifier = ""

    var body: some View {
        LabeledContent {
            VStack(alignment: .trailing, spacing: 2) {
                Text(value).monospacedDigit()
                if let earth, !earth.isEmpty { Text(Ink.earth(earth)).font(.footnote) }
            }
            .multilineTextAlignment(.trailing)
        } label: { Text(label) }
        .accessibilityElement(children: .combine)
        .accessibilityIdentifier(identifier)
    }
}

/// How far a cycle has run. The system would say it in per cent, which the
/// clock does not have: its place is said instead.
struct VanillaProgress: View {
    let part: Double
    let place: String

    var body: some View {
        ProgressView(value: min(max(part, 0), 1)).accessibilityLabel("Phase").accessibilityValue(place)
    }
}

/// The mode, and the way back to the present while another moment is shown.
struct VanillaMomentBar: ToolbarContent {
    let model: AppModel

    var body: some ToolbarContent {
        ToolbarItem(placement: .primaryAction) {
            Toggle(isOn: Binding(get: { model.mode == .earth }, set: { model.setMode($0 ? .earth : .pure) })) {
                Label("Earth", systemImage: "globe")
            }
            .accessibilityIdentifier("mode")
        }
        if !model.isAtNow {
            ToolbarItem(placement: .cancellationAction) {
                Button("Now") { model.returnToNow() }
                    .accessibilityLabel("Return to now")
                    .accessibilityIdentifier("return.now")
            }
        }
    }
}

extension View {
    /// The title in the bar itself, where a page is one of many like it.
    func vanillaInlineTitle() -> some View {
        #if os(iOS)
        navigationBarTitleDisplayMode(.inline)
        #else
        self
        #endif
    }

    /// The bar of a page of the clock.
    func vanillaMoment(_ model: AppModel) -> some View { toolbar { VanillaMomentBar(model: model) } }
}

/// The level the app is turned to, chosen from a menu.
struct VanillaLevelPicker: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        Picker("Period", selection: Binding(get: { model.focus }, set: { model.setFocus($0) })) {
            ForEach(Level.all.filter { AppModel.focusRange.contains($0.index) }, id: \.self) { level in
                Text("\(level.name)  \(level.title)").tag(level)
            }
        }
        .accessibilityIdentifier("level")
    }
}

/// The cycle the app is turned to on the system's slider: sliding it moves
/// through time, inside that cycle for as long as it is held.
struct VanillaSlide: View {
    @Environment(AppModel.self) private var model
    let cycle: Cycle
    @State private var held: Instant?

    var body: some View {
        Slider(
            value: Binding(get: { cycle.phase.value }, set: { phase in
                let start = held ?? cycle.start
                held = start
                model.scrub(to: WaveTrack.instant(in: model.clock, level: cycle.level, from: start, movedBy: phase))
            }),
            // Short of the very end, which is the next cycle's start.
            in: 0 ... 0.9999
        ) { Text(cycle.level.title) } onEditingChanged: { if !$0 { held = nil } }
        .accessibilityValue(cycle.placeText)
        .accessibilityIdentifier("now.slide")
    }
}
