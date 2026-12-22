import SwiftUI

/// How far a swipe back has moved the screen in front. While it moves, the
/// screen behind is drawn under it.
struct BackSwipe: Equatable {
    /// View points, 0 at rest.
    var travel: CGFloat = 0
    var isMoving = false
    /// How far behind the finger the screen underneath lies, as a part of
    /// the width: it slides in as the one in front slides out.
    static let lag: CGFloat = 0.3
    /// The strip at the screen's left edge a swipe begins in: the empty
    /// margin of every screen.
    static let edge: CGFloat = 18

    /// Where the screen underneath stands.
    func behind(width: CGFloat) -> CGFloat { (travel - width) * BackSwipe.lag }

    /// Whether a swipe let go here goes back: past a third of the width, or
    /// thrown past half of it.
    static func leaves(travel: CGFloat, thrown: CGFloat, width: CGFloat) -> Bool {
        travel > 0 && thrown > travel * 0.5 && (travel > width / 3 || thrown > width / 2)
    }
}

#if os(iOS)
/// The strip along the left edge that a swipe back begins in, as on every
/// screen of the system (the owner, 2026-12-21). The screen follows the
/// finger; let go early, it returns.
struct BackEdge: View {
    @Binding var swipe: BackSwipe
    let width: CGFloat
    /// Whether the screen leaves when the swipe is let go far enough. A
    /// screen with something to ask first answers no here and asks.
    var allows: () -> Bool = { true }
    let go: () -> Void
    @GestureState private var isHeld = false
    @State private var isSettling = false

    var body: some View {
        Color.clear
            .frame(width: BackSwipe.edge)
            .frame(maxHeight: .infinity)
            .contentShape(Rectangle())
            .gesture(
                DragGesture(minimumDistance: 6, coordinateSpace: .global)
                    .updating($isHeld) { _, held, _ in held = true }
                    .onChanged { drag in
                        guard !isSettling else { return }
                        swipe.isMoving = true
                        swipe.travel = min(max(drag.translation.width, 0), width)
                    }
                    .onEnded { drag in
                        let leaves = BackSwipe.leaves(
                            travel: drag.translation.width, thrown: drag.predictedEndTranslation.width, width: width)
                        settle(leaves && allows())
                    })
            // The system took the touch away: the screen returns.
            .onChange(of: isHeld) { _, held in
                if !held, swipe.isMoving { settle(false) }
            }
            .accessibilityHidden(true)
    }

    private func settle(_ leaves: Bool) {
        guard !isSettling, swipe.isMoving else { return }
        isSettling = true
        withAnimation(.easeOut(duration: 0.2)) {
            swipe.travel = leaves ? width : 0
        } completion: {
            // The screen behind is in its place already: no cross-fade.
            var still = Transaction()
            still.disablesAnimations = true
            withTransaction(still) {
                if leaves { go() }
                swipe = BackSwipe()
            }
            isSettling = false
        }
    }
}

/// A screen that covers the whole display (the composer, the cameras) and
/// is left by the same swipe, with what it covers seen under it.
private struct LeavesBySwipe: ViewModifier {
    @Environment(\.theme) private var theme
    let isOn: Bool
    let allows: () -> Bool
    let go: () -> Void
    @State private var swipe = BackSwipe()
    @State private var width: CGFloat = 0

    func body(content: Content) -> some View {
        ZStack {
            theme.palette.void.ignoresSafeArea()
            content
        }
        .overlay(alignment: .leading) {
            if isOn || swipe.isMoving {
                BackEdge(swipe: $swipe, width: width, allows: allows, go: go).ignoresSafeArea()
            }
        }
        .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { width = $0 }
        .offset(x: swipe.travel)
        // The cover paints its own ground, so that a swipe uncovers what is under it.
        .presentationBackground(.clear)
    }
}

extension View {
    /// Leaves a full-screen cover by a swipe from the left edge.
    /// - Parameters:
    ///   - isOn: off while leaving would lose what runs (a filming).
    ///   - allows: asked when the swipe is let go; `false` keeps the screen.
    func leavesBySwipe(_ isOn: Bool = true, allows: @escaping () -> Bool = { true }, go: @escaping () -> Void) -> some View {
        modifier(LeavesBySwipe(isOn: isOn, allows: allows, go: go))
    }
}
#endif
