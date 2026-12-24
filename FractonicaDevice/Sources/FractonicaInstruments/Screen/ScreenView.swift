#if os(iOS)
import SwiftUI

/// The page on the glass, over all of it. What the app has at the edges lies in
/// the safe areas: `edges` is how deep they are at the least, and the page
/// keeps its ink out of them (docs/design/screen-s1.md, S5).
public struct ScreenView: UIViewControllerRepresentable {
    let page: HubPage
    let edges: EdgeInsets

    public init(page: HubPage, edges: EdgeInsets) { (self.page, self.edges) = (page, edges) }

    public func makeUIViewController(context: Context) -> Controller { Controller(page: page) }

    public func updateUIViewController(_ controller: Controller, context: Context) {
        controller.edges = UIEdgeInsets(top: edges.top, left: edges.leading, bottom: edges.bottom, right: edges.trailing)
    }

    public final class Controller: UIViewController {
        private let page: HubPage
        var edges = UIEdgeInsets.zero {
            didSet { if edges != oldValue { fit() } }
        }

        init(page: HubPage) {
            self.page = page
            super.init(nibName: nil, bundle: nil)
        }

        @available(*, unavailable)
        required init?(coder: NSCoder) { fatalError() }

        /// The page outlives the places it is shown in: it is moved, not made anew.
        public override func loadView() {
            view = UIView()
            take()
        }

        public override func viewWillAppear(_ animated: Bool) {
            super.viewWillAppear(animated)
            take()
        }

        private func take() {
            guard page.stand.superview !== view else { return }
            page.stand.frame = view.bounds
            page.stand.autoresizingMask = [.flexibleWidth, .flexibleHeight]
            view.addSubview(page.stand)
        }

        public override func viewDidLayoutSubviews() {
            super.viewDidLayoutSubviews()
            fit()
        }

        /// The glass has safe areas of its own; what is missing to `edges` is added.
        private func fit() {
            let own = view.window?.safeAreaInsets ?? .zero
            let more = UIEdgeInsets(
                top: max(0, edges.top - own.top), left: max(0, edges.left - own.left),
                bottom: max(0, edges.bottom - own.bottom), right: max(0, edges.right - own.right))
            if additionalSafeAreaInsets != more { additionalSafeAreaInsets = more }
        }

        public override var prefersStatusBarHidden: Bool { true }
        public override var prefersHomeIndicatorAutoHidden: Bool { true }
    }
}
#endif
