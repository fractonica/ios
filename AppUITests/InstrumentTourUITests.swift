import XCTest

/// Drives the running app as a person would, at SPEC vector A with time
/// frozen: reads NOW, turns the limb, toggles the mode, opens each screen,
/// scrubs the wave, turns the sequence and returns to the present.
///
/// The elements are found by accessibility identifier (never shown or
/// spoken); what is asserted is what assistive technology would say, so the
/// test also holds the pure-mode rule on the running app: no Earth text
/// until the mode says EARTH.
///
///     Tools/test-ui.sh            on the iPhone simulator
final class InstrumentTourUITests: XCTestCase {
    private var app: XCUIApplication!

    override func setUp() {
        continueAfterFailure = false
        app = XCUIApplication()
        app.launchArguments = [
            "--t", "1791460800", "--zone", "UTC", "--mode", "pure", "--screen", "now", "--focus", "6",
        ]
        app.launch()
    }

    func testTourOfTheInstrument() {
        // NOW, pure: the date of vector A and nothing of Earth.
        let date = element("now.date")
        XCTAssertTrue(date.waitForExistence(timeout: 15))
        XCTAssertTrue(spoken(date).contains("Delta Difracton Node"), spoken(date))
        XCTAssertTrue(spoken(date).contains("34η 29ι 8λ 8ν"), spoken(date))
        // The running Helion's name at the top, with what it means.
        XCTAssertEqual(spoken(element("now.helion")), "Jesse, gift")
        XCTAssertFalse(spoken(date).contains("2026"), spoken(date))
        XCTAssertEqual(spoken(element("mode")), "Pure")

        // Turn the limb: the focus leaves the Helion.
        let limb = element("limb")
        XCTAssertEqual(spoken(limb), "Eta, Helion")
        drag(limb, by: CGVector(dx: -90, dy: 0))
        XCTAssertTrue(wait { self.spoken(limb) != "Eta, Helion" }, "the limb did not turn: \(spoken(limb))")
        attach("now-limb-turned")

        // Toggle the mode: the Earth translation appears, and goes again.
        element("mode").tap()
        XCTAssertTrue(wait { self.spoken(self.element("mode")) == "Earth" })
        XCTAssertTrue(wait { self.spoken(date).contains("THU 8 OCT 2026") }, spoken(date))
        attach("now-earth")
        element("mode").tap()
        XCTAssertTrue(wait { self.spoken(self.element("mode")) == "Pure" })
        XCTAssertTrue(wait { !self.spoken(date).contains("2026") }, spoken(date))

        // CLOCK opens its pentagon, which says the moment shown in the
        // core's words; each of the five opens from its corner, lights
        // CLOCK, and has the small pentagon in its head that leads back.
        element("sigil.clock").tap()
        let moment = element("clock.moment")
        XCTAssertTrue(moment.waitForExistence(timeout: 5), "the pentagon did not open")
        XCTAssertEqual(spoken(moment), "δ#2 ε#7, 34η, Jesse")
        XCTAssertFalse(element("clock.back").exists)
        attach("clock")
        for (screen, mark) in [("ladder", "ladder.rung"), ("lens", "lens.title"), ("wave", "wave.moment")] {
            openOfClock(screen)
            XCTAssertTrue(element(mark).waitForExistence(timeout: 5), "\(screen) did not open")
            XCTAssertTrue(element("sigil.clock").isSelected)
            XCTAssertEqual(spoken(element("clock.back")), screen.capitalized)
            attach(screen)
        }
        // The small pentagon leads back to the page, and CLOCK remembers
        // the one last shown when it is opened from another tab.
        element("clock.back").tap()
        XCTAssertTrue(moment.waitForExistence(timeout: 5), "the small pentagon did not lead back")
        element("sigil.now").tap()
        XCTAssertTrue(date.waitForExistence(timeout: 5))
        element("sigil.clock").tap()
        XCTAssertTrue(element("wave.moment").waitForExistence(timeout: 5), "CLOCK did not open the one last shown")

        // Scrub the wave: the cursor leaves the present, and NOW returns it.
        let nowMark = element("wave.now")
        XCTAssertEqual(nowMark.label, "Now")
        XCTAssertTrue(spoken(element("wave.moment")).contains("34η 29ι 8λ 8ν"), spoken(element("wave.moment")))
        drag(element("wave.track"), by: CGVector(dx: -120, dy: 0))
        XCTAssertTrue(wait { nowMark.label == "Return to now" }, "the wave did not scrub")
        XCTAssertFalse(spoken(element("wave.moment")).contains("34η 29ι 8λ 8ν"))
        attach("wave-scrubbed")
        nowMark.tap()
        XCTAssertTrue(wait { nowMark.label == "Now" }, "NOW did not return to the present")
        XCTAssertTrue(wait { self.spoken(self.element("wave.moment")).contains("34η 29ι 8λ 8ν") })

        // SEQUENCE opens on the running Helion; dragging the wheel up turns it on.
        openOfClock("sequence")
        let entry = element("sequence.entry")
        XCTAssertTrue(entry.waitForExistence(timeout: 5), "sequence did not open")
        XCTAssertTrue(spoken(entry).hasPrefix("34η, Jesse, gift, 1 of 11, ζ 4 of 7, Now"), spoken(entry))
        XCTAssertFalse(spoken(entry).contains("Earth"), spoken(entry))
        attach("sequence")
        drag(entry, by: CGVector(dx: 0, dy: -120))
        XCTAssertTrue(wait { !self.spoken(entry).contains("Jesse") }, "the sequence did not turn: \(spoken(entry))")
        attach("sequence-turned")

        // NUCLIDE shows the flower at the moment shown (ε#7, the seventh of
        // the Delta's 13 Nuclides; the fourth ζ clears); a line of the
        // reading picks the period whose phase the glyph shows.
        openOfClock("nuclide")
        let figure = element("nuclide.figure")
        XCTAssertTrue(figure.waitForExistence(timeout: 5), "nuclide did not open")
        XCTAssertEqual(spoken(figure), "ε 7 of 13, ζ 4 of 7, η 1 of 11, θ 8 of 9, ι 2 of 4, Clearing")
        let phase = element("nuclide.phase")
        XCTAssertTrue(spoken(phase).hasPrefix("ε 13, "), spoken(phase))
        element("nuclide.period.1").tap()
        XCTAssertTrue(wait { self.spoken(self.element("nuclide.phase")).hasPrefix("ζ 7, ") }, spoken(phase))
        attach("nuclide")
        // A tap on the figure turns it to the Earth's path through the
        // Moon's frame (cell 21 at A, SPEC §19.3); another turns it back.
        figure.tap()
        XCTAssertTrue(wait { self.spoken(self.element("nuclide.figure")).hasPrefix("The Earth from the Moon, cell 21") },
                      spoken(figure))
        attach("nuclide-path")
        element("nuclide.figure").tap()
        XCTAssertTrue(wait { self.spoken(self.element("nuclide.figure")).hasPrefix("ε 7 of 13") }, spoken(figure))

        // And back to NOW.
        element("sigil.now").tap()
        XCTAssertTrue(date.waitForExistence(timeout: 5))
        XCTAssertTrue(spoken(date).contains("34η 29ι 8λ 8ν"), spoken(date))
    }

    /// A swipe from the left edge goes a step back on every screen that has
    /// one behind it, as anywhere on the system; let go early it does not.
    func testASwipeFromTheEdgeGoesBack() {
        XCTAssertTrue(element("now.date").waitForExistence(timeout: 15))
        // A tab has nothing behind it.
        swipeBack()
        XCTAssertTrue(element("now.date").exists)
        element("sigil.clock").tap()
        XCTAssertTrue(element("clock.moment").waitForExistence(timeout: 5))
        for (screen, mark) in [
            ("ladder", "ladder.rung"), ("lens", "lens.title"), ("wave", "wave.moment"), ("sequence", "sequence.entry"), ("nuclide", "nuclide.figure"),
        ] {
            element("clock.\(screen)").tap()
            XCTAssertTrue(element(mark).waitForExistence(timeout: 5), "\(screen) did not open")
            swipeBack(by: 60, thrown: false)
            XCTAssertTrue(wait { self.element(mark).isHittable }, "\(screen) left after a short swipe")
            swipeBack()
            XCTAssertTrue(element("clock.moment").waitForExistence(timeout: 5), "\(screen) did not go back")
            XCTAssertTrue(wait { !self.element(mark).exists }, screen)
        }
        element("sigil.settings").tap()
        for (screen, mark) in [("hub", "hub.state"), ("alarms", "alarms.state"), ("device", "device.state")] {
            let line = element("settings.\(screen)")
            XCTAssertTrue(line.waitForExistence(timeout: 5))
            line.tap()
            XCTAssertTrue(element(mark).waitForExistence(timeout: 5), "\(screen) did not open")
            swipeBack()
            XCTAssertTrue(wait { !self.element(mark).exists && line.exists }, "\(screen) did not go back")
        }
    }

    private func swipeBack(by distance: CGFloat = 0, thrown: Bool = true) {
        let from = app.coordinate(withNormalizedOffset: CGVector(dx: 0, dy: 0.6)).withOffset(CGVector(dx: 8, dy: 0))
        let far = distance > 0 ? distance : app.frame.width * 0.7
        // Held at its end, a swipe is not thrown further than it went.
        from.press(forDuration: 0.05, thenDragTo: from.withOffset(CGVector(dx: far, dy: 4)), withVelocity: thrown ? .fast : .slow,
                   thenHoldForDuration: thrown ? 0 : 0.4)
    }

    /// The whole mode control toggles: the word (PURE / EARTH) and the ring
    /// mark beside it (○ / ⊕), and it is at least 44 points each way. (Found
    /// by hand: a tap on the ring did nothing, only the word answered.) The
    /// ring and the word are found where they are drawn, by their place in
    /// the control's frame (ChromePlaces, design points: the phone's frame is
    /// 296...393 × 43...110 on NOW, the ring centred at 363, 82 and its top at 74.5,
    /// the word ending at 348; the desktop's 4...84 × 20...104, the ring at
    /// 44, 56).
    func testTheModeRingToggles() {
        let mode = element("mode")
        XCTAssertTrue(mode.waitForExistence(timeout: 15))
        XCTAssertEqual(spoken(mode), "Pure")
        // At least 44 points each way, the smallest comfortable target.
        XCTAssertGreaterThanOrEqual(mode.frame.width, 44)
        XCTAssertGreaterThanOrEqual(mode.frame.height, 44)
        let isDesktop = app.frame.width >= 700
        let targets: [(String, CGVector)] = isDesktop
            ? [("the ring", CGVector(dx: (44.0 - 4) / 80, dy: (56.0 - 20) / 84)),
               ("the ring's top", CGVector(dx: (44.0 - 4) / 80, dy: (49.0 - 20) / 84)),
               ("the word", CGVector(dx: (44.0 - 4) / 80, dy: (78.0 - 20) / 84))]
            : [("the ring", CGVector(dx: (363.0 - 296) / 97, dy: (82.0 - 43) / 67)),
               ("the ring's top", CGVector(dx: (363.0 - 296) / 97, dy: (75.0 - 43) / 67)),
               ("the ring's right", CGVector(dx: (370.0 - 296) / 97, dy: (82.0 - 43) / 67)),
               ("the word", CGVector(dx: (335.0 - 296) / 97, dy: (82.0 - 43) / 67))]
        var expected = "Pure"
        for (place, offset) in targets {
            mode.coordinate(withNormalizedOffset: offset).tap()
            expected = expected == "Pure" ? "Earth" : "Pure"
            XCTAssertTrue(wait { self.spoken(mode) == expected }, "a tap on \(place) did not toggle the mode")
        }
    }

    /// An iPad on its side takes the desktop arrangement: every screen still
    /// opens and reads vector A. (A phone stays upright; a Mac has no sides.)
    func testEveryScreenOnAnIPadOnItsSide() throws {
        #if os(iOS)
        try XCTSkipUnless(UIDevice.current.userInterfaceIdiom == .pad, "an iPad's arrangement")
        XCUIDevice.shared.orientation = .landscapeLeft
        defer { XCUIDevice.shared.orientation = .portrait }
        let date = element("now.date")
        XCTAssertTrue(date.waitForExistence(timeout: 15))
        XCTAssertTrue(wait { self.app.frame.width > self.app.frame.height }, "the app did not turn")
        XCTAssertTrue(spoken(date).contains("34η 29ι 8λ 8ν"), spoken(date))
        attach("ipad-landscape-now-pure")
        element("mode").tap()
        XCTAssertTrue(wait { self.spoken(date).contains("THU 8 OCT 2026") }, spoken(date))
        attach("ipad-landscape-now-earth")
        element("sigil.clock").tap()
        XCTAssertTrue(element("clock.moment").waitForExistence(timeout: 5), "the pentagon did not open")
        attach("ipad-landscape-clock-earth")
        for (screen, mark) in [("ladder", "ladder.rung"), ("lens", "lens.title"), ("wave", "wave.moment"),
                               ("sequence", "sequence.entry"), ("nuclide", "nuclide.figure")] {
            openOfClock(screen)
            XCTAssertTrue(element(mark).waitForExistence(timeout: 5), "\(screen) did not open")
            attach("ipad-landscape-\(screen)-earth")
        }
        for (tab, mark) in [("journal", "journal.compose"), ("settings", "settings.hub")] {
            element("sigil.\(tab)").tap()
            XCTAssertTrue(element(mark).waitForExistence(timeout: 5), "\(tab) did not open")
            attach("ipad-landscape-\(tab)-earth")
        }
        element("settings.hub").tap()
        XCTAssertTrue(element("hub.state").waitForExistence(timeout: 5), "hub did not open")
        attach("ipad-landscape-hub-earth")
        #else
        throw XCTSkip("an iPad's arrangement")
        #endif
    }

    // MARK: Helpers

    /// Opens one of CLOCK's five from its pentagon. CLOCK's sigil opens the
    /// one of its five last shown, and its pentagon when pressed again.
    private func openOfClock(_ screen: String) {
        let corner = element("clock.\(screen)")
        element("sigil.clock").tap()
        if !corner.waitForExistence(timeout: 2) { element("sigil.clock").tap() }
        XCTAssertTrue(corner.waitForExistence(timeout: 5), "the pentagon did not open")
        XCTAssertTrue(element("sigil.clock").isSelected)
        corner.tap()
    }

    private func element(_ identifier: String) -> XCUIElement {
        app.descendants(matching: .any).matching(identifier: identifier).firstMatch
    }

    /// What assistive technology says for an element: its value.
    private func spoken(_ element: XCUIElement) -> String {
        element.value as? String ?? ""
    }

    /// A slow drag from the middle of an element, as a finger or a pointer does it.
    private func drag(_ element: XCUIElement, by offset: CGVector) {
        let start = element.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
        start.press(forDuration: 0.15, thenDragTo: start.withOffset(offset))
    }

    private func wait(_ timeout: TimeInterval = 5, until condition: @escaping () -> Bool) -> Bool {
        let deadline = Date().addingTimeInterval(timeout)
        while Date() < deadline {
            if condition() { return true }
            RunLoop.current.run(until: Date().addingTimeInterval(0.1))
        }
        return condition()
    }

    /// Keeps a screenshot in the test report.
    private func attach(_ name: String) {
        let attachment = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }
}
