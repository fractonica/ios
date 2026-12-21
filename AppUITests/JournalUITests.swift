import XCTest

/// JOURNAL and HUB on the running app, with the made-up journal a pinned
/// launch shows (in memory: nothing of the person's is read or written) and
/// time frozen at SPEC vector A.
///
/// Reads the timeline, holds the pure-mode rule on it, opens an entry,
/// writes one, finds it, deletes it, and opens the hub's screen. The link
/// to a hub is not driven here: Tools/test-link.sh tests it against a
/// private hub.
///
///     Tools/test-ui.sh                 on the iPhone simulator
///     Tools/test-ui.sh "iPad (A16)"    the wide arrangement: the entry beside the list, HUB in the rail
final class JournalUITests: XCTestCase {
    private var app: XCUIApplication!

    override func setUp() {
        continueAfterFailure = false
        app = XCUIApplication()
        app.launchArguments = ["--t", "1791460800", "--zone", "UTC", "--mode", "pure", "--screen", "journal"]
        app.launch()
    }

    func testReadingWritingAndFinding() {
        // The newest entry of the Helion of vector A, in Fractonica only.
        let first = row(containing: "Night walk")
        XCTAssertTrue(first.waitForExistence(timeout: 15))
        XCTAssertTrue(first.label.hasPrefix("28ι 21λ, 🌙, Night walk"), first.label)
        XCTAssertTrue(first.label.hasSuffix("2 files"), first.label)
        XCTAssertFalse(first.label.contains(":"), first.label)
        XCTAssertEqual(spoken(element("journal.hub")), "Not paired")
        XCTAssertTrue(element("sigil.journal").isSelected)
        attach("journal-pure")

        // Earth mode adds the minute, and takes it away again.
        element("mode").tap()
        XCTAssertTrue(wait { self.row(containing: "Night walk").label.contains("11:56") }, row(containing: "Night walk").label)
        attach("journal-earth")
        element("mode").tap()
        XCTAssertTrue(wait { !self.row(containing: "Night walk").label.contains(":") })

        // An entry opens with its moment written out, and closes.
        first.tap()
        let stamp = element("entry.stamp")
        XCTAssertTrue(stamp.waitForExistence(timeout: 5))
        XCTAssertTrue(stamp.label.hasPrefix("α#6 β#4 γ#4 δ#2 ε#7 34η 28ι 21λ"), stamp.label)
        attach("journal-entry")
        // Covering the list (a phone) it has its own way back; beside the
        // list (a wide screen) its row closes it.
        let close = element("entry.close")
        if close.exists { close.tap() } else { first.tap() }
        XCTAssertTrue(wait { !stamp.exists })

        // Write one: it stands first, at the moment shown (vector A).
        element("journal.compose").tap()
        let text = element("composer.text")
        XCTAssertTrue(text.waitForExistence(timeout: 5))
        XCTAssertFalse(element("composer.save").isEnabled)
        text.tap()
        text.typeText("Written by the test")
        attach("journal-composer")
        element("composer.save").tap()
        let written = row(containing: "Written by the test")
        XCTAssertTrue(written.waitForExistence(timeout: 5))
        XCTAssertTrue(written.label.hasPrefix("29ι 8λ, Written by the test"), written.label)

        // Find narrows the list to it.
        element("journal.find").tap()
        let search = element("journal.search")
        XCTAssertTrue(search.waitForExistence(timeout: 5))
        search.typeText("by the TEST\n")
        XCTAssertTrue(wait { !self.row(containing: "Night walk").exists }, "the list was not narrowed")
        XCTAssertTrue(written.exists)
        attach("journal-found")

        // Delete it: asked first, then gone.
        written.tap()
        element("entry.delete").tap()
        let confirm = app.buttons["Delete entry"].firstMatch
        XCTAssertTrue(confirm.waitForExistence(timeout: 5))
        confirm.tap()
        XCTAssertTrue(wait { !self.row(containing: "Written by the test").exists }, "the entry was not deleted")
    }

    func testTheHubOpensFromTheJournal() {
        let mark = element("journal.hub")
        XCTAssertTrue(mark.waitForExistence(timeout: 15))
        mark.tap()
        let state = element("hub.state")
        XCTAssertTrue(state.waitForExistence(timeout: 5))
        XCTAssertEqual(spoken(state), "Not paired")
        // The form is there. A phone's row has no sigil for HUB, so the
        // journal's stays lit; a wide screen's rail lights HUB's own.
        let wide = element("sigil.hub").exists
        XCTAssertTrue(element("hub.field.address").exists)
        XCTAssertTrue(element("hub.field.code").exists)
        XCTAssertTrue(element("hub.pair").exists)
        XCTAssertTrue(element(wide ? "sigil.hub" : "sigil.journal").isSelected)
        attach("hub-not-paired")

        // A form that cannot be right says why, and no hub is asked.
        element("hub.pair").tap()
        let problem = element("hub.pair.problem")
        XCTAssertTrue(problem.waitForExistence(timeout: 5))
        XCTAssertEqual(problem.label, "That is not an address")

        element(wide ? "sigil.journal" : "hub.close").tap()
        XCTAssertTrue(element("journal.compose").waitForExistence(timeout: 5))
    }

    // MARK: Helpers

    private func element(_ identifier: String) -> XCUIElement {
        app.descendants(matching: .any).matching(identifier: identifier).firstMatch
    }

    private func row(containing text: String) -> XCUIElement {
        app.descendants(matching: .any).matching(identifier: "journal.row")
            .matching(NSPredicate(format: "label CONTAINS %@", text)).firstMatch
    }

    private func spoken(_ element: XCUIElement) -> String {
        element.value as? String ?? ""
    }

    private func wait(_ timeout: TimeInterval = 5, until condition: @escaping () -> Bool) -> Bool {
        let deadline = Date().addingTimeInterval(timeout)
        while Date() < deadline {
            if condition() { return true }
            RunLoop.current.run(until: Date().addingTimeInterval(0.1))
        }
        return condition()
    }

    private func attach(_ name: String) {
        let attachment = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }
}
