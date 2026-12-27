import SwiftUI
import FractonicaKit

#if os(iOS)

/// The window a call is shown in: over every screen, and over whatever
/// covers one (the composer, a player), which is found as it was left when
/// the call is over.
@MainActor
final class CallWindow {
    static let shared = CallWindow()
    private var window: UIWindow?
    private weak var before: UIWindow?
    private var shown: UUID?

    func show(_ call: CallSession?, _ model: AppModel) {
        guard let call else { return close() }
        guard call.id != shown else { return }
        close()
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        guard let scene = scenes.first(where: { $0.activationState == .foregroundActive }) ?? scenes.first else { return }
        before = scene.keyWindow
        // What is being typed waits: the keyboard would stand over the call.
        before?.endEditing(true)
        let window = UIWindow(windowScene: scene)
        window.windowLevel = .statusBar
        window.rootViewController = CallController(rootView: CallCover(call: call, model: model))
        window.rootViewController?.view.backgroundColor = .clear
        window.makeKeyAndVisible()
        (self.window, shown) = (window, call.id)
    }

    private func close() {
        guard let window else { return }
        window.isHidden = true
        window.rootViewController = nil
        before?.makeKey()
        (self.window, shown) = (nil, nil)
    }

    /// The call's own screen of the device, for its light.
    var screen: UIScreen? { window?.windowScene?.screen }
}

/// No Earth clock over a call either (AGENTS.md, rule 3).
private final class CallController: UIHostingController<CallCover> {
    override var prefersStatusBarHidden: Bool { true }
    override var prefersHomeIndicatorAutoHidden: Bool { true }
}

private struct CallCover: View {
    let call: CallSession
    let model: AppModel

    var body: some View {
        GeometryReader { box in
            CallScreen(call: call)
                .carriesLiveLine(model.live, model.coverTheme)
                .showsIdentity(model, model.coverTheme, DesignSpace(viewSize: box.size, layout: model.forcedLayout, safeArea: box.safeAreaInsets))
        }
        .background(model.coverTheme.palette.void.ignoresSafeArea())
        .environment(model)
        .environment(\.theme, model.coverTheme)
    }
}
#else
extension View {
    /// On a Mac a call, which is a capture of standby's, stands over the
    /// window. The composer is a sheet over that one: it carries the call
    /// itself, and the window under it (`isUnderASheet`) does not.
    func carriesCall(_ model: AppModel, isUnderASheet: Bool = false) -> some View {
        overlay {
            if let call = model.calls.session, !isUnderASheet {
                CallScreen(call: call)
                    .id(call.id)
                    .carriesLiveLine(model.live, model.coverTheme)
                    .environment(model)
                    .environment(\.theme, model.coverTheme)
                    .transition(.opacity)
            }
        }
        .animation(.easeInOut(duration: 0.24), value: model.calls.session?.id)
    }
}
#endif
