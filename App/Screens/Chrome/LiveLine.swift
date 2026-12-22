import SwiftUI

/// What streams to the hub now, and STOP: on every screen of the app while
/// anything does (PHONE-1 stage A, docs/design/phone-p1-stage-a.md, D3).
/// It stands still: nothing in it blinks.
struct LiveLine: View {
    let live: LiveModel
    let scribe: Scribe
    /// Opens DEVICE; `nil` over a screen that covers the app.
    var open: (() -> Void)?

    var body: some View {
        let palette = scribe.palette, words = LiveInstrument.words(live.live)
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
            Button { live.stop() } label: {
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

/// The line over the app's own screens: above the tabs on the phone, at the
/// lower right on the desktop.
struct LiveMark: View {
    @Environment(AppModel.self) private var model
    @Environment(\.designSpace) private var space
    @Environment(\.theme) private var theme

    var body: some View {
        if !model.live.live.isEmpty {
            let scribe = Scribe(theme, space), frame = ChromePlaces(layout: space.layout).liveLine
            LiveLine(live: model.live, scribe: scribe) { model.screen = .device }
                .padding(.horizontal, scribe.length(space.layout == .phone ? 20 : 12))
                .background(theme.palette.void)
                .designFrame(frame)
        }
    }
}

extension ChromePlaces {
    /// Between a screen's content and the tabs. Some lists reach under its
    /// upper part; they scroll.
    var liveLine: CGRect {
        layout == .phone ? CGRect(x: 0, y: 730, width: 393, height: 40) : CGRect(x: 853, y: 760, width: 392, height: 40)
    }
}

extension View {
    /// The live line under a screen that covers the app (the composer, the
    /// story camera, the code scanner), in a row of its own: it covers nothing.
    func carriesLiveLine(_ live: LiveModel, _ theme: Theme) -> some View {
        safeAreaInset(edge: .bottom, spacing: 0) {
            if !live.live.isEmpty {
                LiveLine(live: live, scribe: Scribe(sheet: theme))
                    .padding(.horizontal, 20)
                    .frame(height: 44)
                    .background(theme.palette.void)
            }
        }
    }
}
