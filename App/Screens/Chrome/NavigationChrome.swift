import SwiftUI

/// The navigation every screen shares (DESIGN.md §8): the sigils of the tabs
/// (NOW, JOURNAL, CLOCK, BOARDS while a hub lets the app see them, and the
/// small SETTINGS: the bottom row on the phone, the left rail on the desktop), the mode toggle (top right on the phone,
/// top of the rail on the desktop), and on each of CLOCK's five the small
/// pentagon before the title that leads back to CLOCK's page. Drawn with
/// the instrument's own line: no bar, no background, no badge.
struct NavigationChrome: View {
    @Environment(AppModel.self) private var model
    @Environment(\.designSpace) private var space
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    /// How far a swipe back has moved the screen in front, view points: the
    /// small pentagon belongs to its title and goes with it.
    var travel: CGFloat = 0

    var body: some View {
        let places = ChromePlaces(layout: space.layout, hasBoards: model.fleet.showsTab)
        let active = model.screen
        ZStack {
            MotionCanvas(value: model.mode == .earth ? 1.0 : 0.0) { ink, earth in
                NavigationChrome.draw(places: places, active: active, earth: earth, in: &ink)
            }
            .animation(Motion.mode.animation(reduceMotion: reduceMotion), value: model.mode)

            ForEach(places.sigils, id: \.self) { screen in
                Button { model.open(tab: screen) } label: { Color.clear.contentShape(Rectangle()) }
                    .buttonStyle(.plain)
                    .accessibilityLabel(screen.word.capitalized)
                    .accessibilityIdentifier("sigil.\(screen.rawValue)")
                    .accessibilityAddTraits(places.isLit(screen, on: active) ? .isSelected : [])
                    // The Mac's hover hint (before `.designFrame`, like accessibility).
                    .help(screen.hint)
                    .designFrame(places.hitFrame(of: screen))
            }
            // On one of CLOCK's five: the pentagon before the title, back to the page.
            if active.isOfPentagon {
                MotionCanvas(value: 0) { ink, _ in
                    ClockMark.draw(center: places.clockMark, lit: active, in: &ink)
                }
                .offset(x: travel)
                .allowsHitTesting(false)
                Button { model.screen = .clock } label: { Color.clear.contentShape(Rectangle()) }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Clock")
                    .accessibilityValue(active.word.capitalized)
                    .accessibilityHint("Shows the five screens of the clock")
                    .accessibilityIdentifier("clock.back")
                    .help(Screen.clock.hint)
                    .designFrame(places.clockMarkFrame)
            }
            // The toggle says the mode it is in; pure and Earth are the only words.
            Button { model.toggleMode() } label: { Color.clear.contentShape(Rectangle()) }
                .buttonStyle(.plain)
                .accessibilityLabel("Mode")
                .accessibilityIdentifier("mode")
                .accessibilityValue(model.mode.word.capitalized)
                .help("\(model.mode.word.capitalized) mode: switch to \(model.mode.toggled.word.capitalized) (⌘E)")
                .designFrame(places.modeHitFrame(on: active))
        }
    }

    private static func draw(places: ChromePlaces, active: Screen, earth: Double, in ink: inout Ink) {
        let palette = ink.palette, theme = ink.theme
        for screen in places.sigils {
            let center = places.sigil(of: screen)
            let isActive = places.isLit(screen, on: active)
            SigilRenderer.draw(screen, center: center, color: isActive ? palette.lumen : palette.etch3, in: &ink)
            ink.text(screen.word, at: CGPoint(x: center.x, y: center.y + places.nameOffset),
                     theme.engraved(6.5, isActive ? palette.ash : palette.etch3), anchor: .middle)
        }
        if let rule = places.railRule {
            ink.line(from: rule.0, to: rule.1, palette.etch1, width: 1)
        }
        let apart = places.tabRule
        ink.line(from: apart.0, to: apart.1, palette.etch1, width: 1)
        Marks.modeSign(center: places.mode, earth: earth, in: &ink)
        // PURE fades out as EARTH fades in: same place, 200 ms.
        for (mode, opacity) in [(DisplayMode.pure, 1 - earth), (DisplayMode.earth, earth)] {
            let lit = mode == .earth && places.modeLabelLitInEarth
            ink.text(mode.word, at: places.modeLabel, theme.engraved(places.modeLabelSize, lit ? palette.ash : palette.etch3),
                     anchor: places.modeLabelAnchor, opacity: opacity)
        }
    }
}

/// Where the chrome sits in each arrangement (design coordinates).
struct ChromePlaces {
    let layout: LayoutClass
    /// Whether BOARDS is among the tabs.
    var hasBoards = false

    /// The screens that have a sigil: the tabs, in the row and in the rail
    /// alike (the owner, 2026-12-21).
    var sigils: [Screen] { Screen.tabs(boards: hasBoards) }

    /// Whether a sigil is the lit one: it is the tab of the screen shown.
    /// One of CLOCK's five lights CLOCK, HUB lights SETTINGS.
    func isLit(_ screen: Screen, on active: Screen) -> Bool {
        screen == active.tab
    }

    /// Centre of the sigil of a screen's tab. The three the owner named
    /// stand together, JOURNAL on the design's axis (196.5 on the phone,
    /// the rail's middle on the desktop); the small one stands apart, at
    /// the row's right end and at the rail's foot. With BOARDS the four
    /// share the same part of the row, and stand about the rail's middle.
    func sigil(of screen: Screen) -> CGPoint {
        let tab = screen.tab
        let index = CGFloat(sigils.firstIndex(of: tab) ?? 0)
        switch layout {
        case .phone:
            return tab == .settings ? CGPoint(x: 357, y: 784) : CGPoint(x: (hasBoards ? 46 : 112.5) + index * phoneSpacing, y: 784)
        case .desktop:
            return tab == .settings ? CGPoint(x: 44, y: 718) : CGPoint(x: 44, y: (hasBoards ? 289 : 326) + index * 74)
        }
    }

    /// How far apart the phone's three, or four, are.
    var phoneSpacing: CGFloat { hasBoards ? 77 : 84 }

    /// The sigil's name sits this far under its centre.
    var nameOffset: CGFloat { layout == .desktop ? 24 : 22 }

    func hitFrame(of screen: Screen) -> CGRect {
        let center = sigil(of: screen)
        switch layout {
        case .phone:
            // The three have what their spacing leaves; the small one 60,
            // to the design's right edge: 44 view points and more on an
            // iPhone SE, drawn at 0.88.
            let width: CGFloat = screen.tab == .settings ? 60 : phoneSpacing - 4
            return CGRect(x: center.x - width / 2, y: center.y - 22, width: width, height: 56)
        case .desktop: return CGRect(x: center.x - 38, y: center.y - 22, width: 76, height: 58)
        }
    }

    /// The hairline that sets the small tab apart from the others.
    var tabRule: (CGPoint, CGPoint) {
        switch layout {
        case .phone: return (CGPoint(x: 322, y: 772), CGPoint(x: 322, y: 800))
        case .desktop: return (CGPoint(x: 30, y: 684), CGPoint(x: 58, y: 684))
        }
    }

    /// Where the title of one of CLOCK's five begins: every one of them
    /// writes it there (`titleX`, `titleY` of its own layout).
    var title: CGPoint { layout == .desktop ? CGPoint(x: 132, y: 58) : CGPoint(x: 20, y: 85) }

    /// Centre of the small pentagon before that title (the title itself
    /// stands `ClockMark.titleShift` to the right).
    var clockMark: CGPoint { CGPoint(x: title.x + 6.5, y: title.y - 3.2) }

    /// What answers a press on it: the mark and the start of the title. 52
    /// by 50 design points on the phone (44 view points and more on an
    /// iPhone SE), from the design's left edge, ending above what lies
    /// under the head (LENS's swipe area begins at 110); 80 by 76 on the
    /// desktop, drawn at 0.58 on an upright iPad mini, clear of the rail.
    var clockMarkFrame: CGRect {
        switch layout {
        case .phone: return CGRect(x: 0, y: 57, width: 52, height: 50)
        case .desktop: return CGRect(x: 96, y: 18, width: 80, height: 76)
        }
    }

    /// Centre of the mode toggle's ring.
    var mode: CGPoint {
        layout == .desktop ? CGPoint(x: 44, y: 56) : CGPoint(x: 363, y: 82)
    }

    var modeLabel: CGPoint {
        layout == .desktop ? CGPoint(x: 44, y: 80) : CGPoint(x: 348, y: 84.8)
    }

    var modeLabelAnchor: TextAnchor { layout == .desktop ? .middle : .end }
    var modeLabelSize: CGFloat { layout == .desktop ? 6.5 : 7.5 }
    /// On the phone the word EARTH is ash; in the rail both words are engraved.
    var modeLabelLitInEarth: Bool { layout == .phone }

    /// The whole control, word AND ring, answers a tap: on the phone from
    /// left of the word (which ends at 348) to the design's right edge, past
    /// the ring (radius 7.5 at 363, 82), and at least 44 view points tall
    /// on every phone, Apple's smallest comfortable target. It was a
    /// 33-point band, 296...386 × 62...95, and a tap on the ring was
    /// reported to do nothing.
    ///
    /// It reaches up into the empty safe band (from 43) and down to 110,
    /// where the instrument's touch disc on NOW (centre 196.5, 277, reach
    /// 194) begins at x 296 and LENS's swipe area begins: 44.8 view points on
    /// an iPhone SE that has given its bands back (drawn at 0.88, its top
    /// band off the screen). On WAVE it ends at 95, above the caption row
    /// and its NOW mark: there an SE has 31.6 points of it on the screen,
    /// against the screen's top edge. On the desktop the rail's frame holds
    /// both, 80 × 84 design points: 44 view points and more on an upright
    /// iPad mini, where the desktop design is drawn at 0.58 (it was 76 × 58,
    /// 37 points tall on an upright iPad).
    func modeHitFrame(on screen: Screen) -> CGRect {
        switch layout {
        case .desktop: return CGRect(x: 4, y: 20, width: 80, height: 84)
        case .phone: return CGRect(x: 296, y: 43, width: 97, height: (screen == .wave ? 95 : 110) - 43)
        }
    }

    /// The hairline that closes the left rail.
    var railRule: (CGPoint, CGPoint)? {
        layout == .desktop ? (CGPoint(x: 88, y: 40), CGPoint(x: 88, y: 760)) : nil
    }

    /// Where the NOW return mark is centred while the cursor is away.
    var returnMark: CGPoint {
        layout == .desktop ? CGPoint(x: 452, y: 46) : CGPoint(x: 196.5, y: 74)
    }
}
