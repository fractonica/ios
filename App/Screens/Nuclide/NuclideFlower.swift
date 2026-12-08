import CoreGraphics

/// The shape of the NUCLIDE flower (web/lab/nuclide-phase/model.js, the
/// look the owner accepted on 2026-12-07), said at radius 1 round its
/// centre, the anchor at the top: a rim through `petals` points, a rib from
/// the anchor to each other point (square to the rim at both ends), and a
/// petal outside the rim over each cell between two ribs that does not touch
/// the anchor. Every line is an arc of a circle.
///
/// A cell fills by fronts: inside the rim the circles that touch the rim at
/// the anchor, then in the petal the circles through the cell's two rim
/// points. A front is named by its "way", 0...1 inside the rim, then on to
/// `fullWay` at the petal's tip. A cell's `bins` bins are equal in area;
/// their ways are found once, by halving, when the flower is made.
///
/// Drawing geometry only: which cell, bin and stop are lit is the reading's.
struct NuclideFlower: Sendable {
    /// The points of the rim (the stops round it): 13.
    let petals: Int
    /// The bins of a cell: 36.
    let bins: Int
    /// The bins' bounding ways, `bins + 1` for each cell 1 ... petals − 2
    /// (index 0 unused).
    private let ways: [[Double]]

    /// One arc: centre, radius, start angle and signed sweep, in the
    /// flower's units with y down (a positive sweep turns clockwise on the
    /// screen), as a canvas's `arc` takes them.
    struct Arc: Sendable {
        var x: Double, y: Double, r: Double, start: Double, sweep: Double

        var reversed: Arc { Arc(x: x, y: y, r: r, start: start + sweep, sweep: -sweep) }
        var startPoint: CGPoint { CGPoint(x: x + r * cos(start), y: y + r * sin(start)) }
    }

    init(petals: Int, bins: Int) {
        self.petals = petals
        self.bins = bins
        var ways: [[Double]] = [[]]
        if petals >= 3, bins >= 1 {
            for cell in 1 ... petals - 2 {
                ways.append(NuclideFlower.binWays(petals, cell, bins: bins))
            }
        }
        self.ways = ways
    }

    // MARK: Sizes

    /// How far the centre of a petal's own circle is from the flower's.
    static func petalReach(_ n: Int) -> Double { 1 / cos(.pi / Double(n)) }

    /// How far a petal's tip is from the centre: the flower fits a circle of this radius.
    var radius: Double { NuclideFlower.petalReach(petals) + tan(.pi / Double(petals)) }

    /// The whole way of the light through a cell.
    static func fullWay(_ n: Int) -> Double { 1 + petalReach(n) }

    /// The cell of region `j` (0 ... petals − 3) of the fan: the regions are
    /// taken counter-clockwise from the anchor, so the cells run down.
    func cell(ofRegion j: Int) -> Int { petals - 2 - j }

    // MARK: Lines

    /// Point `i` of the rim; 0 (and n) is the anchor, at the top.
    static func rimPoint(_ n: Int, _ i: Double) -> CGPoint {
        let angle = 2 * .pi * i / Double(n)
        return CGPoint(x: sin(angle), y: -cos(angle))
    }

    /// Seen from the anchor through an inversion the flower is plain: the
    /// rim is the line q = 1/2, rib i the line p = cot(πi/n)/2, the front of
    /// radius s the line q = 1/(2s). This takes (p, q) back.
    private static func fromAnchor(_ p: Double, _ q: Double) -> CGPoint {
        let d = p * p + q * q
        return CGPoint(x: p / d, y: q / d - 1)
    }

    private static func ribLine(_ n: Int, _ i: Int) -> Double { 1 / (2 * tan(.pi * Double(i) / Double(n))) }

    /// Where rib `i` meets the front of radius `s` (0...1).
    private static func crossing(_ n: Int, _ i: Int, _ s: Double) -> CGPoint {
        if i <= 0 || i >= n || s <= 0 { return CGPoint(x: 0, y: -1) }
        return fromAnchor(ribLine(n, i), 1 / (2 * s))
    }

    /// The arc of a circle from one of its points to another, the way that
    /// passes a third; `nil` when the two ends are one point.
    private static func arc(on circle: (x: Double, y: Double, r: Double), from: CGPoint, to: CGPoint, via: CGPoint) -> Arc? {
        guard hypot(to.x - from.x, to.y - from.y) >= 1e-12 else { return nil }
        func angle(_ point: CGPoint) -> Double { atan2(point.y - circle.y, point.x - circle.x) }
        func turn(_ a: Double) -> Double { (a.truncatingRemainder(dividingBy: 2 * .pi) + 2 * .pi).truncatingRemainder(dividingBy: 2 * .pi) }
        let start = angle(from)
        let rising = turn(angle(to) - start)
        let sweep = turn(angle(via) - start) <= rising ? rising : rising - 2 * .pi
        return Arc(x: circle.x, y: circle.y, r: circle.r, start: start, sweep: sweep)
    }

    /// Rib `i` between the fronts of radius `from` and `to` (0...1), outward.
    static func rib(_ n: Int, _ i: Int, from: Double = 0, to: Double = 1) -> Arc? {
        guard i > 0, i < n else { return nil }
        let reach = tan(.pi * Double(i) / Double(n))
        return arc(on: (reach, -1, abs(reach)), from: crossing(n, i, from), to: crossing(n, i, to),
                   via: crossing(n, i, (from + to) / 2))
    }

    /// The rim from its point `i` to its point `j` (i < j), by the points between.
    static func rim(_ n: Int, _ i: Double, _ j: Double) -> Arc? {
        arc(on: (0, 0, 1), from: rimPoint(n, i), to: rimPoint(n, j), via: rimPoint(n, (i + j) / 2))
    }

    /// A front inside the rim, radius `s`, across `cell` from rib `cell` to rib `cell + 1`.
    private static func tide(_ n: Int, _ cell: Int, _ s: Double) -> Arc? {
        let between = fromAnchor((ribLine(n, cell) + ribLine(n, cell + 1)) / 2, 1 / (2 * s))
        return arc(on: (0, s - 1, s), from: crossing(n, cell, s), to: crossing(n, cell + 1, s), via: between)
    }

    /// A front in the petal of `cell`, its centre `t` out (0 ... petalReach).
    private static func swell(_ n: Int, _ cell: Int, _ t: Double) -> Arc? {
        let middle = 2 * .pi * (Double(cell) + 0.5) / Double(n)
        let r = (1 + t * t - 2 * t * cos(.pi / Double(n))).squareRoot()
        let tip = rimPoint(n, Double(cell) + 0.5)
        return arc(on: (t * sin(middle), -t * cos(middle), r), from: rimPoint(n, Double(cell)),
                   to: rimPoint(n, Double(cell + 1)), via: CGPoint(x: tip.x * (t + r), y: tip.y * (t + r)))
    }

    /// The outline of the petal of `cell`.
    static func petal(_ n: Int, _ cell: Int) -> Arc? { swell(n, cell, petalReach(n)) }

    // MARK: Shapes

    /// The part of `cell` between the fronts at ways `from` and `to`, as a
    /// closed chain of arcs: up rib `cell`, along the outer front, down rib
    /// `cell + 1`, back along the inner front.
    static func band(_ n: Int, _ cell: Int, from: Double, to: Double) -> [Arc] {
        let lo = max(0, from), hi = min(fullWay(n), to)
        guard hi > lo else { return [] }
        if lo >= 1 {
            return [swell(n, cell, hi - 1), swell(n, cell, lo - 1)?.reversed].compactMap { $0 }
        }
        let top = min(hi, 1)
        let outer = hi <= 1 ? tide(n, cell, hi) : swell(n, cell, hi - 1)
        return [rib(n, cell, from: lo, to: top), outer, rib(n, cell + 1, from: lo, to: top)?.reversed,
                lo > 0 ? tide(n, cell, lo)?.reversed : nil].compactMap { $0 }
    }

    /// The cells `first` ... `last` whole, as one shape.
    static func whole(_ n: Int, first: Int, last: Int) -> [Arc] {
        var arcs = [rib(n, first)]
        for cell in first ... last { arcs.append(petal(n, cell)) }
        arcs.append(rib(n, last + 1)?.reversed)
        return arcs.compactMap { $0 }
    }

    /// The area of a closed chain of arcs (Green's theorem, arc by arc).
    static func area(_ arcs: [Arc]) -> Double {
        var twice = 0.0
        for a in arcs {
            let end = a.start + a.sweep
            twice += a.r * a.r * a.sweep + a.r * (a.x * (sin(end) - sin(a.start)) - a.y * (cos(end) - cos(a.start)))
        }
        return abs(twice) / 2
    }

    /// The `bins + 1` fronts that cut `cell` into equal bins, as ways.
    private static func binWays(_ n: Int, _ cell: Int, bins: Int) -> [Double] {
        let full = fullWay(n)
        let whole = area(band(n, cell, from: 0, to: full))
        return (0 ... bins).map { k in
            if k == 0 { return 0 }
            if k == bins { return full }
            let target = whole * Double(k) / Double(bins)
            var low = 0.0, high = full
            for _ in 0 ..< 60 {
                let middle = (low + high) / 2
                if area(band(n, cell, from: 0, to: middle)) < target { low = middle } else { high = middle }
            }
            return (low + high) / 2
        }
    }

    /// The bins `from ..< to` of `cell` together, as a shape.
    func part(cell: Int, from: Int, to: Int) -> [Arc] {
        guard ways.indices.contains(cell), cell > 0 else { return [] }
        let w = ways[cell]
        return NuclideFlower.band(petals, cell, from: w[max(0, min(from, bins))], to: w[max(0, min(to, bins))])
    }

    /// The way bin `k` of `cell` begins at (`k` = bins: the petal's tip).
    func way(cell: Int, bin k: Int) -> Double {
        guard ways.indices.contains(cell), cell > 0 else { return 0 }
        return ways[cell][max(0, min(k, bins))]
    }

    // MARK: Paths

    /// Arcs as a path in design coordinates (`transform` places the flower):
    /// a closed shape, or so many separate lines.
    static func path(_ arcs: [Arc], closed: Bool, transform: CGAffineTransform) -> CGPath {
        let path = CGMutablePath()
        for a in arcs {
            if !closed || path.isEmpty { path.move(to: a.startPoint, transform: transform) }
            path.addRelativeArc(center: CGPoint(x: a.x, y: a.y), radius: a.r, startAngle: a.start, delta: a.sweep,
                                transform: transform)
        }
        if closed { path.closeSubpath() }
        return path
    }
}
