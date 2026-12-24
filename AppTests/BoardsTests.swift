import XCTest
import FractonicaClient
import FractonicaKit
import FractonicaRecords
@testable import Fractonica
@testable import FractonicaInstruments

/// BOARDS: which boards a launch shows, what the pages say in each mode, how
/// a value is set and a command given, and what the hub lets the app do.
///
/// Nothing here talks to a hub or a board: the link is tested in the package
/// (Tools/test-link.sh), the app as a device in its own (Tools/test-node.sh).
@MainActor
final class BoardsTests: XCTestCase {
    private let clock = Catalogue.saros141
    private let a = Instant(unixSeconds: 1_791_460_800)!
    private let utc = TimeZone(identifier: "UTC")!

    private func model(_ more: String...) -> AppModel {
        AppModel(arguments: LaunchArguments(["--t", "1791460800", "--screen", "boards"] + more))
    }

    private func field(_ capability: String, _ name: String) throws -> CatalogField {
        try XCTUnwrap(FleetDemo.catalog.capabilities[capability]?.property(name))
    }

    private func write(_ value: JSONValue, _ capability: String, _ name: String, _ mode: DisplayMode = .pure) throws -> QuantityText {
        QuantityText.write(value, of: try field(capability, name), capability, clock: clock, now: a, mode: mode)
    }

    // MARK: Which boards

    func testALaunchThatPinsAnythingNeverSeesARealBoard() {
        func source(_ arguments: String...) -> FleetSource {
            let arguments = LaunchArguments(arguments)
            return FleetSource(arguments, journal: JournalSource(arguments, hostsTests: false))
        }
        XCTAssertEqual(source(), .live)
        XCTAssertEqual(source("--t", "1791460800"), .off)
        XCTAssertEqual(source("--screen", "journal"), .off)
        XCTAssertEqual(source("--screen", "boards"), .demo)
        XCTAssertEqual(source("--screen", "instrument"), .demo)
        XCTAssertEqual(source("--screen", "boards", "--boards", "off"), .off)
        XCTAssertEqual(source("--boards", "demo"), .demo)
        XCTAssertEqual(source("--boards", "nonsense", "--mode", "pure"), .off)
        XCTAssertEqual(source("--journal-home", "/tmp/somewhere"), .live)
        XCTAssertEqual(source("--journal-home", "/tmp/somewhere", "--boards", "off"), .off)
        // The app that hosts these tests has none, and is no device.
        XCTAssertEqual(AppModel(arguments: .none).fleet.source, .off)
    }

    func testTheTabIsThereOnlyWhileAHubAllowsIt() {
        XCTAssertFalse(AppModel(arguments: LaunchArguments(["--screen", "now"])).fleet.showsTab)
        XCTAssertTrue(model().fleet.showsTab)
        XCTAssertFalse(model("--boards", "off").fleet.showsTab)
    }

    func testAPageOpensTheNextAndLeadsBack() {
        let model = model()
        model.open(board: "02d000000001")
        XCTAssertEqual(model.screen, .board)
        model.open(instrument: "status")
        XCTAssertEqual(model.screen, .instrument)
        model.goBack()
        XCTAssertEqual(model.screen, .board)
        // Another board opens without the instrument of the one before.
        model.open(board: "02d000000003")
        XCTAssertNil(model.fleet.shownInstrument)
        model.goBack()
        XCTAssertEqual(model.screen, .boards)
        model.goBack()
        XCTAssertEqual(model.screen, .boards)
        // Launched on a page, the page has something on it.
        let launched = AppModel(arguments: LaunchArguments(["--screen", "instrument"]))
        XCTAssertEqual(launched.fleet.board(launched.fleet.shownBoard)?.instrument(launched.fleet.shownInstrument ?? "")?.capability, "fr.stepper")
    }

    // MARK: What the pages say

    func testTheListSaysWhoIsHereAndSinceWhenTheOthersAreNot() throws {
        let fleet = model().fleet
        let pure = BoardsReading.read(fleet.link, deviceID: fleet.deviceID, clock: clock, now: a, mode: .pure, zone: utc)
        XCTAssertEqual(pure.state, "6 here")
        XCTAssertEqual(pure.rows.map(\.name), ["desk-pad", "garden-cam", "kitchen-scale", "pocket", "porch-mic", "turntable", "attic-pad", "spare-one"])
        XCTAssertEqual(pure.rows.filter(\.isThisDevice).map(\.name), ["pocket"])
        XCTAssertEqual(pure.rows[5].what, "button, light, stepper, buzzer, battery")
        let away = try XCTUnwrap(pure.rows.first { $0.name == "attic-pad" })
        let span = try clock.span(from: a.advanced(byMicroseconds: -290_000_000_000), to: a)
        XCTAssertEqual(away.what, "Away \(span.text(maxParts: 1))")
        XCTAssertNil(away.earth)
        XCTAssertEqual(pure.rows.last?.what, "Not seen yet")
        let earth = BoardsReading.read(fleet.link, deviceID: fleet.deviceID, clock: clock, now: a, mode: .earth, zone: utc)
        XCTAssertEqual(earth.rows.first { $0.name == "attic-pad" }?.earth, "⊕ 5 OCT 03:26")
    }

    func testTheListSaysHowTheLinkStands() {
        func state(_ state: FleetLink.State, _ problem: String? = nil) -> BoardsReading {
            var link = FleetLink.Status()
            link.state = state
            link.problem = problem
            return BoardsReading.read(link, deviceID: "", clock: clock, now: a, mode: .pure, zone: utc)
        }
        XCTAssertEqual(state(.connecting).state, "Connecting")
        XCTAssertEqual(state(.away, "no route").state, "Out of reach")
        XCTAssertEqual(state(.away, "no route").problem, "no route")
        XCTAssertEqual(state(.refused, "the app may not").state, "Not allowed")
        XCTAssertNil(state(.connecting, "no route").problem)
    }

    func testPureModeSaysQuantitiesInTheCoresWords() throws {
        // A time is a span: the board's 1 000 ms, exactly as the core says it.
        let span = try clock.span(from: a.advanced(byMicroseconds: -1_000_000), to: a)
        XCTAssertEqual(try write(1000, "fr.stepper", "release_ms"), QuantityText(text: span.text(maxParts: 2)))
        XCTAssertEqual(try write(1000, "fr.stepper", "release_ms", .earth).earth, "⊕ 1\u{202F}000 ms")
        // A rate is cycles per Blink: as many as hertz times the Blink there.
        let blink = Level.blink.periodSeconds(try clock.interval(at: a))
        let rate = BlinkRate(numerator: UInt64((1600 * blink * 1e9).rounded()), denominator: 1_000_000_000)
        XCTAssertEqual(try write(1600, "fr.stepper", "max_speed_hz").text, rate.text)
        XCTAssertEqual(try write(-1600, "fr.stepper", "speed_hz").text, "−\(rate.text)")
        XCTAssertEqual(try write(0, "fr.stepper", "speed_hz").text, "0")
        XCTAssertEqual(try write(1600, "fr.stepper", "max_speed_hz", .earth).earth, "⊕ 1\u{202F}600 steps a second")
        // A share is light and no number.
        XCTAssertEqual(try write(64, "fr.battery", "percent"), QuantityText(share: 0.64))
        XCTAssertEqual(try write(64, "fr.battery", "percent", .earth), QuantityText(earth: "⊕ 64 %", share: 0.64))
        // What the core has no unit for is the bare number.
        XCTAssertEqual(try write(3712, "fr.battery", "mv"), QuantityText(text: "3\u{202F}712"))
        XCTAssertEqual(try write(3712, "fr.battery", "mv", .earth).earth, "⊕ 3\u{202F}712 mV")
        // Words, yes and no, a colour, nothing told.
        XCTAssertEqual(try write("micro8", "fr.stepper", "step_mode").text, "eighth steps")
        XCTAssertEqual(try write(true, "fr.led", "on").text, "on")
        XCTAssertEqual(try write(0xFFB46B, "fr.led", "color").colour, 0xFFB46B)
        XCTAssertEqual(try write(.null, "fr.led", "on"), .untold)
    }

    /// Every page of every made-up board, and every field of every command:
    /// pure mode shows no Earth unit and no Earth sign, and Earth mode adds
    /// to what pure mode says and changes none of it.
    func testNoPageShowsAnEarthUnitInPureMode() throws {
        let fleet = model().fleet
        let forbidden = try NSRegularExpression(pattern: #"⊕|%|\b(ms|s|Hz|mV|mA|mg|MB|Ω|°C|dBm|second|minute|hour|percent|volt)s?\b"#)
        func check(_ text: String?, _ what: String) {
            guard let text else { return }
            XCTAssertEqual(forbidden.numberOfMatches(in: text, range: NSRange(text.startIndex..., in: text)), 0, "\(what): \(text)")
        }
        for board in fleet.link.fleet.list {
            let page = BoardReading.read(board, fleet: fleet.link.fleet, deviceID: fleet.deviceID, clock: clock, now: a, mode: .pure, zone: utc)
            XCTAssertEqual(page.rows.map(\.id), board.instruments.map(\.name))
            for row in page.rows { check(row.kind, board.alias); check(row.value?.spoken, "\(board.alias) \(row.id)") }
            for instrument in board.instruments {
                let pure = PartReading.read(instrument, on: board, fleet: fleet, clock: clock, now: a, mode: .pure)
                let earth = PartReading.read(instrument, on: board, fleet: fleet, clock: clock, now: a, mode: .earth)
                for (value, twin) in zip(pure.values + pure.others, earth.values + earth.others) {
                    check(value.words, instrument.name)
                    check(value.text.spoken, "\(instrument.name).\(value.id)")
                    XCTAssertEqual(value.text.text, twin.text.text)
                    XCTAssertEqual(value.text.share, twin.text.share)
                }
                for command in pure.commands {
                    check(InstrumentWords.command(instrument.capability, command.name), instrument.name)
                    for field in command.fields {
                        check(InstrumentWords.member(instrument.capability, field.name, unit: field.unit).words, "\(command.name).\(field.name)")
                        let standing = CommandForm.standing(field, now: nil)
                        check(QuantityText.write(standing, of: field, instrument.capability, clock: clock, now: a, mode: .pure).spoken, "\(command.name).\(field.name)")
                    }
                }
            }
        }
    }

    // MARK: A page of an instrument

    private func part(_ board: String, _ instrument: String, in fleet: FleetModel) throws -> PartReading {
        let board = try XCTUnwrap(fleet.board(board))
        return PartReading.read(try XCTUnwrap(board.instrument(instrument)), on: board, fleet: fleet, clock: clock, now: a, mode: .pure)
    }

    func testAnInstrumentShowsItsControlsThenItsCommandsThenTheRest() throws {
        let fleet = model().fleet
        // A coloured light: its three values are set in place, so `set` needs no button.
        let light = try part("02d000000001", "status", in: fleet)
        XCTAssertEqual(light.values.map(\.id), ["on", "brightness", "color"])
        XCTAssertTrue(light.values.allSatisfy { $0.setter?.command == "set" })
        XCTAssertEqual(light.commands.map(\.name), ["toggle", "blink", "stop"])
        XCTAssertTrue(light.others.isEmpty)
        // One of one colour and no dimmer has only its switch.
        XCTAssertEqual(try part(FleetDemo.firstBoardID, "status", in: fleet).values.map(\.id), ["on"])
        // A motor: how it stands, what can be done, then the long list of its settings.
        let motor = try part(FleetDemo.firstBoardID, "motor", in: fleet)
        XCTAssertEqual(motor.values.map(\.id), ["motion"])
        // What stops it stands first.
        XCTAssertEqual(motor.commands.prefix(3).map(\.name), ["stop", "halt", "move_to"])
        XCTAssertTrue(motor.others.contains { $0.id == "position" })
        // `set_volume` is the volume's own row.
        let buzzer = try part(FleetDemo.firstBoardID, "buzzer", in: fleet)
        XCTAssertEqual(buzzer.values.map(\.id), ["playing", "volume"])
        XCTAssertFalse(buzzer.commands.contains { $0.name == "set_volume" })
        // A button is only read.
        XCTAssertTrue(try part("02d000000001", "boot", in: fleet).commands.isEmpty)
        // What needs a picture or a list has no button.
        XCTAssertFalse(try part("02d000000001", "screen", in: fleet).commands.contains { ["bitmap", "ui_load"].contains($0.name) })
    }

    /// A light is switched on the board's own page; what was asked for and not answered is shown so.
    func testALightHasItsSwitchOnItsLine() throws {
        let fleet = model().fleet
        let desk = try XCTUnwrap(fleet.board("02d000000001"))
        let page = BoardReading.read(desk, fleet: fleet.link.fleet, deviceID: "", clock: clock, now: a, mode: .pure, zone: utc)
        XCTAssertEqual(page.rows.compactMap(\.power).map(\.isOn), [true])
        XCTAssertNil(page.rows.first { $0.id == "boot" }?.power)
        let asked = BoardReading.read(
            desk, fleet: fleet.link.fleet, pending: [ControlKey(board: desk.id, instrument: "status", member: "on"): false], deviceID: "",
            clock: clock, now: a, mode: .pure, zone: utc)
        let power = try XCTUnwrap(asked.rows.first { $0.id == "status" }?.power)
        XCTAssertTrue(power.isPending)
        XCTAssertEqual(power.isOn, false)
        // One that has not said how it is can be switched all the same.
        var silent = fleet.link.fleet
        silent.tell(desk.id, "status", "on", nil)
        let quiet = BoardReading.read(try XCTUnwrap(silent.boards[desk.id]), fleet: silent, deviceID: "", clock: clock, now: a, mode: .pure, zone: utc)
        XCTAssertNotNil(quiet.rows.first { $0.id == "status" }?.power)
        XCTAssertNil(quiet.rows.first { $0.id == "status" }?.power?.isOn)
    }

    func testEachKindOfValueHasItsControl() throws {
        XCTAssertEqual(Control(try field("fr.led", "on")), .toggle)
        XCTAssertEqual(Control(try field("fr.led", "brightness")), .slider(0 ... 255))
        XCTAssertEqual(Control(try field("fr.led", "color")), .colour)
        XCTAssertEqual(Control(try field("fr.stepper", "step_mode")), .choices)
        XCTAssertEqual(Control(try field("fr.buzzer", "volume")), .slider(0 ... 100))
        let stepper = try XCTUnwrap(FleetDemo.catalog.capabilities["fr.stepper"])
        let position = try XCTUnwrap(stepper.command("move_to")?.fields.first)
        XCTAssertEqual(Control(position), .number(-1_000_000_000 ... 1_000_000_000))
        let tone = try XCTUnwrap(FleetDemo.catalog.capabilities["fr.buzzer"]?.command("tone")?.fields.first)
        XCTAssertEqual(Control(tone), .slider(20 ... 20_000))
    }

    func testAFormSendsWhatWasTouchedAndWhatMustBeThere() throws {
        let stepper = try XCTUnwrap(FleetDemo.catalog.capabilities["fr.stepper"])
        let move = try XCTUnwrap(stepper.command("move_by"))
        XCTAssertEqual(CommandForm.missing(move, touched: [:], values: [:], capability: "fr.stepper"), ["steps"])
        XCTAssertEqual(CommandForm.missing(move, touched: ["steps": 200], values: [:], capability: "fr.stepper"), [])
        // The speed and the acceleration were not touched: the board's own stand.
        XCTAssertEqual(CommandForm.arguments(move, touched: ["steps": 200], values: [:]), ["steps": 200])
        XCTAssertEqual(CommandForm.arguments(move, touched: ["steps": 200, "speed_hz": 400], values: [:]), ["steps": 200, "speed_hz": 400])
        // A field with a standing value is sent with it.
        let blink = try XCTUnwrap(FleetDemo.catalog.capabilities["fr.led"]?.command("blink"))
        XCTAssertEqual(CommandForm.arguments(blink, touched: ["count": 5], values: [:]), ["on_ms": 200, "off_ms": 200, "count": 5])
    }

    func testATypedNumberIsReadAndKeptInItsRange() {
        XCTAssertEqual(TypedField.value(" −1\u{202F}200 ", range: -5000 ... 5000), -1200)
        XCTAssertEqual(TypedField.value("9000", range: -5000 ... 5000), 5000)
        XCTAssertNil(TypedField.value("fast", range: 0 ... 10))
        XCTAssertEqual(TypedField.value("hello", range: nil), "hello")
        XCTAssertEqual(TypedField.text(4820), "4\u{202F}820")
    }

    func testASliderReachesBothEndsAndGivesSmallNumbersRoom() {
        for range in [Int64(0) ... 1, 0 ... 100, 20 ... 20_000, -10_000 ... 10_000, 1 ... 60_000, -2 ... 2, 7 ... 7] {
            let scale = SliderScale(range: range)
            XCTAssertEqual(scale.value(at: 0), range.lowerBound, "\(range)")
            XCTAssertEqual(scale.value(at: 1), range.upperBound, "\(range)")
            var last = range.lowerBound
            for step in 0 ... 200 {
                let value = scale.value(at: Double(step) / 200)
                XCTAssertGreaterThanOrEqual(value, last)
                last = value
            }
            for value in [range.lowerBound, range.upperBound, (range.lowerBound + range.upperBound) / 2] {
                XCTAssertEqual(scale.value(at: scale.place(of: value)), value, "\(range) \(value)")
            }
            // The arrows always move it, until the end.
            if range.lowerBound < range.upperBound {
                XCTAssertGreaterThan(scale.stepped(range.lowerBound, by: 1), range.lowerBound)
                XCTAssertLessThan(scale.stepped(range.upperBound, by: -1), range.upperBound)
            }
            XCTAssertEqual(scale.stepped(range.upperBound, by: 1), range.upperBound)
        }
        // A motor's stop is in the middle of its speeds; half of the line of a tone is its lower eighth.
        XCTAssertEqual(SliderScale(range: -10_000 ... 10_000).value(at: 0.5), 0)
        XCTAssertLessThan(SliderScale(range: 20 ... 20_000).value(at: 0.5), 2_600)
    }

    func testALampsColourGoesRoundTheHuesAndBack() {
        for rgb in [Int64(0xFF0000), 0x00FF00, 0x0000FF, 0xFFFF00, 0x00FFFF, 0xFF00FF, 0xFFFFFF, 0xFF8000, 0x80FF80] {
            XCTAssertEqual(LampColour(rgb: rgb).rgb, rgb, String(rgb, radix: 16))
        }
        // The brightness of a lamp is a value of its own: a dim red is a red.
        XCTAssertEqual(LampColour(rgb: 0x400000).rgb, 0xFF0000)
        XCTAssertEqual(LampColour(rgb: 0).rgb, 0xFFFFFF)
    }

    // MARK: Setting and commanding

    func testAValueIsSetAndACommandGiven() async throws {
        let fleet = model().fleet
        let desk = "02d000000001"
        let light = try XCTUnwrap(try part(desk, "status", in: fleet).values.first)
        let status = try XCTUnwrap(fleet.board(desk)?.instrument("status"))
        await fleet.set(light.field, to: false, with: try XCTUnwrap(light.setter), of: status, on: try XCTUnwrap(fleet.board(desk)))
        XCTAssertEqual(fleet.board(desk)?.values["status"]?["on"], false)
        XCTAssertTrue(fleet.pending.isEmpty)
        XCTAssertNil(fleet.answer(try XCTUnwrap(fleet.board(desk)), status, "on"))
        await fleet.run("toggle", of: status, on: try XCTUnwrap(fleet.board(desk)))
        XCTAssertEqual(fleet.board(desk)?.values["status"]?["on"], true)
        XCTAssertEqual(fleet.answer(try XCTUnwrap(fleet.board(desk)), status, "toggle")?.words, "Done")
        // A refusal is said in the board's own words.
        let scale = try XCTUnwrap(fleet.board("02d000000003")), plate = try XCTUnwrap(scale.instrument("plate"))
        await fleet.run("tare", of: plate, on: scale)
        XCTAssertEqual(fleet.answer(scale, plate, "tare")?.words, "the plate is not still")
        // One that is away is not reached, and nothing of it changes.
        let attic = try XCTUnwrap(fleet.board("02d000000004")), lamp = try XCTUnwrap(attic.instrument("status"))
        XCTAssertFalse(fleet.canReach(attic))
        await fleet.run("toggle", of: lamp, on: attic)
        XCTAssertEqual(fleet.answer(attic, lamp, "toggle")?.words, "attic-pad is offline")
        XCTAssertEqual(fleet.board("02d000000004")?.values["status"]?["on"], false)
        fleet.forgetAnswers()
        XCTAssertTrue(fleet.answers.isEmpty)
        // Nothing waits, and nothing was started that reaches out.
        XCTAssertTrue(fleet.running.isEmpty)
    }

    func testWhatNeverReachedTheHubIsSaidByTheApp() {
        XCTAssertEqual(CommandAnswer(ok: false, status: "away").words, "No link to the hub")
        XCTAssertEqual(CommandAnswer(ok: false, status: "lost").words, "The link ended before the answer: it may have been done")
        XCTAssertEqual(CommandAnswer(ok: false, status: "invalid_args", message: "steps is needed").words, "steps is needed")
        XCTAssertEqual(CommandAnswer(ok: false, status: "not_ready").words, "not ready")
    }

    // MARK: The app as a device

    func testTheAppShowsItsOwnNameWhenLookedFor() {
        let fleet = model().fleet
        XCTAssertNil(fleet.identity)
        fleet.device.showIdentity()
        XCTAssertEqual(fleet.identity, "pocket")
    }

    func testTheHubsRightsAreSaidAndHowTheyAreGiven() {
        var standing = FleetModel.Standing(hub: "h", client: "c1", scopes: FleetModel.Standing.wanted, alias: "pocket")
        let given = RightsReading.read(standing, isDevice: true, problem: nil)
        XCTAssertEqual(given, RightsReading(boards: "Allowed", device: "pocket", note: nil))
        XCTAssertEqual(RightsReading.read(standing, isDevice: false, problem: nil).device, "pocket, not linked")
        XCTAssertEqual(RightsReading.read(standing, isDevice: false, problem: "the hub has no key").note, "the hub has no key")
        standing.scopes = ["read", "write", "search"]
        let old = RightsReading.read(standing, isDevice: false, problem: nil)
        XCTAssertEqual(old.boards, "Not allowed")
        XCTAssertEqual(old.device, "Not allowed")
        XCTAssertTrue(old.note?.contains("fr records client set c1 --scopes read --scopes write --scopes search --scopes devices --scopes node") == true)
        // A launch with made-up boards, or none, says nothing of rights.
        XCTAssertNil(RightsReading.read(model().fleet))
    }

    /// Every word is for something the hub's catalog really has (the checkout
    /// of `devices` stands beside this one: the app is built with it).
    func testAWordTwoListsShareIsToldApart() {
        XCTAssertEqual(InstrumentWords.choice("fr.camera", "sd", "none"), "no card")
        XCTAssertEqual(InstrumentWords.choice("fr.camera", "less", "none"), "no")
        XCTAssertEqual(InstrumentWords.choice("fr.camera", "access", "taken"), "in use there")
        XCTAssertEqual(InstrumentWords.choice("fr.camera", "frame_size", "hd"), "hd")
    }

    func testTheWordsNameWhatTheCatalogHas() throws {
        let file = URL(fileURLWithPath: #filePath).deletingLastPathComponent()
            .appendingPathComponent("../../devices/packages/protocol/src/gen/catalog.json").standardized
        guard let data = try? Data(contentsOf: file) else { throw XCTSkip("no checkout of devices") }
        let catalog = Catalog(hash: 0, json: try JSONValue(parsing: data))
        let json = try JSONValue(parsing: data)
        var members: Set<String> = [], commands: Set<String> = []
        for capability in json["capabilities"]?.array ?? [] {
            guard let name = capability["name"]?.string else { continue }
            for part in ["properties", "commands", "events"] {
                for item in capability[part]?.array ?? [] {
                    guard let word = item["name"]?.string else { continue }
                    if part == "commands" { commands.insert("\(name).\(word)") } else { members.insert("\(name).\(word)") }
                    for field in (item["fields"]?.array ?? []) + (item["result"]?.array ?? []) {
                        if let word = field["name"]?.string { members.insert("\(name).\(word)") }
                    }
                }
            }
        }
        XCTAssertEqual(InstrumentWords.memberKeys.subtracting(members), [])
        XCTAssertEqual(InstrumentWords.commandKeys.subtracting(commands), [])
        // The made-up boards' cut of it says the same as the whole.
        for (name, capability) in FleetDemo.catalog.capabilities {
            XCTAssertEqual(capability.properties.map(\.kind), catalog.capabilities[name]?.properties.map(\.kind), name)
        }
    }
}
