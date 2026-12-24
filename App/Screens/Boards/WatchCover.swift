import SwiftUI
import FractonicaClient
#if os(iOS)
import UIKit
#endif

/// A camera's picture over the whole screen, with what is said and pressed
/// over it. A press on it takes those away and brings them back.
///
/// A picture that is wider than it is high fills an upright phone lying on
/// its side, and with it the words and the buttons: the phone is turned to
/// look at it (its screens are upright only).
struct WatchCover: View {
    @Environment(AppModel.self) private var model
    @Environment(\.theme) private var theme
    let target: WatchTarget
    let close: () -> Void
    @State private var isBare = false

    var body: some View {
        FullDisplay { display, top in
            let turned = WatchCover.isTurned(model.watch.frame.image, on: display)
            let size = turned ? CGSize(width: display.height, height: display.width) : display
            ZStack {
                theme.palette.void
                if let board = model.fleet.board(target.board) {
                    let words = WatchWords.read(model.watch.state, of: .picture, board: board)
                    picture(words)
                        .frame(width: size.width, height: size.height)
                    if !isBare {
                        PictureFoot(palette: theme.palette, height: 170)
                        foot(board, words)
                            // Lying on its side, its left is the display's top, where the front camera is.
                            .padding(.leading, turned ? top : 0)
                            .padding(.trailing, turned ? 24 : 0)
                            .padding(.bottom, turned ? 8 : 30)
                            .frame(maxHeight: .infinity, alignment: .bottom)
                    }
                }
            }
            .frame(width: size.width, height: size.height)
            .rotationEffect(.degrees(turned ? 90 : 0))
        }
        .background(theme.palette.void.ignoresSafeArea())
        #if os(iOS)
        // No Earth clock over it (AGENTS.md, rule 3).
        .statusBarHidden(true)
        .persistentSystemOverlays(.hidden)
        #endif
    }

    /// Whether the picture lies on its side: only where the screen does not turn itself.
    static func isTurned(_ image: CGImage?, on display: CGSize) -> Bool {
        #if os(iOS)
        guard UIDevice.current.userInterfaceIdiom == .phone, let image else { return false }
        return image.width > image.height && display.height > display.width
        #else
        return false
        #endif
    }

    private func picture(_ words: WatchWords) -> some View {
        Button { isBare.toggle() } label: {
            ZStack {
                Color.clear
                if let image = model.watch.frame.image {
                    Image(decorative: image, scale: 1)
                        .resizable()
                        .aspectRatio(contentMode: .fit)
                        .opacity(words.isLive ? 1 : 0.35)
                }
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Picture of \(target.instrument)")
        .accessibilityValue(words.isLive ? "Live" : "Still")
        .accessibilityHint(isBare ? "Shows the buttons" : "Hides the buttons")
        .accessibilityIdentifier("watch.full")
    }

    private func foot(_ board: Board, _ words: WatchWords) -> some View {
        let scribe = Scribe(sheet: theme)
        return VStack(alignment: .leading, spacing: 4) {
            WatchOutcome(target: target, scribe: scribe, overPicture: true)
            HStack(spacing: 12) {
                WatchStanding(target: target, board: board, words: words, scribe: scribe)
                scribe.engraved(board.alias, 7.5, theme.palette.ash).lineLimit(1)
            }
            HStack(alignment: .top, spacing: 12) {
                EngravedButton(title: "Close", scribe: scribe, overPicture: true, identifier: "watch.close", action: close)
                WatchControls(target: target, board: board, words: words, scribe: scribe, overPicture: true)
            }
        }
        .padding(.horizontal, 20)
    }
}
