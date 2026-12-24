#if os(iOS)
import SwiftUI
import FractonicaInstruments

/// The screen that is lent to the hub: its page over the whole glass, and at
/// the edges what is the app's (SCREEN-1, docs/design/screen-s1.md, S5). The big
/// app and Fractonica Device both show it.
struct ScreenStage<Way: View>: View {
    @ObservedObject var screen: ScreenModel
    @ObservedObject var live: LiveModel
    let scribe: Scribe
    /// The way out of it, at the upper right.
    @ViewBuilder let way: () -> Way

    /// How deep the upper edge is at the least, and the live line: a finger's height.
    private let edge: CGFloat = 44

    var body: some View {
        let palette = scribe.palette
        GeometryReader { box in
            let own = box.safeAreaInsets, isLive = !live.live.isEmpty
            let top = max(own.top, edge), bottom = isLive ? own.bottom + edge : 0
            ZStack {
                palette.void
                if let page = screen.hubPage {
                    ScreenView(page: page, edges: EdgeInsets(top: top, leading: 0, bottom: bottom, trailing: 0))
                        .opacity(screen.isThere ? 1 : 0)
                        .accessibilityIdentifier("screen.page")
                }
                if !screen.isThere { waits }
                VStack(spacing: 0) {
                    HStack(spacing: 0) {
                        Spacer(minLength: 0)
                        way()
                    }
                    .padding(.trailing, 16)
                    .frame(height: top)
                    Spacer(minLength: 0)
                    if isLive {
                        LiveLine(words: LiveInstrument.words(live.live), scribe: scribe, stop: { live.stop() })
                            .padding(.horizontal, 20)
                            .frame(height: edge)
                            .background(palette.void)
                            .padding(.bottom, own.bottom)
                            .background(palette.void)
                    }
                }
            }
            .ignoresSafeArea()
        }
        .ignoresSafeArea(.keyboard)
    }

    /// While the page is not there.
    private var waits: some View {
        VStack(spacing: scribe.length(10)) {
            scribe.engraved("Looking for the hub", 9, scribe.palette.ash)
            if let problem = screen.problem {
                scribe.letter(problem, 12, scribe.palette.ash)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .padding(.horizontal, 40)
        .accessibilityElement(children: .combine)
        .accessibilityIdentifier("screen.waits")
    }
}
#endif
