import XCTest

/// The screen that is lent to the hub (SCREEN-1), on the running app: the page
/// lies over the whole glass and takes the fingers, × puts it away, and nothing
/// of it is there before. The page is `StandInHub`'s, served by the test itself.
final class ScreenUITests: XCTestCase {
    private var app: XCUIApplication!
    private var hub: StandInHub!

    override func setUpWithError() throws {
        #if os(macOS)
        throw XCTSkip("a Mac lends no screen")
        #endif
        continueAfterFailure = false
        app = XCUIApplication()
        hub = try StandInHub()
    }

    override func tearDown() { hub?.stop() }

    private func launch(_ more: String...) {
        app.launchArguments = ["--t", "1791460800", "--zone", "UTC", "--mode", "pure", "--boards", "demo", "--screen-page", hub.address.absoluteString] + more
        app.launch()
    }

    func testItIsOpenedAndPutAway() {
        launch("--screen", "device")
        let toggle = element("device.screen.switch"), show = element("device.screen.open")
        XCTAssertTrue(element("device.state").waitForExistence(timeout: 15))
        XCTAssertEqual(spoken(toggle), "Off")
        XCTAssertFalse(show.exists)
        toggle.tap()
        XCTAssertTrue(show.waitForExistence(timeout: 5))
        XCTAssertEqual(hub.requests, [], "nothing is loaded before it is needed")
        reach(show)
        attach("screen-switch")
        show.tap()
        let what = app.webViews.staticTexts["clock"]
        XCTAssertTrue(what.waitForExistence(timeout: 15))
        attach("screen-open")
        // Over everything: the tabs are not to be reached, and no system clock is there.
        XCTAssertFalse(element("sigil.now").isHittable)
        XCTAssertFalse(app.statusBars.firstMatch.exists)
        // The page has the fingers: a voice is asked for, recorded, and handed over.
        app.webViews.buttons["Talk"].tap()
        RunLoop.current.run(until: Date().addingTimeInterval(1))
        app.webViews.buttons["Done"].tap()
        XCTAssertTrue(app.webViews.staticTexts["heard true"].waitForExistence(timeout: 10))
        app.webViews.buttons["Text"].tap()
        XCTAssertTrue(app.webViews.staticTexts["text by itself"].waitForExistence(timeout: 5))
        attach("screen-text")
        element("screen.close").tap()
        XCTAssertTrue(wait { show.isHittable })
        XCTAssertTrue(wait { !self.app.webViews.firstMatch.exists }, "nothing stays there")
        // Switched off, there is nothing to open.
        toggle.tap()
        XCTAssertTrue(wait { !show.exists })
    }

    /// The live line stays, under the page and in reach.
    func testTheLiveLineIsOnItToo() {
        launch("--screen", "device", "--live", "shown")
        let show = element("device.screen.open")
        XCTAssertTrue(element("device.state").waitForExistence(timeout: 15))
        // Everything is switched on there.
        XCTAssertTrue(show.waitForExistence(timeout: 5))
        reach(show)
        show.tap()
        XCTAssertTrue(app.webViews.staticTexts["clock"].waitForExistence(timeout: 15))
        let stops = app.buttons.matching(identifier: "live.stop")
        XCTAssertTrue(wait { stops.allElementsBoundByIndex.contains { $0.isHittable } })
        attach("screen-live")
        stops.allElementsBoundByIndex.first { $0.isHittable }?.tap()
        XCTAssertTrue(wait { !stops.allElementsBoundByIndex.contains { $0.isHittable } })
        XCTAssertTrue(app.webViews.staticTexts["clock"].exists, "what is stopped is what is live, not the page")
        element("screen.close").tap()
        XCTAssertTrue(wait { show.isHittable })
    }

    // MARK: Helpers

    /// Scrolls DEVICE until it is above the tabs.
    private func reach(_ element: XCUIElement) {
        for _ in 0 ..< 6 where !element.isHittable { app.swipeUp(velocity: .slow) }
    }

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
