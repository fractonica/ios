import FractonicaKit

/// The NUCLIDE screen's second figure (the owner, 2026-12-15: "Earth
/// trajectory view inside 8x8 grid, with current grid highlighted"): the
/// Earth's path through the Moon's frame over the running Nuclide (SPEC
/// §19.1), where it is now and the cell it is in.
///
/// Everything is the core's: the librations from the Nuclide's start to its
/// end, four a Helion (`frc_moon_path`; fractonica.h gives a Nuclide 308
/// steps, a tick every 4 and a long one every 44, a ζ, as `frc_raster_frame`
/// draws it), the view at the moment shown (`frc_moon_view`: the point, the
/// cell, the Earth's size) and how far the Nuclide has run (its phase). The
/// path is evenly spaced in time, so point `k` of a ζ's `pointsPerStep`
/// starts its Helions and the elapsed part ends at `elapsed` of the way.
/// No Earth unit: drawn in either mode.
struct NuclideSky: Equatable, Sendable {
    /// Points of the path a Helion.
    static let pointsPerHelion = 4

    /// The Nuclide's path, its start first: `pointsPerHelion` × its Helions
    /// steps (309 points for 77 Helions).
    let path: [Libration]
    /// Points a Helion and a ζ (4, 44): where the ticks go.
    let pointsPerHelion: Int
    let pointsPerStep: Int
    /// How far the Nuclide has run, 0..<1 (the core's phase).
    let elapsed: Double
    /// Where the Earth is at the moment shown, and its cell.
    let now: Libration
    let cell: MoonCell
    /// The Earth's angular radius from the Moon, degrees.
    let angularRadius: Float

    /// The path at the moment shown, or `nil` outside the catalogue and
    /// where the core's model has no view.
    static func read(_ clock: Catalogue, at instant: Instant) -> NuclideSky? {
        let shown = clock.clamped(instant)
        guard let nuclide = try? clock.cycle(.nuclide, at: shown),
              let helion = try? clock.cycle(.helion, at: shown),
              let view = try? MoonView(at: shown)
        else { return nil }
        // The Nuclide's Helions (77), and a ζ's (11): the core's counts.
        let helions = FractonicaKit.Unit.nuclide.parts
        guard helions > 0,
              let path = try? MoonView.path(from: nuclide.start, to: nuclide.end, steps: pointsPerHelion * helions)
        else { return nil }
        return NuclideSky(
            path: path, pointsPerHelion: pointsPerHelion, pointsPerStep: pointsPerHelion * helion.siblings,
            elapsed: nuclide.phase.value, now: view.point, cell: view.point.cell, angularRadius: view.angularRadius
        )
    }

    /// The last point of the path already passed: the elapsed part is the
    /// path up to it, then the Earth where it is now.
    var lastPassed: Int {
        guard path.count > 1 else { return 0 }
        return min(max(Int((elapsed * Double(path.count - 1)).rounded(.down)), 0), path.count - 1)
    }
}
