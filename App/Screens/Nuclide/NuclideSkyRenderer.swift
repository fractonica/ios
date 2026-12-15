import SwiftUI
import FractonicaKit

/// Draws the NUCLIDE screen's other figure (the owner, 2026-12-15): the
/// Earth's path through the Moon's frame over the running Nuclide
/// (``NuclideSky``, SPEC §19.1), as the web DIARY's Nuclide sheet draws it
/// (web/public/app/screens/diary/diary-earth.js): the 8 × 8 cells with the
/// row digits at the right and the column digits under them, a tick at each
/// Helion and a longer one at each ζ, an arrow half way through each ζ, a
/// dot where the path starts, and the Earth itself (the core's picture, at
/// its size in the frame). Here light means elapsed, as everywhere in the
/// app: the path the Earth has run is lit, the rest engraved, and the cell
/// it is in is lit, its row and column digits too.
///
/// Fractonica only, in either mode: the cell is written as the core writes
/// octal (`frc_format_octal`), the sky's angles are the core's.
enum NuclideSkyRenderer {
    static func draw(_ sky: NuclideSky?, earth: CGImage?, geometry g: NuclideGeometry, in ink: inout Ink) {
        drawFrame(sky?.cell, geometry: g, in: &ink)
        guard let sky, sky.path.count > 1 else { return }
        drawPath(sky, geometry: g, in: &ink)
        drawEarth(sky, image: earth, geometry: g, in: &ink)
    }

    /// The Earth's radius in the frame, design points: its true size.
    static func earthRadius(_ sky: NuclideSky, geometry g: NuclideGeometry) -> CGFloat {
        g.skyLength(degrees: sky.angularRadius)
    }

    /// `The Earth from the Moon · cell 45`: the subtitle while the path is shown.
    static func subtitle(_ sky: NuclideSky?) -> String {
        guard let sky else { return "The Earth from the Moon" }
        return "The Earth from the Moon · cell \(cellText(sky.cell))"
    }

    /// The cell as its two octal digits, row first (`45`).
    static func cellText(_ cell: MoonCell) -> String {
        (try? Fractonica.octal(Int64(cell.index), digits: 2, grouped: false)) ?? ""
    }

    // MARK: The frame

    private static func drawFrame(_ cell: MoonCell?, geometry g: NuclideGeometry, in ink: inout Ink) {
        let palette = ink.palette, theme = ink.theme
        let frame = g.skyFrame, side = g.skyCell
        if let cell {
            let rect = g.skyCellRect(column: cell.column, row: cell.row)
            ink.fill(CGPath(rect: rect, transform: nil), palette.lumenDim, opacity: 0.55)
            ink.stroke(CGPath(rect: rect, transform: nil), palette.lumenMid, width: 1.2 * g.unit)
        }
        let grid = CGMutablePath()
        for k in 1 ..< MoonFrame.cells {
            let x = frame.minX + CGFloat(k) * side, y = frame.minY + CGFloat(k) * side
            grid.move(to: CGPoint(x: x, y: frame.minY))
            grid.addLine(to: CGPoint(x: x, y: frame.maxY))
            grid.move(to: CGPoint(x: frame.minX, y: y))
            grid.addLine(to: CGPoint(x: frame.maxX, y: y))
        }
        ink.stroke(grid, palette.etch2, width: theme.line.hairline)
        ink.stroke(CGPath(rect: frame, transform: nil), palette.etch3, width: theme.line.engraving)

        // The digits: columns under the frame, rows at its right.
        let size: CGFloat = g.layout == .desktop ? 11 : 9
        for k in 0 ..< MoonFrame.cells {
            guard let digit = try? Fractonica.octal(Int64(k), digits: 1, grouped: false) else { continue }
            let column = theme.value(size, digits: k == cell?.column ? palette.bone : palette.etch3)
            ink.text(digit, at: CGPoint(x: frame.minX + (CGFloat(k) + 0.5) * side, y: g.columnDigitsY), column,
                     anchor: .middle)
            let row = theme.value(size, digits: k == cell?.row ? palette.bone : palette.etch3)
            ink.text(digit, at: CGPoint(x: g.rowDigitsX, y: frame.minY + (CGFloat(k) + 0.5) * side + size * 0.36), row)
        }
    }

    // MARK: The path

    private static func drawPath(_ sky: NuclideSky, geometry g: NuclideGeometry, in ink: inout Ink) {
        let palette = ink.palette, theme = ink.theme
        let points = sky.path.map(g.skyPoint)
        let last = points.count - 1
        let passed = sky.lastPassed
        let now = g.skyPoint(sky.now)

        // The path: what the Earth has run lit and ending at the Earth, the
        // rest engraved and starting there.
        let ahead = CGMutablePath()
        ahead.move(to: now)
        if passed < last { ahead.addLines(between: Array(points[(passed + 1)...])) }
        ink.stroke(ahead, palette.etch3, width: max(1.1 * g.unit, 0.9))
        let run = CGMutablePath()
        run.addLines(between: Array(points[...passed]) + [now])
        ink.stroke(run, palette.lumenMid, width: max(1.8 * g.unit, 1.3), glow: theme.glow.now * 0.5)

        // A tick at each Helion, a longer one at each ζ, across the path.
        let short = CGMutablePath(), long = CGMutablePath()
        let shortRun = CGMutablePath(), longRun = CGMutablePath()
        let step = max(sky.pointsPerHelion, 1), zeta = max(sky.pointsPerStep, step)
        for k in stride(from: step, to: last, by: step) {
            let isLong = k % zeta == 0
            let reach = (isLong ? 6 : 3) * g.unit
            let across = normal(points, at: k)
            let path = k <= passed ? (isLong ? longRun : shortRun) : (isLong ? long : short)
            path.move(to: CGPoint(x: points[k].x - across.dx * reach, y: points[k].y - across.dy * reach))
            path.addLine(to: CGPoint(x: points[k].x + across.dx * reach, y: points[k].y + across.dy * reach))
        }
        ink.stroke(short, palette.etch3, width: max(0.9 * g.unit, 0.7))
        ink.stroke(long, palette.etch3, width: max(1.3 * g.unit, 1))
        ink.stroke(shortRun, palette.lumenDim, width: max(0.9 * g.unit, 0.7))
        ink.stroke(longRun, palette.lumenMid, width: max(1.3 * g.unit, 1))

        // An arrow half way through each ζ, the way the Earth goes.
        for k in stride(from: zeta / 2, to: last, by: zeta) {
            let along = direction(points, at: k), across = CGVector(dx: -along.dy, dy: along.dx)
            let back = 5 * g.unit, wide = 4 * g.unit, tip = 3 * g.unit
            let p = points[k]
            let arrow = CGMutablePath()
            arrow.move(to: CGPoint(x: p.x - along.dx * back - across.dx * wide, y: p.y - along.dy * back - across.dy * wide))
            arrow.addLine(to: CGPoint(x: p.x + along.dx * tip, y: p.y + along.dy * tip))
            arrow.addLine(to: CGPoint(x: p.x - along.dx * back + across.dx * wide, y: p.y - along.dy * back + across.dy * wide))
            ink.stroke(arrow, k <= passed ? palette.lumenMid : palette.etch3, width: max(1.2 * g.unit, 0.9))
        }

        // Where the path starts.
        ink.circle(points[0], radius: 2.6 * g.unit, fill: palette.bone)
    }

    /// The unit vector along the path at point `k` (from its neighbours).
    private static func direction(_ points: [CGPoint], at k: Int) -> CGVector {
        let a = points[max(k - 1, 0)], b = points[min(k + 1, points.count - 1)]
        let dx = b.x - a.x, dy = b.y - a.y
        let length = max(hypot(dx, dy), 0.0001)
        return CGVector(dx: dx / length, dy: dy / length)
    }

    /// The unit vector across the path at point `k`.
    private static func normal(_ points: [CGPoint], at k: Int) -> CGVector {
        let along = direction(points, at: k)
        return CGVector(dx: -along.dy, dy: along.dx)
    }

    // MARK: The Earth

    /// The Earth where it is now, at its size in the frame: the core's
    /// picture (``GlobeRenderer``), or the point of now where there is none.
    private static func drawEarth(_ sky: NuclideSky, image: CGImage?, geometry g: NuclideGeometry, in ink: inout Ink) {
        let at = g.skyPoint(sky.now)
        let radius = earthRadius(sky, geometry: g)
        if let image {
            GlobeRenderer.draw(image, center: at, radius: radius, in: &ink)
        } else {
            Marks.nowPoint(at: at, radius: 3 * g.unit, in: &ink)
        }
    }
}
