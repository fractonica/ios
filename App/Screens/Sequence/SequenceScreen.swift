import SwiftUI
import FractonicaKit

/// SEQUENCE: the names of the Helions of a Nuclide (SPEC §15.7), Adam to
/// Jesus, on the rim of the LADDER's wheel, gathered in their seven ζ of
/// eleven. The wheel has no ends: past `Jesus · God`, the entry that closes
/// the circle (drawn in red), it goes on with Adam.
///
/// - **State**: the entry at the middle is `model.sequenceEntry`, a place on
///   the circle counted without end; until it is first turned the running
///   Helion is at the middle.
/// - **Gestures**: drag vertically to turn the wheel (it settles on an
///   entry, a flick carries on); tap a row to bring it to the middle; the
///   spine at the right scrubs over all the entries. On the Mac the scroll
///   wheel and ↑ ↓ ← → turn it.
/// - **Drawing**: `SequenceRenderer`, placed by `SequenceGeometry`.
/// - **Redraw**: the entries are read again only when the Nuclide or the
///   running Helion changes (the reading is a value the wheel compares).
struct SequenceScreen: View {
    @Environment(AppModel.self) private var model
    @Environment(\.designSpace) private var space

    var body: some View {
        SequenceWheel(reading: SequenceReading.read(model.clock, at: model.instant),
                      geometry: .standard(space.layout))
    }
}

/// The wheel with its gestures and its accessibility element.
private struct SequenceWheel: View {
    let reading: SequenceReading
    let geometry: SequenceGeometry

    @Environment(AppModel.self) private var model
    @Environment(\.designSpace) private var space
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    /// The place at the wheel's middle while it turns or settles; `nil`
    /// until the view has appeared (then the model's entry is shown).
    @State private var position: Double?
    @State private var drag: DragStart?

    private struct DragStart {
        var position: Double
        var point: CGPoint
        var moved = false
    }

    /// How far a finger may wander and still be a tap.
    private static let slop: CGFloat = 6

    /// The model's entry, or the running Helion before the wheel is turned.
    private var entry: Int { model.sequenceEntry ?? reading.running ?? 0 }

    var body: some View {
        let geometry = geometry, reading = reading, zone = model.timeZone
        let shown = LadderMotion(position: position ?? Double(entry), earth: model.mode == .earth ? 1 : 0)
        ZStack {
            PlateView(center: geometry.wheel.wheelCenter, firstRadius: 6)
            MotionCanvas(value: shown) { ink, motion in
                SequenceRenderer.draw(reading, geometry: geometry, position: motion.position, earth: motion.earth,
                                      zone: zone, in: &ink)
            }
            .animation(Motion.mode.animation(reduceMotion: reduceMotion), value: model.mode)

            Color.clear
                .contentShape(Path(geometry.wheelHitFrame).applying(space.transform))
                .gesture(turning)
                .accessibilityHidden(true)
            if let dial = geometry.dial {
                Color.clear
                    .contentShape(Path(dial.hitFrame).applying(space.transform))
                    .gesture(scrubbing)
                    .accessibilityHidden(true)
            } else {
                Color.clear
                    .contentShape(Path(geometry.wheel.spineHitFrame).applying(space.transform))
                    .gesture(scrubbing)
                    .accessibilityHidden(true)
            }

            spokenEntry
        }
        .onAppear {
            if model.sequenceEntry == nil { model.sequenceEntry = entry }
            if position == nil { position = Double(entry) }
        }
        .onChange(of: model.sequenceEntry) { _, new in
            // Moved from elsewhere (a key, the scroll wheel, VoiceOver): turn to it.
            guard drag == nil, let new else { return }
            settle(on: new)
        }
        .onScrollWheelStep { model.step(by: $0) }
    }

    // MARK: Turning the wheel

    private var turning: some Gesture {
        DragGesture(minimumDistance: 0, coordinateSpace: .local)
            .onChanged { value in
                let point = space.designPoint(value.location)
                var start = drag ?? DragStart(position: position ?? Double(entry), point: point)
                if abs(point.y - start.point.y) > SequenceWheel.slop || abs(point.x - start.point.x) > SequenceWheel.slop {
                    start.moved = true
                }
                drag = start
                guard start.moved else { return }
                // Dragging up brings the later entries to the middle.
                turn(to: start.position + Double((start.point.y - point.y) / geometry.wheel.pitch))
            }
            .onEnded { value in
                let point = space.designPoint(value.location)
                guard let start = drag else { return }
                drag = nil
                if start.moved {
                    // A flick carries the wheel on to where it would have stopped.
                    let predicted = space.designPoint(value.predictedEndLocation)
                    let carried = start.position + Double((start.point.y - predicted.y) / geometry.wheel.pitch)
                    settle(on: Int(carried.rounded()))
                } else {
                    settle(on: geometry.place(atY: point.y, position: start.position))
                }
            }
    }

    /// The spine (the dial on the desktop) scrubs: the entry under the
    /// finger, or in its direction from the dial's centre, comes to the
    /// middle, on the lap of the circle the wheel is on (it never spins
    /// round to get there).
    private var scrubbing: some Gesture {
        DragGesture(minimumDistance: 0, coordinateSpace: .local)
            .onChanged { value in
                let point = space.designPoint(value.location)
                let current = position ?? Double(entry)
                if drag == nil { drag = DragStart(position: current, point: point) }
                let count = Double(reading.entries.count)
                guard count > 0 else { return }
                let index = geometry.dial.map { $0.index(toward: point, count: reading.entries.count) }
                    ?? geometry.spineIndex(atY: point.y, count: reading.entries.count)
                let lap = (current / count).rounded(.down) * count
                let nearest = [lap - count, lap, lap + count].map { $0 + index }
                    .min { abs($0 - current) < abs($1 - current) } ?? index
                turn(to: nearest)
            }
            .onEnded { _ in
                drag = nil
                settle(on: model.sequenceEntry ?? entry)
            }
    }

    /// Follows the finger: the wheel is between entries, the model's entry
    /// is the nearest one.
    private func turn(to target: Double) {
        position = target
        let nearest = Int(target.rounded())
        if nearest != model.sequenceEntry { model.sequenceEntry = nearest }
    }

    /// Brings the entry at `place` to the middle and lets the wheel come to rest.
    private func settle(on place: Int) {
        if place != model.sequenceEntry { model.sequenceEntry = place }
        withAnimation(Motion.zoom.animation(reduceMotion: reduceMotion)) { position = Double(place) }
    }

    // MARK: Accessibility

    /// The entry at the middle is one adjustable element: swipe up or down to
    /// turn the wheel. In pure mode no Earth time is built or spoken.
    private var spokenEntry: some View {
        Color.clear
            .accessibilityElement()
            .accessibilityLabel(SequenceSpeech.label)
            .accessibilityIdentifier("sequence.entry")
            .accessibilityValue(SequenceSpeech.value(reading, at: entry, zone: model.mode == .earth ? model.timeZone : nil))
            .accessibilityAdjustableAction { direction in
                switch direction {
                case .increment: model.step(by: 1)
                case .decrement: model.step(by: -1)
                @unknown default: break
                }
            }
            .designFrame(geometry.focusFrame)
            .allowsHitTesting(false)
    }
}
