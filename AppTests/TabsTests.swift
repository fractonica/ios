import XCTest
import CoreGraphics
import SwiftUI
import FractonicaKit
@testable import Fractonica

/// The tabs (docs/design/tabs-alarms-stories.md, stage A): NOW, JOURNAL,
/// CLOCK and the small SETTINGS; which tab a screen lights; what a press on
/// a tab opens; CLOCK's pentagon and the small pentagon in the head of each
/// of its five; where they all sit.
@MainActor
final class TabsTests: XCTestCase {
    /// SPEC vector A: `… δ#2 ε#7 34η 29ι 8λ`, the Helion Jesse.
    private let a = "1791460800"

    // MARK: Which tab

    func testFourTabsAndWhatEachHolds() {
        XCTAssertEqual(Screen.tabs(boards: false), [.now, .journal, .clock, .settings])
        XCTAssertEqual(Screen.tabs(boards: true), [.now, .journal, .clock, .boards, .settings])
        XCTAssertEqual(Screen.pentagon, [.ladder, .lens, .wave, .sequence, .nuclide])
        XCTAssertEqual(Screen.clock.word, "CLOCK")
        XCTAssertEqual(Screen.settings.word, "SETTINGS")
        let tabs: [Screen: Screen] = [
            .now: .now, .journal: .journal, .clock: .clock, .ladder: .clock, .lens: .clock, .wave: .clock,
            .sequence: .clock, .nuclide: .clock, .settings: .settings, .hub: .settings, .alarms: .settings, .standby: .settings, .device: .settings,
            .boards: .boards, .board: .boards, .instrument: .boards,
        ]
        XCTAssertEqual(tabs.count, Screen.allCases.count)
        for screen in Screen.allCases {
            XCTAssertEqual(screen.tab, tabs[screen], "\(screen)")
            XCTAssertTrue(Screen.tabs(boards: true).contains(screen.tab))
            XCTAssertEqual(screen.isOfPentagon, Screen.pentagon.contains(screen))
            // Exactly one sigil is lit, in the row and in the rail alike.
            for layout in LayoutClass.allCases {
                let places = ChromePlaces(layout: layout, hasBoards: screen.tab == .boards)
                XCTAssertEqual(places.sigils, Screen.tabs(boards: screen.tab == .boards))
                XCTAssertEqual(places.sigils.filter { places.isLit($0, on: screen) }, [screen.tab], "\(layout) \(screen)")
                XCTAssertEqual(places.sigil(of: screen), places.sigil(of: screen.tab))
            }
        }
    }

    func testEveryScreenButWhatSettingsAndBoardsHoldHasAKeyOfItsOwn() {
        let keys = Screen.allCases.compactMap(\.key)
        XCTAssertEqual(keys.count, Screen.allCases.count - 6)
        XCTAssertEqual(Set(keys).count, keys.count)
        XCTAssertNil(Screen.hub.key)
        XCTAssertNil(Screen.alarms.key)
        XCTAssertNil(Screen.standby.key)
        XCTAssertNil(Screen.device.key)
        XCTAssertEqual([Screen.now, .journal, .clock].compactMap(\.key), ["1", "2", "3"])
        XCTAssertEqual(Screen.pentagon.compactMap(\.key), ["4", "5", "6", "7", "8"])
        XCTAssertEqual(Screen.settings.key, ",")
        // Not the keys the instrument has taken: ⌘E the mode, ⌘0 back to now.
        XCTAssertFalse(keys.contains("e") || keys.contains("0"))
        XCTAssertTrue(Screen.wave.hint.hasSuffix("(⌘6)"))
        XCTAssertFalse(Screen.hub.hint.contains("⌘"))
    }

    func testLaunchArgumentsNameEveryScreen() {
        for screen in Screen.allCases {
            XCTAssertEqual(LaunchArguments(["--screen", screen.rawValue]).screen, screen)
        }
    }

    // MARK: What a press opens

    func testClockOpensItsPageThenTheOneLastShown() {
        let model = AppModel(arguments: LaunchArguments(["--t", a]))
        XCTAssertEqual(model.screen, .now)
        XCTAssertNil(model.lastOfPentagon)
        // The first time: the pentagon.
        model.open(tab: .clock)
        XCTAssertEqual(model.screen, .clock)
        // One of the five is opened from it, and remembered.
        model.screen = .wave
        XCTAssertEqual(model.lastOfPentagon, .wave)
        // CLOCK pressed while one of its five is shown: the pentagon.
        model.open(tab: .clock)
        XCTAssertEqual(model.screen, .clock)
        XCTAssertEqual(model.lastOfPentagon, .wave)
        // Pressed again on its own page: it stays.
        model.open(tab: .clock)
        XCTAssertEqual(model.screen, .clock)
        // From another tab CLOCK opens the one last shown.
        model.open(tab: .journal)
        XCTAssertEqual(model.screen, .journal)
        model.open(tab: .clock)
        XCTAssertEqual(model.screen, .wave)
        model.open(tab: .now)
        XCTAssertEqual(model.screen, .now)
        model.open(tab: .settings)
        XCTAssertEqual(model.screen, .settings)
        model.screen = .hub
        model.open(tab: .settings)
        XCTAssertEqual(model.screen, .settings)
        model.open(tab: .clock)
        XCTAssertEqual(model.screen, .wave)
    }

    func testALaunchPinnedOnOneOfTheFiveIsRemembered() {
        let model = AppModel(arguments: LaunchArguments(["--t", a, "--screen", "sequence"]))
        XCTAssertEqual(model.lastOfPentagon, .sequence)
        model.open(tab: .now)
        model.open(tab: .clock)
        XCTAssertEqual(model.screen, .sequence)
        // The lens opened from the pentagon closes back to it.
        model.screen = .clock
        model.screen = .lens
        model.closeLens()
        XCTAssertEqual(model.screen, .clock)
    }

    /// The swipe from the left edge and Escape go one step back; the
    /// tabs have nothing behind them.
    func testBackLeadsOneStepUp() {
        let model = AppModel(arguments: LaunchArguments(["--t", a, "--screen", "now"]))
        for screen in Screen.tabs(boards: true) {
            model.screen = screen
            XCTAssertNil(model.screenBehind, screen.word)
            model.goBack()
            XCTAssertEqual(model.screen, screen)
        }
        for (screen, behind) in [(Screen.hub, Screen.settings), (.alarms, .settings), (.ladder, .clock), (.wave, .clock), (.sequence, .clock), (.nuclide, .clock), (.board, .boards), (.instrument, .board)] {
            model.screen = .now
            model.screen = screen
            XCTAssertEqual(model.screenBehind, behind, screen.word)
            model.goBack()
            XCTAssertEqual(model.screen, behind, screen.word)
        }
        // The lens leaves to where it was opened from.
        for origin in [Screen.now, .ladder, .clock] {
            model.screen = origin
            model.openLens(on: .helion)
            XCTAssertEqual(model.screenBehind, origin)
            model.goBack()
            XCTAssertEqual(model.screen, origin)
        }
    }

    func testASwipeGoesBackPastAThirdOrWhenThrown() {
        let width: CGFloat = 393
        XCTAssertFalse(BackSwipe.leaves(travel: 60, thrown: 70, width: width), "let go early")
        XCTAssertTrue(BackSwipe.leaves(travel: 140, thrown: 150, width: width), "past a third")
        XCTAssertTrue(BackSwipe.leaves(travel: 50, thrown: 260, width: width), "thrown")
        XCTAssertFalse(BackSwipe.leaves(travel: 200, thrown: 20, width: width), "brought back")
        XCTAssertFalse(BackSwipe.leaves(travel: -20, thrown: 400, width: width))
        // The screen behind slides in as the one in front slides out.
        XCTAssertEqual(BackSwipe(travel: width).behind(width: width), 0)
        XCTAssertLessThan(BackSwipe(travel: 0).behind(width: width), 0)
        // The strip lies in the margin that every screen keeps clear.
        XCTAssertLessThan(BackSwipe.edge, 20)
    }

    func testTheTwoPagesStepNothing() {
        for screen in [Screen.clock, .settings] {
            let model = AppModel(arguments: LaunchArguments(["--t", a, "--screen", screen.rawValue]))
            let focus = model.focus, rung = model.lensLevel
            model.step(by: 1)
            model.step(by: -1)
            XCTAssertEqual(model.focus, focus)
            XCTAssertEqual(model.lensLevel, rung)
            XCTAssertNil(model.cursor)
        }
    }

    // MARK: The row and the rail

    func testTheRowHoldsThreeAndASmallFourthApart() {
        let phone = ChromePlaces(layout: .phone)
        let frames = phone.sigils.map { phone.hitFrame(of: $0) }
        XCTAssertEqual(frames.count, 4)
        // Inside the design, clear of each other, 44 view points and more
        // each way on an iPhone SE (drawn at 0.88).
        XCTAssertGreaterThanOrEqual(frames.first?.minX ?? -1, 0)
        XCTAssertLessThanOrEqual(frames.last?.maxX ?? 999, 393)
        for (left, right) in zip(frames, frames.dropFirst()) { XCTAssertLessThanOrEqual(left.maxX, right.minX) }
        XCTAssertTrue(frames.allSatisfy { min($0.width, $0.height) * 0.88 >= 44 }, "\(frames)")
        // JOURNAL stands on the design's axis, the three evenly about it.
        XCTAssertEqual(phone.sigil(of: .journal).x, 196.5)
        XCTAssertEqual(phone.sigil(of: .journal).x - phone.sigil(of: .now).x, phone.sigil(of: .clock).x - phone.sigil(of: .journal).x)
        // The small one stands apart: the hairline is between it and CLOCK,
        // clear of what either answers to, and its name stays on the screen
        // (`SETTINGS` is under 50 points wide).
        let rule = phone.tabRule.0.x
        XCTAssertGreaterThanOrEqual(rule, frames[2].maxX)
        XCTAssertLessThanOrEqual(rule, frames[3].minX)
        XCTAssertLessThanOrEqual(phone.sigil(of: .settings).x + 25, 393)
        XCTAssertLessThan(frames[3].width, frames[2].width)
    }

    func testTheRailHoldsThreeAndTheFourthAtItsFoot() {
        let desktop = ChromePlaces(layout: .desktop)
        let frames = desktop.sigils.map { desktop.hitFrame(of: $0) }
        XCTAssertGreaterThan(frames.first?.minY ?? 0, desktop.modeHitFrame(on: .now).maxY)
        XCTAssertLessThanOrEqual(frames.last?.maxY ?? 999, 800)
        for (upper, lower) in zip(frames, frames.dropFirst()) { XCTAssertLessThanOrEqual(upper.maxY, lower.minY) }
        // Inside the rail (its rule is at 88), and JOURNAL at its middle.
        XCTAssertTrue(frames.allSatisfy { $0.minX >= 0 && $0.maxX <= 88 })
        XCTAssertEqual(desktop.sigil(of: .journal).y, 400)
        let rule = desktop.tabRule.0.y
        XCTAssertGreaterThanOrEqual(rule, frames[2].maxY)
        XCTAssertLessThanOrEqual(rule, frames[3].minY)
        // 44 view points and more on an upright iPad mini (drawn at 0.58).
        XCTAssertTrue(frames.allSatisfy { $0.width * 0.58 >= 44 }, "\(frames)")
    }

    /// With BOARDS the row holds four and the small one, and the rail five.
    func testBoardsStandsAfterClockAndNothingTouches() {
        let phone = ChromePlaces(layout: .phone, hasBoards: true)
        let row = phone.sigils.map { phone.hitFrame(of: $0) }
        XCTAssertEqual(row.count, 5)
        XCTAssertGreaterThanOrEqual(row.first?.minX ?? -1, 0)
        XCTAssertLessThanOrEqual(row.last?.maxX ?? 999, 393)
        for (left, right) in zip(row, row.dropFirst()) { XCTAssertLessThanOrEqual(left.maxX, right.minX) }
        XCTAssertTrue(row.allSatisfy { min($0.width, $0.height) * 0.88 >= 44 }, "\(row)")
        XCTAssertGreaterThanOrEqual(phone.tabRule.0.x, row[3].maxX)
        XCTAssertLessThanOrEqual(phone.tabRule.0.x, row[4].minX)
        // The small one stays where it is without BOARDS.
        XCTAssertEqual(phone.sigil(of: .settings), ChromePlaces(layout: .phone).sigil(of: .settings))

        let desktop = ChromePlaces(layout: .desktop, hasBoards: true)
        let rail = desktop.sigils.map { desktop.hitFrame(of: $0) }
        XCTAssertGreaterThan(rail.first?.minY ?? 0, desktop.modeHitFrame(on: .now).maxY)
        for (upper, lower) in zip(rail, rail.dropFirst()) { XCTAssertLessThanOrEqual(upper.maxY, lower.minY) }
        XCTAssertGreaterThanOrEqual(desktop.tabRule.0.y, rail[3].maxY)
        // The four stand about the rail's middle.
        XCTAssertEqual((desktop.sigil(of: .now).y + desktop.sigil(of: .boards).y) / 2, 400)
        XCTAssertEqual(desktop.sigil(of: .settings), ChromePlaces(layout: .desktop).sigil(of: .settings))
    }

    // MARK: The pentagon

    func testThePentagonStandsWithTheLadderAtTheTopThenClockwise() {
        for layout in LayoutClass.allCases {
            let places = ClockPlaces(layout: layout)
            let corners = Screen.pentagon.map { places.corner(of: $0) }
            // A regular pentagon: every corner as far from the centre, every side as long.
            for corner in corners {
                XCTAssertEqual(hypot(corner.x - places.center.x, corner.y - places.center.y), places.radius, accuracy: 0.001)
            }
            let sides = (0 ..< 5).map { index -> CGFloat in
                let from = corners[index], to = corners[(index + 1) % 5]
                return hypot(to.x - from.x, to.y - from.y)
            }
            for side in sides { XCTAssertEqual(side, sides[0], accuracy: 0.001) }
            // LADDER at the top, on the axis; then clockwise as the screen is seen:
            // LENS upper right, WAVE lower right, SEQUENCE lower left, NUCLIDE upper left.
            XCTAssertEqual(corners[0].x, places.center.x, accuracy: 0.001)
            XCTAssertEqual(corners[0].y, places.center.y - places.radius, accuracy: 0.001)
            XCTAssertGreaterThan(corners[1].x, places.center.x)
            XCTAssertLessThan(corners[1].y, places.center.y)
            XCTAssertGreaterThan(corners[2].x, places.center.x)
            XCTAssertGreaterThan(corners[2].y, places.center.y)
            XCTAssertLessThan(corners[3].x, places.center.x)
            XCTAssertGreaterThan(corners[3].y, places.center.y)
            XCTAssertLessThan(corners[4].x, places.center.x)
            XCTAssertLessThan(corners[4].y, places.center.y)
            // The figure is the mirror of itself about the axis.
            XCTAssertEqual(corners[1].x - places.center.x, places.center.x - corners[4].x, accuracy: 0.001)
            XCTAssertEqual(corners[2].x - places.center.x, places.center.x - corners[3].x, accuracy: 0.001)
        }
    }

    func testWhatIsPressedOnThePentagonIsLargeAndClear() {
        for layout in LayoutClass.allCases {
            let places = ClockPlaces(layout: layout), chrome = ChromePlaces(layout: layout)
            let frames = Screen.pentagon.map { places.hitFrame(of: $0) }
            let smallest: CGFloat = layout == .phone ? 0.88 : 0.58
            let design = CGRect(origin: .zero, size: layout.designSize)
            for (screen, frame) in zip(Screen.pentagon, frames) {
                XCTAssertTrue(design.contains(frame), "\(layout) \(screen)")
                XCTAssertGreaterThanOrEqual(min(frame.width, frame.height) * smallest, 44, "\(layout) \(screen)")
                // The ring and the word are inside what answers.
                let corner = places.corner(of: screen), word = places.word(of: screen)
                XCTAssertTrue(frame.contains(CGRect(x: corner.x - places.ring, y: corner.y - places.ring, width: 2 * places.ring, height: 2 * places.ring)))
                XCTAssertTrue(frame.contains(word))
                // Clear of the mode control and of the tabs.
                XCTAssertFalse(frame.intersects(chrome.modeHitFrame(on: .clock)), "\(layout) \(screen)")
                for tab in Screen.tabs(boards: false) { XCTAssertFalse(frame.intersects(chrome.hitFrame(of: tab)), "\(layout) \(screen) \(tab)") }
            }
            for (index, frame) in frames.enumerated() {
                for other in frames.dropFirst(index + 1) { XCTAssertFalse(frame.intersects(other), "\(layout)") }
            }
            // The reading at the centre is clear of every corner's ring.
            let centre = CGRect(x: places.center.x - places.radius * 0.4, y: places.center.y - places.radius * 0.4,
                                width: places.radius * 0.8, height: places.radius * 0.8)
            for frame in frames { XCTAssertFalse(frame.intersects(centre), "\(layout)") }
        }
    }

    func testThePageReadsTheMomentInTheCoresWords() throws {
        let clock = Catalogue.saros141
        let instant = try XCTUnwrap(Instant(unixSeconds: 1_791_460_800))
        let reading = ClockReading.read(clock, at: instant)
        XCTAssertEqual(reading.date, "δ#2 ε#7")
        XCTAssertEqual(reading.helion, "34η")
        XCTAssertEqual(reading.name, "Jesse")
        XCTAssertEqual(reading.spoken, "δ#2 ε#7, 34η, Jesse")
        // Outside the catalogue it says nothing, and nothing is made up.
        let far = try XCTUnwrap(Instant(unixSeconds: -20_000_000_000))
        XCTAssertEqual(ClockReading.read(clock, at: far), ClockReading())
        XCTAssertEqual(ClockReading().spoken, "")
    }

    // MARK: The small pentagon in a head

    func testTheMarkStandsBeforeTheTitleOfEachOfTheFive() {
        // Every one of the five writes its title where the chrome expects it.
        for (layout, ladder, lens, wave, nuclide) in [
            (LayoutClass.phone, LadderGeometry.phone, LensLayout.phone, WaveLayout.phone, NuclideGeometry.phone),
            (.desktop, LadderGeometry.desktop, LensLayout.desktop, WaveLayout.desktop, NuclideGeometry.desktop),
        ] {
            let chrome = ChromePlaces(layout: layout)
            XCTAssertEqual(CGPoint(x: ladder.titleX, y: ladder.titleY), chrome.title, "\(layout) ladder")
            XCTAssertEqual(CGPoint(x: lens.titleX, y: lens.titleY), chrome.title, "\(layout) lens")
            XCTAssertEqual(wave.title, chrome.title, "\(layout) wave")
            XCTAssertEqual(CGPoint(x: nuclide.titleX, y: nuclide.titleY), chrome.title, "\(layout) nuclide")
            XCTAssertEqual(ClockPlaces(layout: layout).title, chrome.title)

            // The mark fits between the column's edge and the shifted title.
            XCTAssertGreaterThanOrEqual(chrome.clockMark.x - ClockMark.radius, chrome.title.x)
            XCTAssertLessThanOrEqual(chrome.clockMark.x + ClockMark.radius + 4, chrome.title.x + ClockMark.titleShift)
            // What answers holds it, is large enough, and is clear of the
            // mode control, the tabs and the wave's GO TO line.
            let frame = chrome.clockMarkFrame, smallest: CGFloat = layout == .phone ? 0.88 : 0.58
            XCTAssertTrue(frame.contains(chrome.clockMark))
            XCTAssertTrue(CGRect(origin: .zero, size: layout.designSize).contains(frame))
            XCTAssertGreaterThanOrEqual(min(frame.width, frame.height) * smallest, 44, "\(layout)")
            for screen in Screen.pentagon { XCTAssertFalse(frame.intersects(chrome.modeHitFrame(on: screen)), "\(layout) \(screen)") }
            for tab in Screen.tabs(boards: false) { XCTAssertFalse(frame.intersects(chrome.hitFrame(of: tab)), "\(layout) \(tab)") }
            XCTAssertFalse(frame.intersects(wave.goToFrame), "\(layout)")
            XCTAssertFalse(frame.intersects(lens.swipeFrame), "\(layout)")
            if layout == .desktop { XCTAssertGreaterThanOrEqual(frame.minX, 88) }
        }
        // Each of the five has a corner of its own on the mark, none other has one.
        let corners = Screen.pentagon.compactMap { ClockMark.corner(of: $0, center: .zero, radius: 1) }
        XCTAssertEqual(corners.count, 5)
        for (index, corner) in corners.enumerated() {
            XCTAssertEqual(corner.x, ClockMark.corner(index, center: .zero, radius: 1).x, accuracy: 1e-9)
            for other in corners.dropFirst(index + 1) { XCTAssertGreaterThan(hypot(corner.x - other.x, corner.y - other.y), 1) }
        }
        for screen in [Screen.now, .journal, .hub, .clock, .settings, .alarms] {
            XCTAssertNil(ClockMark.corner(of: screen, center: .zero, radius: 1))
        }
    }
}
