import XCTest

/// DEVICE and the live line on the running app. A pinned launch keeps the
/// switches in memory and has nothing behind them; `--live shown` shows all
/// three as live. No camera and no microphone is opened, and no hub is asked.
final class DeviceUITests: XCTestCase {
    private var app: XCUIApplication!

    override func setUp() {
        continueAfterFailure = false
        app = XCUIApplication()
    }

    private func launch(_ more: String...) {
        app.launchArguments = ["--t", "1791460800", "--zone", "UTC", "--mode", "pure"] + more
        app.launch()
    }

    func testTheSwitchesAreOffUntilTheyArePressed() {
        launch("--screen", "device")
        let state = element("device.state")
        XCTAssertTrue(state.waitForExistence(timeout: 15))
        XCTAssertEqual(spoken(state), "Off")
        XCTAssertTrue(element("sigil.settings").isSelected)
        for name in ["back", "front", "mic"] {
            XCTAssertEqual(spoken(element("device.\(name)")), "Off")
            XCTAssertEqual(spoken(element("device.\(name).switch")), "Off")
        }
        XCTAssertFalse(element("live.stop").exists, "nothing is live")
        element("device.front.switch").tap()
        XCTAssertTrue(wait { self.spoken(self.element("device.front")) == "Ready" })
        XCTAssertEqual(spoken(state), "On")
        XCTAssertEqual(spoken(element("device.back")), "Off")
        attach("device")
        element("device.close").tap()
        let line = element("settings.device")
        XCTAssertTrue(line.waitForExistence(timeout: 5))
        XCTAssertEqual(spoken(line), "ON")
        attach("settings-device")
        line.tap()
        element("device.front.switch").tap()
        XCTAssertTrue(wait { self.spoken(state) == "Off" }, spoken(state))
    }

    func testWithoutAHubThereIsNobodyToLendTo() {
        launch("--screen", "settings")
        let line = element("settings.device")
        XCTAssertTrue(line.waitForExistence(timeout: 15))
        XCTAssertEqual(spoken(line), "NOT PAIRED")
        line.tap()
        XCTAssertTrue(element("device.state").waitForExistence(timeout: 5))
        XCTAssertFalse(element("device.back.switch").exists)
    }

    /// The line stands on every screen, over the composer and the scanner
    /// too, covers no tab, and leads to DEVICE; STOP ends it everywhere.
    func testTheLiveLineIsOnEveryScreen() {
        launch("--screen", "now", "--live", "shown", "--journal", "empty")
        let words = element("live.words"), stop = element("live.stop")
        XCTAssertTrue(words.waitForExistence(timeout: 15))
        XCTAssertEqual(spoken(words), "Both cameras, Microphone")
        for (tab, mark) in [("journal", "journal.compose"), ("clock", "clock.moment"), ("settings", "settings.device"), ("now", "sigil.now")] {
            element("sigil.\(tab)").tap()
            XCTAssertTrue(element(mark).waitForExistence(timeout: 5), tab)
            XCTAssertTrue(words.exists && stop.isHittable, "no line on \(tab)")
            attach("live-\(tab)")
        }
        // Over what covers the app, in a row of its own.
        element("sigil.journal").tap()
        element("journal.compose").tap()
        XCTAssertTrue(element("composer.save").waitForExistence(timeout: 5))
        XCTAssertTrue(wait { self.app.buttons.matching(identifier: "live.stop").allElementsBoundByIndex.contains { $0.isHittable } }, "no line over the composer")
        attach("live-composer")
        app.terminate()

        launch("--screen", "hub", "--live", "shown", "--journal", "empty")
        XCTAssertTrue(element("hub.scan").waitForExistence(timeout: 15))
        #if targetEnvironment(simulator)
        element("hub.scan").tap()
        XCTAssertTrue(element("scan.state").waitForExistence(timeout: 5))
        XCTAssertTrue(wait { self.app.buttons.matching(identifier: "live.stop").allElementsBoundByIndex.contains { $0.isHittable } }, "no line over the scanner")
        attach("live-scanner")
        element("scan.close").tap()
        #endif
        XCTAssertTrue(wait { words.isHittable })
        words.tap()
        XCTAssertTrue(element("device.state").waitForExistence(timeout: 5))
        XCTAssertEqual(spoken(element("device.state")), "Live")
        attach("live-device")
        stop.tap()
        XCTAssertTrue(wait { !stop.exists })
        XCTAssertEqual(spoken(element("device.back")), "Ready", "stopped, and still switched on")
    }

    // MARK: Helpers

    private func element(_ identifier: String) -> XCUIElement {
        app.descendants(matching: .any).matching(identifier: identifier).firstMatch
    }

    private func spoken(_ element: XCUIElement) -> String { (element.value as? String) ?? "" }

    private func wait(_ timeout: TimeInterval = 5, until condition: @escaping () -> Bool) -> Bool {
        let deadline = Date().addingTimeInterval(timeout)
        while Date() < deadline {
            if condition() { return true }
            RunLoop.current.run(until: Date().addingTimeInterval(0.1))
        }
        return condition()
    }

    private func attach(_ name: String) {
        let shot = XCTAttachment(screenshot: app.screenshot())
        shot.name = name
        shot.lifetime = .keepAlways
        add(shot)
    }
}
