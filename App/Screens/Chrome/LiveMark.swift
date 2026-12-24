import SwiftUI
import FractonicaInstruments

/// The line over the app's own screens: above the tabs on the phone, at the
/// lower right on the desktop.
struct LiveMark: View {
    @Environment(AppModel.self) private var model
    @Environment(\.designSpace) private var space
    @Environment(\.theme) private var theme

    var body: some View {
        if !model.live.live.isEmpty {
            let scribe = Scribe(theme, space), frame = ChromePlaces(layout: space.layout).liveLine
            LiveLine(words: LiveInstrument.words(model.live.live), scribe: scribe, open: { model.screen = .device }, stop: { model.live.stop() })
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
                LiveLine(words: LiveInstrument.words(live.live), scribe: Scribe(sheet: theme), stop: { live.stop() })
                    .padding(.horizontal, 20)
                    .frame(height: 44)
                    .background(theme.palette.void)
            }
        }
    }
}
