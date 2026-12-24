import FractonicaEarlier
import FractonicaNode
import WebKit

#if os(iOS)
public typealias ScreenPlatformView = UIView
#else
public typealias ScreenPlatformView = NSView
#endif

/// The hub's page in a web view (docs/design/screen-s1.md, S8): that page, and nothing but it.
///
/// It draws what this screen shows, and a page of somebody's own may lie in a
/// frame inside it. Such a frame reaches the app's door too, so a message
/// counts only from the main frame, and only while the hub's page is in it.
@MainActor
public final class HubPage: NSObject, ScreenPage {
    /// Where the page is put; it stays while the pages in it come and go.
    public let stand = ScreenPlatformView()
    var onEvent: ((ScreenEvent) -> Void)?

    private let store: WKWebsiteDataStore
    private var view: WKWebView?
    private var address: URL?
    /// Whether the page took its own load, and says it can be told what to show.
    private var isLoading = false
    private var isReady = false
    private var awaited: CheckedContinuation<Bool, Never>?
    private var patience: Task<Void, Never>?
    private var isHushed = false
    /// The names the page gave as numbers.
    private var numbers: Set<String> = []
    /// When a finger was last on it. A test has none, and says so itself.
    var touched: Tick?

    /// How long a page may take until it is ready, in seconds.
    static var patience = 10.0
    /// How old a touch may be to count as a press of now, in seconds.
    static let touchLasts = 2.0

    /// `keeps`: whether the page has again what it showed when the app is started anew.
    public init(keeps: Bool) {
        store = keeps ? .default() : .nonPersistent()
        super.init()
    }

    // MARK: Its life

    func load(_ address: URL) async -> Bool {
        drop()
        let view = make()
        self.view = view
        self.address = address
        isLoading = true
        put(view)
        return await withCheckedContinuation { done in
            awaited = done
            patience = Task { [weak self] in
                try? await Task.pause(seconds: HubPage.patience)
                if !Task.isCancelled { self?.settle(false) }
            }
            view.load(URLRequest(url: address, cachePolicy: .reloadRevalidatingCacheData))
        }
    }

    func drop() {
        settle(false)
        (isReady, isLoading) = (false, false)
        guard let view else { return }
        self.view = nil
        view.configuration.userContentController.removeAllScriptMessageHandlers()
        view.stopLoading()
        view.navigationDelegate = nil
        view.uiDelegate = nil
        view.removeFromSuperview()
    }

    func erase() {
        store.removeData(ofTypes: WKWebsiteDataStore.allWebsiteDataTypes(), modifiedSince: .distantPast) {}
    }

    /// The load is over, one way or the other.
    private func settle(_ isThere: Bool) {
        patience?.cancel()
        patience = nil
        guard let awaited else { return }
        self.awaited = nil
        isReady = isThere
        awaited.resume(returning: isThere)
    }

    /// The page that was there is there no more.
    private func went() {
        guard view != nil else { return }
        let wasReady = isReady
        drop()
        if wasReady { onEvent?(.gone) }
    }

    private func make() -> WKWebView {
        let configuration = WKWebViewConfiguration()
        configuration.websiteDataStore = store
        // What the hub sends plays: nobody is there to press.
        configuration.mediaTypesRequiringUserActionForPlayback = []
        #if os(iOS)
        configuration.allowsInlineMediaPlayback = true
        configuration.allowsPictureInPictureMediaPlayback = false
        configuration.dataDetectorTypes = []
        #endif
        configuration.preferences.javaScriptCanOpenWindowsAutomatically = false
        configuration.userContentController.add(Door(self), name: "fractonica")
        let view = WKWebView(frame: stand.bounds, configuration: configuration)
        view.navigationDelegate = self
        view.uiDelegate = self
        view.allowsLinkPreview = false
        view.allowsBackForwardNavigationGestures = false
        #if os(iOS)
        // The app's own ground shows until the page has drawn itself.
        view.isOpaque = false
        view.backgroundColor = .clear
        view.scrollView.backgroundColor = .clear
        view.scrollView.bounces = false
        view.scrollView.contentInsetAdjustmentBehavior = .never
        view.addGestureRecognizer(Touches { [weak self] in self?.touched = .now })
        #endif
        return view
    }

    private func put(_ view: WKWebView) {
        view.frame = stand.bounds
        #if os(iOS)
        view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        #else
        view.autoresizingMask = [.width, .height]
        #endif
        stand.addSubview(view)
    }

    // MARK: What it is told

    func show(_ show: NodeShow) async -> NodeShowed? {
        let thing: [String: Any] = [
            "what": show.what.word, "text": show.text, "color": Int(show.color), "emoji": show.emoji,
            "for_ms": Int(show.milliseconds), "show_id": Int(show.id),
        ]
        guard isReady, let view else { return nil }
        let answer = await call("const said = await fractonicaScreen.show(thing); return said && said.how", ["thing": thing])
        // The page went in the middle of it.
        guard isReady, self.view === view else { return nil }
        return (answer as? String).flatMap(NodeShowed.init) ?? .failed
    }

    func set(earth: Bool) { tell("await fractonicaScreen.earth(on)", ["on": earth]) }

    func close() async { _ = await call("await fractonicaScreen.close()") }

    func tell(_ state: VoiceState, of id: String) {
        // A page from before this word has none, and needs none.
        tell("await fractonicaScreen.recording?.(id, state)", ["id": asItCame(id), "state": state.rawValue])
    }

    func give(voice: VoiceRecording?, for id: String) {
        let recording: Any = voice.map {
            ["type": VoiceRecording.type, "base64": $0.data.base64EncodedString(), "ms": $0.milliseconds] as [String: Any]
        } ?? NSNull()
        tell("await fractonicaScreen.voice(id, recording)", ["id": asItCame(id), "recording": recording])
    }

    /// The page looks for the very same id: a number stays one.
    private func asItCame(_ id: String) -> Any {
        if numbers.contains(id), let number = Int(id) { return number }
        return id
    }

    func hush(_ on: Bool) {
        guard on != isHushed else { return }
        isHushed = on
        view?.setAllMediaPlaybackSuspended(on)
    }

    private func tell(_ script: String, _ arguments: [String: Any] = [:]) {
        Task { _ = await call(script, arguments) }
    }

    /// Runs a line in the page's own world, if the hub's page is there. `nil`: it is not, or it did not answer.
    private func call(_ script: String, _ arguments: [String: Any] = [:]) async -> Any? {
        guard isReady, let view, isHub(view.url) else { return nil }
        return await withCheckedContinuation { (done: CheckedContinuation<Said, Never>) in
            view.callAsyncJavaScript(script, arguments: arguments, in: nil, in: .page) { result in
                done.resume(returning: Said(value: try? result.get()))
            }
        }.value
    }

    /// What a page answered: a word, or nothing.
    private struct Said: @unchecked Sendable { let value: Any? }

    var wasTouched: Bool {
        #if os(iOS)
        // Their presses are no touches.
        if UIAccessibility.isVoiceOverRunning || UIAccessibility.isSwitchControlRunning { return true }
        #endif
        return touched.map { $0.age < HubPage.touchLasts } ?? false
    }

    // MARK: What it says

    /// Holds the page weakly: a content controller holds its handlers.
    private final class Door: NSObject, WKScriptMessageHandler {
        weak var page: HubPage?
        init(_ page: HubPage) { self.page = page }

        func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage) {
            page?.took(message)
        }
    }

    private func took(_ message: WKScriptMessage) {
        guard message.webView === view, message.frameInfo.isMainFrame, isHub(message.frameInfo.securityOrigin), isHub(view?.url) else { return }
        if (message.body as? [String: Any])?["t"] as? String == "ready" {
            settle(true)
            // Both apps have something of their own at the edges.
            tell("await fractonicaScreen.bare(true)")
            if isHushed { view?.setAllMediaPlaybackSuspended(true) }
        } else if let event = ScreenEvent(message.body) {
            if case .voice(let id, _) = event, (message.body as? [String: Any])?["id"] is NSNumber { numbers.insert(id) }
            if event == .gone { went() } else { onEvent?(event) }
        }
    }

    private func isHub(_ url: URL?) -> Bool {
        guard let url, let address else { return false }
        return url.scheme == address.scheme && url.host == address.host && url.port == address.port && url.path == address.path
    }

    private func isHub(_ origin: WKSecurityOrigin) -> Bool {
        guard let address else { return false }
        func bare(_ host: String?) -> String { (host ?? "").lowercased().trimmingCharacters(in: CharacterSet(charactersIn: "[]")) }
        // An origin names no port that is the scheme's own.
        let usual = address.scheme == "https" ? 443 : 80, port = address.port ?? usual
        return origin.protocol == address.scheme && bare(origin.host) == bare(address.host) && (origin.port == 0 ? usual : origin.port) == port
    }
}

// MARK: Where it may go

extension HubPage: WKNavigationDelegate {
    /// The main frame has the page the app loaded, and goes nowhere. A frame
    /// inside may load what the hub shows in it, and opens nothing outside.
    public func webView(_ view: WKWebView, decidePolicyFor action: WKNavigationAction, decisionHandler: @escaping @MainActor (WKNavigationActionPolicy) -> Void) {
        guard !action.shouldPerformDownload, let frame = action.targetFrame, let url = action.request.url else { return decisionHandler(.cancel) }
        guard frame.isMainFrame else {
            return decisionHandler(["http", "https", "about", "blob", "data"].contains(url.scheme?.lowercased() ?? "") ? .allow : .cancel)
        }
        guard isHub(url) else { return decisionHandler(.cancel) }
        if isLoading {
            isLoading = false
            return decisionHandler(.allow)
        }
        // A place in the page itself.
        if action.navigationType != .reload, url.fragment != nil { return decisionHandler(.allow) }
        // It wants to be loaded anew: that needs its key, which it has thrown away.
        decisionHandler(.cancel)
        went()
    }

    public func webView(_ view: WKWebView, decidePolicyFor response: WKNavigationResponse, decisionHandler: @escaping @MainActor (WKNavigationResponsePolicy) -> Void) {
        let status = (response.response as? HTTPURLResponse)?.statusCode ?? 200
        guard response.canShowMIMEType, !response.isForMainFrame || status < 400 else { return decisionHandler(.cancel) }
        decisionHandler(.allow)
    }

    public func webView(_ view: WKWebView, didFailProvisionalNavigation navigation: WKNavigation?, withError error: any Error) { failed(view) }
    public func webView(_ view: WKWebView, didFail navigation: WKNavigation?, withError error: any Error) { failed(view) }

    private func failed(_ view: WKWebView) {
        if view === self.view { settle(false) }
    }

    /// The system ended the page's process: it needed the memory.
    public func webViewWebContentProcessDidTerminate(_ view: WKWebView) {
        guard view === self.view else { return }
        settle(false)
        went()
    }
}

extension HubPage: WKUIDelegate {
    /// No window opens another.
    public func webView(
        _ view: WKWebView, createWebViewWith configuration: WKWebViewConfiguration, for action: WKNavigationAction, windowFeatures: WKWindowFeatures
    ) -> WKWebView? { nil }

    /// The page asks the app for a voice, and the camera is the system's: what
    /// asks here is a page inside it.
    public func webView(
        _ view: WKWebView, requestMediaCapturePermissionFor origin: WKSecurityOrigin, initiatedByFrame frame: WKFrameInfo, type: WKMediaCaptureType,
        decisionHandler: @escaping @MainActor (WKPermissionDecision) -> Void
    ) { decisionHandler(.deny) }

    #if os(iOS)
    public func webView(
        _ view: WKWebView, requestDeviceOrientationAndMotionPermissionFor origin: WKSecurityOrigin, initiatedByFrame frame: WKFrameInfo,
        decisionHandler: @escaping @MainActor (WKPermissionDecision) -> Void
    ) { decisionHandler(.deny) }

    /// Nothing to copy, save or open under a long press.
    public func webView(
        _ view: WKWebView, contextMenuConfigurationForElement element: WKContextMenuElementInfo,
        completionHandler: @escaping @MainActor (UIContextMenuConfiguration?) -> Void
    ) { completionHandler(nil) }
    #endif
}

#if os(iOS)
/// Sees that a finger comes down, and takes nothing from the page.
private final class Touches: UIGestureRecognizer {
    private let began: () -> Void

    init(_ began: @escaping () -> Void) {
        self.began = began
        super.init(target: nil, action: nil)
        cancelsTouchesInView = false
        delaysTouchesBegan = false
        delaysTouchesEnded = false
    }

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
        began()
        state = .failed
    }

    // A press is often let go before the page asks: that counts as well.
    override func canPrevent(_ other: UIGestureRecognizer) -> Bool { false }
    override func canBePrevented(by other: UIGestureRecognizer) -> Bool { false }
}
#endif
