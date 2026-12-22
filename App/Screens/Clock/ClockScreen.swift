import SwiftUI
import FractonicaKit

/// CLOCK: the page of the tab, a pentagon with the five screens of the clock
/// at its corners, LADDER at the top and then clockwise LENS, WAVE, SEQUENCE
/// and NUCLIDE (the owner, 2026-12-21; docs/design/tabs-alarms-stories.md).
///
/// A press on a corner opens that screen. At the centre stands the moment
/// shown, as the core writes it, so the page is a reading and not only a
/// menu. Each of the five has the small pentagon before its title that leads
/// back here (`NavigationChrome`), and CLOCK's sigil does the same.
struct ClockScreen: View {
    @Environment(AppModel.self) private var model
    @Environment(\.designSpace) private var space

    var body: some View {
        let places = ClockPlaces(layout: space.layout)
        let reading = ClockReading.read(model.clock, at: model.instant)
        ZStack {
            PlateView(center: places.center, firstRadius: places.radius * 0.42)
            DesignCanvas { ink in
                ClockScreen.draw(places, reading, in: &ink)
            }
            Color.clear
                .accessibilityElement()
                .accessibilityLabel("Moment")
                .accessibilityValue(reading.spoken)
                .accessibilityIdentifier("clock.moment")
                .designFrame(center: places.center, radius: places.radius * 0.4)
            ForEach(Screen.pentagon, id: \.self) { screen in
                Button { model.screen = screen } label: { Color.clear.contentShape(Rectangle()) }
                    .buttonStyle(.plain)
                    .accessibilityLabel(screen.word.capitalized)
                    .accessibilityIdentifier("clock.\(screen.rawValue)")
                    // The Mac's hover hint (before `.designFrame`, like accessibility).
                    .help(screen.hint)
                    .designFrame(places.hitFrame(of: screen))
            }
        }
    }

    private static func draw(_ places: ClockPlaces, _ reading: ClockReading, in ink: inout Ink) {
        let palette = ink.palette, theme = ink.theme
        ink.text(Screen.clock.word, at: places.title, theme.engraved(8.5, palette.ash))
        ink.text("Five views of the moment shown", at: CGPoint(x: places.title.x, y: places.title.y + 14),
                 theme.engraved(6.5, palette.etch3))

        ink.stroke(ClockMark.outline(center: places.center, radius: places.radius), palette.etch2, width: 1)
        for screen in Screen.pentagon {
            let corner = places.corner(of: screen)
            // The ring cuts the pentagon's line, so each sigil stands on clear ground.
            ink.circle(corner, radius: places.ring, fill: palette.void, stroke: palette.etch2, width: 1)
            ink.layer(opacity: 1, scale: places.sigilScale, about: corner) { ink in
                SigilRenderer.draw(screen, center: corner, color: palette.lumen, in: &ink)
            }
            ink.text(screen.word, at: places.word(of: screen), theme.engraved(7.5, palette.ash), anchor: .middle)
        }

        // The moment shown: the date, the Helion, its name. All the core's.
        let center = places.center
        ink.text(reading.date, at: CGPoint(x: center.x, y: center.y - places.radius * 0.2),
                 theme.value(places.valueSize * 0.5, digits: palette.ash, letters: palette.etch3), anchor: .middle)
        ink.text(reading.helion, at: CGPoint(x: center.x, y: center.y + places.valueSize * 0.34),
                 theme.value(places.valueSize), anchor: .middle)
        ink.text(reading.name, at: CGPoint(x: center.x, y: center.y + places.radius * 0.3),
                 theme.engraved(8.5, palette.ash), anchor: .middle)
    }
}

/// What CLOCK's page says at its centre: the moment shown, in the core's
/// words (`Catalogue.date(at:)`). Empty outside the catalogue.
struct ClockReading: Equatable {
    /// `δ#2 ε#7`.
    var date = ""
    /// `34η`.
    var helion = ""
    /// `Jesse`.
    var name = ""

    /// What assistive technology says.
    var spoken: String { [date, helion, name].filter { !$0.isEmpty }.joined(separator: ", ") }

    static func read(_ clock: Catalogue, at instant: Instant) -> ClockReading {
        guard let date = try? clock.date(at: instant) else { return ClockReading() }
        return ClockReading(
            date: date.text(.shortLetters, finest: .nuclide), helion: date.term(.helion), name: date.helionName ?? ""
        )
    }
}

/// Where CLOCK's pieces sit in each arrangement (design coordinates).
struct ClockPlaces {
    let layout: LayoutClass

    private var phone: Bool { layout == .phone }
    /// The page's name, where every screen of the clock writes its own.
    var title: CGPoint { ChromePlaces(layout: layout).title }
    /// The pentagon's centre and the radius its corners stand at.
    var center: CGPoint { phone ? CGPoint(x: 196.5, y: 418) : CGPoint(x: 684, y: 410) }
    var radius: CGFloat { phone ? 128 : 236 }
    /// The ring round a corner's sigil, and how much larger than in the row the sigil is drawn.
    var ring: CGFloat { phone ? 27 : 38 }
    var sigilScale: CGFloat { phone ? 1.7 : 2.3 }
    /// The size of the Helion's number at the centre.
    var valueSize: CGFloat { phone ? 34 : 56 }

    func corner(of screen: Screen) -> CGPoint {
        ClockMark.corner(of: screen, center: center, radius: radius) ?? center
    }

    /// The baseline of a corner's word, under its ring.
    func word(of screen: Screen) -> CGPoint {
        let corner = corner(of: screen)
        return CGPoint(x: corner.x, y: corner.y + ring + (phone ? 15 : 18))
    }

    /// What answers a press: the ring and its word.
    func hitFrame(of screen: Screen) -> CGRect {
        let corner = corner(of: screen), half = ring + (phone ? 11 : 14)
        return CGRect(x: corner.x - half, y: corner.y - ring - 6, width: 2 * half, height: 2 * ring + (phone ? 30 : 36))
    }
}
