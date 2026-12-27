import SwiftUI

/// The sigils of the navigation (DESIGN.md §8), drawn with the same 1 pt
/// line as everything else: ring-with-planet (NOW), rungs (LADDER), reticle
/// (LENS), two half-arcs (WAVE), a ring of seven arcs (SEQUENCE: the seven
/// ζ of a Nuclide, eleven names each), a small flower with its anchor's bead
/// (NUCLIDE), a written leaf (JOURNAL), a hub with three spokes (HUB), a
/// pentagon (CLOCK: the five it holds), a crescent (STANDBY), a board with its pins (BOARDS), a
/// small toothed wheel (SETTINGS, the small tab). No bar, no background, no badge.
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
        case .clock:
            // A pentagon, a corner at the top, set a little low so that it
            // sits level with the round sigils beside it.
            ink.stroke(ClockMark.outline(center: CGPoint(x: x, y: y + 0.7), radius: 8.2), color, width: width)
        case .alarms:
            NodeMark.draw(center: center, radius: 7.5, color: color, in: &ink)
        case .standby:
            StandbyMark.draw(center: center, radius: 7.5, color: color, in: &ink)
        case .device:
            PhoneMark.draw(center: center, radius: 7.5, color: color, in: &ink)
        case .boards, .board, .instrument:
            BoardMark.draw(center: center, radius: 7.5, color: color, in: &ink)
        case .settings:
            // A toothed wheel, smaller than the others: the small tab.
            ink.circle(center, radius: 2.6, stroke: color, width: width)
            for tooth in 0 ..< 8 {
                let angle = CGFloat(tooth) * .pi / 4
                ink.line(from: center.polar(4.4, angle), to: center.polar(6, angle), color, width: width)
            }
        }
    }
}

/// The mark of the alarms: a Helion's wave over its zero line, with a bead
/// at each of the two nodes that ring: its start, where the wave rises
/// through zero, and its Node, where it falls through it.
enum NodeMark {
    static func draw(center: CGPoint, radius: CGFloat, color: Color, in ink: inout Ink) {
        let width = ink.theme.line.sigil
        let wave = CGMutablePath()
        let steps = 24
        for step in 0 ... steps {
            let along = CGFloat(step) / CGFloat(steps)
            let point = CGPoint(x: center.x - radius + along * 2 * radius, y: center.y - sin(along * 2 * .pi) * radius * 0.62)
            if step == 0 { wave.move(to: point) } else { wave.addLine(to: point) }
        }
        ink.stroke(wave, color, width: width)
        ink.circle(CGPoint(x: center.x - radius, y: center.y), radius: radius * 0.2, fill: color)
        ink.circle(center, radius: radius * 0.2, fill: color)
    }
}

/// The mark of standby: a crescent.
enum StandbyMark {
    static func draw(center: CGPoint, radius: CGFloat, color: Color, in ink: inout Ink) {
        // Two arcs through the same two points: the disc's own, and the one that takes the rest of it.
        let crescent = CGMutablePath(), from = CGFloat(-65).radians, inner = radius * 0.82
        let tips = (center.polar(radius, from), center.polar(radius, -from))
        crescent.addArc(center: center, radius: radius, startAngle: from, endAngle: -from, clockwise: true)
        let half = abs(tips.1.y - tips.0.y) / 2, reach = (inner * inner - min(half, inner) * min(half, inner)).squareRoot()
        let other = CGPoint(x: tips.0.x + reach, y: center.y)
        crescent.addArc(
            center: other, radius: hypot(tips.1.x - other.x, tips.1.y - other.y), startAngle: atan2(tips.1.y - other.y, tips.1.x - other.x),
            endAngle: atan2(tips.0.y - other.y, tips.0.x - other.x), clockwise: false)
        crescent.closeSubpath()
        ink.stroke(crescent, color, width: ink.theme.line.sigil)
    }
}

/// The mark of the boards: a small board with three pins on either side and
/// a bead on it, its light.
enum BoardMark {
    static func draw(center: CGPoint, radius: CGFloat, color: Color, in ink: inout Ink) {
        let width = ink.theme.line.sigil, half = radius * 0.6
        let body = CGPath(
            roundedRect: CGRect(x: center.x - half, y: center.y - radius, width: 2 * half, height: 2 * radius),
            cornerWidth: radius * 0.2, cornerHeight: radius * 0.2, transform: nil)
        ink.stroke(body, color, width: width)
        for side in [-1.0, 1] {
            for pin in -1 ... 1 {
                let y = center.y + CGFloat(pin) * radius * 0.55
                ink.line(from: CGPoint(x: center.x + side * half, y: y), to: CGPoint(x: center.x + side * radius, y: y), color, width: width)
            }
        }
        ink.circle(CGPoint(x: center.x, y: center.y - radius * 0.4), radius: radius * 0.2, fill: color)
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
