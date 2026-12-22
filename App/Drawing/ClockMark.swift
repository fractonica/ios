import SwiftUI

/// The pentagon of CLOCK: its five corners, a corner at the top, and the
/// small mark that stands for it.
///
/// The five that CLOCK holds stand at the corners in the owner's order,
/// clockwise from the top (`Screen.pentagon`): LADDER, LENS, WAVE, SEQUENCE,
/// NUCLIDE. The same figure is CLOCK's sigil, the page's drawing, and the
/// mark in the head of each of the five, where the corner of the screen
/// shown is lit and a press leads back to the page.
enum ClockMark {
    /// How far the title of one of the five stands to the right of its
    /// column's edge, to leave room for the mark before it.
    static let titleShift: CGFloat = 18
    /// The mark's radius in a head.
    static let radius: CGFloat = 5.5

    /// Corner `index` (0 at the top, then clockwise) of the pentagon.
    static func corner(_ index: Int, center: CGPoint, radius: CGFloat) -> CGPoint {
        center.polar(radius, -.pi / 2 + CGFloat(index) * 2 * .pi / 5)
    }

    /// The corner a screen of the five stands at; `nil` for any other.
    static func corner(of screen: Screen, center: CGPoint, radius: CGFloat) -> CGPoint? {
        Screen.pentagon.firstIndex(of: screen).map { corner($0, center: center, radius: radius) }
    }

    /// The pentagon's outline.
    static func outline(center: CGPoint, radius: CGFloat) -> CGPath {
        let path = CGMutablePath()
        path.move(to: corner(0, center: center, radius: radius))
        for index in 1 ..< 5 { path.addLine(to: corner(index, center: center, radius: radius)) }
        path.closeSubpath()
        return path
    }

    /// The mark in a head: the outline, and the corner of `lit` as a bead.
    static func draw(center: CGPoint, lit: Screen, in ink: inout Ink) {
        let palette = ink.palette
        ink.stroke(outline(center: center, radius: radius), palette.etch3, width: ink.theme.line.sigil)
        if let bead = corner(of: lit, center: center, radius: radius) {
            ink.circle(bead, radius: 1.9, fill: palette.lumen)
        }
    }
}
