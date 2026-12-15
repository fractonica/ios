import SwiftUI
import FractonicaKit

/// NUCLIDE: the phase of a Nuclide on its flower (web/lab/nuclide-phase,
/// the owner's of 2026-12-07 and 2026-12-08), at the moment shown: now, or
/// wherever time travel has taken the app.
///
/// - **State**: the period whose phase the glyph shows, `model.nuclidePeriod`
///   (0 ε … 4 ι), and what the figure shows, `model.nuclideFigure`: the
///   flower or the Earth's path through the Moon's frame (the owner,
///   2026-12-15).
/// - **Gestures**: tap a line of the reading to pick its period; tap the
///   figure to turn to the other one. On the Mac ← → ↑ ↓ and the scroll
///   wheel step through the periods.
/// - **Drawing**: `NuclideRenderer` (the path: `NuclideSkyRenderer`), placed
///   by `NuclideGeometry`; the two figures cross-fade.
/// - **Redraw**: with the moment shown; the running bin moves within a
///   Preon (about eight minutes), so the app's usual pace is ample.
struct NuclideScreen: View {
    @Environment(AppModel.self) private var model
    @Environment(\.designSpace) private var space
    @Environment(\.displayScale) private var displayScale
    @Environment(\.theme) private var theme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        let clock = model.clock, instant = model.instant
        let reading = NuclideReading.read(clock, at: instant)
        let geometry = NuclideGeometry.standard(space.layout)
        let period = model.nuclidePeriod
        let figure = model.nuclideFigure
        // The path (309 of the core's librations) and the Earth's picture
        // (made once a Flavon, small): read whichever figure is shown, so
        // the cross-fade has both.
        let sky = NuclideSky.read(clock, at: instant)
        let earth = sky.flatMap {
            GlobeRenderer.image(clock, at: instant, picture: .whole,
                                radius: NuclideSkyRenderer.earthRadius($0, geometry: geometry),
                                pixelsPerPoint: space.scale * displayScale, theme: theme)
        }
        ZStack {
            PlateView(center: geometry.center, firstRadius: geometry.ring + geometry.numeralDistance + 22)
            MotionCanvas(value: figure == .earth ? 1.0 : 0.0) { ink, mix in
                NuclideRenderer.draw(reading, period: period, geometry: geometry, figure: mix, sky: sky, earth: earth,
                                     in: &ink)
            }
            .animation(Motion.screen.animation(reduceMotion: reduceMotion), value: figure)

            Button { model.toggleNuclideFigure() } label: { Color.clear.contentShape(Rectangle()) }
                .buttonStyle(.plain)
                .accessibilityLabel(NuclideSpeech.figureLabel)
                .accessibilityIdentifier("nuclide.figure")
                .accessibilityValue(figure == .earth ? NuclideSpeech.sky(sky) : NuclideSpeech.figure(reading))
                .accessibilityHint(NuclideSpeech.figureHint(figure))
                .help(NuclideSpeech.figureHint(figure))
                .designFrame(geometry.flowerFrame)

            ForEach(Array(reading.periods.enumerated()), id: \.offset) { index, line in
                Button { model.nuclidePeriod = index } label: { Color.clear.contentShape(Rectangle()) }
                    .buttonStyle(.plain)
                    .accessibilityLabel(line.word)
                    .accessibilityValue(line.place)
                    .accessibilityIdentifier("nuclide.period.\(index)")
                    .accessibilityAddTraits(index == period ? .isSelected : [])
                    .accessibilityHint(NuclideSpeech.periodHint)
                    .help(NuclideSpeech.periodHint)
                    .designFrame(geometry.rowFrame(index))
            }

            Color.clear
                .accessibilityElement()
                .accessibilityLabel(NuclideSpeech.glyphLabel)
                .accessibilityIdentifier("nuclide.phase")
                .accessibilityValue(NuclideSpeech.glyph(reading, period: period))
                .accessibilityAdjustableAction { direction in
                    switch direction {
                    case .increment: model.step(by: 1)
                    case .decrement: model.step(by: -1)
                    @unknown default: break
                    }
                }
                .designFrame(geometry.glyphFrame)
                .allowsHitTesting(false)
        }
        .onScrollWheelStep { model.step(by: $0) }
    }
}

/// What VoiceOver says on the NUCLIDE screen, in the words it draws.
/// Fractonica only, in either mode.
enum NuclideSpeech {
    /// `Nuclide`: the figure's label.
    static var figureLabel: String { FractonicaKit.Unit.nuclide.name }

    /// `ε 3 of 13, ζ 2 of 7, η 5 of 11, θ 4 of 9, ι 2 of 4, Filling`.
    static func figure(_ reading: NuclideReading) -> String {
        guard !reading.periods.isEmpty else { return "" }
        let lines = reading.periods.map { "\($0.letter) \($0.place)" }
        return (lines + [reading.clearing ? "Clearing" : "Filling"]).joined(separator: ", ")
    }

    static let periodHint = "Shows its phase on the glyph"

    /// What a tap on the figure does.
    static func figureHint(_ figure: NuclideFigure) -> String {
        figure == .flower ? "Shows the Earth's path seen from the Moon" : "Shows the flower"
    }

    /// `The Earth from the Moon, cell 45, its path over the Nuclide`.
    static func sky(_ sky: NuclideSky?) -> String {
        guard let sky else { return "The Earth from the Moon" }
        return "The Earth from the Moon, cell \(NuclideSkyRenderer.cellText(sky.cell)), its path over the Nuclide"
    }

    /// `Phase`: the glyph's label.
    static let glyphLabel = "Phase"

    /// `ζ 7, 18 of 48, falling`.
    static func glyph(_ reading: NuclideReading, period: Int) -> String {
        guard reading.periods.indices.contains(period) else { return "" }
        let line = reading.periods[period]
        let states = NuclideRenderer.glyphStates
        let index = reading.glyphState(period: period, states: states)
        let state = ShimCoreGaps.quinaryState(index: index, strokes: NuclideRenderer.glyphStrokes)
        let way = state.derivative > 0 ? "rising" : state.derivative < 0 ? "falling" : "turning"
        return "\(line.letter) \(line.count), \(index + 1) of \(states), \(way)"
    }
}
