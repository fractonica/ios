import FractonicaRecords

/// One file of an entry as it is shown: a video comes with its still, and
/// a still is not shown on its own.
struct ShownBlob: Hashable, Sendable {
    let blob: BlobRef
    /// A video's still (the blob its `poster` names), when the entry lists it.
    let poster: BlobRef?

    var isVideo: Bool { BlobType.role(for: blob.type) == "video" }
    var isVoice: Bool { BlobType.role(for: blob.type) == "audio" }

    /// Which camera's it is, or what kind of copy, when its name says so:
    /// `front`, `back`, a time-lapse's camera, `reversed`. The oldest entries
    /// add the Flavon it was taken at (`front@-1`), which is left out, and a
    /// story's own name (`reel`, `call`) says nothing.
    var caption: String? {
        guard let name = blob.name?.split(separator: "@").first.map(String.init), !name.isEmpty, name != "reel", name != "call",
              !name.contains(".")
        else { return nil }
        return name
    }
}

extension Array where Element == BlobRef {
    /// The files to show, in their order: each video with its still, and no
    /// still by itself (role `poster`, or named by a video as its own).
    var shown: [ShownBlob] {
        let stills = Set(compactMap(\.poster))
        return filter { $0.role != "poster" && !stills.contains($0.hash) }.map { blob in
            ShownBlob(blob: blob, poster: blob.poster.flatMap { hash in first { $0.hash == hash } })
        }
    }

    /// Without `blob`, and without its still if it is a video's.
    func removing(_ blob: BlobRef) -> [BlobRef] {
        filter { $0.hash != blob.hash && $0.hash != blob.poster }
    }
}
