import CoreGraphics

/// Where everything on the SEQUENCE screen is. The entries sit on the rim of
/// the LADDER's own wheel (`wheel`: the same radius, focused row, pitch and
/// fading window), so the two screens turn alike; what differs is that this
/// wheel has no ends: past the last entry it goes on with the first.
///
/// `position` is a place on the circle counted without end, fractional while
/// the wheel turns; `SequenceReading.entryIndex(at:)` takes it round.
struct SequenceGeometry: Equatable, Sendable {
    /// The ladder's wheel: rim, rows, title and spine places.
    let wheel: LadderGeometry
    /// From the rim: where an entry's term starts, and where its name does.
    let termOffset: CGFloat
    let nameOffset: CGFloat
    /// The right edge of the column of group headings and Earth times.
    let columnX: CGFloat
    /// The desktop's dial: the whole circle of entries in the room right of
    /// the wheel, in place of the phone's spine.
    let dial: Dial?

    /// A circle of all the entries: a tick each on a ring of `radius`, the
    /// names outside it, the seam between the last and the first at the top.
    struct Dial: Equatable, Sendable {
        let center: CGPoint
        let radius: CGFloat

        /// The angle of an entry (fractional between entries), clockwise from
        /// the top; the seam between the last entry and the first is at the top.
        func angle(_ index: Double, count: Int) -> CGFloat {
            -.pi / 2 + CGFloat(index + 0.5) * 2 * .pi / CGFloat(max(count, 1))
        }

        /// The entry index (fractional, 0..<count) in the direction of `point`.
        func index(toward point: CGPoint, count: Int) -> Double {
            let n = Double(max(count, 1))
            let turned = Double(atan2(point.y - center.y, point.x - center.x)) + .pi / 2
            let index = turned / (2 * .pi) * n - 0.5
            return index - (index / n).rounded(.down) * n
        }

        /// The point at `radius` in the direction of `angle`.
        func point(_ angle: CGFloat, radius: CGFloat) -> CGPoint {
            CGPoint(x: center.x + radius * cos(angle), y: center.y + radius * sin(angle))
        }

        /// The square that turns the wheel when dragged: the dial and its names.
        var hitFrame: CGRect {
            CGRect(x: center.x - radius - 100, y: center.y - radius - 100, width: 2 * radius + 200, height: 2 * radius + 200)
        }
    }

    static let phone = SequenceGeometry(wheel: .phone, termOffset: 20, nameOffset: 64, columnX: 342, dial: nil)
    static let desktop = SequenceGeometry(wheel: .desktop, termOffset: 22, nameOffset: 72, columnX: 560,
                                          dial: Dial(center: CGPoint(x: 925, y: 412), radius: 226))

    static func standard(_ layout: LayoutClass) -> SequenceGeometry {
        layout == .desktop ? .desktop : .phone
    }

    var layout: LayoutClass { wheel.layout }

    /// One row of the window: the place on the circle, how far it is from
    /// the middle, and its height.
    struct Row: Equatable {
        let place: Int
        let offset: CGFloat
        let y: CGFloat
    }

    /// The rows in the window at `position`, nearest the top first.
    func rows(at position: Double) -> [Row] {
        let nearest = Int(position.rounded())
        let span = wheel.span
        return ((nearest - span - 1) ... (nearest + span + 1)).compactMap { place in
            let offset = CGFloat(Double(place) - position)
            guard abs(offset) < CGFloat(span) + 0.6 else { return nil }
            return Row(place: place, offset: offset, y: wheel.rowY(offset: offset))
        }
    }

    /// The place whose row is at height `y`, at `position`.
    func place(atY y: CGFloat, position: Double) -> Int {
        Int((position + Double(wheel.offset(atY: y))).rounded())
    }

    // MARK: The spine

    /// The y of an entry on the spine (`count` entries from top to bottom).
    func spineY(_ index: Double, count: Int) -> CGFloat {
        wheel.spineTop + (wheel.spineBottom - wheel.spineTop) * CGFloat(index) / CGFloat(max(count - 1, 1))
    }

    /// The entry index at height `y` of the spine.
    func spineIndex(atY y: CGFloat, count: Int) -> Double {
        let index = Double((y - wheel.spineTop) / (wheel.spineBottom - wheel.spineTop)) * Double(max(count - 1, 1))
        return min(max(index, 0), Double(max(count - 1, 0)))
    }

    /// The part of the screen that turns the wheel by dragging its rows:
    /// the ladder's, stopped short of the dial where there is one.
    var wheelHitFrame: CGRect {
        var frame = wheel.wheelHitFrame
        if dial != nil { frame.size.width = columnX + 24 - frame.minX }
        return frame
    }

    /// The enlarged entry, for its accessibility element.
    var focusFrame: CGRect {
        CGRect(x: wheel.rimX - 24, y: wheel.focusY - 62, width: columnX - wheel.rimX + 30, height: 136)
    }
}
