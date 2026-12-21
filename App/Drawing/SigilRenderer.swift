import SwiftUI

/// The sigils of the navigation (DESIGN.md §8), drawn with the same 1 pt
/// line as everything else: ring-with-planet (NOW), rungs (LADDER), reticle
/// (LENS), two half-arcs (WAVE), a ring of seven arcs (SEQUENCE: the seven
/// ζ of a Nuclide, eleven names each), a small flower with its anchor's bead
/// (NUCLIDE), a written leaf (JOURNAL), a hub with three spokes (HUB). No
/// bar, no background, no badge.
enum SigilRenderer {
    static func draw(_ screen: Screen, center: CGPoint, color: Color, in ink: inout Ink) {
        let width = ink.theme.line.sigil
        let x = center.x, y = center.y
        switch screen {
        case .now:
            ink.circle(center, radius: 7, stroke: color, width: width)
            ink.circle(center.polar(7, CGFloat(-50).radians), radius: 1.9, fill: color)
        case .ladder:
            for (rung, length) in [14, 11, 8, 5].enumerated() {
                let rungY = y - 6 + CGFloat(rung) * 4
                ink.line(from: CGPoint(x: x - 7, y: rungY), to: CGPoint(x: x - 7 + CGFloat(length), y: rungY), color, width: width)
            }
        case .lens:
            ink.circle(center, radius: 4.5, stroke: color, width: width)
            for quarter in 0 ..< 4 {
                let angle = CGFloat(quarter) * .pi / 2
                ink.line(from: center.polar(6.5, angle), to: center.polar(9, angle), color, width: width)
            }
        case .wave:
            // Two half-arcs: one half-cycle over the axis, the next under it.
            let path = CGMutablePath()
            path.move(to: CGPoint(x: x - 9, y: y))
            path.addArc(center: CGPoint(x: x - 4.5, y: y), radius: 4.5, startAngle: .pi, endAngle: 0, clockwise: false)
            path.addArc(center: CGPoint(x: x + 4.5, y: y), radius: 4.5, startAngle: .pi, endAngle: 0, clockwise: true)
            ink.stroke(path, color, width: width)
        case .sequence:
            // Seven arcs round a circle, a small gap between each, the first
            // starting at the top.
            let gap: CGFloat = 0.32
            for arc in 0 ..< 7 {
                let start = -CGFloat.pi / 2 + CGFloat(arc) * 2 * .pi / 7 + gap / 2
                let path = CGMutablePath()
                path.addArc(center: center, radius: 7.5, startAngle: start, endAngle: start + 2 * .pi / 7 - gap,
                            clockwise: false)
                ink.stroke(path, color, width: width)
            }
        case .nuclide:
            // The flower's outline on seven points of a rim (the screen's has
            // thirteen): a rib from the anchor, five petals, a rib back; the
            // anchor's bead at the top.
            let scale: CGFloat = 4.6
            let place = CGAffineTransform(translationX: x, y: y + 0.8).scaledBy(x: scale, y: scale)
            ink.stroke(NuclideFlower.path(NuclideFlower.whole(7, first: 1, last: 5), closed: true, transform: place),
                       color, width: width)
            ink.circle(CGPoint(x: x, y: y + 0.8 - scale), radius: 1.6, fill: color)
        case .journal:
            // A leaf with its corner turned and three lines written on it.
            let leaf = CGMutablePath()
            leaf.move(to: CGPoint(x: x - 5.5, y: y - 7.5))
            leaf.addLine(to: CGPoint(x: x + 2, y: y - 7.5))
            leaf.addLine(to: CGPoint(x: x + 5.5, y: y - 4))
            leaf.addLine(to: CGPoint(x: x + 5.5, y: y + 7.5))
            leaf.addLine(to: CGPoint(x: x - 5.5, y: y + 7.5))
            leaf.closeSubpath()
            ink.stroke(leaf, color, width: width)
            for (line, length) in [5, 6, 4].enumerated() {
                let lineY = y - 1.5 + CGFloat(line) * 3
                ink.line(from: CGPoint(x: x - 3, y: lineY), to: CGPoint(x: x - 3 + CGFloat(length), y: lineY), color, width: width)
            }
        case .hub:
            HubMark.draw(center: center, radius: 7.5, color: color, in: &ink)
        }
    }
}

/// The mark of the hub: a small ring with three spokes, each ending in a
/// bead (the devices and apps it serves). The sigil of HUB, and the mark in
/// JOURNAL's head that opens it.
enum HubMark {
    static func draw(center: CGPoint, radius: CGFloat, color: Color, in ink: inout Ink) {
        let width = ink.theme.line.sigil
        ink.circle(center, radius: radius * 0.36, stroke: color, width: width)
        for spoke in 0 ..< 3 {
            let angle = -CGFloat.pi / 2 + CGFloat(spoke) * 2 * .pi / 3
            ink.line(from: center.polar(radius * 0.36, angle), to: center.polar(radius * 0.78, angle), color, width: width)
            ink.circle(center.polar(radius, angle), radius: radius * 0.22, fill: color)
        }
    }
}
