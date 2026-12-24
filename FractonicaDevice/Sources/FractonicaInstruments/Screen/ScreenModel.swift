import FractonicaClient
import FractonicaEarlier
import FractonicaNode
import Foundation

/// The phone's screen, lent to its hub (SCREEN-1, docs/design/screen-s1.md).
///
/// The app draws nothing of it. The hub's own page does, in a web view, and
/// this stands between the page and the node: it keeps what comes before the
/// page is there, answers for each thing how it went, and says when the page
/// is to be seen.
@MainActor
public final class ScreenModel: Telling {
    /// What the screen is to the app.
    public enum Place: Sendable {
        /// The app is the screen: the page is always there.
        case isTheApp
        /// It comes over what the person does, and goes again.
        case comesOver
    }

    /// Whether the page is on the glass.
    @Told public private(set) var isUp: Bool
    /// Whether the page needs a window: from the first thing to show on, before it is up,
    /// until it has gone.
    @Told public private(set) var isNeeded = false
    /// Whether the page is there. While it is not, ``problem`` may say why.
    @Told public private(set) var isThere = false
    @Told public private(set) var problem: String?
    /// What the page shows.
    @Told public private(set) var showing = NodeShow.What.clock
    /// Whether there is a screen to look at: it is switched on, and the hub has the page.
    @Told public private(set) var isOffered = false

    /// EARTH, or PURE.
    public var isEarth = false {
        didSet { if isEarth != oldValue, isThere { page.set(earth: isEarth) } }
    }

    public let place: Place
    /// What a web view is put in (``ScreenView``); `nil` in a test that has none.
    public var hubPage: HubPage? { page as? HubPage }

    /// Times, in seconds. A test has shorter ones.
    struct Pace {
        /// How long a thing may take to be up.
        var answer = 10.0
        /// How long the lone clock stays before it goes.
        var leave = 0.8
        /// How long the page may take to put things away.
        var close = 5.0
        /// How long the page's window stays when it was put away, for its last picture to fade.
        var fade = 0.4
        /// The first wait after a page that did not come. It doubles, up to `most`.
        var again = 1.0
        var most = 30.0
        /// How long a spoken answer may be: ten minutes.
        var voice = 600.0
    }

    private let live: LiveModel
    private let page: any ScreenPage
    let voice: VoiceAnswer
    private let light: ScreenLight
    private let pace: Pace
    /// Where the page is, with its key; `nil`: there is no hub to ask.
    private let address: () async throws -> URL?
    /// A test's own page, loaded in the place of the hub's. The hub is asked for its key all the same.
    var standIn: URL?
    /// How a thing went, and what is there now: for the node.
    var onAnswer: ((NodeShow, NodeShowed) -> Void)?
    var onShowing: ((NodeShow.What, String) -> Void)?

    /// One thing the hub asked for, until it was answered.
    private final class Asked {
        let show: NodeShow
        var limit: Task<Void, Never>?
        init(_ show: NodeShow) { self.show = show }
        /// Nothing but the clock is left when it was done.
        var isNothing: Bool { show.what == .clock || show.what == .widget && show.id == 0 }
    }

    private var asked: [Asked] = []
    /// What waits for the page: the last thing to show, and the last widget, which lies over it.
    private var kept: (thing: Asked?, widget: Asked?)
    /// The clock's face that was asked for while nobody saw it.
    private var face: NodeShow?
    private var brightness: Double?
    /// The hub has the page, and the app among its devices.
    private var hasHub = false
    private var isFront = false
    /// The person opened it. Then the clock stays, too.
    private var wasOpened = false
    /// Something came that was not seen yet.
    private var isDue = false
    /// The hub is gone, and what its page kept here goes with it.
    private var mustErase = false
    /// The page holds the button down.
    private var isPressing = false
    private var loading: Task<Void, Never>?
    /// Whether the loading only waits for its next try.
    private var isWaiting = false
    private var tries = 0
    private var cameAt: Tick?
    private var loaded: URL?
    private var leaving: Task<Void, Never>?

    init(
        place: Place, live: LiveModel, page: any ScreenPage, voice: (any VoiceRecorder)?, light: ScreenLight, pace: Pace = Pace(),
        address: @escaping () async throws -> URL?
    ) {
        (self.place, self.live, self.page, self.light, self.pace, self.address) = (place, live, page, light, pace, address)
        self.voice = VoiceAnswer(voice ?? NoVoice(), longest: pace.voice)
        isUp = place == .isTheApp
        page.onEvent = { [weak self] in self?.took($0) }
        self.voice.onEnd = { [weak page] in page?.tell(.over, of: $0) }
        live.onScreen = { [weak self] _ in self?.follow() }
    }

    /// The node it is lent through. Before it starts for the first time.
    func lend(through node: FleetNode) {
        guard let number = live.table.place(of: .screen) else { return }
        onAnswer = { [weak node] show, how in node?.showed(show, how, of: number) }
        onShowing = { [weak node] what, words in node?.set(showing: what, words: words, of: number) }
        node.onShow = { [weak self] _, show in self?.take(show) }
        node.onBrightness = { [weak self] _, brightness in self?.wants(brightness: brightness) }
    }

    private var access: NodeAccess { live.access(of: .screen) }

    // MARK: The person

    /// Shows the page, whatever is on it, until it is put away.
    public func open() {
        guard isOffered else { return }
        wasOpened = true
        rise()
        follow()
    }

    /// ×: an open question ends as declined, and the hub is told that the clock is there again.
    /// Where the screen is the app there is no ×.
    public func putAway() {
        guard place == .comesOver, isUp else { return }
        wasOpened = false
        voice.drop()
        for one in asked { answer(one, .busy) }
        kept = (nil, nil)
        fall()
    }

    /// Where the screen is the app: the switches are looked at. What is shown goes on.
    public func lookAway() {
        guard place == .isTheApp else { return }
        (isUp, isDue) = (false, false)
        shine()
    }

    // MARK: Front, background, hub

    func activate() {
        isFront = true
        if isWaiting { hurry() } else { follow() }
    }

    /// The app left the screen. Without its node it is told nothing more, and the brightness
    /// begins anew with the next one.
    func rest() {
        isFront = false
        brightness = nil
        voice.drop()
        let left = asked
        left.forEach { answer($0, .busy) }
        kept = (nil, nil)
        follow()
    }

    /// The hub took the app among its devices, and has the page or (`false`) is too old for
    /// it. `address`: where it is now; the page that is there may be from another place.
    func found(hub hasPage: Bool, at address: URL? = nil) {
        hasHub = hasPage
        if isThere, let address, let loaded, address.host != loaded.host || address.port != loaded.port {
            isThere = false
            letGo()
            tries = 0
        }
        if isWaiting { hurry() } else { follow() }
    }

    /// There is no hub any more: nothing of it stays.
    func forget() {
        hasHub = false
        face = nil
        brightness = nil
        mustErase = true
        follow()
        if !isNeeded { erase() }
        // The next hub's page is seen from the start.
        if place == .isTheApp { isUp = true }
    }

    private func erase() {
        guard mustErase else { return }
        mustErase = false
        page.erase()
    }

    /// The next try, now, if the loading only waits for it: the network changed, or the hub is there again.
    func hurry() {
        guard isWaiting else { return }
        loading?.cancel()
        loading = nil
        isWaiting = false
        tries = 0
        follow()
    }

    // MARK: What the hub asks

    /// Something to show.
    func take(_ show: NodeShow) {
        let one = Asked(show)
        asked.append(one)
        // It crossed the switch, or the camera, on its way.
        guard access == .open else { return answer(one, .busy) }
        guard hasHub else { return answer(one, .unsupported) }
        guard !one.isNothing || isThere || loading != nil || place == .isTheApp else {
            // Nothing is up, and that is what is asked for.
            if show.what == .clock { face = show }
            return answer(one, .up)
        }
        one.limit = Task { [weak self, pace] in
            try? await Task.pause(seconds: pace.answer)
            if !Task.isCancelled { self?.late(one) }
        }
        leaving?.cancel()
        leaving = nil
        if isThere { return hand(one) }
        if show.what == .widget {
            kept.widget.map { answer($0, .busy) }
            kept.widget = one
        } else {
            kept.thing.map { answer($0, .busy) }
            kept.thing = one
        }
        follow()
    }

    /// So bright from now on, up to 1.
    func wants(brightness: Double) {
        self.brightness = brightness
        shine()
    }

    private func hand(_ one: Asked) {
        Task {
            guard let how = await page.show(one.show) else {
                // The page went in the middle of it. It has the rest of its time.
                if asked.contains(where: { $0 === one }) {
                    if one.show.what == .widget { kept.widget = kept.widget ?? one } else { kept.thing = kept.thing ?? one }
                }
                return
            }
            answer(one, how)
        }
    }

    private func late(_ one: Asked) { answer(one, .failed) }

    private func answer(_ one: Asked, _ how: NodeShowed) {
        guard let place = asked.firstIndex(where: { $0 === one }) else { return }
        asked.remove(at: place)
        one.limit?.cancel()
        if kept.thing === one { kept.thing = nil }
        if kept.widget === one { kept.widget = nil }
        if how == .up, !one.isNothing { isDue = true }
        onAnswer?(one.show, how)
        settle()
    }

    // MARK: What the page says

    private func took(_ event: ScreenEvent) {
        switch event {
        case .showing(let what, let words):
            say(what, words)
            isDue = what != .clock
            settle()
        case .press(let isDown):
            guard !isDown || isUp && access == .open else { return }
            isPressing = isDown
            live.press(isDown)
        case .voice(let id, let what): hears(id, what)
        case .gone:
            isThere = false
            letGo()
            // One that goes as soon as it came is not asked for at once again.
            if cameAt.map({ $0.age > pace.most }) != false { tries = 0 }
            follow()
        }
    }

    private func say(_ what: NodeShow.What, _ words: String) {
        showing = what
        onShowing?(what, words)
    }

    private func hears(_ id: String, _ what: ScreenEvent.Voice) {
        switch what {
        case .start:
            // The hub sent the page, so its word alone is not enough: a finger was there.
            guard isUp, isFront, access == .open, page.wasTouched else { return page.give(voice: nil, for: id) }
            page.tell(.wait, of: id)
            Task {
                if await voice.begin(id) { page.tell(.runs, of: id) } else { page.give(voice: nil, for: id) }
            }
        case .stop:
            Task { page.give(voice: await voice.stop(id), for: id) }
        case .drop:
            voice.drop(id)
        }
    }

    /// The page holds nothing any more.
    private func letGo() {
        voice.drop()
        if isPressing {
            isPressing = false
            live.press(false)
        }
    }

    // MARK: Whether it is seen

    /// It comes when something is there and nothing is still on its way, and goes some time
    /// after the last of it.
    private func settle() {
        shine()
        guard asked.isEmpty else { return }
        if showing != .clock {
            // What came back under the question that was answered: it stays.
            if isUp { leaving?.cancel(); leaving = nil }
            if isThere, isDue, access != .off { rise() }
        } else if place == .isTheApp {
            return
        } else if isUp, !wasOpened {
            guard leaving == nil else { return }
            leaving = Task { [weak self, pace] in
                try? await Task.pause(seconds: pace.leave)
                if !Task.isCancelled { self?.fall() }
            }
        } else if !isUp, isNeeded, leaving == nil {
            // What was asked for could not be shown: nobody saw anything of it.
            end()
        }
    }

    private func rise() {
        leaving?.cancel()
        leaving = nil
        (isNeeded, isUp, isDue) = (true, true, false)
        shine()
    }

    /// Puts it away: from the glass at once, and then the page.
    private func fall() {
        leaving?.cancel()
        (isUp, isDue) = (false, false)
        letGo()
        shine()
        // It says how that ended to the hub itself. Said here, and not in the task below: what
        // comes in this moment is shown after it.
        let closing = Task { [page] in await page.close() }
        leaving = Task { [weak self, pace] in
            let began = Tick.now
            // A page that hangs is not waited for.
            await ScreenModel.first(closing, within: pace.close)
            try? await Task.pause(seconds: pace.fade - began.age)
            if !Task.isCancelled { self?.end() }
        }
    }

    /// The page goes, and its window.
    private func end() {
        leaving?.cancel()
        leaving = nil
        loading?.cancel()
        loading = nil
        (isWaiting, isThere, isNeeded, problem) = (false, false, false, nil)
        (tries, loaded, isDue) = (0, nil, false)
        page.drop()
        say(.clock, "")
        erase()
    }

    private static func first(_ task: Task<Void, Never>, within seconds: Double) async {
        await withCheckedContinuation { (done: CheckedContinuation<Void, Never>) in
            let once = Locked(true)
            func finish() { if once.withLock({ first in defer { first = false }; return first }) { done.resume() } }
            Task {
                await task.value
                finish()
            }
            Task {
                try? await Task.pause(seconds: seconds)
                finish()
            }
        }
    }

    // MARK: What follows from it

    /// Brings the page to where everything says it should be.
    private func follow() {
        let access = access
        isOffered = hasHub && access != .off
        guard isOffered else {
            // Switched off, or no hub: whoever asked is told, and nothing stays.
            let left = asked
            left.forEach { answer($0, .busy) }
            wasOpened = false
            if isThere || loading != nil || isNeeded {
                if place == .comesOver, isUp, isThere { return fall() }
                letGo()
                end()
            }
            if place == .comesOver { isUp = false }
            return shine()
        }
        if place == .isTheApp { isNeeded = true } else if !asked.isEmpty || wasOpened { isNeeded = true }
        if access == .taken { letGo() }
        page.hush(access == .taken)
        shine()
        load()
    }

    private func shine() {
        let isSeen = isUp && isFront && isNeeded
        Awake.shared.set(.screen, isSeen)
        light.set(isSeen && access == .open ? brightness : nil)
    }

    /// Loads the page if it is needed and not there, and tries until it is.
    private func load() {
        guard isNeeded, isFront, !isThere, loading == nil else { return }
        loading = Task { [weak self] in
            while let self, !Task.isCancelled {
                if self.tries > 0 {
                    self.isWaiting = true
                    try? await Task.pause(seconds: min(self.pace.most, self.pace.again * pow(2, Double(min(self.tries, 10) - 1))))
                    guard !Task.isCancelled else { return }
                    self.isWaiting = false
                    // Asked again when the app is back.
                    guard self.isFront else { break }
                }
                self.tries += 1
                if await self.loadOnce() { break }
            }
            if !Task.isCancelled { self?.loading = nil }
        }
    }

    /// Answers whether the page is there, or none is to be had.
    private func loadOnce() async -> Bool {
        do {
            guard let address = try await address() else { return true }
            guard !Task.isCancelled else { return true }
            loaded = address
            guard await page.load(standIn ?? address) else {
                if !Task.isCancelled { problem = "The hub's page did not come" }
                return false
            }
        } catch let error as HubError where error.status == 404 {
            // It said that it has the page, and has it no more: another version runs there now.
            hasHub = false
            loading = nil
            follow()
            return true
        } catch let error as HubError {
            if !Task.isCancelled { problem = error.isUnreachable ? "The hub does not answer" : error.message }
            return false
        } catch { return false }
        guard !Task.isCancelled else { return true }
        came()
        return true
    }

    private func came() {
        cameAt = .now
        problem = nil
        isThere = true
        page.set(earth: isEarth)
        page.hush(access == .taken)
        let (thing, widget) = kept
        kept = (nil, nil)
        // The face that was asked for, unless something else was since.
        if let face, thing == nil { Task { _ = await page.show(face) } }
        face = nil
        if let thing { hand(thing) }
        if let widget { hand(widget) }
    }
}

/// Where nothing records.
private final class NoVoice: VoiceRecorder {
    var onTaken: (() -> Void)?
    func mayRecord() async -> Bool { false }
    func begin() async -> Bool { false }
    func end() async -> VoiceRecording? { nil }
}

extension ScreenModel {
    /// The screen of what `live` lends, if it lends one: with the page, the microphone and
    /// the glass of this device, or with nothing behind it where `live` has nothing either.
    static func lent(by live: LiveModel, as place: Place, address: @escaping () async throws -> URL?) -> ScreenModel? {
        guard live.table.place(of: .screen) != nil else { return nil }
        #if os(iOS)
        let voice: any VoiceRecorder = live.source == .device ? PhoneVoice() : MadeVoice(), light = ScreenLight.device
        #else
        let voice: any VoiceRecorder = MadeVoice(), light = ScreenLight.none
        #endif
        return ScreenModel(place: place, live: live, page: HubPage(keeps: live.source == .device), voice: voice, light: light, address: address)
    }
}
