import SwiftUI
import FractonicaKit

/// The process entry point. With `--snapshot <directory>` the app renders
/// its pictures and exits without ever showing a window (App/Snapshot), with
/// `--icon <directory>` it draws its own icon the same way; otherwise it
/// runs the SwiftUI app.
@main
enum FractonicaMain {
    @MainActor
    static func main() {
        let arguments = LaunchArguments.current
        TextRendering.useDeviceWeights()
        if let directory = arguments.snapshotDirectory {
            exit(SnapshotRunner.run(arguments, directory: directory))
        }
        if let directory = arguments.iconDirectory {
            exit(IconRenderer.run(arguments, directory: directory))
        }
        FractonicaApp.main()
    }
}

/// The Fractonica clock: one window, one model.
///
/// Nothing a user can reach here names an Earth unit: the window has no
/// title, and the menu speaks of levels, screens and the two modes only.
struct FractonicaApp: App {
    @State private var model = AppModel(arguments: .current)
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        let model = model
        WindowGroup {
            RootView()
                .environment(model)
                .onAppear {
                    model.start()
                    model.journal.activate()
                    model.live.activate()
                    model.fleet.activate()
                    model.watch.activate()
                    Task { await model.refillAlarms() }
                    model.openPinnedCall()
                    #if os(macOS)
                    model.attend(true)
                    // `--size`: a remembered window frame outranks the default
                    // size, so a pinned size is set on the window itself.
                    if let size = LaunchArguments.current.size {
                        DispatchQueue.main.async {
                            NSApp.windows.first { $0.isVisible }?.setContentSize(size)
                        }
                    }
                    #endif
                }
                #if os(macOS)
                .onDisappear { attendWindows() }
                #endif
                .onChange(of: scenePhase) { _, phase in
                    // The clock runs only while it can be seen, and so does
                    // the journal's link to its hub. The app is among the
                    // hub's devices while it is on screen.
                    if phase == .background {
                        model.stop()
                        model.followStandby(isShown: false)
                        model.journal.rest()
                        #if os(iOS)
                        model.live.rest()
                        #endif
                        model.watch.rest()
                        model.fleet.rest()
                        model.calls.rest()
                        AlarmRefill.ask(model.alarms)
                    } else {
                        model.start()
                        model.followStandby(isShown: true)
                        model.journal.activate()
                        model.live.activate()
                        model.fleet.activate()
                        model.watch.activate()
                    }
                    #if os(iOS)
                    // In front the app rings a node's call itself.
                    if phase == .active { model.calls.activate() }
                    #else
                    attendWindows()
                    #endif
                    // The alarms' queue is filled when the app comes to the
                    // front and when it leaves it.
                    if phase != .inactive { Task { await model.refillAlarms() } }
                }
                // A pairing link (`fractonica://pair?…`, what a hub's QR code
                // holds) fills the hub's form. It pairs nothing by itself.
                .onOpenURL { url in
                    if model.journal.take(link: url) { model.screen = .hub }
                }
                #if os(macOS)
                // Back from the system's settings, where a camera may have been allowed.
                .onReceive(NotificationCenter.default.publisher(for: NSApplication.didBecomeActiveNotification)) { _ in
                    model.live.activate()
                }
                // Narrow enough to tile into half of a laptop's screen: a
                // window narrower than it is wide gets the phone arrangement
                // (`LayoutClass.fitting`).
                .frame(minWidth: 360, minHeight: 560)
                #endif
        }
        #if os(macOS)
        .defaultSize(LaunchArguments.current.size ?? LayoutClass.desktop.designSize)
        .windowStyle(.hiddenTitleBar)
        #endif
        .commands { InstrumentCommands(model: model) }
        #if os(iOS)
        // The system may wake the app in the background now and then
        // (`AlarmRefill.ask`): the alarms' queue is filled then too.
        .backgroundTask(.appRefresh(AlarmModel.refillTask)) { await model.refillAlarms() }
        #endif
    }

    #if os(macOS)
    /// Says whether a window can be seen now, once what has just happened to
    /// one is over. A closed one has no scene that would tell of it, and the
    /// scene of one in the Dock is "inactive".
    private func attendWindows() {
        let model = model
        Task {
            try? await Task.sleep(for: .milliseconds(100))
            model.attend(NSApp.windows.contains { $0.isVisible && $0.canBecomeMain })
        }
    }
    #endif
}

/// The keyboard: ← → turn the limb, ⌘1 – ⌘9 and ⌘, choose a screen, ⌘E switches
/// between pure and Earth, ⌘0 returns to now, ⌘↩ focuses the instrument on
/// the rung the ladder or the lens is turned to.
struct InstrumentCommands: Commands {
    let model: AppModel

    var body: some Commands {
        CommandMenu("Instrument") {
            // While a text field has the keyboard the arrows move its caret.
            Button("Coarser") { model.step(by: -1) }
                .keyboardShortcut(.leftArrow, modifiers: [])
                .disabled(model.isTyping)
            Button("Finer") { model.step(by: 1) }
                .keyboardShortcut(.rightArrow, modifiers: [])
                .disabled(model.isTyping)
            Divider()
            // The tabs, then the five that CLOCK holds, each with its key.
            ForEach([Screen.now, .journal, .clock] + Screen.pentagon + [.boards, .settings], id: \.self) { screen in
                if let key = screen.key {
                    Button(screen.word.capitalized) { model.screen = screen }
                        .keyboardShortcut(KeyEquivalent(key), modifiers: .command)
                        .disabled(screen == .boards && !model.fleet.showsTab)
                }
            }
            Divider()
            Button(model.mode == .pure ? "Earth Mode" : "Pure Mode") { model.toggleMode() }
                .keyboardShortcut("e", modifiers: .command)
            Button("Return to Now") { model.returnToNow() }
                .keyboardShortcut("0", modifiers: .command)
                .disabled(model.isAtNow)
            #if os(macOS)
            // The live line's, for when the window is closed.
            Divider()
            Button("Stop What Is Live") { model.live.stop() }
                .keyboardShortcut(".", modifiers: .command)
                .disabled(model.live.live.isEmpty)
            #endif
            Divider()
            // The ladder's long press, for the keyboard: the instrument
            // focuses on the rung the ladder or the lens is turned to.
            Button("Focus Instrument on Rung") { model.focusOnRung() }
                .keyboardShortcut(.return, modifiers: .command)
                .disabled(model.isTyping || ![.ladder, .lens, .sequence, .nuclide].contains(model.screen) || !model.canFocusOnRung)
        }
    }
}

/// How the Mac rasterises text.
enum TextRendering {
    /// Turns off the Mac's font smoothing for this process, before anything
    /// is drawn. With it on, macOS thickens the stems of light text on a dark
    /// ground by about a fifth, and the thin engraved type of the design
    /// (drawn for, and matched on, iOS) comes out visibly heavier, on screen
    /// and in snapshots alike. Nothing is persisted: the value lives in the
    /// process's volatile argument domain, as if `-AppleFontSmoothing 0` had
    /// been passed on the command line.
    static func useDeviceWeights() {
        #if os(macOS)
        let defaults = UserDefaults.standard
        var domain = defaults.volatileDomain(forName: UserDefaults.argumentDomain)
        domain["AppleFontSmoothing"] = 0
        defaults.setVolatileDomain(domain, forName: UserDefaults.argumentDomain)
        #endif
    }
}
