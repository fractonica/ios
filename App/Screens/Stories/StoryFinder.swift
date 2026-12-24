import SwiftUI
import FractonicaKit

/// The soft dark ground that words and buttons stand on over a picture, at
/// its foot (the strip at its top is black, ``StoryBand``).
struct PictureFoot: View {
    let palette: Palette
    var height = PictureFoot.height
    static let height: CGFloat = 250

    var body: some View {
        LinearGradient(
            stops: [
                .init(color: palette.void.opacity(0), location: 0), .init(color: palette.void.opacity(0.62), location: 0.45),
                .init(color: palette.void.opacity(0.84), location: 1),
            ],
            startPoint: .top, endPoint: .bottom)
            .frame(height: height)
            .frame(maxHeight: .infinity, alignment: .bottom)
            .allowsHitTesting(false)
            .accessibilityHidden(true)
    }
}

extension View {
    /// What a picture over the whole screen is to VoiceOver: an element that
    /// ends above the buttons at its foot, so that they are found under a
    /// finger. Touches go through it to the picture.
    func speaksForPicture(foot: CGFloat = PictureFoot.height) -> some View {
        frame(maxWidth: .infinity, maxHeight: .infinity)
            .accessibilityElement()
            .accessibilityAddTraits(.isButton)
            .padding(.bottom, foot)
            .allowsHitTesting(false)
    }
}

/// Lays its content over the whole display, and tells it how large that is
/// and how much of its top the device keeps for itself (its front camera).
struct FullDisplay<Content: View>: View {
    @ViewBuilder let content: (_ display: CGSize, _ top: CGFloat) -> Content

    var body: some View {
        GeometryReader { box in
            let edges = box.safeAreaInsets
            let display = CGSize(
                width: box.size.width + edges.leading + edges.trailing, height: box.size.height + edges.top + edges.bottom)
            content(display, edges.top)
                .frame(width: display.width, height: display.height)
                .offset(x: -edges.leading, y: -edges.top)
        }
    }
}

#if os(iOS)
/// What is filmed, under the phone's own camera and as large as it goes,
/// with the strip over it as it is written into the file. The buttons are
/// laid over it by the screen that shows it: the story camera, or a node's
/// call.
struct StoryFinder: View {
    @Environment(AppModel.self) private var model
    @Environment(\.theme) private var theme
    let stage: StoryStage
    /// The cameras' picture stands here: they run, or have just come to rest.
    let isSeen: Bool
    /// The cameras rest: their last picture stands darkened under the words.
    var isResting = false
    let hasBand: Bool
    /// The moment the strip tells.
    let moment: @MainActor () -> Instant
    /// A press on the picture, in its upper half or its lower one.
    var press: ((_ upper: Bool) -> Void)?
    var doublePress: (() -> Void)?

    var body: some View {
        FullDisplay { display, top in
            let place = StoryFrame.place(StoryFrame.size, on: display, top: top)
            ZStack(alignment: .topLeading) {
                theme.palette.void
                if isSeen {
                    StoryPicture(stage: stage)
                        .opacity(isResting ? 0.35 : 1)
                        .contentShape(Rectangle())
                        .modifier(Presses(middle: middle * place.height, isOn: !isResting, press: press, double: doublePress))
                        .frame(width: place.width, height: place.height)
                        .offset(x: place.minX, y: place.minY)
                }
                if hasBand {
                    TimelineView(.periodic(from: .now, by: 0.1)) { _ in
                        let at = moment(), scale = place.width / StoryFrame.width
                        if let reading = StoryReading.read(model.clock, at: at) {
                            StoryBand(reading: reading, earths: StoryOverlay.earths(model.clock, at: at, theme: theme), theme: theme)
                                .scaleEffect(scale, anchor: .topLeading)
                                .frame(width: place.width, height: StoryFrame.strip * scale, alignment: .topLeading)
                                .offset(x: place.minX, y: place.minY)
                        }
                    }
                    .allowsHitTesting(false)
                }
                PictureFoot(palette: theme.palette)
            }
        }
    }

    /// Where the lower square begins, of the picture's height.
    private var middle: CGFloat { (StoryFrame.strip + StoryFrame.width) / StoryFrame.size.height }

    /// Where the picture is pressed. It stays the same view when the cameras
    /// come to rest, and so keeps their last picture.
    private struct Presses: ViewModifier {
        let middle: CGFloat
        let isOn: Bool
        let press: ((Bool) -> Void)?
        let double: (() -> Void)?

        func body(content: Content) -> some View {
            if let press {
                content
                    .gesture(SpatialTapGesture().onEnded { if isOn { press($0.location.y < middle) } })
            } else if let double {
                content.onTapGesture(count: 2) { if isOn { double() } }
            } else {
                content
            }
        }
    }
}
#endif
