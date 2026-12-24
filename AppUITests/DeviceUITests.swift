import XCTest

/// DEVICE and the live line on the running app. A pinned launch keeps the
/// switches in memory and has nothing behind them; `--live shown` shows them
/// all as live. No camera, no microphone and no sensor is opened, and no hub
/// is asked.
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
        XCTAssertEqual(spoken(state), "On")
        XCTAssertTrue(element("sigil.settings").isSelected)
        for name in ["back", "front", "mic", "air", "near", "light", "place", "haptic", "torch", "screen"] {
            XCTAssertEqual(spoken(element("device.\(name)")), "Off", name)
            XCTAssertEqual(spoken(element("device.\(name).switch")), "Off", name)
        }
        for name in ["button", "motion", "compass"] {
            XCTAssertEqual(spoken(element("device.\(name).switch")), "On", "what needs no question is on at first: \(name)")
        }
        XCTAssertFalse(element("live.stop").exists, "nothing is live")
        // The field to press is there as long as the button is lent.
        let field = element("device.press")
        XCTAssertTrue(field.isHittable)
        field.press(forDuration: 0.3)
        XCTAssertTrue(wait { self.spoken(self.element("device.button")) == "Ready" }, "it is let go again")
        attach("device-field")
        for name in ["button", "motion", "compass"] { element("device.\(name).switch").tap() }
        XCTAssertTrue(wait { self.spoken(state) == "Off" }, spoken(state))
        XCTAssertFalse(field.exists)
        element("device.front.switch").tap()
        XCTAssertTrue(wait { self.spoken(self.element("device.front")) == "Ready" })
        XCTAssertEqual(spoken(state), "On")
        XCTAssertEqual(spoken(element("device.back")), "Off")
        attach("device")
        // At the end of the page: what the hub does with the phone.
        for name in ["haptic", "torch"] {
            element("device.\(name).switch").tap()
            XCTAssertTrue(wait { self.spoken(self.element("device.\(name)")) == "Ready" }, name)
        }
        attach("device-end")
        for name in ["haptic", "torch"] { element("device.\(name).switch").tap() }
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
        XCTAssertEqual(spoken(words), "Both cameras, Microphone, 6 sensors")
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
        app.terminate()

        // With a hub: what was stopped is still switched on. The button's field is over the line.
        launch("--screen", "device", "--live", "shown")
        XCTAssertTrue(stop.waitForExistence(timeout: 15))
        XCTAssertTrue(element("device.press").isHittable)
        attach("live-device-field")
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
