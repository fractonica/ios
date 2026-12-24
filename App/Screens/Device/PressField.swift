#if os(iOS)
import SwiftUI
import FractonicaEarlier
import UIKit

/// The button this device lends its hub: a field that is held down and let go.
/// What a press means is the hub's to say. The small app Fractonica Device
/// shows the same.
struct PressField: View {
    let isPressed: Bool
    let scribe: Scribe
    let press: (Bool) -> Void

    var body: some View {
        let palette = scribe.palette, shape = RoundedRectangle(cornerRadius: scribe.length(10))
        ZStack {
            shape.fill(palette.lumenDim.opacity(isPressed ? 0.35 : 0))
            shape.stroke(isPressed ? palette.lumen : palette.etch3, lineWidth: 1)
            scribe.engraved("Press", 11, isPressed ? palette.lumen : palette.ash)
            Touches(press: press)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Button")
        .accessibilityHint("Presses the button this device lends its hub")
        .accessibilityAddTraits(.isButton)
        .accessibilityIdentifier("device.press")
        .accessibilityAction {
            press(true)
            Task {
                try? await Task.pause(seconds: 0.12)
                press(false)
            }
        }
    }

    /// The touches as they come. SwiftUI's own gestures keep the first of them
    /// back for a moment, and may never tell of a press shorter than that.
    private struct Touches: UIViewRepresentable {
        let press: (Bool) -> Void

        func makeUIView(context: Context) -> Field { Field() }
        func updateUIView(_ field: Field, context: Context) { field.press = press }
        /// The page is left with a finger on the field.
        static func dismantleUIView(_ field: Field, coordinator: ()) { field.letGo() }
    }

    private final class Field: UIView {
        var press: (Bool) -> Void = { _ in }
        private var isHeld = false
        private let tap = UIImpactFeedbackGenerator(style: .light)

        override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent?) {
            guard !isHeld else { return }
            isHeld = true
            press(true)
            tap.impactOccurred()
        }

        override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent?) { letGo() }
        override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent?) { letGo() }

        func letGo() {
            guard isHeld else { return }
            isHeld = false
            press(false)
        }
    }
}
#endif
