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

    /// What boards sent to the hub's Feed stands among the entries, says who
    /// sent it, and is the hub's to change; three words choose whose are shown.
    func testWhatBoardsSentIsShownAndChosen() {
        let photo = row(containing: "The garden")
        XCTAssertTrue(photo.waitForExistence(timeout: 15))
        XCTAssertTrue(photo.label.contains("garden-cam · photo"), photo.label)
        XCTAssertTrue(element("journal.show.all").isSelected)

        element("journal.show.boards").tap()
        XCTAssertTrue(wait { !self.row(containing: "Night walk").exists }, "the journal's own are still shown")
        let curve = row(containing: "battery voltage")
        XCTAssertTrue(curve.exists)
        XCTAssertFalse(curve.label.contains("mV"), curve.label)
        attach("feed-boards-pure")
        element("mode").tap()
        XCTAssertTrue(wait { self.row(containing: "battery voltage").label.contains("mV") })
        attach("feed-boards-earth")
        curve.tap()
        XCTAssertTrue(element("entry.source").waitForExistence(timeout: 5))
        XCTAssertTrue(element("entry.source").label.lowercased().contains("garden-cam · cell · curve"), element("entry.source").label)
        XCTAssertTrue(element("entry.hubs").exists)
        XCTAssertFalse(element("entry.edit").exists)
        XCTAssertFalse(element("entry.delete").exists)
        attach("feed-curve-opened")
        let close = element("entry.close")
        if close.exists { close.tap() } else { curve.tap() }
        XCTAssertTrue(wait { !self.element("entry.source").exists })

        element("journal.show.journal").tap()
        XCTAssertTrue(row(containing: "Night walk").waitForExistence(timeout: 5))
        XCTAssertTrue(wait { !self.row(containing: "The garden").exists }, "the boards' are still shown")
        element("journal.show.all").tap()
        XCTAssertTrue(row(containing: "The garden").waitForExistence(timeout: 5))
    }

    func testTheHubOpensFromTheJournal() {
        let mark = element("journal.hub")
        XCTAssertTrue(mark.waitForExistence(timeout: 15))
        mark.tap()
        let state = element("hub.state")
        XCTAssertTrue(state.waitForExistence(timeout: 5))
        XCTAssertEqual(spoken(state), "Not paired")
        // The form is there. HUB is one of the things SETTINGS holds, and
        // lights its sigil.
        XCTAssertTrue(element("hub.field.address").exists)
        XCTAssertTrue(element("hub.field.code").exists)
        XCTAssertTrue(element("hub.pair").exists)
        XCTAssertTrue(element("sigil.settings").isSelected)
        XCTAssertFalse(element("sigil.journal").isSelected)
        attach("hub-not-paired")

        // The camera that reads a hub's code. A simulator has none, and says
        // so; nothing is asked of the person and no code is read.
        element("hub.scan").tap()
        let camera = element("scan.state")
        XCTAssertTrue(camera.waitForExistence(timeout: 5))
        if spoken(camera) == "No camera" {
            XCTAssertTrue(element("scan.words").label.contains("no camera"))
        }
        attach("hub-scan")
        element("scan.close").tap()
        XCTAssertTrue(element("hub.pair").waitForExistence(timeout: 5))

        // A form that cannot be right says why, and no hub is asked.
        element("hub.pair").tap()
        let problem = element("hub.pair.problem")
        XCTAssertTrue(problem.waitForExistence(timeout: 5))
        XCTAssertEqual(problem.label, "That is not an address")

        // HUB leaves to SETTINGS, which lists it with how the link stands
        // and opens it again; the journal is a tab away.
        element("hub.close").tap()
        let line = element("settings.hub")
        XCTAssertTrue(line.waitForExistence(timeout: 5))
        XCTAssertEqual(spoken(line), "Not paired")
        XCTAssertTrue(element("sigil.settings").isSelected)
        attach("settings")
        line.tap()
        XCTAssertTrue(element("hub.state").waitForExistence(timeout: 5))
        element("sigil.journal").tap()
        XCTAssertTrue(element("journal.compose").waitForExistence(timeout: 5))
        element("sigil.settings").tap()
        XCTAssertTrue(element("settings.hub").waitForExistence(timeout: 5))
    }

    // MARK: Helpers

    /// ALARMS, with the queue a pinned launch keeps in memory: nothing
    /// reaches the system, nothing rings and nothing is asked.
    func testTheAlarmsAreSwitchedFromSettings() {
        element("sigil.settings").tap()
        let line = element("settings.alarms")
        XCTAssertTrue(line.waitForExistence(timeout: 5))
        XCTAssertEqual(spoken(line), "OFF")
        line.tap()
        let state = element("alarms.state")
        XCTAssertTrue(state.waitForExistence(timeout: 5))
        XCTAssertEqual(spoken(state), "Off")
        XCTAssertTrue(element("sigil.settings").isSelected)
        XCTAssertFalse(element("alarms.next").exists)
        attach("alarms-off")

        // Switched on: the next node of vector A, how far off its ring is,
        // and how many wait, all in the core's words.
        element("alarms.switch").tap()
        XCTAssertTrue(wait { self.spoken(state) == "On" }, spoken(state))
        XCTAssertEqual(spoken(element("alarms.next")), "35η David, Begins")
        XCTAssertEqual(spoken(element("alarms.in")), "6ι 15λ")
        XCTAssertEqual(spoken(element("alarms.queued")), "32")
        // What does not ring is told of, and can be left out.
        XCTAssertTrue(element("alarms.event").exists)
        element("alarms.events").tap()
        XCTAssertTrue(wait { !self.element("alarms.event").exists })
        element("alarms.events").tap()
        XCTAssertTrue(wait { self.element("alarms.event").exists })
        // Pure mode shows no hour of the Earth's day.
        XCTAssertFalse(element("alarms.hours").exists)
        element("alarms.test").tap()
        XCTAssertTrue(element("alarms.testing").waitForExistence(timeout: 5))
        attach("alarms-on-pure")

        // Earth mode shows the quiet hours and sets them.
        element("mode").tap()
        let hours = element("alarms.hours")
        XCTAssertTrue(hours.waitForExistence(timeout: 5))
        XCTAssertEqual(spoken(hours), "⊕ 23:00 to 07:00")
        element("alarms.from.later").tap()
        XCTAssertTrue(wait { self.spoken(hours) == "⊕ 00:00 to 07:00" }, spoken(hours))
        element("alarms.to.earlier").tap()
        XCTAssertTrue(wait { self.spoken(hours) == "⊕ 00:00 to 06:00" }, spoken(hours))
        attach("alarms-on-earth")
        element("alarms.quiet").tap()
        XCTAssertTrue(wait { !self.element("alarms.from.later").exists })
        element("mode").tap()
        XCTAssertTrue(wait { !self.element("alarms.hours").exists })

        // SETTINGS says how they stand; switched off, nothing is said of a node.
        element("alarms.close").tap()
        XCTAssertTrue(line.waitForExistence(timeout: 5))
        XCTAssertEqual(spoken(line), "ON")
        line.tap()
        element("alarms.switch").tap()
        XCTAssertTrue(wait { self.spoken(state) == "Off" }, spoken(state))
        XCTAssertFalse(element("alarms.next").exists)
    }

    /// A video story, with a movie standing in for the camera (a simulator
    /// has none): filmed, written with the Earth and the moment in its
    /// picture, kept as an entry at the moment it began, and played.
    func testAStoryIsFilmedKeptAndPlayed() throws {
        #if targetEnvironment(simulator)
        let movie = try StandInMovie.make()
        defer { try? FileManager.default.removeItem(at: movie) }
        app.terminate()
        app.launchArguments = [
            "--t", "1791460800", "--zone", "UTC", "--mode", "pure", "--screen", "journal", "--journal", "empty",
            "--story-film", movie.path,
        ]
        app.launch()

        // The camera's mark stands beside the composer's.
        let film = element("journal.film")
        XCTAssertTrue(film.waitForExistence(timeout: 15))
        XCTAssertTrue(element("journal.compose").exists)
        film.tap()
        let state = element("story.state")
        XCTAssertTrue(state.waitForExistence(timeout: 5))
        XCTAssertTrue(wait { self.spoken(state) == "Ready" }, spoken(state))
        // Over the picture: the moment of vector A in the core's words, to
        // the Blink; under the button: that nothing but the person ends it.
        XCTAssertEqual(spoken(element("story.moment")), "Jesse, δ#2 ε#7, 34η 29ι 8λ 8ν")
        XCTAssertEqual(element("story.note").label.lowercased(), "films for a preon at most")
        // Both cameras are seen at first; each of the three can be chosen,
        // before the filming and while it runs.
        XCTAssertTrue(element("story.both").isSelected)
        attach("story-ready")
        element("story.record").tap()
        XCTAssertTrue(wait { self.spoken(state) == "Filming" }, spoken(state))
        for choice in ["front", "back", "both", "front"] {
            element("story.\(choice)").tap()
            XCTAssertTrue(wait { self.element("story.\(choice)").isSelected }, choice)
            XCTAssertEqual(spoken(state), "Filming")
        }
        attach("story-filming")
        // How long it runs already is said in the core's words, not in the Earth's.
        let note = element("story.note").label
        XCTAssertTrue(note.lowercased().hasPrefix("filming") && note.contains("ν"), note)
        XCTAssertFalse(note.contains(":"), note)
        // A swipe does not leave a story that runs.
        swipeBack()
        XCTAssertEqual(spoken(state), "Filming")
        element("story.record").tap()

        // Written, the camera closes and the composer opens with the story
        // in it: an entry at the moment the filming began, which may be
        // saved without a word. (A simulator writes films in software: on a
        // busy Mac that has taken minutes.)
        let save = element("composer.save")
        XCTAssertTrue(save.waitForExistence(timeout: 900), spoken(state))
        XCTAssertEqual(element("composer.moment").label, "δ#2 ε#7 34η 29ι")
        XCTAssertTrue(wait { save.isEnabled })
        attach("story-composer")
        // A swipe back from what is not saved yet asks first.
        swipeBack()
        let keep = app.buttons["Keep writing"].firstMatch
        XCTAssertTrue(keep.waitForExistence(timeout: 5))
        keep.tap()
        XCTAssertTrue(wait { !keep.exists && save.isHittable })
        save.tap()

        // One file in the row (the still is the video's, not a second file), and the entry plays it.
        let row = row(containing: "1 file")
        XCTAssertTrue(row.waitForExistence(timeout: 10))
        XCTAssertFalse(row.label.contains(":"), row.label)
        row.tap()
        let story = element("entry.story")
        XCTAssertTrue(story.waitForExistence(timeout: 5))
        XCTAssertEqual(spoken(story), "Still")
        // Pressed, it plays over the whole screen.
        story.tap()
        let player = element("player.story")
        XCTAssertTrue(player.waitForExistence(timeout: 5))
        XCTAssertTrue(wait { ["Playing", "Stopped"].contains(self.spoken(player)) }, spoken(player))
        attach("story-playing")
        // At its end it stands at its beginning again, and can be pressed once more.
        XCTAssertTrue(wait(30) { self.spoken(player) == "Stopped" }, spoken(player))
        player.tap()
        XCTAssertTrue(wait { self.spoken(player) == "Playing" }, spoken(player))
        // Close leaves it, and so does a swipe back.
        element("player.close").tap()
        XCTAssertTrue(wait { !player.exists && story.isHittable })
        story.tap()
        XCTAssertTrue(player.waitForExistence(timeout: 5))
        swipeBack()
        XCTAssertTrue(wait { !player.exists && story.isHittable })
        // On the phone the entry covers the list: a swipe goes back to it.
        if element("entry.close").exists {
            swipeBack()
            XCTAssertTrue(wait { !self.element("entry.close").exists && self.element("journal.compose").isHittable })
        }
        #else
        throw XCTSkip("a device films with its own camera: nothing stands in for it there")
        #endif
    }

    /// A story, and a call, that is being written is let go by holding a
    /// button for a second; a touch does nothing. Nothing of it is kept.
    func testWhatIsBeingWrittenIsLetGoByHolding() throws {
        #if targetEnvironment(simulator)
        let movie = try StandInMovie.make()
        defer { try? FileManager.default.removeItem(at: movie) }
        for what in ["story", "call"] {
            app.terminate()
            app.launchArguments = [
                "--t", "1791460800", "--zone", "UTC", "--mode", "pure", "--screen", "journal", "--journal", "empty",
                "--story-film", movie.path,
            ] + (what == "call" ? ["--call", "ring"] : [])
            app.launch()
            let state = element("\(what).state")
            if what == "story" {
                XCTAssertTrue(element("journal.film").waitForExistence(timeout: 15))
                element("journal.film").tap()
                XCTAssertTrue(wait(15) { state.exists && self.spoken(state) == "Ready" })
                element("story.record").tap()
            } else {
                XCTAssertTrue(state.waitForExistence(timeout: 15))
                let slide = element("call.answer")
                let knob = slide.coordinate(withNormalizedOffset: CGVector(dx: 0, dy: 0.5)).withOffset(CGVector(dx: 34, dy: 0))
                knob.press(forDuration: 0.05, thenDragTo: knob.withOffset(CGVector(dx: slide.frame.width - 60, dy: 0)))
            }
            XCTAssertTrue(wait(20) { self.spoken(state) == "Filming" }, spoken(state))
            // Long enough that its writing is not over before the hold is.
            Thread.sleep(forTimeInterval: 12)
            element(what == "story" ? "story.record" : "call.hangup").tap()
            let hold = element("\(what).discard")
            XCTAssertTrue(hold.waitForExistence(timeout: 20))
            hold.tap()
            XCTAssertEqual(spoken(state), "Writing", "a touch lets nothing go")
            attach("\(what)-writing")
            hold.press(forDuration: 1.6)
            XCTAssertTrue(wait(5) { !state.exists })
            XCTAssertTrue(element("journal.compose").waitForExistence(timeout: 5))
            XCTAssertFalse(element("composer.save").exists)
            XCTAssertFalse(row(containing: "file").exists)
        }
        #else
        throw XCTSkip("a device films with its own camera: nothing stands in for it there")
        #endif
    }

    /// A node that calls as the app opens (`--call ring`), with a movie for
    /// the cameras and no sound: answered, it films by itself; hung up, its
    /// entry is written with nothing more asked.
    func testANodesCallIsAnsweredAndWritesItsEntry() throws {
        #if targetEnvironment(simulator)
        let movie = try StandInMovie.make()
        defer { try? FileManager.default.removeItem(at: movie) }
        func launch() {
            app.terminate()
            app.launchArguments = [
                "--t", "1791460800", "--zone", "UTC", "--mode", "pure", "--screen", "now", "--journal", "empty",
                "--story-film", movie.path, "--call", "ring",
            ]
            app.launch()
        }
        launch()
        let state = element("call.state")
        XCTAssertTrue(state.waitForExistence(timeout: 15))
        XCTAssertEqual(spoken(state), "Ringing")
        XCTAssertEqual(spoken(element("call.node")), "35η David, Begins, δ#2 ε#7 35η 0ι")
        let emoji = spoken(element("call.emoji"))
        XCTAssertEqual(emoji.count, 1)
        XCTAssertFalse(app.statusBars.firstMatch.exists)
        attach("call-ringing")
        // A touch does not answer, and neither does half the way.
        let slide = element("call.answer")
        let knob = slide.coordinate(withNormalizedOffset: CGVector(dx: 0, dy: 0.5)).withOffset(CGVector(dx: 34, dy: 0))
        knob.tap()
        knob.press(forDuration: 0.05, thenDragTo: knob.withOffset(CGVector(dx: slide.frame.width * 0.35, dy: 0)))
        XCTAssertEqual(spoken(state), "Ringing")
        knob.press(forDuration: 0.05, thenDragTo: knob.withOffset(CGVector(dx: slide.frame.width - 60, dy: 0)))
        // It films from the pick-up on.
        XCTAssertTrue(wait(20) { self.spoken(state) == "Filming" }, spoken(state))
        for choice in ["front", "both"] {
            element("call.\(choice)").tap()
            XCTAssertTrue(wait { self.element("call.\(choice)").isSelected }, choice)
        }
        // A press on the picture keeps a photo beside the film.
        element("call.picture").tap()
        XCTAssertTrue(wait(10) { self.element("call.photos").label.lowercased() == "1 photo kept" }, element("call.photos").label)
        attach("call-filming")
        element("call.hangup").tap()

        // The journal shows the entry at its node: no composer, no question.
        let compose = element("journal.compose")
        XCTAssertTrue(compose.waitForExistence(timeout: 900), state.exists ? spoken(state) : "no call")
        XCTAssertTrue(wait(20) { !state.exists })
        XCTAssertFalse(element("composer.save").exists)
        let row = row(containing: "Answered")
        XCTAssertTrue(row.waitForExistence(timeout: 10))
        XCTAssertTrue(row.label.contains(emoji), row.label)
        XCTAssertTrue(row.label.contains("2 files"), row.label)
        row.tap()
        XCTAssertTrue(element("entry.story").waitForExistence(timeout: 5))
        attach("call-entry")

        // Declined, it keeps a photo from each camera.
        launch()
        XCTAssertTrue(element("call.decline").waitForExistence(timeout: 15))
        element("call.decline").tap()
        let declined = self.row(containing: "Declined")
        XCTAssertTrue(declined.waitForExistence(timeout: 30))
        XCTAssertTrue(declined.label.contains("2 files"), declined.label)
        attach("call-declined")
        #else
        throw XCTSkip("a device films with its own camera: nothing stands in for it there")
        #endif
    }

    /// Standby (`--call count`): the Blinks to the film are counted, it films
    /// by itself with the front camera, the screen saver comes, and the entry
    /// bears the device's name. Nothing is pressed on the way.
    func testStandbyFilmsByItselfAndGoesBackToTheScreenSaver() throws {
        #if targetEnvironment(simulator)
        let movie = try StandInMovie.make()
        defer { try? FileManager.default.removeItem(at: movie) }
        func launch(_ arguments: [String]) {
            app.terminate()
            app.launchArguments = ["--t", "1791460800", "--zone", "UTC", "--mode", "pure", "--journal", "empty", "--story-film", movie.path] + arguments
            app.launch()
        }
        // The page: the saver is started by hand, and any touch ends it.
        launch(["--screen", "standby", "--standby", "on"])
        XCTAssertTrue(element("standby.saver").waitForExistence(timeout: 15))
        XCTAssertEqual(spoken(element("standby.next")), "35η David, Ascent")
        XCTAssertFalse(element("standby.event.peak").isSelected)
        element("standby.event.peak").tap()
        XCTAssertTrue(wait { self.element("standby.event.peak").isSelected })
        attach("standby-page")
        element("standby.saver").tap()
        let saver = element("saver")
        XCTAssertTrue(saver.waitForExistence(timeout: 5))
        XCTAssertFalse(app.statusBars.firstMatch.exists)
        Thread.sleep(forTimeInterval: 4)
        attach("standby-saver")
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.45)).tap()
        XCTAssertTrue(wait(5) { !saver.exists })
        XCTAssertTrue(element("standby.event.peak").isSelected, "the touch did nothing else")

        // Counted down, one is let pass.
        launch(["--screen", "now", "--call", "count"])
        let state = element("call.state")
        XCTAssertTrue(state.waitForExistence(timeout: 15))
        XCTAssertEqual(spoken(state), "Counting")
        XCTAssertEqual(spoken(element("call.node")), "35η David, Ascent")
        let first = Int(spoken(element("call.count"))) ?? 0
        XCTAssertTrue((1 ... 65).contains(first), "\(first)")
        XCTAssertTrue(wait(5) { (Int(self.spoken(self.element("call.count"))) ?? 0) < first })
        attach("standby-counting")
        element("call.pass").tap()
        XCTAssertTrue(wait(10) { !state.exists })
        XCTAssertFalse(saver.exists)

        // Left alone, it films, and the saver stands there afterwards.
        launch(["--screen", "now", "--call", "count"])
        XCTAssertTrue(wait(60) { self.spoken(state) == "Filming" }, spoken(state))
        XCTAssertFalse(element("call.both").exists, "the front camera alone")
        Thread.sleep(forTimeInterval: 3)
        attach("standby-filming")
        // A flavon to the event and one after it, and then the story is written.
        XCTAssertTrue(saver.waitForExistence(timeout: 900), state.exists ? spoken(state) : "no call")
        XCTAssertTrue(wait(10) { !state.exists })
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
        XCTAssertTrue(wait(5) { !saver.exists })
        element("sigil.journal").tap()
        let row = row(containing: "pocket")
        XCTAssertTrue(row.waitForExistence(timeout: 10))
        XCTAssertTrue(row.label.contains("1 file") || row.label.contains("2 files"), row.label)
        row.tap()
        XCTAssertTrue(element("entry.story").waitForExistence(timeout: 5))
        attach("standby-entry")
        #else
        throw XCTSkip("a device films with its own camera: nothing stands in for it there")
        #endif
    }

    /// A swipe from the left edge, as anywhere on the system.
    private func swipeBack() {
        let from = app.coordinate(withNormalizedOffset: CGVector(dx: 0, dy: 0.45)).withOffset(CGVector(dx: 8, dy: 0))
        from.press(forDuration: 0.05, thenDragTo: from.withOffset(CGVector(dx: 300, dy: 6)))
    }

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

#if targetEnvironment(simulator)
import AVFoundation

/// A short silent movie, upright, as a camera would leave it: it stands in
/// for the camera in a simulator (`--story-film`). The simulator's app
/// reads it where the test wrote it.
private enum StandInMovie {
    static func make(width: Int = 360, height: Int = 640, frames: Int = 45) throws -> URL {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("stand-in-\(UUID().uuidString).mov")
        let writer = try AVAssetWriter(outputURL: url, fileType: .mov)
        let picture = AVAssetWriterInput(mediaType: .video, outputSettings: [
            AVVideoCodecKey: AVVideoCodecType.h264, AVVideoWidthKey: width, AVVideoHeightKey: height,
        ])
        let adaptor = AVAssetWriterInputPixelBufferAdaptor(assetWriterInput: picture, sourcePixelBufferAttributes: [
            kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA, kCVPixelBufferWidthKey as String: width,
            kCVPixelBufferHeightKey as String: height,
        ])
        writer.add(picture)
        guard writer.startWriting() else { throw writer.error ?? CocoaError(.fileWriteUnknown) }
        writer.startSession(atSourceTime: .zero)
        for frame in 0 ..< frames {
            let deadline = Date().addingTimeInterval(10)
            while !picture.isReadyForMoreMediaData, Date() < deadline { Thread.sleep(forTimeInterval: 0.005) }
            var made: CVPixelBuffer?
            guard let pool = adaptor.pixelBufferPool, CVPixelBufferPoolCreatePixelBuffer(nil, pool, &made) == kCVReturnSuccess, let buffer = made
            else { throw CocoaError(.fileWriteUnknown) }
            CVPixelBufferLockBaseAddress(buffer, [])
            if let base = CVPixelBufferGetBaseAddress(buffer)?.assumingMemoryBound(to: UInt8.self) {
                // A ground that brightens from frame to frame.
                let row = CVPixelBufferGetBytesPerRow(buffer), shade = UInt8(60 + frame * 3)
                for y in 0 ..< height {
                    for x in 0 ..< width {
                        let at = y * row + x * 4
                        (base[at], base[at + 1], base[at + 2], base[at + 3]) = (shade, 110, 70, 255)
                    }
                }
            }
            CVPixelBufferUnlockBaseAddress(buffer, [])
            guard adaptor.append(buffer, withPresentationTime: CMTime(value: CMTimeValue(frame), timescale: 30)) else {
                throw writer.error ?? CocoaError(.fileWriteUnknown)
            }
        }
        picture.markAsFinished()
        let done = DispatchSemaphore(value: 0)
        writer.finishWriting { done.signal() }
        done.wait()
        guard writer.status == .completed else { throw writer.error ?? CocoaError(.fileWriteUnknown) }
        return url
    }
}
#endif
