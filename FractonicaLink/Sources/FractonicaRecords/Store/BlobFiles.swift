import Foundation

/// The files of records, on this device: each named by the SHA-256 of its bytes, as on a hub
/// (spec 12 §12.5).
///
/// Two folders. `root` holds what was made here and must not be lost. `cache` holds what a
/// hub can give again: originals fetched to be looked at, and thumbnails. The system may empty
/// `cache`; nothing breaks when it does.
public struct BlobFiles: Sendable, Hashable {
    public let root: URL
    public let cache: URL

    public init(root: URL, cache: URL) {
        self.root = root
        self.cache = cache
    }

    private func name(_ hash: String, _ type: String) -> String {
        "\(hash.prefix(2))/\(hash).\(BlobType.fileExtension(for: type))"
    }

    /// Where a file made here is kept.
    public func ownURL(hash: String, type: String) -> URL { root.appendingPathComponent(name(hash, type)) }
    /// Where an original fetched from a hub is kept.
    public func fetchedURL(hash: String, type: String) -> URL { cache.appendingPathComponent("originals/" + name(hash, type)) }
    /// Where a thumbnail from a hub is kept; they are JPEG.
    public func thumbnailURL(hash: String, size: Int) -> URL { cache.appendingPathComponent("thumbs/\(hash.prefix(2))/\(hash)-\(size).jpg") }

    /// The whole file on this device, if it is here.
    public func localURL(for blob: BlobRef) -> URL? { localURL(hash: blob.hash, type: blob.type) }

    public func localURL(hash: String, type: String) -> URL? {
        for url in [ownURL(hash: hash, type: type), fetchedURL(hash: hash, type: type)] where FileManager.default.fileExists(atPath: url.path) {
            return url
        }
        return nil
    }

    /// The thumbnail on this device, if it is here.
    public func localThumbnail(hash: String, size: Int) -> URL? {
        let url = thumbnailURL(hash: hash, size: size)
        return FileManager.default.fileExists(atPath: url.path) ? url : nil
    }

    /// Keeps bytes made here and answers their reference for a record.
    public func add(
        _ data: Data, type: String, role: String? = nil, name: String? = nil, width: Int? = nil, height: Int? = nil, duration: Double? = nil
    ) throws -> BlobRef {
        let hash = SHA256Text.hex(of: data)
        let url = ownURL(hash: hash, type: type)
        if !FileManager.default.fileExists(atPath: url.path) {
            try FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
            try data.write(to: url, options: .atomic)
        }
        return BlobRef(hash: hash, type: type, size: data.count, role: role ?? BlobType.role(for: type), name: name, width: width, height: height, duration: duration)
    }

    /// Keeps a file made here and answers its reference for a record: a video is hashed in
    /// pieces and moved to its place, never held whole in memory. The file at `file` is gone
    /// afterwards (moved, or removed when the same bytes were kept already).
    public func add(
        fileAt file: URL, type: String, role: String? = nil, name: String? = nil, width: Int? = nil, height: Int? = nil,
        duration: Double? = nil, poster: String? = nil
    ) throws -> BlobRef {
        let hash = try SHA256Text.hex(ofFileAt: file)
        let size = (try file.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
        _ = try move(file, to: ownURL(hash: hash, type: type))
        return BlobRef(
            hash: hash, type: type, size: size, role: role ?? BlobType.role(for: type), name: name, width: width, height: height,
            duration: duration, poster: poster)
    }

    /// Removes a file made here that no record came to name: a story that
    /// was filmed and not kept. A file a record names is never to be
    /// removed this way: the hub may not have it yet.
    public func removeOwn(_ blob: BlobRef) {
        try? FileManager.default.removeItem(at: ownURL(hash: blob.hash, type: blob.type))
    }

    /// Moves a finished download to its place, after checking that its bytes are the ones
    /// asked for. A file whose hash differs is removed and refused.
    public func keepFetched(_ file: URL, hash: String, type: String) throws -> URL {
        guard try SHA256Text.hex(ofFileAt: file) == hash else {
            try? FileManager.default.removeItem(at: file)
            throw CocoaError(.fileReadCorruptFile)
        }
        return try move(file, to: fetchedURL(hash: hash, type: type))
    }

    /// Moves a finished thumbnail download to its place.
    public func keepThumbnail(_ file: URL, hash: String, size: Int) throws -> URL {
        try move(file, to: thumbnailURL(hash: hash, size: size))
    }

    private func move(_ file: URL, to url: URL) throws -> URL {
        try FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
        if FileManager.default.fileExists(atPath: url.path) {
            try? FileManager.default.removeItem(at: file)
        } else {
            try FileManager.default.moveItem(at: file, to: url)
        }
        return url
    }
}
