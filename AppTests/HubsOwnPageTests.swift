import AVFoundation
import FractonicaClient
import FractonicaEarlier
import FractonicaRecords
import WebKit
import XCTest
@testable import FractonicaInstruments

/// The hub's own page in the app's web view, at a private hub (SCREEN-1): both
/// halves of the contract of devices spec 13 (§13.13) together. The page is the
/// one that is built in the `devices` checkout; without one that can be an app's
/// screen the tests are skipped, and say so.
@MainActor
final class HubsOwnPageTests: XCTestCase {
    private var hub: TestHub!
    private var home: URL!
    private var app: LoneDevice!
    private var alias: JSONValue = .null
    #if os(macOS)
    private var window: NSWindow?
    #endif
    private var screen: ScreenModel { app.device.screen! }
    private var view: WKWebView? { screen.hubPage?.stand.subviews.first as? WKWebView }

    override func setUp() async throws {
        hub = try TestHub()
        try await hub.op("network_set", ["ssid": "test-net"])
        home = FileManager.default.temporaryDirectory.appendingPathComponent("fx-page-\(UUID().uuidString.prefix(8))")
        app = LoneDevice(folder: home, vault: MemoryVault(), source: .made, table: .phone, looks: false)
        app.activate()
        app.pairing.draft = PairingDraft(address: hub.address.description, code: try await hub.pairingCode(name: "Old phone"))
        await app.pairing.pair()
        await eventually("the app is a device") { app.device.isDevice }
        alias = .string(try XCTUnwrap(app.device.standing?.alias))
        for _ in 0 ..< 240 where !screen.isThere && screen.problem == nil { try await Task.sleep(for: .milliseconds(50)) }
        guard screen.isThere else { throw XCTSkip("no page that can be an app's screen is built in the devices checkout: \(screen.problem ?? "it says nothing")") }
        // In a window, as the apps have it: in none a page plays nothing. Nobody sees this one.
        let glass = CGRect(x: 0, y: 0, width: 393, height: 852)
        #if os(macOS)
        let window = NSWindow(contentRect: glass, styleMask: .borderless, backing: .buffered, defer: false)
        window.isReleasedWhenClosed = false
        window.alphaValue = 0
        window.ignoresMouseEvents = true
        if let stand = screen.hubPage?.stand { window.contentView?.addSubview(stand) }
        window.orderBack(nil)
        self.window = window
        #endif
        screen.hubPage?.stand.frame = glass
        view?.frame = glass
        try await hub.op("wait_for_device", ["selector": alias, "state": "online", "timeout_s": 10])
    }

    override func tearDown() async throws {
        app?.rest()
        app?.device.quit()
        hub?.remove()
        #if os(macOS)
        window?.close()
        #endif
        if let home { try? FileManager.default.removeItem(at: home) }
    }

    private func show(_ what: String, _ more: JSONObject = [:]) async -> String {
        do {
            var args = more
            (args["device"], args["what"]) = (alias, .string(what))
            return try await hub.op("screen_show", .object(args))["shown"]?.string ?? "nothing"
        } catch { return "\(error)" }
    }

    private func file(_ name: String, _ data: Data) throws -> JSONValue {
        let file = home.appendingPathComponent(name)
        try data.write(to: file)
        return .string(file.path)
    }

    private func words() async -> String { (try? await view?.evaluateJavaScript("document.body.innerText") as? String) ?? "" }

    /// Presses what says `word`, as a finger would: the page asks for a press before it records.
    private func press(_ word: String) async {
        let script = """
        (() => { const b = [...document.querySelectorAll('button')].find((b) => !b.disabled && b.offsetParent !== null && b.innerText.trim().toLowerCase().startsWith(word));
        if (!b) return false; b.click(); return true; })()
        """.replacingOccurrences(of: "word)", with: "'\(word.lowercased())')")
        await eventually("there is a button \(word)") {
            screen.hubPage?.touched = .now
            return (try? await view?.evaluateJavaScript(script) as? Bool) == true
        }
    }

    private func ask(_ widget: JSONValue) async throws -> JSONValue {
        let made = try await hub.op("widget_show", ["device": alias, "widget": widget]), id = try XCTUnwrap(made["widget_id"])
        await eventually("it is on the screen") { (try? await hub.op("widget_get", ["widget_id": id]))?["state"]?.string == "shown" }
        XCTAssertEqual(screen.showing, .widget)
        return id
    }

    func testWhatCanBeShown() async throws {
        XCTAssertEqual(screen.showing, .clock)
        XCTAssertNil(view?.url?.fragment, "the page took the key out of its address")
        let text = await show("text", ["value": "Dinner", "color": "#ffd000", "emoji": "🍲"])
        XCTAssertEqual(text, "Dinner")
        XCTAssertEqual(screen.showing, .text)
        let isThere = await words().contains("Dinner")
        XCTAssertTrue(isThere)
        for face in ["instrument", "reading", "earth-phase"] {
            let shown = await show("clock", ["value": .string(face)])
            XCTAssertEqual(shown, face)
        }
        let red = Data(base64Encoded: "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8DwHwAFBQIAX8jx0gAAAABJRU5ErkJggg==")!
        let picture = await show("image", ["file": try file("p.png", red)])
        XCTAssertEqual(picture, "p.png")
        XCTAssertEqual(screen.showing, .image)
        let broken = await show("image", ["file": try file("broken.png", Data([1, 2, 3]))])
        XCTAssertTrue(broken.contains("cannot show"), broken)
        XCTAssertEqual(screen.showing, .image, "what was there is there still")
        // A sound without a press before it: a browser gives none, the app's web view does.
        let sound = await show("sound", ["file": try file("s.m4a", try XCTUnwrap(MadeVoice.tone(seconds: 1, level: 0)).data)])
        XCTAssertEqual(sound, "s.m4a")
        let own = await show("page", ["html": "<!DOCTYPE html><h1>mine</h1><script>try { webkit.messageHandlers.fractonica.postMessage({ t: 'key' }) } catch (e) {}</script>"])
        XCTAssertEqual(own, "page")
        try await Task.sleep(for: .milliseconds(500))
        XCTAssertTrue(screen.isThere, "what runs inside says nothing to the app")
        XCTAssertEqual(screen.showing, .page)
    }

    func testAQuestionIsAnswered() async throws {
        let id = try await ask(["title": "Dinner", "from": "Claude", "parts": [["choice": "cook", "ask": "What shall we cook?", "options": ["Soup", "Tacos"]]]])
        let isAsked = await words().contains("What shall we cook?")
        XCTAssertTrue(isAsked)
        await press("Tacos")
        await press("Done")
        let answer = try await hub.op("widget_wait", ["widget_id": id, "wait_s": 10])
        XCTAssertEqual(answer["state"]?.string, "answered")
        XCTAssertEqual(answer["answers"]?["cook"]?.string, "Tacos")
    }

    /// In the big app × is the app's own, and the page says how that ended.
    func testPutAwayItIsDeclined() async throws {
        let id = try await ask(["title": "Dinner", "parts": [["choice": "cook", "ask": "What?", "options": ["Soup", "Tacos"]]]])
        await screen.hubPage?.close()
        await eventually("the clock is there again") { screen.showing == .clock }
        await eventually("the hub knows it") { (try? await hub.op("widget_get", ["widget_id": id]))?["state"]?.string == "declined" }
    }

    /// The page has the recording: while it records it says "Listening", and offers none of the two.
    private func isRecorded() async -> Bool {
        let words = await words().lowercased()
        return words.contains("again") && !words.contains("listening")
    }

    /// Recorded by the app, played and sent by the page, a file at the hub.
    func testASpokenAnswer() async throws {
        let id = try await ask(["title": "Say it", "parts": [["audio": "said", "ask": "Say something"]]])
        await press("Record")
        try await Task.sleep(for: .milliseconds(1200))
        await press("Stop")
        await eventually("it can be heard again") { await isRecorded() }
        try await Task.sleep(for: .milliseconds(500))
        await press("Done")
        let answer = try await hub.op("widget_wait", ["widget_id": id, "wait_s": 15])
        XCTAssertEqual(answer["state"]?.string, "answered", "\(answer.text)")
        let said = answer["answers"]?["said"], one = said?.array?.first ?? said
        let path = try XCTUnwrap(one?["file"]?.string ?? one?.string, "\(answer.text)")
        let sound = try AVAudioFile(forReading: URL(fileURLWithPath: path))
        XCTAssertEqual(Double(sound.length) / sound.fileFormat.sampleRate, 1.5, accuracy: 0.6)
    }

    /// A call takes the microphone, or the ten minutes are up: the page stops counting and has what was said.
    func testAnAnswerThatEndsByItself() async throws {
        let knows = try await view?.evaluateJavaScript("typeof fractonicaScreen.recording") as? String
        try XCTSkipIf(knows != "function", "the page that is built in the devices checkout is from before `recording`: build it anew")
        let id = try await ask(["title": "Say it", "parts": [["audio": "said", "ask": "Say something"]]])
        let voice = try XCTUnwrap(screen.voice.recorder as? MadeVoice)
        voice.isAsking = true
        await press("Record")
        // Longer than the page waits for an app from before that word.
        try await Task.sleep(for: .milliseconds(700))
        var said = await words().lowercased()
        XCTAssertFalse(said.contains("listening"), "it counts while the person is asked: \(said)")
        voice.isAsking = false
        await eventually("it counts") { await words().lowercased().contains("listening") }
        try await Task.sleep(for: .milliseconds(900))
        said = await words().lowercased()
        XCTAssertTrue(said.contains("listening"), said)
        voice.onTaken?()
        await eventually("without a press") { await isRecorded() }
        try await Task.sleep(for: .milliseconds(500))
        await press("Done")
        let answer = try await hub.op("widget_wait", ["widget_id": id, "wait_s": 15])
        XCTAssertEqual(answer["state"]?.string, "answered", "\(answer.text)")
        let file = answer["answers"]?["said"], one = file?.array?.first ?? file
        let path = try XCTUnwrap(one?["file"]?.string ?? one?.string, "\(answer.text)")
        let sound = try AVAudioFile(forReading: URL(fileURLWithPath: path))
        XCTAssertEqual(Double(sound.length) / sound.fileFormat.sampleRate, 1, accuracy: 0.4, "from the yes to the call, without the time they were asked")
    }

    /// The page's process ends: it is loaded anew, and has again what it had.
    func testWhatWasThereIsThereAgain() async throws {
        _ = await show("text", ["value": "still"])
        screen.hubPage?.onEvent?(.gone)
        _ = await screen.hubPage?.load(URL(string: "about:blank")!)
        XCTAssertFalse(screen.isThere)
        await eventually("it is back") { screen.isThere && screen.showing == .text }
        await eventually("with its words") { await words().contains("still") }
    }
}
