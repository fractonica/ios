import SwiftUI
import FractonicaKit

/// The root of the app: fits the design into the window, shows the current
/// screen, and lays the shared chrome over it.
///
/// It is the one place that measures the screen: it builds a ``DesignSpace``
/// from its size and puts it, and the theme, in the environment. Screens are
/// cross-faded over 240 ms (DESIGN.md §10).
struct RootView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @FocusState private var hasKeyboard: Bool
    /// The swipe from the left edge that goes a step back.
    @State private var swipe = BackSwipe()

    var body: some View {
        GeometryReader { proxy in
            let space = DesignSpace(viewSize: proxy.size, layout: model.forcedLayout, safeArea: proxy.safeAreaInsets)
            // While a swipe goes back, the screen behind stands under the
            // one in front. It keeps its identity when it takes its place.
            let screens = [swipe.isMoving ? model.screenBehind : nil, model.screen].compactMap { $0 }
            ZStack {
                ForEach(screens, id: \.self) { shown in
                    let isFront = shown == model.screen
                    screen(shown)
                        .background(swipe.isMoving ? model.theme.palette.void : .clear)
                        .overlay(alignment: .leading) {
                            if isFront, swipe.isMoving { model.theme.palette.etch2.frame(width: 1) }
                        }
                        .offset(x: isFront ? swipe.travel : swipe.behind(width: proxy.size.width))
                        .zIndex(isFront ? 1 : 0)
                        .allowsHitTesting(!swipe.isMoving)
                        .accessibilityHidden(!isFront)
                        .transition(.opacity)
                }
                #if os(iOS)
                // Under the chrome, so that its marks keep the whole of their places.
                if model.screenBehind != nil || swipe.isMoving {
                    BackEdge(swipe: $swipe, width: proxy.size.width) { model.goBack() }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .zIndex(2)
                }
                #endif
                NavigationChrome(travel: swipe.travel)
                    .zIndex(3)
                ReturnMark()
                    .zIndex(3)
                LiveMark()
                    .zIndex(3)
                IdentityMark()
                    .zIndex(4)
                #if os(iOS)
                TouchWatch { model.saver.touch() }
                    .frame(width: 0, height: 0)
                #endif
            }
            #if os(iOS)
            .fullScreenCover(item: watched) { story in
                StoryCover(story: story) { model.watched = nil }
                    .leavesBySwipe { model.watched = nil }
                    .carriesLiveLine(model.live, model.theme)
                    .showsIdentity(model, model.theme, space)
                    .environment(model)
                    .environment(\.theme, model.theme)
            }
            .fullScreenCover(isPresented: isFull) {
                if let target = model.watch.target {
                    WatchCover(target: target) { model.watch.isFull = false }
                        .leavesBySwipe { model.watch.isFull = false }
                        .carriesLiveLine(model.live, model.theme)
                        .showsIdentity(model, model.theme, space)
                        .environment(model)
                        .environment(\.theme, model.theme)
                }
            }
            #else
            // A window has no cover: the story, or a camera's picture, fills it.
            .accessibilityHidden(isCovered)
            .overlay {
                if let story = model.watched {
                    StoryCover(story: story) { model.watched = nil }
                        .transition(.opacity)
                } else if model.watch.isFull, let target = model.watch.target {
                    WatchCover(target: target) { model.watch.isFull = false }
                        .transition(.opacity)
                }
            }
            .overlay {
                if model.saver.isUp {
                    SaverView().transition(.opacity)
                }
            }
            .animation(.easeInOut(duration: 0.24), value: model.saver.isUp)
            .carriesCall(model, isUnderASheet: model.live.takers.contains(.entry))
            #endif
            .environment(\.designSpace, space)
            .animation(Motion.screen.animation(reduceMotion: reduceMotion), value: model.screen)
            .onChange(of: space.layout, initial: true) { _, layout in
                model.layout = layout
            }
            // The boards' link is open only while one of their screens is shown.
            .onChange(of: model.screen.tab == .boards, initial: true) { _, shown in
                model.fleet.isWatched = shown
            }
            // A camera is watched while its page is shown.
            .onChange(of: model.watchable, initial: true) { _, target in model.watch.show(target) }
            // What another hub was taking is none of this one's.
            .onChange(of: model.fleet.standing?.client) { _, _ in model.watch.belongs() }
            // A call stands over whatever is shown (on iOS in a window of its
            // own), and has the sound to itself.
            .onChange(of: model.calls.session?.id, initial: true) { _, call in
                if call != nil { model.live.hold(.call) } else { model.live.giveBack(.call) }
                #if os(iOS)
                CallWindow.shared.show(model.calls.session, model)
                #endif
            }
            .onChange(of: model.isInterrupted, initial: true) { _, now in model.watch.isHushed = now }
            // Another had the cameras when a node rang: it rings now.
            .onChange(of: model.live.isFilming) { _, filming in
                if !filming { model.calls.look() }
            }
            #if os(iOS)
            // What the hub puts on the screen has a window of its own too, under a call's.
            .onChange(of: [model.fleet.device.screen?.isNeeded, model.fleet.device.screen?.isUp], initial: true) { _, _ in
                if let screen = model.fleet.device.screen { ScreenWindow.shared.follow(screen, model) }
            }
            .onChange(of: model.mode, initial: true) { _, mode in model.fleet.device.screen?.isEarth = mode == .earth }
            #endif
            // The screen saver, and standby, which brings it back.
            .onChange(of: model.saver.isUp, initial: true) { _, _ in SaverWindow.shared.follow(model) }
            .onChange(of: model.standby.isOn, initial: true) { _, _ in model.followStandby(isShown: true) }
            .onChange(of: model.standby.settings) { _, _ in model.calls.standbyChanged() }
            // Unpaired, or no longer allowed: there is nothing left to show there.
            .onChange(of: model.fleet.showsTab) { _, shows in
                if !shows, model.screen.tab == .boards { model.screen = .settings }
            }
        }
        .environment(\.theme, model.theme)
        .background(model.theme.palette.void)
        .ignoresSafeArea()
        // The arrow keys turn the limb (DESIGN.md §8).
        .focusable()
        .focusEffectDisabled()
        .focused($hasKeyboard)
        // On the ladder and the sequence they turn the wheel (↑ ↓ too), on
        // the lens its limb.
        // On the wave ↑ ↓ step the selected tumbler of the stamp (↑: the
        // value above) and ⌥← ⌥→ select the tumbler beside it.
        .onKeyPress(keys: [.leftArrow, .rightArrow]) { press in
            let steps = press.key == .leftArrow ? -1 : 1
            if model.screen == .wave, press.modifiers.contains(.option) {
                model.selectStampField(by: steps)
                return .handled
            }
            return step(steps)
        }
        .onKeyPress(.upArrow) { vertical(-1) }
        .onKeyPress(.downArrow) { vertical(1) }
        // Return opens the lens on the ladder's rung; Escape goes a step back.
        .onKeyPress(.return) {
            guard model.screen == .ladder else { return .ignored }
            model.openLens(on: model.lensLevel)
            return .handled
        }
        .onKeyPress(.escape) {
            if model.watched != nil {
                model.watched = nil
                return .handled
            }
            if model.watch.isFull {
                model.watch.isFull = false
                return .handled
            }
            guard model.screenBehind != nil else { return .ignored }
            model.goBack()
            return .handled
        }
        .onAppear { hasKeyboard = true }
        // When a text field gives the keyboard back, the keys are ours again.
        .onChange(of: model.isTyping) { _, typing in
            if !typing { hasKeyboard = true }
        }
        #if os(iOS)
        // The system status bar is hidden in both modes: in pure mode it
        // would show a clock time, and in Earth mode the device's real time
        // above an instrument that may show another moment (the Earth date
        // line already carries the civil time of the moment shown).
        .statusBarHidden(true)
        .persistentSystemOverlays(.hidden)
        #endif
    }

    private var watched: Binding<WatchedStory?> {
        Binding(get: { model.watched }, set: { model.watched = $0 })
    }

    private var isFull: Binding<Bool> {
        Binding(get: { model.watch.isFull && model.watch.target != nil }, set: { model.watch.isFull = $0 })
    }

    /// Something fills the screen over the app's own.
    private var isCovered: Bool { model.watched != nil || model.watch.isFull || model.saver.isUp || model.calls.session != nil }

    private func step(_ steps: Int) -> KeyPress.Result {
        guard !isCovered else { return .ignored }
        model.step(by: steps)
        return .handled
    }

    private func vertical(_ steps: Int) -> KeyPress.Result {
        guard !isCovered else { return .ignored }
        if model.screen == .wave {
            model.stepStamp(by: steps)
        } else {
            model.step(by: steps)
        }
        return .handled
    }

    @ViewBuilder
    private func screen(_ shown: Screen) -> some View {
        switch shown {
        case .now: NowScreen()
        case .ladder: LadderScreen()
        case .lens: LensScreen()
        case .wave: WaveScreen()
        case .sequence: SequenceScreen()
        case .nuclide: NuclideScreen()
        case .journal: JournalScreen()
        case .hub: HubScreen()
        case .alarms: AlarmsScreen()
        case .standby: StandbyScreen()
        case .device: DeviceScreen()
        case .clock: ClockScreen()
        case .settings: SettingsScreen()
        case .boards: BoardsScreen(depth: 0)
        case .board: BoardsScreen(depth: 1)
        case .instrument: BoardsScreen(depth: 2)
        }
    }
}
