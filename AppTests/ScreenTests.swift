import FractonicaClient
import FractonicaNode
import WebKit
import XCTest
@testable import FractonicaInstruments

/// The screen that is lent to the hub (SCREEN-1, docs/design/screen-s1.md): what
/// comes, what is answered, when it is seen. A made page and short times.
@MainActor
final class ScreenTests: XCTestCase {
    /// Stands where the hub's page does, and does what it is told to.
    final class FakePage: ScreenPage {
        var onEvent: ((ScreenEvent) -> Void)?
        /// Whether it comes when it is loaded, and how a thing goes; `nil`: it never says.
        var comes = true
        var how: [String: NodeShowed?] = [:]
        var wasTouched = true
        private(set) var loads = 0
        private(set) var isThere = false
        private(set) var shown: [NodeShow] = []
        private(set) var log: [String] = []
        private(set) var voices: [String: VoiceRecording?] = [:]
        private(set) var states: [String] = []
        private var stuck: [CheckedContinuation<NodeShowed?, Never>] = []

        func load(_ address: URL) async -> Bool {
            loads += 1
            isThere = comes
            return comes
        }
        func drop() {
            if isThere { log.append("drop") }
            isThere = false
            stuck.forEach { $0.resume(returning: nil) }
            stuck = []
        }
        func show(_ show: NodeShow) async -> NodeShowed? {
            guard isThere else { return nil }
            shown.append(show)
            let how = how[show.text] ?? .some(.up)
            guard let how else { return await withCheckedContinuation { stuck.append($0) } }
            if how == .up { onEvent?(.showing(show.what == .widget && show.id == 0 ? .clock : show.what, show.text)) }
            return how
        }
        func set(earth: Bool) { log.append(earth ? "earth" : "pure") }
        func close() async {
            log.append("close")
            onEvent?(.showing(.clock, ""))
        }
        func give(voice: VoiceRecording?, for id: String) { voices[id] = .some(voice) }
        func tell(_ state: VoiceState, of id: String) { states.append("\(id) \(state.rawValue)") }
        func hush(_ on: Bool) { if log.last(where: { $0.hasSuffix("sh") }) != (on ? "hush" : "unhush"), on || log.contains("hush") { log.append(on ? "hush" : "unhush") } }
        func erase() { log.append("erase") }

        func says(_ event: ScreenEvent) { onEvent?(event) }
        func dies() {
            drop()
            onEvent?(.gone)
        }
    }

    private var page: FakePage!
    private var live: LiveModel!
    private var screen: ScreenModel!
    private var voice: MadeVoice!
    private var answers: [String] = []
    private var shown: [String] = []
    private var glass = 0.8
    private var reach: Result<URL?, HubError> = .success(URL(string: "http://hub.test:7424/device#screen=fs_1"))
    private var asksOfHub = 0

    private func make(_ place: ScreenModel.Place = .comesOver, isOn: Bool = true, hasHub: Bool = true, longest: Double = 600) async {
        page = FakePage()
        voice = MadeVoice()
        live = LiveModel(
            source: .made, folder: nil, table: .phone, firstOn: LiveInstrument.harmless.union(isOn ? [.screen] : []), devices: LiveTests.FakeDevices())
        live.belongs(to: LiveModel.Owner(hub: "h", client: "c"))
        let light = ScreenLight(read: { self.glass }, write: { self.glass = $0 })
        screen = ScreenModel(
            place: place, live: live, page: page, voice: voice, light: light,
            pace: .init(answer: 0.4, leave: 0.15, close: 0.3, fade: 0.05, again: 0.1, most: 0.4, voice: longest)
        ) {
            self.asksOfHub += 1
            return try self.reach.get()
        }
        screen.onAnswer = { self.answers.append("\($0.text.isEmpty ? $0.what.word : $0.text): \($1.rawValue)") }
        screen.onShowing = { self.shown.append($1.isEmpty ? $0.word : "\($0.word) \($1)") }
        screen.activate()
        if hasHub { screen.found(hub: true) }
    }

    override func tearDown() async throws {
        screen?.rest()
        screen?.forget()
        XCTAssertFalse(Awake.shared.reasons.contains(.screen))
    }

    private func text(_ text: String, milliseconds: UInt32 = 0) -> NodeShow { NodeShow(.text, text: text, milliseconds: milliseconds) }

    // MARK: Over what the person does

    func testWhatComesIsShownAndGoesByItself() async throws {
        await make()
        XCTAssertTrue(screen.isOffered)
        XCTAssertEqual(page.loads, 0, "nothing is loaded before something comes")
        XCTAssertFalse(screen.isNeeded)
        screen.take(text("hello"))
        XCTAssertTrue(screen.isNeeded, "its window is there before it is seen")
        XCTAssertFalse(screen.isUp)
        await eventually("it is up") { self.screen.isUp }
        XCTAssertEqual(answers, ["hello: up"])
        XCTAssertEqual(shown, ["text hello"])
        XCTAssertTrue(Awake.shared.reasons.contains(.screen))
        // Its time was over: the page says so, and the clock alone goes.
        page.says(.showing(.clock, ""))
        XCTAssertTrue(screen.isUp, "not at once: another may follow")
        await eventually("it went") { !self.screen.isUp && !self.screen.isNeeded }
        XCTAssertFalse(page.isThere)
        XCTAssertEqual(shown.last, "clock")
        XCTAssertFalse(Awake.shared.reasons.contains(.screen))
    }

    func testAnotherThatFollowsKeepsItUp() async throws {
        await make()
        screen.take(NodeShow(.widget, text: "one", id: 1))
        await eventually("it is up") { self.screen.isUp }
        page.says(.showing(.clock, ""))
        screen.take(NodeShow(.widget, text: "two", id: 2))
        try await Task.sleep(for: .milliseconds(300))
        XCTAssertTrue(screen.isUp)
        XCTAssertEqual([page.loads, answers.count], [1, 2])
    }

    func testWhatCannotBeShownIsNeverSeen() async throws {
        await make()
        page.how["gone"] = .some(.notFound)
        screen.take(text("gone"))
        await eventually("it is answered") { self.answers == ["gone: not_found"] }
        await eventually("nothing of it is left") { !self.screen.isNeeded && !self.page.isThere }
        XCTAssertFalse(screen.isUp)
    }

    func testOneThatNeverAnswersHasFailed() async throws {
        await make()
        page.how["stuck"] = .some(nil)
        screen.take(text("stuck"))
        await eventually("its time is over") { self.answers == ["stuck: failed"] }
        XCTAssertFalse(screen.isUp)
        // Also when the page never came.
        page.comes = false
        screen.take(text("later"))
        await eventually("its time is over") { self.answers.last == "later: failed" }
        await eventually("nobody waits for the page any more") { !self.screen.isNeeded }
        let loads = page.loads
        try await Task.sleep(for: .milliseconds(500))
        XCTAssertEqual(page.loads, loads)
    }

    func testWhatWaitsForThePageIsReplacedByTheNext() async throws {
        await make()
        page.comes = false
        screen.take(text("first"))
        screen.take(NodeShow(.widget, text: "ask", id: 3))
        screen.take(text("second"))
        XCTAssertEqual(answers, ["first: busy"])
        page.comes = true
        await eventually("both are there") { self.answers.count == 3 }
        XCTAssertEqual(page.shown.map(\.text), ["second", "ask"], "the widget lies over the rest")
    }

    func testTheClockAloneNeverComes() async throws {
        await make()
        screen.take(NodeShow(.clock, text: "earth-phase"))
        screen.take(NodeShow(.widget))
        XCTAssertEqual(answers, ["earth-phase: up", "widget: up"])
        XCTAssertEqual(page.loads, 0)
        // The face is there when the person looks.
        screen.open()
        XCTAssertTrue(screen.isUp)
        await eventually("the page has it") { self.page.shown.map(\.text) == ["earth-phase"] }
        try await Task.sleep(for: .milliseconds(400))
        XCTAssertTrue(screen.isUp, "opened by the person, the clock stays")
        // Something comes and goes again under their eyes.
        screen.take(text("hello"))
        await eventually("it is there") { self.screen.showing == .text }
        page.says(.showing(.clock, ""))
        try await Task.sleep(for: .milliseconds(400))
        XCTAssertTrue(screen.isUp)
        screen.putAway()
        XCTAssertFalse(screen.isUp)
        await eventually("it is gone") { !self.screen.isNeeded }
    }

    func testPutAwayThePageIsToldAndLetGo() async throws {
        await make()
        screen.take(NodeShow(.widget, text: "ask", id: 9))
        await eventually("it is up") { self.screen.isUp }
        screen.putAway()
        XCTAssertFalse(screen.isUp, "at once")
        XCTAssertTrue(screen.isNeeded, "the page says how that ended")
        await eventually("it is let go") { !self.page.isThere }
        XCTAssertEqual(page.log.filter { $0 != "pure" }, ["close", "drop"])
        XCTAssertEqual(shown.last, "clock")
        screen.take(text("again"))
        await eventually("the next one comes") { self.screen.isUp }
        XCTAssertEqual(page.loads, 2)
    }

    func testWhileItGoesTheNextOneBringsItBack() async throws {
        await make()
        screen.take(text("one"))
        await eventually("it is up") { self.screen.isUp }
        screen.putAway()
        screen.take(text("two"))
        await eventually("it is up again") { self.screen.isUp }
        try await Task.sleep(for: .milliseconds(500))
        XCTAssertTrue(screen.isUp && page.isThere)
        XCTAssertEqual(answers, ["one: up", "two: up"])
    }

    // MARK: Switch, takers, hub

    func testTheSwitchIsTheOnlyConsent() async throws {
        await make(isOn: false)
        XCTAssertFalse(screen.isOffered)
        screen.open()
        XCTAssertFalse(screen.isUp)
        screen.take(text("no"))
        XCTAssertEqual(answers, ["no: busy"])
        XCTAssertEqual(page.loads, 0)
        await live.setSwitch(true, of: .screen)
        XCTAssertTrue(screen.isOffered)
        screen.take(text("yes"))
        await eventually("it is up") { self.screen.isUp }
        await live.setSwitch(false, of: .screen)
        XCTAssertFalse(screen.isUp)
        await eventually("nothing stays") { !self.screen.isNeeded && !self.page.isThere }
        XCTAssertTrue(page.log.contains("close"), "a question ends as declined")
    }

    func testAnEntryThatIsWrittenIsNotCovered() async throws {
        await make()
        for taker in [LiveModel.Taker.entry, .call, .story, .scanner] {
            live.hold(taker)
            XCTAssertEqual(live.access(of: .screen), .taken, "\(taker)")
            XCTAssertEqual(live.isFilming, taker == .story || taker == .scanner)
            live.giveBack(taker)
            XCTAssertEqual(live.access(of: .screen), .open)
        }
        // A node calls over what is there: it waits, silent.
        screen.wants(brightness: 0.1)
        screen.take(text("film"))
        await eventually("it is up") { self.screen.isUp }
        XCTAssertEqual(glass, 0.1)
        live.hold(.call)
        XCTAssertEqual(glass, 0.8, "the call's light is the call's")
        XCTAssertEqual(page.log.last, "hush")
        XCTAssertTrue(screen.isUp)
        live.giveBack(.call)
        XCTAssertEqual(page.log.last, "unhush")
        XCTAssertEqual(glass, 0.1)
    }

    func testAHubWithoutThePage() async throws {
        await make(hasHub: false)
        screen.found(hub: false)
        XCTAssertFalse(screen.isOffered)
        screen.take(text("x"))
        XCTAssertEqual(answers, ["x: unsupported"])
        // It had one, and an older version runs there now.
        screen.found(hub: true)
        reach = .failure(HubError(status: 404, code: "not_found", message: ""))
        screen.take(text("y"))
        await eventually("it is told") { self.answers.last == "y: busy" }
        XCTAssertFalse(screen.isOffered)
    }

    func testForgottenNothingStays() async throws {
        await make()
        screen.take(text("x"))
        await eventually("it is up") { self.screen.isUp }
        screen.forget()
        XCTAssertFalse(screen.isUp)
        await eventually("it is gone") { !self.screen.isNeeded }
        XCTAssertEqual(page.log.suffix(2), ["drop", "erase"], "erased when nothing writes any more")
    }

    // MARK: Where the screen is the app

    func testAsTheAppItIsAlwaysThere() async throws {
        await make(.isTheApp)
        XCTAssertTrue(screen.isUp)
        await eventually("the page is there without being asked for") { self.screen.isThere }
        // The switches are looked at: what is shown goes on, and does not come back by itself.
        screen.take(text("hello"))
        await eventually("it shows") { self.screen.showing == .text }
        screen.lookAway()
        XCTAssertFalse(screen.isUp)
        XCTAssertTrue(page.isThere)
        screen.wants(brightness: 0.3)
        XCTAssertEqual(glass, 0.8, "nobody sees it")
        try await Task.sleep(for: .milliseconds(300))
        XCTAssertFalse(screen.isUp)
        screen.take(text("news"))
        await eventually("something new brings it back") { self.screen.isUp }
        XCTAssertEqual(glass, 0.3)
        page.says(.showing(.clock, ""))
        try await Task.sleep(for: .milliseconds(400))
        XCTAssertTrue(screen.isUp && page.isThere, "the clock is what the app is")
        screen.putAway()
        XCTAssertTrue(screen.isUp, "there is nothing to put away")
    }

    func testAPageThatDiesComesBack() async throws {
        await make(.isTheApp)
        await eventually("it is there") { self.screen.isThere }
        page.dies()
        XCTAssertFalse(screen.isThere)
        screen.take(text("kept"))
        await eventually("it is there again, with what came meanwhile") { self.answers == ["kept: up"] }
        XCTAssertEqual(page.loads, 2)
        // In the middle of a thing: that one has the rest of its time.
        page.how["stuck"] = .some(nil)
        screen.take(text("stuck"))
        await eventually("it was told") { self.page.shown.last?.text == "stuck" }
        page.how["stuck"] = .some(.up)
        page.dies()
        await eventually("it shows after all") { self.answers.last == "stuck: up" }
    }

    /// Asked again and again, but later each time.
    func testAHubThatIsAwayIsAskedLaterEachTime() async throws {
        reach = .failure(HubError(status: 0, code: "unreachable", message: "no"))
        await make(.isTheApp)
        await eventually("the app says what it waits for") { self.screen.problem == "The hub does not answer" }
        try await Task.sleep(for: .milliseconds(1000))
        XCTAssertTrue((3 ... 6).contains(asksOfHub), "\(asksOfHub) in a second: at 0, 0.1, 0.3, 0.7, 1.1")
        reach = .success(URL(string: "http://hub.test:7424/device#screen=fs_1"))
        let before = asksOfHub
        screen.hurry()
        await eventually("asked at once when the hub is there", within: 0.3) { self.screen.isThere }
        XCTAssertEqual(asksOfHub, before + 1)
        XCTAssertNil(screen.problem)
        // The address changed: the page there is of no use.
        screen.found(hub: true, at: URL(string: "http://hub.test:7424"))
        XCTAssertTrue(screen.isThere)
        screen.found(hub: true, at: URL(string: "http://192.0.2.7:7424"))
        await eventually("it is loaded from there") { self.page.loads == 2 }
    }

    // MARK: Brightness, press, voice

    func testTheBrightnessIsOnlyLent() async throws {
        await make()
        screen.wants(brightness: 0.2)
        XCTAssertEqual(glass, 0.8, "nothing lies on the glass")
        screen.take(text("x"))
        await eventually("it is up") { self.screen.isUp }
        XCTAssertEqual(glass, 0.2)
        screen.wants(brightness: 1)
        XCTAssertEqual(glass, 1)
        screen.rest()
        XCTAssertEqual(glass, 0.8, "the app leaves: as the person had it")
        screen.activate()
        XCTAssertEqual(glass, 0.8, "the next node has not said anything yet")
        screen.wants(brightness: 0.5)
        screen.putAway()
        XCTAssertEqual(glass, 0.8)
    }

    func testAPressOnThePageIsTheButton() async throws {
        await make(.isTheApp)
        await eventually("it is there") { self.screen.isThere }
        page.says(.press(true))
        XCTAssertTrue(live.isPressed)
        page.says(.press(false))
        XCTAssertFalse(live.isPressed)
        page.says(.press(true))
        page.dies()
        XCTAssertFalse(live.isPressed, "nobody holds it any more")
        await live.setSwitch(false, of: .button)
        await eventually("it is there again") { self.screen.isThere }
        page.says(.press(true))
        XCTAssertFalse(live.isPressed, "only while the button is lent")
    }

    func testAVoiceNeedsAFinger() async throws {
        await make(.isTheApp)
        await eventually("it is there") { self.screen.isThere }
        page.wasTouched = false
        page.says(.voice("a", .start))
        await eventually("nothing is recorded") { self.page.voices["a"] == .some(.none) }
        page.wasTouched = true
        page.says(.voice("b", .start))
        try await Task.sleep(for: .milliseconds(300))
        page.says(.voice("b", .stop))
        await eventually("it is handed over") { self.page.voices["b"] != nil }
        let said = try XCTUnwrap(page.voices["b"] ?? nil)
        XCTAssertGreaterThan(said.milliseconds, 200)
        XCTAssertEqual(String(decoding: said.data[4 ..< 8], as: UTF8.self), "ftyp", "a whole m4a")
        // Thrown away: the page is told nothing.
        page.says(.voice("c", .start))
        try await Task.sleep(for: .milliseconds(50))
        page.says(.voice("c", .drop))
        page.says(.voice("d", .stop))
        await eventually("one that never ran has nothing") { self.page.voices["d"] == .some(.none) }
        XCTAssertNil(page.voices["c"])
        XCTAssertEqual(page.states.filter { !$0.hasPrefix("c") }, ["b wait", "b runs"], "one it may not record is not waited for")
        // A call takes the microphone, or ten minutes are over: what was said is kept until the page
        // stops it, and until then the page is told only that it is over.
        page.says(.voice("f", .start))
        try await Task.sleep(for: .milliseconds(150))
        voice.onTaken?()
        try await Task.sleep(for: .milliseconds(100))
        XCTAssertNil(page.voices["f"])
        XCTAssertEqual(page.states.suffix(3), ["f wait", "f runs", "f over"])
        page.says(.voice("f", .stop))
        await eventually("it has it all the same") { (self.page.voices["f"] ?? nil) != nil }
        // Nobody is looking at it.
        screen.lookAway()
        page.says(.voice("e", .start))
        await eventually("nothing is recorded") { self.page.voices["e"] == .some(.none) }
    }

    /// The page counts from the moment it records, not from the press.
    func testItSaysHowARecordingStands() async throws {
        await make(.isTheApp, longest: 0.3)
        await eventually("it is there") { self.screen.isThere }
        voice.isAsking = true
        page.says(.voice("a", .start))
        try await Task.sleep(for: .milliseconds(200))
        XCTAssertEqual(page.states, ["a wait"], "the person is still asked")
        voice.isAsking = false
        await eventually("they said yes") { self.page.states == ["a wait", "a runs"] }
        await eventually("its longest time is up") { self.page.states == ["a wait", "a runs", "a over"] }
        XCTAssertNil(page.voices["a"], "nothing is handed over before it is asked for")
        page.says(.voice("a", .stop))
        await eventually("it was kept") { (self.page.voices["a"] ?? nil) != nil }
        // The person says no.
        voice.allows = false
        page.says(.voice("b", .start))
        await eventually("there is none") { self.page.voices["b"] == .some(.none) }
        XCTAssertEqual(page.states.last, "b wait", "it never ran")
        // The question goes while they are asked.
        (voice.allows, voice.isAsking) = (true, true)
        page.says(.voice("c", .start))
        try await Task.sleep(for: .milliseconds(50))
        page.says(.voice("c", .drop))
        voice.isAsking = false
        try await Task.sleep(for: .milliseconds(150))
        XCTAssertEqual(page.states.last, "c wait", "nor did this one")
    }

    func testWhatThePageSaysIsReadCarefully() {
        XCTAssertEqual(ScreenEvent(["t": "showing", "what": "widget", "words": "Tea?"]), .showing(.widget, "Tea?"))
        XCTAssertEqual(ScreenEvent(["t": "showing", "what": "clock"]), .showing(.clock, ""))
        XCTAssertEqual(ScreenEvent(["t": "press", "down": true]), .press(true))
        XCTAssertEqual(ScreenEvent(["t": "voice", "id": 7, "do": "stop"]), .voice("7", .stop))
        XCTAssertEqual(ScreenEvent(["t": "key"]), .gone)
        for odd: Any in [["t": "showing", "what": "drawing"], ["t": "showing"], ["t": "voice", "id": "x", "do": "play"], ["t": "ready", "v": 1], ["t": "later"], "ready", 3] {
            XCTAssertNil(ScreenEvent(odd), "\(odd)")
        }
    }

    func testASoundSessionThatServesAVoice() {
        XCTAssertEqual(SoundUse.kind(for: [.voice]), .recordsAVoice)
        XCTAssertEqual(SoundUse.kind(for: [.voice, .stream]), .recordsBesideOthers, "the stream is not begun anew")
        XCTAssertEqual(SoundUse.kind(for: [.voice, .playing]), .recordsAVoice)
        XCTAssertEqual(SoundUse.kind(for: [.voice, .story]), .recordsAlone)
    }
}

/// The web view itself, with a page that keeps to the contract (`StandInHub`).
@MainActor
final class HubPageTests: XCTestCase {
    private var hub: StandInHub!
    private var page: HubPage!
    private var events: [ScreenEvent] = []

    override func setUp() async throws {
        hub = try StandInHub()
        page = HubPage(keeps: false)
        page.onEvent = { self.events.append($0) }
    }

    override func tearDown() async throws {
        page.drop()
        hub.stop()
        HubPage.patience = 10
    }

    private var view: WKWebView? { page.stand.subviews.first as? WKWebView }
    private func said() async -> String { (try? await view?.evaluateJavaScript("JSON.stringify(said)") as? String) ?? "" }

    func testItIsLoadedAndTold() async throws {
        let isThere = await page.load(hub.address)
        XCTAssertTrue(isThere)
        await eventually("it says what is there") { self.events == [.showing(.clock, "")] }
        let thing = NodeShow(.text, text: "Tea \"now\"\n?", color: 0xFFAA00, emoji: "🫖", milliseconds: 60000, id: 0)
        let how = await page.show(thing)
        XCTAssertEqual(how, .up)
        XCTAssertEqual(events.last, .showing(.text, thing.text))
        page.set(earth: true)
        await page.close()
        XCTAssertEqual(events.last, .showing(.clock, ""))
        let said = await said()
        XCTAssertTrue(said.contains(#"["bare",true]"#), said)
        XCTAssertTrue(said.contains(#"["earth",true]"#), said)
        for part in [#""what":"text""#, #""color":16755200"#, #""emoji":"🫖""#, #""for_ms":60000"#, #""show_id":0"#] { XCTAssertTrue(said.contains(part), said) }
        // The key is in no request.
        XCTAssertEqual(hub.requests.first, "GET /device")
        XCTAssertNil(view?.url?.fragment)
    }

    func testHowAThingWent() async throws {
        _ = await page.load(hub.address)
        let bad = await page.show(NodeShow(.image, text: "bad", id: 4)), broken = await page.show(NodeShow(.image, text: "broken", id: 5))
        XCTAssertEqual([bad, broken], [.notFound, .failed])
        // It goes in the middle of one.
        let page = page!, never = Task { await page.show(NodeShow(.image, text: "never", id: 6)) }
        try await Task.sleep(for: .milliseconds(200))
        page.drop()
        let gone = await never.value
        XCTAssertNil(gone)
    }

    /// A page of somebody's own lies in a frame inside, and reaches the same door.
    func testAFrameInsideIsNotHeard() async throws {
        _ = await page.load(hub.address)
        _ = await page.show(NodeShow(.page, text: "inside", id: 1))
        await eventually("the frame is there") { self.hub.requests.contains("GET /inner") }
        try await Task.sleep(for: .milliseconds(500))
        XCTAssertFalse(events.contains(.showing(.text, "from inside")))
        XCTAssertEqual(events.last, .showing(.page, "inside"))
    }

    func testThePageGoesNowhere() async throws {
        _ = await page.load(hub.address)
        for script in ["location.href = 'http://127.0.0.1:9/elsewhere'", "window.open('http://127.0.0.1:9/')", "location.href = '/other'", "location.href = 'tel:123'"] {
            _ = try? await view?.evaluateJavaScript(script + "; 1")
        }
        try await Task.sleep(for: .milliseconds(400))
        XCTAssertEqual(view?.url?.path, "/device")
        XCTAssertFalse(hub.requests.contains("GET /other"))
        let how = await page.show(NodeShow(.text, text: "still here"))
        XCTAssertEqual(how, .up)
        XCTAssertFalse(events.contains(.gone))
        // Loaded anew by itself it would be without its key: the app does that.
        _ = try? await view?.evaluateJavaScript("location.reload(); 1")
        await eventually("the app hears of it") { self.events.last == .gone }
        XCTAssertEqual(hub.requests.filter { $0 == "GET /device" }.count, 1)
        XCTAssertNil(view)
        let again = await page.load(hub.address)
        XCTAssertTrue(again)
    }

    func testAPageThatDoesNotCome() async throws {
        hub.answer(with: 503)
        let refused = await page.load(hub.address)
        XCTAssertFalse(refused)
        hub.answer(with: 200)
        let there = await page.load(hub.address)
        XCTAssertTrue(there)
        // An older hub has another page there, which never says that it is ready.
        let old = try StandInHub(page: "<!DOCTYPE html><p>START")
        defer { old.stop() }
        HubPage.patience = 0.5
        let silent = await page.load(old.address)
        XCTAssertFalse(silent)
        let address = hub.address
        hub.stop()
        try await Task.sleep(for: .milliseconds(100))
        let away = await page.load(address)
        XCTAssertFalse(away)
        XCTAssertFalse(events.contains(.gone), "one that was never there is not gone")
    }

    func testAVoiceIsHandedOver() async throws {
        _ = await page.load(hub.address)
        page.give(voice: MadeVoice.tone(seconds: 1), for: "v1")
        page.give(voice: nil, for: "v2")
        await eventuallyAsync("it has both") { await self.said().contains(#"["voice","v2",null,null,null]"#) }
        let said = await said()
        XCTAssertTrue(said.contains(#"["voice","v1","audio/mp4",1000,"#), said)
    }

    /// The hub's page keeps what it asked for under a number, and finds it under the same one only.
    func testThePagesNameForAVoiceGoesBackAsItCame() async throws {
        _ = await page.load(hub.address)
        _ = try? await view?.evaluateJavaScript("el('talk').click(); 1")
        await eventually("it asks") { self.events.last == .voice("1", .start) }
        page.give(voice: MadeVoice.tone(seconds: 1), for: "1")
        await eventuallyAsync("it finds it") { await self.said().contains(#"["voice",1,"audio/mp4""#) }
        page.tell(.runs, of: "1")
        await eventuallyAsync("and hears how it stands") { await self.said().contains(#"["recording",1,"runs"]"#) }
        // A page from before that word.
        _ = try? await view?.evaluateJavaScript("delete fractonicaScreen.recording; 1")
        page.tell(.over, of: "1")
        page.give(voice: nil, for: "1")
        await eventuallyAsync("which misses nothing") { await self.said().contains(#"["voice",1,null"#) }
        let said = await said()
        XCTAssertFalse(said.contains("over"), said)
    }

    /// The largest there can be: ten minutes. It is sent, not recorded here.
    func testTenMinutesOfVoiceFit() async throws {
        _ = await page.load(hub.address)
        page.give(voice: VoiceRecording(data: Data(count: 5_000_000), milliseconds: 600_000), for: "long")
        await eventuallyAsync("it has it") { await self.said().contains(#"["voice","long","audio/mp4",600000,6666668]"#) }
    }

    /// The model and the page together, as the node drives them.
    func testAllTheWay() async throws {
        let live = LiveModel(source: .made, folder: nil, table: .phone, firstOn: [.button, .screen], devices: LiveTests.FakeDevices())
        live.belongs(to: LiveModel.Owner(hub: "h", client: "c"))
        let hub = hub!, screen = ScreenModel(
            place: .comesOver, live: live, page: page, voice: MadeVoice(), light: .none, pace: .init(leave: 0.2)) { hub.address }
        var answers: [NodeShowed] = [], showing: [NodeShow.What] = []
        screen.onAnswer = { answers.append($1) }
        screen.onShowing = { what, _ in showing.append(what) }
        screen.activate()
        screen.found(hub: true)
        screen.take(NodeShow(.text, text: "for half a second", milliseconds: 500))
        await eventually("it is up") { screen.isUp }
        XCTAssertEqual(answers, [.up])
        await eventually("its time is over, and it goes") { !screen.isNeeded }
        XCTAssertEqual(showing.filter { $0 != .clock }, [.text])
        XCTAssertEqual(showing.last, .clock)
        XCTAssertNil(view)
        screen.rest()
    }

    private func eventuallyAsync(_ what: String, _ condition: () async -> Bool) async {
        for _ in 0 ..< 100 {
            if await condition() { return }
            try? await Task.sleep(for: .milliseconds(50))
        }
        XCTFail("never: \(what)")
    }
}
