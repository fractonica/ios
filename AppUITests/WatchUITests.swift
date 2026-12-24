import XCTest

/// A board's camera and microphone on the running app (WATCH-1), with the
/// made-up boards of a pinned launch: a drawn picture, a tone nobody hears,
/// and a hub in memory that takes what it is asked for. The way to a real
/// hub is tested by `AppTests/WatchHubTests`.
final class WatchUITests: XCTestCase {
    private var app: XCUIApplication!

    override func setUp() {
        continueAfterFailure = false
        app = XCUIApplication()
        launch("pure")
    }

    private func launch(_ mode: String) {
        app.launchArguments = ["--t", "1791460800", "--zone", "UTC", "--mode", mode, "--screen", "boards"]
        app.launch()
    }

    private func open(_ board: String, _ instrument: String) {
        XCTAssertTrue(element("board.\(board)").waitForExistence(timeout: 15))
        element("board.\(board)").tap()
        XCTAssertTrue(element("instrument.\(instrument)").waitForExistence(timeout: 5))
        element("instrument.\(instrument)").tap()
    }

    func testAPictureIsWatchedAndTaken() {
        open("garden-cam", "cam")
        let state = element("watch.state")
        XCTAssertTrue(state.waitForExistence(timeout: 5))
        XCTAssertTrue(wait { self.spoken(state) == "Live" }, spoken(state))
        XCTAssertEqual(spoken(element("watch.picture")), "Live")
        attach("watch-camera-pure")

        // A film: it says how long it runs, a photo waits for its end, and it is stopped.
        element("watch.record").tap()
        XCTAssertTrue(element("watch.stop").waitForExistence(timeout: 5))
        XCTAssertTrue(element("watch.recording").label.contains("Film"), element("watch.recording").label)
        XCTAssertFalse(element("watch.photo").isEnabled)
        attach("watch-filming")
        element("watch.stop").tap()
        XCTAssertTrue(element("watch.entry").waitForExistence(timeout: 10))
        XCTAssertEqual(element("watch.entry").label, "Film, in the journal")
        XCTAssertTrue(element("watch.photo").isEnabled)

        // The whole screen, and there a photo.
        element("watch.picture").tap()
        let full = element("watch.full")
        XCTAssertTrue(full.waitForExistence(timeout: 5))
        XCTAssertTrue(element("watch.close").exists)
        attach("watch-full")
        full.tap()
        XCTAssertTrue(wait { !self.element("watch.close").exists })
        attach("watch-full-bare")
        full.tap()
        XCTAssertTrue(element("watch.close").waitForExistence(timeout: 5))
        element("watch.photo").tap()
        XCTAssertTrue(wait(10) { self.element("watch.entry").exists && self.element("watch.entry").label == "Photo, in the journal" })
        attach("watch-full-taken")
        element("watch.close").tap()
        XCTAssertTrue(wait { !full.exists })

        // The way to its entry.
        XCTAssertTrue(wait { self.element("watch.entry").isHittable })
        element("watch.entry").tap()
        XCTAssertTrue(element("entry.source").waitForExistence(timeout: 5))
        attach("watch-entry")
    }

    func testTheOwnersCapturesAreButtons() {
        open("garden-cam", "cam")
        XCTAssertTrue(element("capture.sky").waitForExistence(timeout: 5))
        element("capture.sky").tap()
        XCTAssertTrue(element("watch.entry").waitForExistence(timeout: 10))
    }

    func testSoundIsHeardWithListen() {
        open("porch-mic", "mic")
        let state = element("watch.state")
        XCTAssertTrue(state.waitForExistence(timeout: 5))
        XCTAssertEqual(spoken(state), "Not listening")
        attach("watch-microphone-still")
        element("watch.listen").tap()
        XCTAssertTrue(wait { self.spoken(state) == "Live" }, spoken(state))
        RunLoop.current.run(until: Date().addingTimeInterval(3))
        attach("watch-microphone-pure")
        element("watch.record").tap()
        XCTAssertTrue(element("watch.stop").waitForExistence(timeout: 5))
        element("watch.listen").tap()
        XCTAssertTrue(wait { self.spoken(state) == "Not listening" }, spoken(state))
        // What is recorded does not end with the listening.
        element("watch.stop").tap()
        XCTAssertTrue(element("watch.entry").waitForExistence(timeout: 10))
        element("watch.entry").tap()
        XCTAssertTrue(element("entry.voice").waitForExistence(timeout: 5))
        XCTAssertTrue(element("entry.voice").label.hasPrefix("Recording"), element("entry.voice").label)
        attach("watch-recording-entry")
    }

    func testInEarthMode() {
        app.terminate()
        launch("earth")
        open("garden-cam", "cam")
        XCTAssertTrue(wait { self.spoken(self.element("watch.state")) == "Live" })
        element("watch.record").tap()
        XCTAssertTrue(element("watch.stop").waitForExistence(timeout: 5))
        attach("watch-camera-earth")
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
