import XCTest

/// The visuals on the running app: one is chosen under SETTINGS, its own
/// navigation leads through its pages, and the way back to the instrument is
/// in each. Time is frozen at SPEC vector A; nothing is kept.
///
///     Tools/test-ui.sh "iPhone 17 Pro"
final class VisualUITests: XCTestCase {
    private var app: XCUIApplication!

    override func setUp() { continueAfterFailure = false }

    private func launch(_ arguments: String...) {
        app = XCUIApplication()
        app.launchArguments = ["--t", "1791460800", "--zone", "UTC", "--mode", "pure", "--journal", "demo"] + arguments
        app.launch()
    }

    private func element(_ identifier: String) -> XCUIElement {
        app.descendants(matching: .any).matching(identifier: identifier).firstMatch
    }

    private func press(_ identifier: String, _ line: UInt = #line) {
        let found = element(identifier)
        XCTAssertTrue(found.waitForExistence(timeout: 10), "\(identifier) is not there", line: line)
        found.tap()
    }

    private func attach(_ name: String) {
        let picture = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        picture.name = name
        picture.lifetime = .keepAlways
        add(picture)
    }

    func testChoosingEachVisualAndComingBack() {
        launch("--screen", "settings")
        press("visual.classic")
        XCTAssertTrue(element("sigil.now").waitForExistence(timeout: 5))
        attach("classic-settings")
        press("visual.terminal")
        press("term.visual astrolabe")
        XCTAssertTrue(element("visual.astrolabe").waitForExistence(timeout: 5))
    }

    func testTheClassicVisual() {
        launch("--visual", "classic")
        XCTAssertTrue(element("sigil.now").waitForExistence(timeout: 15))
        attach("classic-now")
        press("sigil.clock")
        attach("classic-clock")
        press("icon.ladder")
        press("classic.back")
        press("icon.wave")
        attach("classic-wave")
        press("sigil.journal")
        attach("classic-journal")
        press("sigil.settings")
        press("settings.alarms")
        attach("classic-alarms")
        press("classic.back")
        XCTAssertTrue(element("settings.hub").waitForExistence(timeout: 5))
    }

    func testTheTerminalIsTypedAndPressed() {
        launch("--visual", "terminal")
        XCTAssertTrue(element("term.prompt").waitForExistence(timeout: 15))
        attach("terminal-now")
        let prompt = element("term.prompt")
        prompt.tap()
        prompt.typeText("lens 6")
        attach("terminal-typing")
        prompt.typeText("\n")
        XCTAssertTrue(app.staticTexts.matching(NSPredicate(format: "label CONTAINS 'Helion'")).firstMatch.waitForExistence(timeout: 5))
        attach("terminal-lens")
        prompt.tap()
        prompt.typeText("sudo\n")
        XCTAssertTrue(element("term.said").label.contains("UNKNOWN COMMAND"), element("term.said").label)
        press("key.log")
        attach("terminal-log")
        press("key.settings")
        press("term.alarms")
        attach("terminal-alarms")
        press("key.back")
        XCTAssertTrue(element("term.hub").waitForExistence(timeout: 5))
        press("key.now")
        press("key.next")
        press("return.now")
        XCTAssertTrue(element("return.now").waitForNonExistence(timeout: 5))
    }

    @MainActor
    func testTheStockVisual() {
        launch("--visual", "vanilla")
        XCTAssertTrue(element("now.reading").waitForExistence(timeout: 15))
        attach("vanilla-now")
        func tab(_ word: String) { app.tabBars.buttons[word].tap() }
        // Sliding goes to another moment, and the bar leads back.
        element("now.slide").adjust(toNormalizedSliderPosition: 0.9)
        press("return.now")
        XCTAssertTrue(element("return.now").waitForNonExistence(timeout: 5))
        tab("Clock")
        press("clock.ladder")
        press("rung.3")
        XCTAssertTrue(element("lens.finer").waitForExistence(timeout: 5))
        attach("vanilla-lens")
        // Back over the ladder to the list, with the system's own button.
        app.navigationBars.buttons.element(boundBy: 0).tap()
        XCTAssertTrue(element("rung.3").waitForExistence(timeout: 5))
        app.navigationBars.buttons.element(boundBy: 0).tap()
        press("clock.wave")
        XCTAssertTrue(element("wave.chart").waitForExistence(timeout: 5))
        attach("vanilla-wave")
        // A tab keeps its place; pressed again, it shows its own page.
        tab("Now")
        tab("Clock")
        XCTAssertTrue(element("wave.chart").waitForExistence(timeout: 5))
        tab("Clock")
        XCTAssertTrue(element("clock.wave").waitForExistence(timeout: 5))
        tab("Journal")
        press("journal.row")
        XCTAssertTrue(element("entry.stamp").waitForExistence(timeout: 5))
        attach("vanilla-entry")
        app.navigationBars.buttons.element(boundBy: 0).tap()
        press("journal.compose")
        XCTAssertTrue(element("composer.text").waitForExistence(timeout: 5))
        attach("vanilla-composer")
        press("composer.cancel")
        tab("Settings")
        press("settings.alarms")
        XCTAssertTrue(element("alarms.switch").waitForExistence(timeout: 5))
        attach("vanilla-alarms")
        app.navigationBars.buttons.element(boundBy: 0).tap()
        press("visual.astrolabe")
        XCTAssertTrue(element("sigil.now").waitForExistence(timeout: 5))
    }

    @MainActor
    func testTheDossier() {
        launch("--visual", "paper")
        XCTAssertTrue(element("now.reading").waitForExistence(timeout: 15))
        attach("paper-now")
        press("level.6")
        let ruler = element("now.slide")
        ruler.coordinate(withNormalizedOffset: CGVector(dx: 0.3, dy: 0.5))
            .press(forDuration: 0.1, thenDragTo: ruler.coordinate(withNormalizedOffset: CGVector(dx: 0.7, dy: 0.5)))
        press("return.now")
        XCTAssertTrue(element("return.now").waitForNonExistence(timeout: 5))
        press("sigil.clock")
        press("clock.ladder")
        press("rung.3")
        press("lens.finer")
        press("paper.back")
        press("paper.back")
        press("clock.wave")
        XCTAssertTrue(element("wave.chart").waitForExistence(timeout: 5))
        attach("paper-wave")
        press("sigil.journal")
        press("journal.row")
        XCTAssertTrue(element("entry.stamp").waitForExistence(timeout: 5))
        attach("paper-entry")
        press("paper.back")
        press("sigil.settings")
        press("settings.alarms")
        attach("paper-alarms")
        press("paper.back")
        press("visual.astrolabe")
        XCTAssertTrue(element("sigil.now").waitForExistence(timeout: 5))
    }

    /// STANDBY is one of the things SETTINGS holds in every visual, and the
    /// screen saver covers whichever of them is shown.
    func testStandbyAndTheScreenSaverInEveryVisual() {
        let lines = ["astrolabe": "settings.standby", "classic": "settings.standby", "terminal": "term.standby",
                     "vanilla": "settings.standby", "paper": "settings.standby"]
        for (visual, line) in lines.sorted(by: { $0.key < $1.key }) {
            app?.terminate()
            launch("--visual", visual, "--screen", "settings", "--standby", "on")
            press(line)
            XCTAssertTrue(element("standby.switch").waitForExistence(timeout: 5), visual)
            attach("\(visual)-standby")
            press("standby.saver")
            let saver = element("saver")
            XCTAssertTrue(saver.waitForExistence(timeout: 5), visual)
            Thread.sleep(forTimeInterval: 2)
            attach("\(visual)-saver")
            app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.45)).tap()
            XCTAssertTrue(saver.waitForNonExistence(timeout: 5), visual)
        }
    }
}
