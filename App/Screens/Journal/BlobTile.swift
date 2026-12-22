import SwiftUI
import FractonicaRecords

/// One file of an entry: its picture where it is one and can be had, else an
/// empty frame with a word for what it is (`PHOTO`, `VIDEO`, `VOICE`, `FILE`).
struct BlobTile: View {
    let blob: BlobRef
    /// A video's still: its picture is shown, under a mark that says it plays.
    var poster: BlobRef?
    /// The whole picture (an opened entry) or a thumbnail (a tile).
    var large = false
    /// No word in an empty frame: something else is written over the tile.
    var wordless = false
    let scribe: Scribe

    @Environment(AppModel.self) private var model
    @State private var loaded: CGImage?

    var body: some View {
        let palette = scribe.palette
        let pictured = poster ?? blob
        let picture = loaded ?? model.journal.picture(pictured, large: large)
        let plays = BlobType.role(for: blob.type) == "video"
        // The tile keeps the size it is given: a picture that fills it is
        // laid over the plate and cut at the tile's edge.
        Rectangle()
            .fill(palette.plate)
            .overlay {
                if let picture {
                    Image(decorative: picture, scale: 1)
                        .resizable()
                        .aspectRatio(contentMode: large ? .fit : .fill)
                } else if !wordless {
                    scribe.engraved(BlobTile.word(blob), 6.2, palette.etch3)
                }
            }
            .overlay {
                if plays, picture != nil, !wordless { PlayMark(radius: scribe.length(large ? 24 : 11), palette: palette) }
            }
            .clipShape(RoundedRectangle(cornerRadius: scribe.length(3)))
            .overlay(RoundedRectangle(cornerRadius: scribe.length(3)).stroke(palette.etch2, lineWidth: picture == nil ? 1 : 0))
            .task(id: pictured.hash) {
                guard !model.drawsStill else { return }
                loaded = await model.journal.loadPicture(pictured, large: large)
            }
            .accessibilityLabel(BlobTile.word(blob).capitalized)
    }

    static func word(_ blob: BlobRef) -> String {
        switch BlobType.role(for: blob.type) {
        case "photo": return "Photo"
        case "video": return "Video"
        case "audio": return "Voice"
        default: return "File"
        }
    }

    /// Width over height of the file's picture, when the record says.
    static func shape(_ blob: BlobRef) -> CGFloat {
        guard let width = blob.width, let height = blob.height, width > 0, height > 0 else { return 4.0 / 3.0 }
        return CGFloat(width) / CGFloat(height)
    }
}

/// The mark on a video's still: a ring with a triangle, which says it plays.
struct PlayMark: View {
    let radius: CGFloat
    let palette: Palette

    var body: some View {
        ZStack {
            Circle().fill(palette.void.opacity(0.55))
            Circle().stroke(palette.bone, lineWidth: 1)
            Path { path in
                // A triangle about the centre, its point to the right.
                path.move(to: CGPoint(x: radius * 1.42, y: radius))
                path.addLine(to: CGPoint(x: radius * 0.78, y: radius * 0.62))
                path.addLine(to: CGPoint(x: radius * 0.78, y: radius * 1.38))
                path.closeSubpath()
            }
            .fill(palette.bone)
        }
        .frame(width: radius * 2, height: radius * 2)
        .accessibilityHidden(true)
    }
}
