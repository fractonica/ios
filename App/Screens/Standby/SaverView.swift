import SwiftUI
import FractonicaInstruments
import FractonicaKit

/// The screen saver as it is seen: one face at a time on the darkest ground,
/// faded in, left standing for a while and faded out, the next one at
/// another place (docs/design/standby.md, S1 to S6).
struct SaverView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.theme) private var theme
    @State private var index = 0
    @State private var isLit = false

    var body: some View {
        let showing = model.saver.showing(index)
        ZStack {
            theme.palette.void.ignoresSafeArea()
            SaverFace(showing: showing)
                .opacity(isLit || model.drawsStill ? 1 : 0)
        }
        .contentShape(Rectangle())
        // The first touch ends it, wherever and however it moves on.
        .gesture(DragGesture(minimumDistance: 0).onChanged { _ in model.saver.end() })
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Screen saver")
        .accessibilityValue(showing.variant.rawValue)
        .accessibilityHint("Press to end it")
        .accessibilityAddTraits(.isButton)
        .accessibilityAction { model.saver.end() }
        .accessibilityIdentifier("saver")
        .onAppear { Awake.shared.set(.saver, true) }
        .onDisappear { Awake.shared.set(.saver, false) }
        .task { await turn() }
    }

    /// One face after another until it is ended.
    private func turn() async {
        let fade = SaverModel.fade
        let stands = StoryFilming.flavon(model.clock, from: model.callNow) * Double(SaverModel.showsFlavons)
        while !Task.isCancelled {
            withAnimation(.easeInOut(duration: fade)) { isLit = true }
            guard model.saver.only == nil else { return }
            try? await Task.sleep(for: .seconds(stands - fade))
            guard !Task.isCancelled else { return }
            withAnimation(.easeInOut(duration: fade)) { isLit = false }
            try? await Task.sleep(for: .seconds(fade))
            guard !Task.isCancelled else { return }
            index += 1
            // The next face is laid out in the dark before it is lit.
            try? await Task.sleep(for: .milliseconds(100))
        }
    }
}

/// One face at its place, redrawn as often as something in it moves.
struct SaverFace: View {
    @Environment(AppModel.self) private var model
    @Environment(\.theme) private var theme
    @Environment(\.displayScale) private var displayScale
    let showing: SaverShowing

    var body: some View {
        let clock = model.clock, zone = model.mode == .earth ? model.timeZone : nil, theme = theme, displayScale = displayScale, showing = showing
        // The reading counts Blinks and the glyphs' figures finer still; the others move within minutes.
        let pause = showing.variant == .reading || showing.variant == .glyphs ? 0.1 : 1
        GeometryReader { box in
            let place = SaverFace.place(showing, on: box.size)
            TimelineView(.periodic(from: .now, by: pause)) { _ in
                let instant = model.callNow
                Canvas { context, _ in
                    context.translateBy(x: place.center.x, y: place.center.y)
                    context.scaleBy(x: place.scale, y: place.scale)
                    var ink = Ink(
                        context: context, theme: theme, layout: place.wide ? .desktop : .phone, pixelsPerPoint: place.scale * displayScale,
                        pixelOrigin: CGPoint(x: place.center.x * displayScale, y: place.center.y * displayScale))
                    MainActor.assumeIsolated {
                        SaverRenderer.draw(showing.variant, clock, at: instant, zone: zone, wide: place.wide, in: &ink)
                    }
                }
            }
        }
    }

    /// Where a face stands on a display, and how large: within it by a margin.
    static func place(_ showing: SaverShowing, on display: CGSize) -> (center: CGPoint, scale: CGFloat, wide: Bool) {
        let wide = display.width > display.height, size = SaverRenderer.size(showing.variant, wide: wide), margin = min(display.width, display.height) * 0.03
        let room = CGSize(width: max(display.width - 2 * margin, 1), height: max(display.height - 2 * margin, 1))
        let scale = min(room.width / size.width, room.height / size.height) * showing.scale
        let free = CGSize(width: (room.width - size.width * scale) / 2, height: (room.height - size.height * scale) / 2)
        return (CGPoint(x: display.width / 2 + showing.x * free.width, y: display.height / 2 + showing.y * free.height), scale, wide)
    }
}

#if os(iOS)
/// The window the saver is shown in: over everything of the app, whatever
/// covers a screen too, and under a call and what the hub puts on the screen.
@MainActor
final class SaverWindow {
    static let shared = SaverWindow()
    private var window: UIWindow?
    private weak var before: UIWindow?

    private static let level = UIWindow.Level(UIWindow.Level.normal.rawValue + 0.5)

    func follow(_ model: AppModel) {
        if model.saver.isUp { rise(model) } else { fall() }
    }

    private func rise(_ model: AppModel) {
        guard window == nil else { return }
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        guard let scene = scenes.first(where: { $0.activationState == .foregroundActive }) ?? scenes.first else { return }
        let window = UIWindow(windowScene: scene)
        window.windowLevel = SaverWindow.level
        let controller = SaverController(rootView: SaverCover(model: model))
        controller.ends = { model.saver.end() }
        window.rootViewController = controller
        controller.view.backgroundColor = .clear
        window.alpha = 0
        window.isHidden = false
        before = scene.windows.first { $0 !== window && $0.isKeyWindow }
        // A call and the hub's page keep the keys: their windows stand over this one.
        if before?.windowLevel ?? .normal < SaverWindow.level {
            before?.endEditing(true)
            window.makeKey()
            controller.becomeFirstResponder()
        }
        self.window = window
        UIView.animate(withDuration: 0.24) { window.alpha = 1 }
    }

    private func fall() {
        guard let window else { return }
        self.window = nil
        if window.isKeyWindow { before?.makeKey() }
        // What the finger still does goes to nobody until it is lifted.
        UIView.animate(withDuration: 0.24) { window.alpha = 0 } completion: { _ in
            window.isHidden = true
            window.rootViewController = nil
        }
    }
}

/// No Earth clock over it either (AGENTS.md, rule 3), and any key ends it.
private final class SaverController: UIHostingController<SaverCover> {
    var ends: (() -> Void)?
    override var prefersStatusBarHidden: Bool { true }
    override var prefersHomeIndicatorAutoHidden: Bool { true }
    override var canBecomeFirstResponder: Bool { true }
    override func pressesBegan(_ presses: Set<UIPress>, with event: UIPressesEvent?) { ends?() }
}

private struct SaverCover: View {
    let model: AppModel

    var body: some View {
        GeometryReader { box in
            SaverView()
                .carriesLiveLine(model.live, model.coverTheme)
                .showsIdentity(model, model.coverTheme, DesignSpace(viewSize: box.size, layout: model.forcedLayout, safeArea: box.safeAreaInsets))
        }
        .background(model.coverTheme.palette.void.ignoresSafeArea())
        .persistentSystemOverlays(.hidden)
        .environment(model)
        .environment(\.theme, model.coverTheme)
    }
}

/// Notes every touch in the app's window and takes none of them: the saver
/// comes back by itself when there was none for a while (D12).
struct TouchWatch: UIViewRepresentable {
    let touched: @MainActor () -> Void

    func makeUIView(context: Context) -> Watcher { Watcher(touched) }
    func updateUIView(_ view: Watcher, context: Context) {}

    final class Watcher: UIView, UIGestureRecognizerDelegate {
        private let recognizer: TouchNote

        init(_ touched: @escaping @MainActor () -> Void) {
            recognizer = TouchNote(touched)
            super.init(frame: .zero)
            isUserInteractionEnabled = false
            recognizer.cancelsTouchesInView = false
            recognizer.delaysTouchesEnded = false
            recognizer.delegate = self
        }

        @available(*, unavailable)
        required init?(coder: NSCoder) { fatalError("not from a nib") }

        override func didMoveToWindow() {
            super.didMoveToWindow()
            recognizer.view?.removeGestureRecognizer(recognizer)
            window?.addGestureRecognizer(recognizer)
        }

        func gestureRecognizer(_ one: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool { true }
    }

    final class TouchNote: UIGestureRecognizer {
        private let touched: @MainActor () -> Void

        init(_ touched: @escaping @MainActor () -> Void) {
            self.touched = touched
            super.init(target: nil, action: nil)
        }

        override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
            touched()
            state = .failed
        }
    }
}
#else
/// The saver on a Mac: the window fills the display while it is up, the
/// pointer is put away, and any click or key ends it and does nothing else.
/// Under a countdown or a film the clicks are that one's; of the keys Escape
/// lets the event pass, and the others do nothing, so that none is heard in
/// the film.
@MainActor
final class SaverWindow {
    static let shared = SaverWindow()
    private var watching: Any?
    private var isUp = false
    /// The window that was made to fill the display, to be given back its size.
    private weak var filled: NSWindow?

    func follow(_ model: AppModel) {
        guard !model.drawsStill else { return }
        watch(model)
        if model.saver.isUp { rise(model) } else { fall() }
    }

    /// Hears of every key and of the pointer in the app from here on.
    private func watch(_ model: AppModel) {
        guard watching == nil else { return }
        let presses: NSEvent.EventTypeMask = [.keyDown, .leftMouseDown, .rightMouseDown, .otherMouseDown]
        watching = NSEvent.addLocalMonitorForEvents(matching: presses.union([.mouseMoved, .leftMouseDragged, .scrollWheel])) { [weak model] event in
            guard let model else { return event }
            let isPress = presses.contains(NSEvent.EventTypeMask(type: event.type)), isKey = event.type == .keyDown
            let isCommand = isKey && event.modifierFlags.contains(.command), isEscape = isKey && event.keyCode == 53
            let passes = MainActor.assumeIsolated { SaverWindow.takes(model, isPress: isPress, isKey: isKey, isCommand: isCommand, isEscape: isEscape) }
            return passes ? event : nil
        }
    }

    /// What a key or the pointer does to the saver and to a call over it;
    /// whether it goes on to whatever else is there.
    static func takes(_ model: AppModel, isPress: Bool, isKey: Bool, isCommand: Bool, isEscape: Bool) -> Bool {
        if let call = model.calls.session {
            model.saver.touch()
            if isEscape { call.letPass() }
            return !isKey || isCommand
        }
        if model.saver.isUp, isPress {
            model.saver.end()
            return false
        }
        model.saver.touch()
        return true
    }

    private func rise(_ model: AppModel) {
        guard !isUp else { return }
        isUp = true
        // Not on a pinned launch: its window has the size it was given.
        if !model.saver.isPinned, let window = NSApp.keyWindow, !window.styleMask.contains(.fullScreen) {
            filled = window
            window.toggleFullScreen(nil)
        }
        NSCursor.setHiddenUntilMouseMoves(true)
    }

    private func fall() {
        isUp = false
        if let filled, filled.styleMask.contains(.fullScreen) { filled.toggleFullScreen(nil) }
        filled = nil
    }
}
#endif
