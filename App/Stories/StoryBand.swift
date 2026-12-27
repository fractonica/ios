import SwiftUI
import FractonicaKit

/// What a story's picture says of its moment: the Helion's name and two
/// lines of the core's (docs/design/tabs-alarms-stories.md, D26). Fractonica
/// only, in both modes: a file leaves the app.
struct StoryReading: Hashable, Sendable {
    /// `Jesse`: the running Helion's name; empty where it has none.
    let name: String
    /// `δ#2 ε#7`
    let date: String
    /// `34η 29ι 8λ 41ν`: the moment to the Blink.
    let time: String

    /// The lines at `instant`; `nil` outside the catalogue.
    static func read(_ clock: Catalogue, at instant: Instant) -> StoryReading? {
        guard let date = try? clock.date(at: instant) else { return nil }
        return StoryReading(
            name: date.helionName ?? "",
            date: date.text(.shortLetters, finest: .nuclide),
            time: [Unit.helion, .preon, .flavon, .blink].map { date.term($0) }.joined(separator: " "))
    }
}

/// The frame of a story, in points, 360 across: a black strip with the
/// mirrored Earth and the moment, and under it two squares, the front
/// camera's and the back one's (the owner, 2026-12-23). The same on every
/// device: the cameras can be turned while a story runs, and its shape is one.
enum StoryFrame {
    static let width: CGFloat = 360
    /// The strip's height.
    static let strip: CGFloat = 84
    static let size = CGSize(width: width, height: strip + 2 * width)
    /// The pixels a story is filmed at: three to a point, each square 1080 a
    /// side, as a camera gives it.
    static let pixels = (width: 1080, height: 2412)
    /// The pixels this device films at. A Mac's camera lies on its side: the
    /// story's narrow picture is cut from the middle of it, 540 across of its
    /// 1080 lines, and two pixels to a point hold all of that.
    #if os(macOS)
    static let filmed = (width: 720, height: 1608)
    #else
    static let filmed = pixels
    #endif
    /// The radius of each disc of the mirrored Earth.
    static let earth: CGFloat = 32
    /// How far the two discs stand from the picture's edges.
    static let margin: CGFloat = 12

    /// How much of a picture `height` tall is the strip.
    static func strip(of height: CGFloat) -> CGFloat { (height * strip / size.height).rounded() }

    /// Where a picture of shape `picture` lies on a display whose front
    /// camera takes the uppermost `top` of it. A story of this shape lies
    /// whole under the camera. Any other (the first ones had the shape of a
    /// screen) lies whole and in the middle, or over all of the display where
    /// next to nothing of it is lost.
    static func place(_ picture: CGSize, on display: CGSize, top: CGFloat = 0) -> CGRect {
        guard picture.width > 0, picture.height > 0, display.width > 0, display.height > top else { return CGRect(origin: .zero, size: display) }
        let hasStrip = abs(picture.height / picture.width - size.height / size.width) < 0.01
        let free = hasStrip ? CGRect(x: 0, y: top, width: display.width, height: display.height - top) : CGRect(origin: .zero, size: display)
        let across = free.width / picture.width, down = free.height / picture.height
        let covers = !hasStrip && max(across, down) / min(across, down) < 1.03
        let scale = covers ? max(across, down) : min(across, down)
        let shown = CGSize(width: picture.width * scale, height: picture.height * scale)
        return CGRect(x: free.midX - shown.width / 2, y: free.midY - shown.height / 2, width: shown.width, height: shown.height)
    }

    /// A moment `seconds` into a story that began at `start`: the same
    /// timeline in the system's unit, not Fractonica arithmetic.
    static func moment(_ start: Instant, after seconds: Double) -> Instant {
        Instant(microseconds: start.microseconds + Int64((seconds * 1_000_000).rounded()))
    }
}

/// The Earth seen from the Moon as the core's mirror pair: its left half
/// beside its own mirror image, and its right half beside its own.
struct StoryEarths: @unchecked Sendable {
    let left: CGImage?
    let right: CGImage?
}

/// The strip at a story's top: the mirrored Earth at the moment shown, one
/// disc at each side, and between them the Helion's name, the date and the
/// running time, on black (D25, D26, D27; the pair and the name are the
/// owner's, 2026-12-21, the strip 2026-12-23). One view for the camera's
/// live picture and for the file (``StoryOverlay``), so both show the same.
struct StoryBand: View {
    let reading: StoryReading
    let earths: StoryEarths
    let theme: Theme

    var body: some View {
        let scribe = Scribe(sheet: theme), palette = theme.palette
        HStack(spacing: 0) {
            disc(earths.left)
            VStack(spacing: 2) {
                if !reading.name.isEmpty {
                    scribe.letter(reading.name, 21, palette.bone, weight: theme.type.readingWeight)
                        .lineLimit(1)
                        .minimumScaleFactor(0.6)
                }
                scribe.value(reading.date, 11.5, digits: palette.bone, letters: palette.ash)
                scribe.value(reading.time, 15.5, digits: palette.bone, letters: palette.ash)
                    .lineLimit(1)
                    .minimumScaleFactor(0.8)
            }
            .frame(maxWidth: .infinity)
            disc(earths.right)
        }
        .padding(.horizontal, StoryFrame.margin)
        .frame(width: StoryFrame.width, height: StoryFrame.strip)
        .background(palette.void)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Moment")
        .accessibilityValue([reading.name, reading.date, reading.time].filter { !$0.isEmpty }.joined(separator: ", "))
        .accessibilityIdentifier("story.moment")
    }

    /// One disc; the place is kept where the core has no view, so that the
    /// lines stay in the middle.
    private func disc(_ image: CGImage?) -> some View {
        let side = GlobeRenderer.box * StoryFrame.earth
        return ZStack {
            if let image {
                Image(decorative: image, scale: 1)
                    .resizable()
                    .interpolation(.high)
            }
        }
        .frame(width: side, height: side)
    }
}

/// The strip as a picture, for the file: drawn once for each reading (a
/// reading lasts a Blink, about nine frames).
@MainActor
enum StoryOverlay {
    /// The mirrored Earth at a moment: one pair for each Flavon, in which it
    /// turns a twelfth of a degree (`GlobeRenderer` keeps them).
    static func earths(_ clock: Catalogue, at moment: Instant, theme: Theme) -> StoryEarths {
        func disc(_ picture: CentreEarth) -> CGImage? {
            GlobeRenderer.image(clock, at: moment, picture: picture, radius: StoryFrame.earth, pixelsPerPoint: 6, theme: theme)
        }
        return StoryEarths(left: disc(.leftHalf), right: disc(.rightHalf))
    }

    /// The strip for a picture of `picture` pixels: as wide as it, by the
    /// strip's height at that scale.
    static func image(_ reading: StoryReading, earths: StoryEarths, theme: Theme, picture: CGSize) -> CGImage? {
        let size = CGSize(width: StoryFrame.width, height: StoryFrame.strip)
        let renderer = ImageRenderer(content: StoryBand(reading: reading, earths: earths, theme: theme))
        renderer.proposedSize = ProposedViewSize(size)
        return SnapshotRunner.rasterize(renderer, size: size, scale: picture.width / StoryFrame.width)
    }
}
