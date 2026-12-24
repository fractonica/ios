import SwiftUI

/// What streams to the hub now, and STOP: on every screen of the app while
/// anything does (PHONE-1 stage A, docs/design/phone-p1-stage-a.md, D3).
/// It stands still: nothing in it blinks. The small app Fractonica Device shows
/// the same line.
struct LiveLine: View {
    /// What is live, in words (`LiveInstrument.words`).
    let words: [String]
    let scribe: Scribe
    /// Opens DEVICE; `nil` where there is nothing to open.
    var open: (() -> Void)?
    let stop: () -> Void

    var body: some View {
        let palette = scribe.palette
        HStack(spacing: 0) {
            Button { open?() } label: {
                HStack(spacing: scribe.length(8)) {
                    Circle().fill(palette.now).frame(width: scribe.length(6), height: scribe.length(6))
                    ForEach(words, id: \.self) { scribe.engraved($0, 7.5, palette.bone) }
                }
                .frame(maxHeight: .infinity)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .allowsHitTesting(open != nil)
            .accessibilityElement(children: .ignore)
            .accessibilityLabel("Live to the hub")
            .accessibilityValue(words.joined(separator: ", "))
            .accessibilityAddTraits(open == nil ? .isStaticText : .isButton)
            .accessibilityIdentifier("live.words")
            Spacer(minLength: scribe.length(20))
            Button(action: stop) {
                scribe.engraved("Stop", 7.5, palette.lumen)
                    .padding(.horizontal, scribe.length(12))
                    .frame(height: scribe.length(22))
                    .overlay(Capsule().stroke(palette.lumenDim, lineWidth: 1))
                    .padding(.leading, scribe.length(16))
                    .frame(maxHeight: .infinity)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Stop what is live")
            .accessibilityIdentifier("live.stop")
        }
        .lineLimit(1)
    }
}
