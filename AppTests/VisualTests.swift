import XCTest
import CoreGraphics
import FractonicaKit
@testable import Fractonica

/// The visuals (docs/design/visuals.md): which is in force and what that
/// changes, the terminal's language, and its pages as text: every line
/// within its columns, and no Earth text in PURE.
@MainActor
final class VisualTests: XCTestCase {
    /// SPEC vector A: `… δ#2 ε#7 34η 29ι 8λ`, the Helion Jesse.
    private let a: Int64 = 1_791_460_800

    private func model(_ more: String...) -> AppModel {
        AppModel(arguments: LaunchArguments(["--t", "\(a)", "--zone", "UTC"] + more))
    }

    // MARK: Which visual

    func testAPinnedLaunchShowsTheInstrumentUnlessItNamesAVisual() {
        XCTAssertEqual(model().visual, .astrolabe)
        XCTAssertEqual(model().theme.name, Theme.astrolabe.name)
        XCTAssertEqual(model("--visual", "classic").visual, .classic)
        XCTAssertEqual(model("--visual", "terminal").theme.name, Theme.terminal.name)
        XCTAssertNil(LaunchArguments(["--visual", "chrome"]).visual)
        // A named token table is the instrument's.
        XCTAssertEqual(model("--theme", "basalt").theme.name, Theme.basalt.name)
    }

    func testSwitchingKeepsWhatIsShownAndWhatCoversTheApp() {
        let model = model("--screen", "wave", "--focus", "9", "--mode", "earth")
        model.scrub(to: Instant(unixSeconds: a + 100_000)!)
        let (instant, cover) = (model.instant, model.coverTheme.name)
        for visual in Visual.allCases.reversed() {
            model.setVisual(visual)
            XCTAssertEqual(model.visual, visual)
            XCTAssertEqual(model.theme.name, visual.theme.name)
            XCTAssertEqual(model.coverTheme.name, cover, "a film's look does not follow the visual")
            XCTAssertEqual(model.screen, .wave)
            XCTAssertEqual(model.focus.index, 9)
            XCTAssertEqual(model.mode, .earth)
            XCTAssertEqual(model.instant, instant)
        }
    }

    // MARK: The language

    func testCommandsAreRead() {
        let read: [(String, TermCommand)] = [
            ("", .nothing), ("   ", .nothing), ("now", .open(.now)), ("LOG", .open(.journal)), ("seq", .open(.sequence)), ("set", .open(.settings)),
            ("ladder", .open(.ladder)), ("lens", .lens(nil)), ("lens 6", .lens(.helion)), ("lens η", .lens(.helion)), ("lens Helion", .lens(.helion)),
            ("focus ι", .focus(.preon)), ("+", .step(1)), ("coarser", .step(-1)), ("next", .threshold(1)), ("prev", .threshold(-1)),
            ("step ι 3", .stamp(.preon, 3)), ("step helion -1", .stamp(.helion, -1)), ("step ι", .stamp(.preon, 1)),
            ("go 34h 29i", .go("34h 29i")), ("home", .home), ("back", .back), ("help", .help), ("pure", .mode(.pure)), ("mode", .mode(nil)),
            ("visual classic", .visual(.classic)), ("find the garden", .find("the garden")), ("find", .find("")), ("feed boards", .show(.boards)),
            ("read e-1", .read("e-1")), ("new", .new), ("delete", .delete), ("yes", .yes),
        ]
        for (line, command) in read { XCTAssertEqual(TermCommand.parse(line), command, line) }
        // A board's page needs a board: it is reached by pressing one.
        for line in ["board", "instrument", "sudo", "lens 99", "focus nothing", "go", "step", "visual", "feed", "read"] {
            guard case .unknown(let words) = TermCommand.parse(line) else { XCTFail("\(line) is read as \(TermCommand.parse(line))"); continue }
            XCTAssertFalse(words.isEmpty)
        }
    }

    func testCommandsDoWhatTheySay() {
        let model = model("--journal", "demo"), shell = TerminalShell()
        func run(_ line: String) { shell.run(line, model) }
        run("wave")
        XCTAssertEqual(model.screen, .wave)
        run("focus 9")
        XCTAssertEqual(model.focus.index, 9)
        run("focus 40")
        XCTAssertEqual(model.focus.index, 9)
        XCTAssertFalse(shell.said.isEmpty)
        run("next")
        XCTAssertGreaterThan(model.instant, model.now)
        XCTAssertTrue(shell.said.isEmpty)
        run("home")
        XCTAssertTrue(model.isAtNow)
        let helion = { TermPrograms.now(TermContext(clock: model.clock, instant: model.instant, focus: .helion, rung: .helion, zone: nil, columns: 46)) }
        XCTAssertTrue(helion().contains { $0.text.contains("34η") })
        run("step helion 1")
        XCTAssertTrue(helion().contains { $0.text.contains("35η") })
        run("go nowhere at all")
        XCTAssertFalse(shell.said.isEmpty)
        run("earth")
        XCTAssertEqual(model.mode, .earth)
        run("help")
        XCTAssertTrue(shell.helps)
        run("lens 3")
        XCTAssertFalse(shell.helps)
        XCTAssertEqual(model.screen, .lens)
        XCTAssertEqual(model.lensLevel.index, 3)
        run("visual classic")
        XCTAssertEqual(model.visual, .classic)
        run("boards")
        XCTAssertNotEqual(model.screen, .boards, "no board, no page")
    }

    func testAnEntryIsDeletedOnlyAfterYes() async throws {
        let model = model("--journal", "demo"), shell = TerminalShell()
        func run(_ line: String) { shell.run(line, model) }
        let entry = try XCTUnwrap(model.journal.entries.first {
            EntryReading.read($0, client: nil, clock: model.clock, mode: .pure, zone: model.timeZone).canDelete
        })
        let count = model.journal.entries.count
        // The made-up entries are shown before the store has them.
        model.journal.activate()
        for _ in 0 ..< 100 where model.journal.count != count { try await Task.sleep(nanoseconds: 20_000_000) }
        run("delete")
        XCTAssertFalse(shell.asks, "nothing is open")
        run("read \(entry.id)")
        XCTAssertNotNil(shell.opened(model))
        run("delete")
        XCTAssertTrue(shell.asks)
        // Anything but yes is no.
        run("next")
        run("yes")
        XCTAssertEqual(model.journal.entries.count, count)
        run("delete")
        run("yes")
        XCTAssertNil(shell.opened(model))
        for _ in 0 ..< 100 where model.journal.entries.count == count { try await Task.sleep(nanoseconds: 20_000_000) }
        XCTAssertFalse(model.journal.entries.contains { $0.id == entry.id })
    }

    // MARK: The pages as text

    private func pages(_ instant: Instant, zone: TimeZone?, columns: Int) -> [(String, [TermLine])] {
        let model = model("--journal", "demo"), mode: DisplayMode = zone == nil ? .pure : .earth
        var pages: [(String, [TermLine])] = []
        for level in [2, 6, 9, 13] {
            let context = TermContext(
                clock: model.clock, instant: instant, focus: Level(level)!, rung: Level(level * 4)!, zone: zone, columns: columns)
            pages += [
                ("now \(level)", TermPrograms.now(context)), ("lens \(level * 4)", TermPrograms.lens(context)), ("wave \(level)", TermPrograms.wave(context)),
            ]
            if level == 6 {
                pages += [
                    ("ladder", TermPrograms.ladder(context)), ("sequence", TermPrograms.sequence(context)),
                    ("nuclide", TermPrograms.nuclide(context)), ("clock", TermPrograms.clock(context)),
                ]
            }
        }
        let zoneOr = zone ?? model.timeZone
        pages.append(("log", TermPrograms.journal(model.journal.reading(clock: model.clock, mode: mode, zone: zoneOr), columns: columns)))
        for entry in model.journal.entries {
            pages.append(("entry", TermPrograms.entry(
                EntryReading.read(entry, client: nil, clock: model.clock, mode: mode, zone: zoneOr), columns: columns)))
        }
        pages.append(("help", TermPrograms.help(columns: columns)))
        pages.append(("settings", TermPrograms.settings(SettingsLine.read(model), mode: mode, visual: .terminal, columns: columns)))
        return pages
    }

    /// Vector A, a day a while off, and both ends of the catalogue and past them.
    private var moments: [Instant] {
        [a, 946_684_800, -90_000_000_000, 90_000_000_000].compactMap { Instant(unixSeconds: $0) }
    }

    func testEveryLineFitsItsColumns() {
        for columns in [46, 80, 100] {
            for zone in [nil, TimeZone(identifier: "America/Argentina/Buenos_Aires")] {
                for instant in moments {
                    for (page, lines) in pages(instant, zone: zone, columns: columns) {
                        XCTAssertFalse(lines.isEmpty, page)
                        for line in lines { XCTAssertLessThanOrEqual(line.text.count, columns, "\(page): \(line.text)") }
                    }
                }
            }
        }
    }

    func testPureHasNoEarthText() throws {
        let earthly = try NSRegularExpression(pattern: "⊕|UTC|GMT|\\d:\\d\\d|\\b(JAN|FEB|MAR|APR|MAY|JUN|JUL|AUG|SEP|OCT|NOV|DEC)\\b|\\d (s|ms|µs|ns|min|h|km|m|Hz|kHz|MHz)\\b|%\\d|\\d%")
        for instant in moments {
            for (page, lines) in pages(instant, zone: nil, columns: 46) {
                for line in lines where !line.isPicture {
                    XCTAssertFalse(line.spans.contains { $0.tone == .earth }, "\(page): \(line.text)")
                    XCTAssertNil(earthly.firstMatch(in: line.text, range: NSRange(line.text.startIndex..., in: line.text)), "\(page): \(line.text)")
                }
            }
        }
        // And Earth mode does have it, so the check above looks at something.
        XCTAssertTrue(pages(moments[0], zone: .gmt, columns: 46).filter { $0.0 != "help" && $0.0 != "clock" }.contains { $0.1.contains { $0.text.contains("⊕") } })
    }

    func testEveryPressIsACommandThatIsRead() {
        for zone in [nil, TimeZone.gmt] {
            for (page, lines) in pages(moments[0], zone: zone, columns: 46) {
                for command in lines.flatMap({ [$0.command] + $0.spans.map(\.command) }).compactMap({ $0 }) {
                    if case .unknown(let words) = TermCommand.parse(command) { XCTFail("\(page) presses \(command): \(words)") }
                }
            }
        }
        for (words, _) in TermCommand.list where !words.contains("  ") && !words.contains("|") {
            if case .unknown(let said) = TermCommand.parse(words) , !words.contains(" ") { XCTFail("help tells of \(words): \(said)") }
        }
    }

    func testTheTextOfNow() throws {
        let clock = model().clock, instant = Instant(unixSeconds: a)!
        let text = TermPrograms.now(TermContext(clock: clock, instant: instant, focus: .helion, rung: .helion, zone: nil, columns: 46)).map(\.text).joined(separator: "\n")
        let live = try XCTUnwrap(NowReading.read(clock, at: instant, focus: .helion).live)
        XCTAssertTrue(text.contains(live.date.text(.letters, finest: .flavon)))
        XCTAssertTrue(text.contains("Jesse"))
        for next in live.countdowns { XCTAssertTrue(text.contains(next.span)) }
    }

    func testPictures() {
        XCTAssertEqual(TermPicture.bar(0, 12), "[░░░░░░░░░░]")
        XCTAssertEqual(TermPicture.bar(0.5, 12), "[█████░░░░░]")
        XCTAssertEqual(TermPicture.bar(1, 12), "[██████████]")
        let digits = TermPicture.large("34η 29ι")
        XCTAssertEqual(digits.count, 5)
        XCTAssertEqual(Set(digits.map(\.count)).count, 1)
        let globe = TermGlobe.lines(model().clock, at: Instant(unixSeconds: a)!, picture: .whole, columns: 40)
        XCTAssertGreaterThan(globe.count, 15)
        XCTAssertTrue(globe.allSatisfy { $0.count == 40 })
        // A disc: its middle line is lit from side to side, its first is not.
        XCTAssertGreaterThan(globe[globe.count / 2].filter { $0 != " " }.count, 36)
        XCTAssertLessThan(globe[0].filter { $0 != " " }.count, 24)
        for half in [CentreEarth.leftHalf, .rightHalf] {
            XCTAssertEqual(TermGlobe.lines(model().clock, at: Instant(unixSeconds: a)!, picture: half, columns: 40).count, globe.count)
        }
    }

    func testWordsAreWrappedAndMarkdownLeavesNoMarks() {
        XCTAssertEqual(TermLine.wrapped("one two three", 7).map(\.text), ["one two", "three"])
        XCTAssertEqual(TermLine.wrapped("abcdefghij", 4).map(\.text), ["abcd", "efgh", "ij"])
        XCTAssertEqual(TermLine.plain("the **moon** rose"), "the moon rose")
    }

    // MARK: Classic

    func testCarriedPagesStandUnderTheBars() {
        // A phone with a notch and one without.
        for (size, safe) in [(CGSize(width: 393, height: 852), 59.0), (CGSize(width: 375, height: 667), 20.0)] {
            let space = DesignSpace(viewSize: size, layout: .phone, safeArea: .init(top: safe, leading: 0, bottom: 0, trailing: 0))
            XCTAssertEqual(ClassicMetrics(space: space).top(strip: false), safe + 44)
            XCTAssertEqual(ClassicMetrics(space: space).top(strip: true), safe + 70)
            XCTAssertEqual(TermMetrics(space: space).top, safe + 28)
            XCTAssertEqual(TermMetrics(space: space).columns, 46)
        }
    }

    // MARK: Vanilla

    func testEveryScreenHasItsPlaceAmongTheTabs() {
        func place(_ screen: Screen, _ origin: Screen = .clock) -> VanillaPlace { .of(screen, lensOrigin: origin) }
        for tab in Screen.tabs(boards: true) { XCTAssertEqual(place(tab), VanillaPlace(tab: tab, path: [])) }
        XCTAssertEqual(place(.wave), VanillaPlace(tab: .clock, path: [.wave]))
        XCTAssertEqual(place(.hub), VanillaPlace(tab: .settings, path: [.hub]))
        XCTAssertEqual(place(.instrument), VanillaPlace(tab: .boards, path: [.board, .instrument]))
        // The lens stands over what it was opened from.
        XCTAssertEqual(place(.lens, .now), VanillaPlace(tab: .now, path: [.lens]))
        XCTAssertEqual(place(.lens, .ladder), VanillaPlace(tab: .clock, path: [.ladder, .lens]))
        XCTAssertEqual(place(.lens), VanillaPlace(tab: .clock, path: [.lens]))
        // A place ends at the screen itself, or a tap back would lead elsewhere.
        for screen in Screen.allCases { XCTAssertEqual(place(screen).path.last ?? place(screen).tab, screen) }
    }

    func testTheStockLadderIsSearched() {
        let model = model()
        let rungs = LadderReading.read(model.clock, at: model.instant, earth: false).rungs
        XCTAssertTrue(rungs.allSatisfy { VanillaLadder.matches($0, " ") })
        XCTAssertTrue(rungs.filter { VanillaLadder.matches($0, "helion") }.contains { $0.level == .helion })
        XCTAssertFalse(rungs.contains { VanillaLadder.matches($0, "no such rung") })
    }

    // MARK: Paper

    func testTheSheetLiesBetweenTheSafeEdgesAndTheTabs() {
        for (size, safe) in [(CGSize(width: 393, height: 852), 59.0), (CGSize(width: 1280, height: 800), 0.0)] {
            let space = DesignSpace(viewSize: size, safeArea: .init(top: safe, leading: 0, bottom: 34, trailing: 0))
            let metrics = PaperMetrics(space: space)
            XCTAssertGreaterThanOrEqual(metrics.top, safe)
            XCTAssertLessThanOrEqual(PaperMetrics.left + metrics.sheet.width + PaperMetrics.tabs, size.width)
            XCTAssertLessThan(metrics.top + metrics.sheet.height, size.height)
        }
    }
}
