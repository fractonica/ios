import FractonicaClient
import FractonicaNode
import FractonicaRecords
import XCTest
@testable import FractonicaInstruments

/// The screen of Fractonica Device at a private hub (SCREEN-1): the hub's own commands for
/// a screen and for widgets, through the node, the app and a web view. The page in it is
/// `StandInHub`'s, which says how each thing goes; what the hub's own page draws is tested
/// where that is made.
@MainActor
final class ScreenHubTests: XCTestCase {
    private var hub: TestHub!
    private var page: StandInHub!
    private var home: URL!
    private var app: LoneDevice!
    private var alias: JSONValue = .null
    private var screen: ScreenModel { app.device.screen! }

    override func setUp() async throws {
        hub = try TestHub()
        page = try StandInHub()
        try await hub.op("network_set", ["ssid": "test-net"])
        home = FileManager.default.temporaryDirectory.appendingPathComponent("fx-screen-\(UUID().uuidString.prefix(8))")
        app = LoneDevice(folder: home, vault: MemoryVault(), source: .made, table: .phone, looks: false)
        app.device.screen?.standIn = page.address
        app.activate()
        app.pairing.draft = PairingDraft(address: hub.address.description, code: try await hub.pairingCode(name: "Old phone"))
        await app.pairing.pair()
        await eventually("the app is a device") { self.app.device.isDevice }
        await eventually("the page is there: \(screen.problem ?? "no problem"), \(page.requests)") { self.screen.isThere }
        alias = .string(try XCTUnwrap(app.device.standing?.alias))
        _ = try await hub.op("wait_for_device", ["selector": alias, "state": "online", "timeout_s": 10])
    }

    override func tearDown() async throws {
        app?.rest()
        app?.device.quit()
        hub?.remove()
        page?.stop()
        if let home { try? FileManager.default.removeItem(at: home) }
    }

    /// What `fr screen show` answers: what is shown, or why not.
    @discardableResult
    private func show(_ what: String, _ more: JSONObject = [:]) async -> String {
        do {
            var args = more
            (args["device"], args["what"]) = (alias, .string(what))
            let answer = try await hub.op("screen_show", .object(args))
            return answer["shown"]?.string ?? "nothing"
        } catch { return "\(error)" }
    }

    private func command(_ command: String, _ args: JSONValue) async throws -> String {
        let answer = try await hub.op("command_send", ["selector": alias, "instance": "screen", "command": .string(command), "args": args])
        let result = answer["results"]?.array?.first
        return result?["status"]?.string == "ok" ? "ok" : String(describing: result)
    }

    /// What the hub knows of the screen.
    private func told() async throws -> JSONValue? {
        try await hub.op("capability_list", ["device": alias])["device"]?["instances"]?.array?.first { $0["name"]?.string == "screen" }
    }

    func testTheHubPutsThingsOnIt() async throws {
        XCTAssertTrue(app.device.standing?.screens == true)
        XCTAssertEqual(screen.showing, .clock)
        let traits = try await told()?["traits"]
        XCTAssertEqual(traits?["page"], true)
        XCTAssertEqual(traits?["lent"], true)
        let size = ThisDevice.glass
        XCTAssertEqual([traits?["width"]?.number, traits?["height"]?.number], [Double(size.width), Double(size.height)])

        let text = await show("text", ["value": "Dinner", "color": "#ffd000", "emoji": "🍲"])
        XCTAssertEqual(text, "Dinner")
        XCTAssertEqual(screen.showing, .text)
        XCTAssertEqual(app.live.live, [], "what lies on the screen is not live")
        // A file: the page fetches it by its number.
        let picture = home.appendingPathComponent("p.png")
        try Data([0x89, 0x50, 0x4E, 0x47]).write(to: picture)
        let image = await show("image", ["file": .string(picture.path)])
        XCTAssertEqual(image, "p.png")
        XCTAssertEqual(screen.showing, .image)
        // For a time, and then the clock by itself.
        await show("text", ["value": "short", "for_s": 1])
        await eventually("the clock is there again") { self.screen.showing == .clock }
        // How it went is what the page says.
        let gone = await show("text", ["value": "bad"])
        XCTAssertTrue(gone.contains("not_found") || gone.contains("NOT_FOUND"), gone)
        let face = await show("clock", ["value": "earth-phase"])
        XCTAssertEqual(face, "earth-phase")
    }

    func testAWidgetIsAskedAndTakenAway() async throws {
        await show("text", ["value": "under it"])
        let widget: JSONValue = ["title": "Dinner", "parts": [["choice": "cook", "ask": "What?", "options": ["Soup", "Tacos"]]]]
        let made = try await hub.op("widget_show", ["device": alias, "widget": widget])
        let id = try XCTUnwrap(made["widget_id"])
        await eventually("the hub knows that it is there") { (try? await self.hub.op("widget_get", ["widget_id": id]))?["state"]?.string == "shown" }
        XCTAssertEqual(screen.showing, .widget)
        try await hub.op("widget_end", ["widget_id": id])
        await eventually("it is taken away") { self.screen.showing != .widget }
        // The app was away, and was another page since: it is asked again when it is back.
        let twice = try await hub.op("widget_show", ["device": alias, "widget": widget]), second = try XCTUnwrap(twice["widget_id"])
        await eventually("it is there") { screen.showing == .widget }
        app.device.quit()
        try await hub.op("wait_for_device", ["selector": alias, "state": "offline", "timeout_s": 20])
        screen.found(hub: true, at: URL(string: "http://192.0.2.1:7424"))
        await eventually("a page with nothing on it") { screen.showing == .clock && screen.isThere }
        app.device.askAgain()
        await eventually("it is asked for again", within: 30) { app.device.isDevice && screen.showing == .widget }
        let again = try await hub.op("widget_get", ["widget_id": second])
        XCTAssertEqual(again["state"]?.string, "shown")
    }

    func testTheSwitchAndTheBrightness() async throws {
        let bright = try await command("set_brightness", ["level": 51])
        XCTAssertEqual(bright, "ok")
        await app.live.setSwitch(false, of: .screen)
        await eventually("the hub knows it") { await self.show("text", ["value": "x"]).contains("switched off on the device") }
        XCTAssertFalse(screen.isOffered)
        await app.live.setSwitch(true, of: .screen)
        await eventually("the page is there again") { self.screen.isThere }
        await eventually("and shows") { await self.show("text", ["value": "back"]) == "back" }
        await app.live.take(.scanner)
        await eventually("the camera is in use") { await self.show("text", ["value": "x"]).contains("in use on the device itself") }
        app.live.giveBack(.scanner)
        await eventually("and free") { await self.show("text", ["value": "again"]) == "again" }
    }

    /// The key the hub gives for its page: it opens nothing but what the screen shows.
    func testThePagesKey() async throws {
        let api = await app.pairing.api()
        let first = try await XCTUnwrap(api).screen(), second = try await XCTUnwrap(api).screen()
        XCTAssertEqual(first, second)
        XCTAssertEqual(first.path, "/device")
        XCTAssertEqual([first.host, first.port.map(String.init)], [hub.address.url.host, hub.address.url.port.map(String.init)])
        let key = try XCTUnwrap(first.fragment?.split(separator: "=").last.map(String.init))
        XCTAssertTrue(key.hasPrefix("fs_"))
        XCTAssertFalse(first.absoluteString.dropLast(first.fragment?.count ?? 0).contains(key), "it is in no request")
        var me = URLRequest(url: try XCTUnwrap(URL(string: "/v1/me", relativeTo: first)))
        me.setValue("Bearer \(key)", forHTTPHeaderField: "Authorization")
        let (_, answer) = try await URLSession.shared.data(for: me)
        XCTAssertEqual((answer as? HTTPURLResponse)?.statusCode, 403)
    }
}
