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

/// The frame of a story, in points: 360 across, and as tall as its shape
/// makes it. A story is filmed in the shape of the phone's own screen, so
/// that it fills it both when it is filmed and when it is played (the owner,
/// 2026-12-22); elsewhere it is the usual 9 by 16. What lies over the picture
/// is laid out in it, and drawn at whatever scale the picture has.
struct StoryFrame: Equatable, Sendable {
    /// The usual shape: 1080 × 1920 pixels, three to a point.
    static let standard = StoryFrame(picture: CGSize(width: 1080, height: 1920))
    static let width: CGFloat = 360
    let height: CGFloat
    /// How far down the band's lines begin: a screen that is taller than 9 by
    /// 16 has its front camera in the picture's top.
    let top: CGFloat

    /// The frame of a picture of this shape.
    init(picture: CGSize) {
        height = StoryFrame.width * picture.height / max(picture.width, 1)
        top = height > 700 ? 50 : 0
    }

    var size: CGSize { CGSize(width: StoryFrame.width, height: height) }
    /// The height of the soft dark band at the top that the Earth and the
    /// lines stand on.
    var band: CGFloat { top + 116 }
    /// The radius of each disc of the mirrored Earth.
    static let earth: CGFloat = 32
    /// How far the two discs stand from the picture's edges.
    static let margin: CGFloat = 12

    /// The pixels a story is filmed at on a display `size` large: 1920 tall,
    /// as a camera gives them, and as narrow as a phone's own screen. No
    /// other display lends a story its shape.
    static func pixels(display size: CGSize, isPhone: Bool) -> (width: Int, height: Int) {
        guard isPhone, size.width > 0 else { return (1080, 1920) }
        let shape = min(max(size.height / size.width, 16.0 / 9.0), 2.2)
        // An even number: HEVC knows no other.
        return (2 * Int((960 / shape).rounded()), 1920)
    }

    /// Where a picture of shape `picture` lies on a display: whole and in the
    /// middle, or over all of it where next to nothing of it is lost.
    static func place(_ picture: CGSize, on display: CGSize) -> CGRect {
        guard picture.width > 0, picture.height > 0, display.width > 0, display.height > 0 else { return CGRect(origin: .zero, size: display) }
        let across = display.width / picture.width, down = display.height / picture.height
        let scale = max(across, down) / min(across, down) < 1.03 ? max(across, down) : min(across, down)
        let size = CGSize(width: picture.width * scale, height: picture.height * scale)
        return CGRect(x: (display.width - size.width) / 2, y: (display.height - size.height) / 2, width: size.width, height: size.height)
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

/// What lies over a story's picture, across its top: the mirrored Earth at
/// the story's moment, one disc at each side, and between them the Helion's
/// name, the date and the running time, on a soft dark band so that they
/// read over any picture (D25, D26, D27; the pair and the name are the
/// owner's, 2026-12-21). One view for the camera's live picture and for the
/// file (``StoryOverlay``), so both show the same.
struct StoryBand: View {
    let reading: StoryReading
    let earths: StoryEarths
    let theme: Theme
    var frame = StoryFrame.standard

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
        .padding(.top, frame.top + 10)
        .frame(width: StoryFrame.width, height: frame.band, alignment: .top)
        .background(
            LinearGradient(
                stops: [
                    .init(color: palette.void.opacity(0.88), location: 0), .init(color: palette.void.opacity(0.76), location: 0.68),
                    .init(color: palette.void.opacity(0), location: 1),
                ],
                startPoint: .top, endPoint: .bottom))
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

/// The band as a picture, for the file: drawn once for each reading (a
/// reading lasts a Blink, about nine frames).
@MainActor
enum StoryOverlay {
    /// The mirrored Earth for a story that begins at `start`: one pair for
    /// the whole story (it lasts three Flavons; the Earth turns a quarter of
    /// a degree in them).
    static func earths(_ clock: Catalogue, at start: Instant, theme: Theme) -> StoryEarths {
        func disc(_ picture: CentreEarth) -> CGImage? {
            GlobeRenderer.image(clock, at: start, picture: picture, radius: StoryFrame.earth, pixelsPerPoint: 6, theme: theme)
        }
        return StoryEarths(left: disc(.leftHalf), right: disc(.rightHalf))
    }

    /// The band for a picture of `picture` pixels: as wide as it, by the
    /// band's height at that scale, clear where nothing is drawn.
    static func image(_ reading: StoryReading, earths: StoryEarths, theme: Theme, picture: CGSize) -> CGImage? {
        let frame = StoryFrame(picture: picture), scale = picture.width / StoryFrame.width
        let size = CGSize(width: StoryFrame.width, height: frame.band)
        let renderer = ImageRenderer(content: StoryBand(reading: reading, earths: earths, theme: theme, frame: frame))
        renderer.proposedSize = ProposedViewSize(size)
        return SnapshotRunner.rasterize(renderer, size: size, scale: scale)
    }
}
