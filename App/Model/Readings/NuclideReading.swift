import FractonicaKit

/// What the NUCLIDE screen shows at the moment shown: where the Nuclide's
/// flower stands (web/lab/nuclide-phase, the owner's of 2026-12-07) and the
/// five periods the reading under it lists, each with its phase.
///
/// The counts are the core's own cycles at the moment: the 13 stops (the
/// Nuclides of a Delta, SPEC 3.0.0) and the running one, the ζ step, the
/// Helion (the region of the fan), the Preons completed in the Helion (the
/// bin, the date's ι) and how far the running Preon has got. The anchor,
/// filling or clearing and the running bin are the shim's
/// (`ShimCoreGaps`), until the core has the figure.
struct NuclideReading: Equatable, Sendable {
    /// One line of the reading: a unit, which of its siblings is running,
    /// and how far the cycle they make up has run (the phase the glyph
    /// shows when the line is picked).
    struct Period: Equatable, Sendable {
        /// `ζ`: the letter of the unit counted.
        let letter: String
        /// `Zeta`: its word, for VoiceOver.
        let word: String
        /// `2 of 7`.
        let place: String
        /// How many there are: 13, 7, 11, 9, 4.
        let count: Int
        /// How far the cycle they make up has run, 0..<1: the Delta, the
        /// Nuclide, the ζ, the Helion, the θ.
        let phase: Double
    }

    /// The lines of the reading: ε ζ η θ ι.
    static let periodCount = 5

    /// The stops round the flower (the Nuclides of the Delta) and the one
    /// the running Nuclide is at, from 0.
    let stops: Int
    let stop: Int
    /// The stop the fan is drawn from.
    let anchor: Int
    /// The ζ of the Nuclide (from 0) and how many it has.
    let step: Int
    let steps: Int
    /// The Helion of the ζ (from 0): the fan's running region, and how many.
    let region: Int
    let regions: Int
    /// The Preons completed in the Helion (the date's ι): the running
    /// region's bins so far, and how many the region has.
    let bin: Int
    let bins: Int
    /// How far the running Preon has got, 0..<1.
    let fraction: Double
    /// Whether the fan is being cleared (else filled).
    let clearing: Bool
    /// ε ζ η θ ι, from the coarsest.
    let periods: [Period]

    /// The bin that is changing; the bins before it are lit.
    var runningBin: Int { ShimCoreGaps.runningBin(bin, of: bins, clearing: clearing) }

    /// How lit the running bin is, 0...1: it grows as it fills, fades as it clears.
    var runningLevel: Double { clearing ? 1 - fraction : fraction }

    /// The regions lit whole: those the sweep has passed when filling, those
    /// it has not reached when clearing (`first ..< last`, from the anchor).
    var wholeRegions: Range<Int> {
        clearing ? min(region + 1, regions) ..< regions : 0 ..< region
    }

    static let empty = NuclideReading(stops: 0, stop: 0, anchor: 0, step: 0, steps: 0, region: 0, regions: 0,
                                      bin: 0, bins: 0, fraction: 0, clearing: false, periods: [])

    static func read(_ clock: Catalogue, at instant: Instant) -> NuclideReading {
        let shown = clock.clamped(instant)
        guard let zetaLevel = Level.nuclide.child, let thetaLevel = Level.helion.child,
              let delta = try? clock.cycle(.delta, at: shown),
              let nuclide = try? clock.cycle(.nuclide, at: shown),
              let zeta = try? clock.cycle(zetaLevel, at: shown),
              let helion = try? clock.cycle(.helion, at: shown),
              let theta = try? clock.cycle(thetaLevel, at: shown),
              let preon = try? clock.cycle(.preon, at: shown),
              let date = try? clock.date(at: shown)
        else { return .empty }
        let periods = [
            Period(letter: Level.nuclide.name, word: Level.nuclide.word, place: nuclide.placeText,
                   count: nuclide.siblings, phase: delta.phase.value),
            Period(letter: zetaLevel.name, word: zetaLevel.word, place: zeta.placeText, count: zeta.siblings,
                   phase: nuclide.phase.value),
            Period(letter: Level.helion.name, word: Level.helion.word, place: helion.placeText, count: helion.siblings,
                   phase: zeta.phase.value),
            Period(letter: thetaLevel.name, word: thetaLevel.word, place: theta.placeText, count: theta.siblings,
                   phase: helion.phase.value),
            Period(letter: Level.preon.name, word: Level.preon.word, place: preon.placeText, count: preon.siblings,
                   phase: theta.phase.value),
        ]
        return NuclideReading(
            stops: nuclide.siblings, stop: nuclide.local,
            anchor: ShimCoreGaps.anchorStop(stop: nuclide.local, step: zeta.local, of: nuclide.siblings),
            step: zeta.local, steps: zeta.siblings, region: helion.local, regions: helion.siblings,
            bin: date.iota, bins: Unit.helion.parts, fraction: preon.phase.value,
            clearing: ShimCoreGaps.isClearing(step: zeta.local), periods: periods
        )
    }

    /// The glyph state (of `states`) that shows the phase of period `index`.
    func glyphState(period index: Int, states: Int) -> Int {
        guard periods.indices.contains(index) else { return 0 }
        return ShimCoreGaps.glyphState(phase: periods[index].phase, states: states)
    }
}
