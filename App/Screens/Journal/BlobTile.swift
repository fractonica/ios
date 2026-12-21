import SwiftUI
import FractonicaRecords

/// One file of an entry: its picture where it is one and can be had, else an
/// empty frame with a word for what it is (`PHOTO`, `VIDEO`, `VOICE`, `FILE`).
struct BlobTile: View {
    let blob: BlobRef
    /// The whole picture (an opened entry) or a thumbnail (a tile).
    var large = false
    /// No word in an empty frame: something else is written over the tile.
    var wordless = false
    let scribe: Scribe

    @Environment(AppModel.self) private var model
    @State private var loaded: CGImage?

    var body: some View {
        let palette = scribe.palette
        let picture = loaded ?? model.journal.picture(blob, large: large)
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
            .clipShape(RoundedRectangle(cornerRadius: scribe.length(3)))
            .overlay(RoundedRectangle(cornerRadius: scribe.length(3)).stroke(palette.etch2, lineWidth: picture == nil ? 1 : 0))
            .task(id: blob.hash) {
                guard !model.drawsStill else { return }
                loaded = await model.journal.loadPicture(blob, large: large)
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
