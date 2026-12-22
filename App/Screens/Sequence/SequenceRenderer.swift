import SwiftUI
import FractonicaKit

/// Draws the SEQUENCE: the title, the LADDER's rim with a rail broken at
/// every ζ, the entries in the window (term, name, place in the ζ; the one
/// at the middle enlarged) and all of them at once: the spine on the phone,
/// the dial on the desktop. The entry that
/// closes the circle (`Jesus · God`) is drawn in the one red, `hAlpha`, on
/// the rim, the rail, the spine and in its words.
///
/// `earth` is 0 in pure mode and 1 in Earth mode; in between the Earth
/// times (when each Helion starts in the Nuclide listed) fade in beside the
/// entries. They are made only while `earth > 0`, for the rows in view.
enum SequenceRenderer {
    static func draw(
        _ reading: SequenceReading, geometry g: SequenceGeometry, position: Double, earth: Double,
        zone: TimeZone, in ink: inout Ink
    ) {
        guard !reading.entries.isEmpty else { return }
        drawTitle(reading, geometry: g, earth: earth, in: &ink)
        LadderRenderer.drawRim(geometry: g.wheel, in: &ink)

        let rows = g.rows(at: position).compactMap { row -> (SequenceGeometry.Row, SequenceReading.Entry, Int)? in
            reading.entryIndex(at: row.place).map { (row, reading.entries[$0], $0) }
        }
        drawRail(rows.map { ($0.0, $0.1) }, geometry: g, in: &ink)
        for (row, entry, index) in rows {
            let focus = Double(smooth(g.wheel.focus(offset: row.offset)))
            let x = g.wheel.rimX(atY: row.y)
            let isRunning = index == reading.running
            let earthTime = earth > 0 ? EarthText.dayClock(entry.start, zone: zone, seconds: false) : nil
            ink.layer(opacity: g.wheel.rowOpacity(offset: row.offset) * (1 - focus)) { layer in
                drawListRow(entry, reading: reading, running: isRunning, x: x, y: row.y, geometry: g,
                            earthTime: earthTime, earth: earth, in: &layer)
            }
            ink.layer(opacity: focus) { layer in
                drawFocusedRow(entry, reading: reading, running: isRunning, x: x, y: row.y, geometry: g,
                               zone: zone, earth: earth, in: &layer)
            }
        }
        if let dial = g.dial {
            drawDial(reading, dial: dial, position: position, in: &ink)
        } else {
            drawSpine(reading, geometry: g, position: position, in: &ink)
        }
    }

    /// The name as the entry shows it: `Jesse`, or `YHWH` for the one that
    /// closes the circle.
    static func displayName(_ entry: SequenceReading.Entry) -> String {
        entry.closing ?? entry.name
    }

    /// `Adam to YHWH · Luke 3.23–38`: the names' order, as the entries show
    /// them, and where they are written (Luke lists them from Jesus back to
    /// Adam and God). The verse is set with a point, not a colon, so pure
    /// mode shows nothing like a clock.
    static func subtitle(_ reading: SequenceReading) -> String {
        guard let first = reading.entries.first, let last = reading.entries.last else { return "" }
        return "\(displayName(first)) to \(displayName(last)) · Luke 3.23–38"
    }

    /// The hand-over between a list row and the enlarged one (as the ladder's).
    private static func smooth(_ t: CGFloat) -> CGFloat {
        let x = min(max((t - 0.25) / 0.5, 0), 1)
        return x * x * (3 - 2 * x)
    }

    // MARK: Furniture

    private static func drawTitle(_ reading: SequenceReading, geometry g: SequenceGeometry, earth: Double, in ink: inout Ink) {
        let palette = ink.palette, theme = ink.theme
        let w = g.wheel
        ink.text("Helion names", at: CGPoint(x: w.titleX + ClockMark.titleShift, y: w.titleY), theme.engraved(8.5, palette.ash))
        ink.text(subtitle(reading), at: CGPoint(x: w.titleX, y: w.titleY + 14), theme.engraved(6.5, palette.etch3))
        // The Earth column: when each Helion starts, one Earth sign in its heading.
        guard earth > 0 else { return }
        let style = theme.engraved(6.3, palette.etch3)
        let y = w.headingY + (g.layout == .desktop ? 11 : 0)
        ink.text("starts", at: CGPoint(x: g.columnX, y: y), style, anchor: .end, opacity: earth)
        Marks.earthSign(center: CGPoint(x: g.columnX - ink.width(of: "starts", style) - 7, y: y - 2.4),
                        opacity: earth, in: &ink)
    }

    /// The rail just outside the rim: one arc per run of entries of the same
    /// ζ, so the groups of eleven stand apart; the closing entry has its own
    /// arc, in red.
    private static func drawRail(_ rows: [(SequenceGeometry.Row, SequenceReading.Entry)], geometry g: SequenceGeometry,
                                 in ink: inout Ink) {
        let palette = ink.palette, w = g.wheel
        func key(_ entry: SequenceReading.Entry) -> Int { entry.isClosing ? -1 : entry.group }
        var start = 0
        while start < rows.count {
            var end = start
            while end + 1 < rows.count, key(rows[end + 1].1) == key(rows[start].1) { end += 1 }
            let first = rows[start].0, last = rows[end].0
            let closing = rows[start].1.isClosing
            let y0 = first.y - w.halfHeight(offset: first.offset) + 3
            let y1 = last.y + w.halfHeight(offset: last.offset) - 3
            let leaving = min(1, 2.5 * max(w.rowOpacity(offset: first.offset), w.rowOpacity(offset: last.offset)))
            ink.stroke(LadderRenderer.rimArc(geometry: w, radius: w.wheelRadius + 9, from: y0, to: y1),
                       closing ? palette.hAlpha : palette.etch3, width: closing ? 1.2 : 0.9,
                       opacity: (closing ? 1 : 0.8) * leaving)
            start = end + 1
        }
    }

    // MARK: A list row

    private static func drawListRow(
        _ entry: SequenceReading.Entry, reading: SequenceReading, running: Bool, x: CGFloat, y: CGFloat,
        geometry g: SequenceGeometry, earthTime: String?, earth: Double, in ink: inout Ink
    ) {
        let palette = ink.palette, theme = ink.theme
        let accent = entry.isClosing ? palette.hAlpha : palette.bone
        let mark = CGPoint(x: x, y: y)
        ink.circle(mark, radius: 2.6, fill: palette.void, stroke: entry.isClosing ? palette.hAlpha : palette.etch3, width: 0.9)
        if running { ink.circle(mark, radius: 2.2, fill: palette.lumen) }

        ink.text(entry.term, at: CGPoint(x: x + g.termOffset, y: y + 4), theme.value(13))
        ink.text(displayName(entry), at: CGPoint(x: x + g.nameOffset, y: y + 4),
                 theme.engraved(10, accent, tracking: 0.2))
        // What the name means (its place in the ζ is on the enlarged row).
        ink.text(entry.meaning, at: CGPoint(x: x + g.nameOffset, y: y + 16),
                 theme.engraved(6.3, entry.isClosing ? palette.hAlpha : palette.ash, tracking: 0.2))

        // The right column: the ζ's heading beside its first entry, and in
        // Earth mode when every Helion starts.
        if entry.opensGroup {
            ink.line([TextPiece(text: reading.groupLetter, style: theme.letter(11, palette.ash)),
                      TextPiece(text: entry.groupPlace, style: theme.engraved(6.3, palette.ash, tracking: 0.2), gapBefore: 5)],
                     at: CGPoint(x: g.columnX, y: y + 16), anchor: .end)
        }
        if let earthTime {
            ink.text(earthTime, at: CGPoint(x: g.columnX, y: y + 4), theme.earthText(9.5), anchor: .end, opacity: earth)
        }
    }

    // MARK: The enlarged entry

    /// The enlarged entry's sizes, and its baselines from the row's middle:
    /// title, note, name, meaning, number (the beads beside it), Earth.
    private struct FocusMetrics {
        var ringX: CGFloat, ringRadius: CGFloat, textX: CGFloat
        var titleSize: CGFloat, nameSize: CGFloat, meaningSize: CGFloat, valueSize: CGFloat
        var titleY: CGFloat, noteY: CGFloat, nameY: CGFloat, meaningY: CGFloat, termY: CGFloat, earthY: CGFloat

        static let phone = FocusMetrics(ringX: 16, ringRadius: 13, textX: 62, titleSize: 8, nameSize: 36,
                                        meaningSize: 7.5, valueSize: 19,
                                        titleY: -41, noteY: -28, nameY: 5, meaningY: 21, termY: 46, earthY: 63)
        static let desktop = FocusMetrics(ringX: 18, ringRadius: 15, textX: 68, titleSize: 8.5, nameSize: 44,
                                          meaningSize: 8.5, valueSize: 21,
                                          titleY: -46, noteY: -33, nameY: 8, meaningY: 27, termY: 54, earthY: 72)
    }

    private static func drawFocusedRow(
        _ entry: SequenceReading.Entry, reading: SequenceReading, running: Bool, x: CGFloat, y: CGFloat,
        geometry g: SequenceGeometry, zone: TimeZone, earth: Double, in ink: inout Ink
    ) {
        let palette = ink.palette, theme = ink.theme
        let m = g.layout == .desktop ? FocusMetrics.desktop : FocusMetrics.phone
        let closing = entry.isClosing
        let accent = closing ? palette.hAlpha : palette.lumen

        if closing {
            // The closing entry glows red, as visible light does on the ladder.
            let reach: CGFloat = 120
            let disc = Path(ellipseIn: CGRect(x: x - reach, y: y - reach, width: 2 * reach, height: 2 * reach))
            ink.context.fill(disc, with: .radialGradient(
                Gradient(colors: [accent.opacity(0.13), accent.opacity(0)]),
                center: CGPoint(x: x, y: y), startRadius: 0, endRadius: reach
            ))
        }
        let ring = CGPoint(x: x + m.ringX, y: y)
        ink.circle(ring, radius: m.ringRadius, stroke: accent, width: 1.3)
        if running { ink.circle(ring, radius: 3, fill: palette.lumen) }

        let left = x + m.textX
        // What the entry is: a Helion, its place in its ζ, and that ζ's place.
        ink.text("\(FractonicaKit.Unit.helion.name) · \(entry.place)", at: CGPoint(x: left, y: y + m.titleY),
                 theme.engraved(m.titleSize, closing ? accent : palette.bone, tracking: 0.26))
        var note = [TextPiece(text: "\(reading.groupLetter) \(entry.groupPlace)",
                              style: theme.engraved(6.5, palette.ash, tracking: 0.2))]
        if running {
            note.append(TextPiece(text: "· \(Screen.now.word)", style: theme.engraved(6.5, palette.lumen, tracking: 0.2),
                                  gapBefore: 4))
        }
        ink.line(note, at: CGPoint(x: left, y: y + m.noteY))

        // The name, as large as the room allows.
        let name = displayName(entry)
        let room = g.columnX - left
        let natural = ink.width(of: name, theme.letter(m.nameSize, palette.bone, weight: theme.type.readingWeight))
        let size = natural > room ? m.nameSize * room / natural : m.nameSize
        ink.text(name, at: CGPoint(x: left, y: y + m.nameY),
                 theme.letter(size, closing ? accent : palette.bone, weight: theme.type.readingWeight))
        // What it means, under it.
        ink.text(entry.meaning, at: CGPoint(x: left + 1, y: y + m.meaningY),
                 theme.engraved(m.meaningSize, closing ? accent : palette.ash, tracking: 0.24))

        // Its number, and the beads of its ζ with it lit.
        let valueStyle = theme.value(m.valueSize, weight: theme.type.readingWeight)
        ink.text(entry.term, at: CGPoint(x: left, y: y + m.termY), valueStyle)
        let pitch: CGFloat = 9
        let beadsX = left + ink.width(of: entry.term, valueStyle) + 16
        Marks.beads(center: CGPoint(x: beadsX + CGFloat(entry.siblings - 1) * pitch / 2, y: y + m.termY - 6),
                    count: entry.siblings, local: entry.local, pitch: pitch,
                    color: closing ? palette.hAlpha : nil, in: &ink)

        // Earth: when the Helion runs in the Nuclide listed.
        if earth > 0 {
            let start = EarthText.dayClock(entry.start, zone: zone, seconds: false)
            let end = EarthText.when(entry.end, from: entry.start, zone: zone, seconds: false)
            ink.text(Ink.earth("\(start) – \(end)"), at: CGPoint(x: left, y: y + m.earthY), theme.earthText(11), opacity: earth)
        }
    }

    // MARK: The dial

    /// The whole circle on the desktop: a tick per entry, a rail broken at
    /// every ζ, the names outside the ring reading outwards on the right and
    /// inwards on the left, the first term of each ζ inside it, and a hand
    /// that points at the entry at the wheel's middle and turns with it. The
    /// closing entry is red and meets the first at the top.
    private static func drawDial(_ reading: SequenceReading, dial: SequenceGeometry.Dial, position: Double,
                                 in ink: inout Ink) {
        let palette = ink.palette, theme = ink.theme
        let count = reading.entries.count, n = Double(count), r = dial.radius
        func wrapped(_ value: Double) -> Double { value - (value / n).rounded(.down) * n }
        let focused = reading.entryIndex(at: Int(position.rounded()))

        // The rail: one arc per ζ, the closing entry's own in red.
        func key(_ entry: SequenceReading.Entry) -> Int { entry.isClosing ? -1 : entry.group }
        var start = 0
        while start < count {
            var end = start
            while end + 1 < count, key(reading.entries[end + 1]) == key(reading.entries[start]) { end += 1 }
            let closing = reading.entries[start].isClosing
            let arc = CGMutablePath()
            arc.addArc(center: dial.center, radius: r - 9, startAngle: dial.angle(Double(start) - 0.38, count: count),
                       endAngle: dial.angle(Double(end) + 0.38, count: count), clockwise: false)
            ink.stroke(arc, closing ? palette.hAlpha : palette.etch3, width: closing ? 1.4 : 0.9)
            start = end + 1
        }

        for (index, entry) in reading.entries.enumerated() {
            let angle = dial.angle(Double(index), count: count)
            let long = entry.opensGroup || entry.isClosing
            let color = entry.isClosing ? palette.hAlpha : (long ? palette.ash : palette.etch3)
            ink.line(from: dial.point(angle, radius: r - (long ? 4 : 1)), to: dial.point(angle, radius: r + (long ? 5 : 3)),
                     color, width: entry.isClosing ? 1.6 : theme.line.tick)
            // The name, outside the ring, set along its ray and readable from
            // the left (turned half round on the left side).
            let onLeft = cos(angle) < 0
            let turn = onLeft ? angle + .pi : angle
            let along = dial.point(angle, radius: r + 13)
            let drop: CGFloat = 2.3
            let anchorPoint = CGPoint(x: along.x - sin(turn) * drop, y: along.y + cos(turn) * drop)
            let nameColor = entry.isClosing ? palette.hAlpha
                : (index == focused ? palette.bone : (index == reading.running ? palette.lumen : palette.ash))
            ink.text(displayName(entry), at: anchorPoint, theme.engraved(6.4, nameColor, tracking: 0.14),
                     anchor: onLeft ? .end : .start, rotation: turn)
            // The first term of each ζ, upright inside the ring.
            if entry.opensGroup {
                let inside = dial.point(angle, radius: r - 24)
                ink.text(entry.term, at: CGPoint(x: inside.x, y: inside.y + 3), theme.value(8, digits: palette.ash),
                         anchor: .middle)
            }
        }
        // The running entry, lit on the rail.
        if let running = reading.running {
            ink.circle(dial.point(dial.angle(Double(running), count: count), radius: r - 9), radius: 2.6, fill: palette.lumen)
        }
        // The hand, turning with the wheel.
        let hand = dial.angle(wrapped(position), count: count)
        let path = CGMutablePath()
        path.move(to: dial.point(hand, radius: 10))
        path.addLine(to: dial.point(hand, radius: r - 16))
        ink.stroke(path, palette.lumen, width: 1, glow: theme.glow.arc > 0 ? 0.6 : nil)
        ink.circle(dial.center, radius: 4, stroke: palette.lumen, width: 1)
    }

    // MARK: The spine

    /// All the entries at the right edge: a tick each, the first of every ζ
    /// longer and lettered with its term, the closing one red, the running
    /// one ringed, and the window of the wheel bracketed (in two pieces when
    /// it goes round the circle's ends).
    private static func drawSpine(_ reading: SequenceReading, geometry g: SequenceGeometry, position: Double,
                                  in ink: inout Ink) {
        let palette = ink.palette, theme = ink.theme
        let x = g.wheel.spineX, count = reading.entries.count
        for (index, entry) in reading.entries.enumerated() {
            let y = g.spineY(Double(index), count: count)
            let color = entry.isClosing ? palette.hAlpha : (entry.opensGroup ? palette.ash : palette.etch3)
            ink.line(from: CGPoint(x: x - (entry.opensGroup || entry.isClosing ? 7 : 3.5), y: y), to: CGPoint(x: x, y: y),
                     color, width: entry.isClosing ? 1.6 : theme.line.tick)
            if entry.opensGroup {
                ink.text(entry.term, at: CGPoint(x: x - 11, y: y + 2.6), theme.value(7.5, digits: palette.ash), anchor: .end)
            }
            if index == reading.running {
                ink.circle(CGPoint(x: x - 3.5, y: y), radius: 2.4, stroke: palette.lumen, width: 0.9)
            }
        }
        // The window: a bracket over the entries in view, a notch at the middle.
        let span = Double(g.wheel.span), n = Double(count)
        func wrapped(_ value: Double) -> Double { value - (value / n).rounded(.down) * n }
        let top = wrapped(position - span), bottom = wrapped(position + span)
        let pieces: [(Double, Double, Bool, Bool)] = top <= bottom
            ? [(top, bottom, true, true)]
            : [(top, n - 1, true, false), (0, bottom, false, true)]
        let bracket = CGMutablePath()
        for (from, to, closedTop, closedBottom) in pieces {
            let y0 = g.spineY(from, count: count) - (closedTop ? 4 : 0)
            let y1 = g.spineY(to, count: count) + (closedBottom ? 4 : 0)
            bracket.move(to: CGPoint(x: x + (closedTop ? 3 : 7), y: y0))
            if closedTop { bracket.addLine(to: CGPoint(x: x + 7, y: y0)) }
            bracket.addLine(to: CGPoint(x: x + 7, y: y1))
            if closedBottom { bracket.addLine(to: CGPoint(x: x + 3, y: y1)) }
        }
        let middle = g.spineY(min(wrapped(position), n - 1), count: count)
        bracket.move(to: CGPoint(x: x + 7, y: middle))
        bracket.addLine(to: CGPoint(x: x + 10, y: middle))
        ink.stroke(bracket, palette.lumen, width: theme.line.sigil)
    }
}
