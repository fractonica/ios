import SwiftUI

/// The name this device shows while someone looks for it (`fr identify`, the
/// dashboard, another app): over whatever is on screen, still, for a while.
/// The small app Fractonica Device shows the same.
struct IdentityCard: View {
    let name: String?
    let scribe: Scribe
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        let palette = scribe.palette
        ZStack {
            if let name {
                VStack(spacing: scribe.length(8)) {
                    scribe.engraved("This is", 8, palette.ash)
                    scribe.letter(name, 26, palette.lumen).lineLimit(1).minimumScaleFactor(0.5)
                }
                .padding(.horizontal, scribe.length(30))
                .padding(.vertical, scribe.length(20))
                .background(RoundedRectangle(cornerRadius: scribe.length(10)).fill(palette.void))
                .overlay(RoundedRectangle(cornerRadius: scribe.length(10)).stroke(palette.lumenDim, lineWidth: 1))
                .padding(.horizontal, scribe.length(30))
                .accessibilityElement(children: .ignore)
                .accessibilityLabel("This is \(name)")
                .accessibilityIdentifier("identity")
                .transition(.opacity)
            }
        }
        .allowsHitTesting(false)
        .animation(Motion.screen.animation(reduceMotion: reduceMotion), value: name)
    }
}
