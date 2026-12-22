import SwiftUI
import FractonicaKit

/// The hero: the instrument for the model's focus at the model's instant,
/// with its motion, its gestures and its accessibility elements.
///
///     InstrumentView(metrics: .standard(space.layout))
///
/// - **Drawing**: `InstrumentRenderer`, on a `MotionCanvas`.
/// - **Centre**: the Earth seen from the Moon (``GlobeRenderer``), whole or
///   one half beside its mirror image (`model.centreEarth`).
/// - **Motion** (DESIGN.md §10): the zoom between focus levels, and the
///   cross-fades of the threshold ticks and the beads, see
///   ``InstrumentMotion``. With Reduce Motion they are cuts.
/// - **Gestures** (§8): pinch or two-finger rotate to change the scale, tap
///   the Earth to show its next view, tap the rest of the instrument to open
///   the lens on the focus (with the orrery, which NOW no longer draws: the
///   rest of the centre, and a counter ring focuses its level).
/// - **Accessibility**: the hero ring and the Earth are one element each
///   (with the orrery, each counter ring and the Sun's ring too), labelled
///   with their reading in the current mode.
struct InstrumentView: View {
    let metrics: InstrumentMetrics

    @Environment(AppModel.self) private var model
    @Environment(\.designSpace) private var space
    @Environment(\.displayScale) private var displayScale
    @Environment(\.theme) private var theme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    /// Where the zoom is on the ladder of levels; `nil` until the focus first changes.
    @State private var zoom: Double?
    @State private var thresholdFade = FadeClock()
    @State private var beadFade = FadeClock()
    @State private var motion = InstrumentMotion()
    @State private var previous: InstrumentSteps?
    /// The focus when a pinch or a rotation began.
    @State private var gestureBase: Level?
    /// What the pinch or the twist has moved the focus by (one of the two).
    @State private var twoFingers = TwoFingerSteps()

    var body: some View {
        let clock = model.clock, instant = model.instant, focus = model.focus
        let zone = model.timeZone, metrics = metrics
        let reading = InstrumentReading.read(clock, at: instant, focus: focus, depth: metrics.nestDepth)
        let geometry = InstrumentGeometry(metrics: metrics, focus: focus)
        let steps = InstrumentSteps(reading)
        let previous = previous
        let fades = (threshold: thresholdFade, bead: beadFade)
        // The Earth at the centre, made once a Flavon (GlobeRenderer).
        let globe = GlobeRenderer.image(clock, at: instant, picture: model.centreEarth, radius: geometry.earthRadius,
                                        pixelsPerPoint: space.scale * displayScale, theme: theme,
                                        ahead: model.isAtNow && !model.isTimeFrozen)

        var target = motion
        target.zoom = zoom ?? Double(focus.index)
        target.earth = model.mode == .earth ? 1 : 0

        return ZStack {
            MotionCanvas(value: target) { ink, motion in
                let low = Int(motion.zoom.rounded(.down))
                let part = motion.zoom - Double(low)
                if part < 0.002 || part > 0.998 || Level(low) == nil {
                    // Settled on one level: the still instrument with its cross-fades.
                    var blend = InstrumentRenderer.Blend.settled
                    blend.earth = motion.earth
                    if let previous, previous.focus == focus {
                        blend.previousQuarter = previous.quarter
                        blend.threshold = fades.threshold.progress(at: motion.threshold)
                        blend.bead = fades.bead.progress(at: motion.bead)
                    }
                    // Earth mode's marks hang on the Sun's ring, which only the orrery has.
                    let earth = motion.earth > 0 && metrics.showsOrrery
                        ? EarthLayer.read(reading, clock: clock, at: instant, zone: zone) : nil
                    InstrumentRenderer.draw(reading, geometry: geometry, earth: earth, blend: blend,
                                            centre: .earth(globe), in: &ink)
                } else {
                    // Between two levels: the coarser one swells past 1.37 R to
                    // become the innermost counter ring of the finer one.
                    InstrumentView.drawZoom(
                        clock: clock, instant: instant, low: low, part: part,
                        metrics: metrics, globe: reading.live == nil ? nil : globe, in: &ink
                    )
                }
            }
            .animation(Motion.mode.animation(reduceMotion: reduceMotion), value: model.mode)

            touchLayer(geometry: geometry)
            spokenElements(reading: reading, geometry: geometry)
        }
        .onChange(of: focus) { _, new in
            withAnimation(Motion.zoom.animation(reduceMotion: reduceMotion)) { zoom = Double(new.index) }
        }
        .onChange(of: steps) { old, new in
            stepped(from: old, to: new)
        }
    }

    // MARK: Motion

    /// The instrument half way between two focus levels: both drawn, scaled
    /// about the centre so that the coarser one's hero ring and the finer
    /// one's first counter ring coincide, and cross-faded. The Earth is not
    /// a level's: it stays, drawn once over both, its size and place passing
    /// from the one's to the other's.
    private static func drawZoom(
        clock: Catalogue, instant: Instant, low: Int, part: Double,
        metrics: InstrumentMetrics, globe: CGImage?, in ink: inout Ink
    ) {
        let ratio = Double(metrics.firstRingRadius / metrics.radius)
        var places: [(point: CGPoint, radius: CGFloat, weight: CGFloat)] = []
        for (index, opacity, exponent) in [(low, 1 - part, part), (low + 1, part, part - 1)] {
            guard let level = Level(index) else { continue }
            let reading = InstrumentReading.read(clock, at: instant, focus: level, depth: metrics.nestDepth)
            let geometry = InstrumentGeometry(metrics: metrics, focus: level)
            places.append((geometry.centrePoint, geometry.earthRadius, CGFloat(opacity)))
            ink.layer(opacity: opacity, scale: CGFloat(pow(ratio, exponent)), about: metrics.center) { layer in
                InstrumentRenderer.draw(reading, geometry: geometry, centre: .nothing, in: &layer)
            }
        }
        guard let globe, !places.isEmpty else { return }
        let weight = places.reduce(0) { $0 + $1.weight }
        guard weight > 0 else { return }
        let y = places.reduce(0) { $0 + $1.point.y * $1.weight } / weight
        let radius = places.reduce(0) { $0 + $1.radius * $1.weight } / weight
        GlobeRenderer.draw(globe, center: CGPoint(x: metrics.center.x, y: y), radius: radius, in: &ink)
    }

    /// Something changed in a step: remember what was shown and start the
    /// matching cross-fade. A change of focus is the zoom's business, and a
    /// focus finer than ι changes state faster than a fade lasts.
    private func stepped(from old: InstrumentSteps, to new: InstrumentSteps) {
        guard old.focus == new.focus, new.focus <= .preon else {
            previous = nil
            return
        }
        previous = old
        if old.quarter != new.quarter {
            let to = thresholdFade.advance()
            withAnimation(Motion.threshold.animation(reduceMotion: reduceMotion)) { motion.threshold = to }
        }
        if new.beads == old.beads + 1 {
            let to = beadFade.advance()
            withAnimation(Motion.bead.animation(reduceMotion: reduceMotion)) { motion.bead = to }
        }
    }

    // MARK: Gestures

    /// One transparent disc over the instrument that takes the taps, the
    /// pinch and the rotation.
    private func touchLayer(geometry: InstrumentGeometry) -> some View {
        let reach = geometry.outerRadius + 8
        return Color.clear
            .contentShape(Circle())
            .designFrame(center: metrics.center, radius: reach)
            .onTapGesture(coordinateSpace: .local) { location in
                // A placed view fills its parent, so "local" is the screen.
                let point = space.designPoint(location)
                let radius = hypot(point.x - metrics.center.x, point.y - metrics.center.y)
                let earth = geometry.centrePoint
                if model.isInCatalogue,
                   hypot(point.x - earth.x, point.y - earth.y) <= geometry.earthRadius + InstrumentView.earthTapSlack {
                    model.showNextCentreEarth()
                } else if radius < geometry.bezelRadius || !metrics.showsOrrery {
                    model.openLens()
                } else if let ring = geometry.ring(atRadius: radius) {
                    model.setFocus(ring)
                }
            }
            .gesture(SimultaneousGesture(
                MagnifyGesture()
                    .onChanged { value in
                        // One level per factor of 1.37: the ratio between the
                        // hero ring and the first counter ring.
                        twoFingers.pinch(magnification: Double(value.magnification),
                                         ratio: Double(metrics.firstRingRadius / metrics.radius))
                        applyGesture()
                    }
                    .onEnded { _ in endGesture() },
                RotateGesture()
                    .onChanged { value in
                        // The limb turns with the fingers: one letter per step.
                        twoFingers.twist(degrees: value.rotation.degrees, step: Double(metrics.limbStepDegrees))
                        applyGesture()
                    }
                    .onEnded { _ in endGesture() }
            ))
            .accessibilityHidden(true)
    }

    /// How far outside the Earth's disc a tap still turns it, in design points.
    static let earthTapSlack: CGFloat = 4

    private func applyGesture() {
        let base = gestureBase ?? model.focus
        if gestureBase == nil { gestureBase = base }
        if let level = Level(base.index + twoFingers.steps) {
            model.setFocus(level)
        } else {
            model.setFocus(twoFingers.steps > 0 ? Level.all[Level.count - 1] : .alpha)
        }
    }

    private func endGesture() {
        gestureBase = nil
        twoFingers = TwoFingerSteps()
    }

    // MARK: Accessibility

    /// One element per ring, placed where the ring's planet (or the hero's
    /// centre) is. Pure mode passes no zone, so nothing Earthly is spoken.
    private func spokenElements(reading: InstrumentReading, geometry: InstrumentGeometry) -> some View {
        let zone: TimeZone? = model.mode == .earth ? model.timeZone : nil
        let now = NowReading.read(model.clock, at: model.instant, focus: model.focus)
        // Accessibility modifiers come before `.designFrame`: a placed view
        // fills its parent, and the element must be the small rectangle.
        return ZStack {
            Color.clear
                .accessibilityElement()
                .accessibilityLabel(InstrumentSpeech.heroLabel(reading))
                .accessibilityValue(InstrumentSpeech.heroValue(reading, outOfCatalogue: now.outOfCatalogue, zone: zone))
                .accessibilityHint("Opens the lens")
                .accessibilityAddTraits(.isButton)
                .accessibilityAction { model.openLens() }
                .designFrame(center: metrics.center,
                             radius: metrics.showsOrrery ? geometry.bezelRadius : geometry.outerRadius)

            ForEach(metrics.showsOrrery ? reading.counters : [], id: \.level) { counter in
                Color.clear
                    .accessibilityElement()
                    .accessibilityLabel(InstrumentSpeech.counterLabel(counter))
                    .accessibilityValue(InstrumentSpeech.counterValue(counter, outOfCatalogue: now.outOfCatalogue))
                    .accessibilityAddTraits(.isButton)
                    .accessibilityAction { model.setFocus(counter.level) }
                    .designFrame(center: planet(counter.live?.cycle.phase.value, radius: geometry.ringRadii[counter.level.index]), radius: 14)
            }

            if reading.live != nil {
                Color.clear
                    .accessibilityElement()
                    .accessibilityLabel("The Earth from the Moon")
                    .accessibilityIdentifier("now.earth")
                    .accessibilityValue(model.centreEarth.spoken)
                    .accessibilityHint("Shows the next view")
                    .accessibilityAddTraits(.isButton)
                    .accessibilityAction { model.showNextCentreEarth() }
                    .designFrame(center: geometry.centrePoint, radius: geometry.earthRadius)
            }

            if metrics.showsOrrery, reading.showsSunRing {
                Color.clear
                    .accessibilityElement()
                    .accessibilityLabel(InstrumentSpeech.sunLabel)
                    .accessibilityValue(InstrumentSpeech.sunValue(now, zone: zone))
                    .designFrame(center: planet(reading.live?.sun?.sync.phase.value, radius: geometry.sunRadius), radius: 14)
            }
        }
        .allowsHitTesting(false)
    }

    /// Where a ring's planet is (12 o'clock when the ring is engraved).
    private func planet(_ phase: Double?, radius: CGFloat?) -> CGPoint {
        metrics.center.polar(radius ?? metrics.firstRingRadius, -CGFloat.pi / 2 + CGFloat(phase ?? 0) * 2 * .pi)
    }
}
