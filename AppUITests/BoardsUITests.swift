import XCTest

/// BOARDS on the running app, with the made-up boards a pinned launch shows
/// (in memory: no hub is asked and no board is driven) and time frozen at
/// SPEC vector A.
///
/// Opens a board and an instrument, sets values with each kind of control,
/// gives a command and reads what the board answered, and goes back. The
/// link itself is tested against a private hub by Tools/test-link.sh, the
/// app as a device by Tools/test-node.sh.
///
///     Tools/test-ui.sh                 on the iPhone simulator: each page covers the one before
///     Tools/test-ui.sh "iPad (A16)"    the wide arrangement: the pages side by side
final class BoardsUITests: XCTestCase {
    private var app: XCUIApplication!

    override func setUp() {
        continueAfterFailure = false
        app = XCUIApplication()
        app.launchArguments = ["--t", "1791460800", "--zone", "UTC", "--mode", "pure", "--screen", "boards"]
        app.launch()
    }

    private var isWide: Bool { app.frame.width >= 700 }

    func testBoardsAreReadSetAndCommanded() {
        let state = element("boards.state")
        XCTAssertTrue(state.waitForExistence(timeout: 15))
        XCTAssertEqual(spoken(state), "4 here")
        XCTAssertTrue(element("sigil.boards").isSelected)
        XCTAssertEqual(spoken(element("board.pocket")), "Here, This device")
        XCTAssertEqual(spoken(element("board.attic-pad")), "Away 15η")
        attach("boards-pure")

        // A lamp: its switch, then its brightness along the line.
        element("board.desk-pad").tap()
        XCTAssertTrue(element("board.state").waitForExistence(timeout: 5))
        XCTAssertEqual(spoken(element("board.state")), "Here")
        element("board.identify").tap()
        XCTAssertTrue(element("answer").waitForExistence(timeout: 5))
        XCTAssertEqual(element("answer").label, "Done")
        attach("board-pure")
        // A light is switched on its line, and the line opens its page.
        let light = element("power.status")
        XCTAssertEqual(spoken(light), "on")
        light.tap()
        XCTAssertTrue(wait { self.spoken(light) == "off" }, spoken(light))
        light.tap()
        XCTAssertTrue(wait { self.spoken(light) == "on" }, spoken(light))
        // Pressed at its name, clear of the switch on it.
        element("instrument.status").coordinate(withNormalizedOffset: CGVector(dx: 0.15, dy: 0.5)).tap()
        let power = element("value.on.set")
        XCTAssertTrue(power.waitForExistence(timeout: 5))
        XCTAssertEqual(spoken(power), "on")
        power.tap()
        XCTAssertTrue(wait { self.spoken(power) == "off" }, spoken(power))
        let brightness = element("value.brightness.set")
        XCTAssertEqual(spoken(brightness), "96")
        brightness.coordinate(withNormalizedOffset: CGVector(dx: 0.95, dy: 0.5)).tap()
        XCTAssertTrue(wait { (Int(self.spoken(brightness)) ?? 0) > 230 }, spoken(brightness))
        // Dragged from the bead to the line's start.
        brightness.coordinate(withNormalizedOffset: CGVector(dx: 0.95, dy: 0.5))
            .press(forDuration: 0.05, thenDragTo: brightness.coordinate(withNormalizedOffset: CGVector(dx: 0.2, dy: 0.5)))
        XCTAssertTrue(wait { (Int(self.spoken(brightness)) ?? 999) < 70 }, spoken(brightness))
        // The page did not go back under a drag along a line.
        XCTAssertTrue(power.exists)
        element("command.toggle").tap()
        XCTAssertTrue(wait { self.spoken(power) == "on" }, spoken(power))
        attach("instrument-light")

        // Back, one page at a time.
        back(to: "board.state")
        back(to: "board.turntable")

        // A motor: a command with a number that is typed.
        element("board.turntable").tap()
        let motor = element("instrument.motor")
        XCTAssertTrue(motor.waitForExistence(timeout: 5))
        motor.tap()
        XCTAssertTrue(element("command.move_to").waitForExistence(timeout: 5))
        element("command.move_to").tap()
        let position = element("field.position.set")
        XCTAssertTrue(position.waitForExistence(timeout: 5))
        attach("instrument-motor-form")
        position.tap()
        position.typeText("1200\n")
        XCTAssertTrue(wait { !self.app.keyboards.element.exists || self.isWide })
        element("command.send").tap()
        XCTAssertTrue(element("answer").waitForExistence(timeout: 5))
        XCTAssertEqual(element("answer").label, "Done")
        XCTAssertTrue(wait { self.spoken(self.element("value.position")) == "1\u{202F}200" }, spoken(element("value.position")))

        // Earth mode adds the units, and pure mode has none of them.
        XCTAssertFalse(app.descendants(matching: .any).matching(NSPredicate(format: "value CONTAINS '⊕'")).firstMatch.exists)
        element("mode").tap()
        XCTAssertTrue(wait { self.spoken(self.element("value.max_speed_hz")).contains("⊕ 1\u{202F}600 steps a second") }, spoken(element("value.max_speed_hz")))
        attach("instrument-motor-earth")
    }

    /// Another tab and back: BOARDS opens its list.
    func testTheTabOpensTheList() {
        XCTAssertTrue(element("boards.state").waitForExistence(timeout: 15))
        element("board.kitchen-scale").tap()
        XCTAssertTrue(element("instrument.plate").waitForExistence(timeout: 5))
        element("instrument.plate").tap()
        XCTAssertTrue(element("command.tare").waitForExistence(timeout: 5))
        // A board says no in its own words.
        element("command.tare").tap()
        XCTAssertTrue(element("command.send").waitForExistence(timeout: 5))
        element("command.send").tap()
        XCTAssertTrue(element("answer").waitForExistence(timeout: 5))
        XCTAssertEqual(element("answer").label, "the plate is not still")
        element("sigil.now").tap()
        XCTAssertTrue(element("now.date").waitForExistence(timeout: 5))
        // The tab is there on every screen.
        element("sigil.boards").tap()
        XCTAssertTrue(element("boards.state").waitForExistence(timeout: 5))
        XCTAssertTrue(wait { !self.element("instrument.plate").exists })
    }

    /// On the phone a swipe from the edge; where the pages stand side by
    /// side the one before is on screen already.
    private func back(to mark: String) {
        if isWide {
            XCTAssertTrue(element(mark).exists)
        } else {
            let from = app.coordinate(withNormalizedOffset: CGVector(dx: 0, dy: 0.8)).withOffset(CGVector(dx: 8, dy: 0))
            from.press(forDuration: 0.05, thenDragTo: from.withOffset(CGVector(dx: app.frame.width * 0.7, dy: 4)), withVelocity: .fast, thenHoldForDuration: 0)
            XCTAssertTrue(wait { self.element(mark).isHittable }, "did not go back to \(mark)")
        }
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
