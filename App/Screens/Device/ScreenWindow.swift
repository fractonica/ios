#if os(iOS)
import SwiftUI
import FractonicaInstruments

/// The window the hub's page is shown in: over every screen and whatever covers
/// one, and under a node's call (docs/design/screen-s1.md, S2 and S4).
///
/// It is there before it is seen, under the app's own window: a page in no
/// window plays nothing, and what cannot be shown should disturb nobody.
@MainActor
final class ScreenWindow {
    static let shared = ScreenWindow()
    private var window: UIWindow?
    private weak var before: UIWindow?
    private var isUp = false

    private static let under = UIWindow.Level.normal - 1, over = UIWindow.Level.normal + 1

    func follow(_ screen: ScreenModel, _ model: AppModel) {
        guard screen.isNeeded || window != nil else { return }
        guard let window = window ?? make(screen, model) else { return }
        if screen.isUp != isUp {
            isUp = screen.isUp
            if isUp { rise(window) } else { fall(window) }
        }
        if !screen.isNeeded {
            window.isHidden = true
            window.rootViewController = nil
            self.window = nil
        }
    }

    private func make(_ screen: ScreenModel, _ model: AppModel) -> UIWindow? {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        guard let scene = scenes.first(where: { $0.activationState == .foregroundActive }) ?? scenes.first else { return nil }
        let window = UIWindow(windowScene: scene)
        window.windowLevel = ScreenWindow.under
        // The page is dark, and so are the keyboard and the pickers over it.
        window.overrideUserInterfaceStyle = .dark
        // Not there for VoiceOver either before it is up.
        window.accessibilityElementsHidden = true
        window.rootViewController = ScreenController(rootView: ScreenCover(screen: screen, model: model))
        window.rootViewController?.view.backgroundColor = .clear
        window.isHidden = false
        self.window = window
        return window
    }

    private func rise(_ window: UIWindow) {
        before = window.windowScene?.windows.first { $0 !== window && $0.isKeyWindow }
        // What is being typed waits: the keyboard would stand over the page.
        before?.endEditing(true)
        window.alpha = 0
        window.windowLevel = ScreenWindow.over
        window.accessibilityElementsHidden = false
        // A call that rings keeps the keys: its window stands over this one.
        if before?.windowLevel ?? .normal < ScreenWindow.over { window.makeKey() }
        turn(window, to: 1) {}
    }

    private func fall(_ window: UIWindow) {
        window.endEditing(true)
        window.accessibilityElementsHidden = true
        if window.isKeyWindow { before?.makeKey() }
        turn(window, to: 0) { [weak self] in
            // Something new may have brought it up again meanwhile.
            guard let self, !self.isUp else { return }
            window.windowLevel = ScreenWindow.under
            window.alpha = 1
        }
    }

    private func turn(_ window: UIWindow, to alpha: CGFloat, then: @escaping () -> Void) {
        guard !UIAccessibility.isReduceMotionEnabled else {
            window.alpha = alpha
            return then()
        }
        UIView.animate(withDuration: 0.24, delay: 0, options: [.curveEaseInOut, .beginFromCurrentState]) { window.alpha = alpha } completion: { _ in then() }
    }
}

/// No Earth clock over it either (AGENTS.md, rule 3).
private final class ScreenController: UIHostingController<ScreenCover> {
    override var prefersStatusBarHidden: Bool { true }
    override var prefersHomeIndicatorAutoHidden: Bool { true }
}

private struct ScreenCover: View {
    let screen: ScreenModel
    let model: AppModel

    var body: some View {
        let scribe = Scribe(sheet: model.coverTheme)
        GeometryReader { box in
            ScreenStage(screen: screen, live: model.live, scribe: scribe) {
                EngravedButton(title: "Close", scribe: scribe, overPicture: true, identifier: "screen.close") { screen.putAway() }
            }
            .showsIdentity(model, model.coverTheme, DesignSpace(viewSize: box.size, layout: model.forcedLayout, safeArea: box.safeAreaInsets))
        }
        .environment(model)
        .environment(\.theme, model.coverTheme)
    }
}
#endif
