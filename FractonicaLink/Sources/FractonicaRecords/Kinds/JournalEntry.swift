import Foundation

/// The `journal.entry` kind (spec 12 §12.3): a post with an emoji, a title and Markdown text.
/// Its media are the record's blobs (roles `photo`, `video` with a `poster`, `audio`).
///
/// This reads and writes the four fields of `data` a composer edits. A record's other fields
/// (`capture` of an entry made at a clock moment, `timelapse` of a camera logger's, anything
/// a newer client adds) are left as they are by ``write(into:)``.
public struct JournalEntry: Sendable, Hashable {
    public static let kind = "journal.entry"

    public var emoji: String?
    public var title: String?
    public var markdown: String
    /// What was said in the entry's voice note, when a client transcribed it.
    public var transcript: String?

    public init(emoji: String? = nil, title: String? = nil, markdown: String = "", transcript: String? = nil) {
        self.emoji = emoji
        self.title = title
        self.markdown = markdown
        self.transcript = transcript
    }

    /// Reads an entry out of a record's `data`.
    public init(data: JSONObject) {
        self.init(
            emoji: data["emoji"]?.string, title: data["title"]?.string, markdown: data["markdown"]?.string ?? "",
            transcript: data["transcript"]?.string
        )
    }

    /// The entry of a record, if it is a journal entry.
    public init?(_ record: Record) {
        guard record.kind == JournalEntry.kind else { return nil }
        self.init(data: record.data)
    }

    /// Writes the entry into a record's `data`: `markdown` always, the others when they are
    /// not empty, and every other member of `data` untouched.
    public func write(into data: inout JSONObject) {
        data["markdown"] = .string(markdown)
        data["emoji"] = emoji.flatMap { $0.isEmpty ? nil : .string($0) }
        data["title"] = title.flatMap { $0.isEmpty ? nil : .string($0) }
        data["transcript"] = transcript.flatMap { $0.isEmpty ? nil : .string($0) }
    }

    /// The `data` of a new entry.
    public var data: JSONObject {
        var data = JSONObject()
        write(into: &data)
        return data
    }

    /// A new entry's record: a lowercase UUID for its id, made and updated `now`.
    public func record(
        id: String = UUID().uuidString.lowercased(), time: Double, zone: String? = nil, blobs: [BlobRef] = [], now: Double
    ) -> Record {
        Record(id: id, kind: JournalEntry.kind, time: time, zone: zone, data: data, blobs: blobs, created: now, updated: now)
    }

    /// Whether there is nothing in it: no emoji, no title, no text.
    public var isEmpty: Bool {
        [emoji, title, markdown].allSatisfy { ($0 ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
    }
}

/// The MIME types of a record's files and the file extensions that go with them.
public enum BlobType {
    private static let table: [(type: String, ext: String)] = [
        ("image/heic", "heic"), ("image/heif", "heif"), ("image/jpeg", "jpg"), ("image/png", "png"),
        ("image/gif", "gif"), ("image/webp", "webp"), ("image/tiff", "tiff"),
        ("video/quicktime", "mov"), ("video/mp4", "mp4"), ("video/x-m4v", "m4v"),
        ("audio/mp4", "m4a"), ("audio/x-m4a", "m4a"), ("audio/m4a", "m4a"), ("audio/aac", "aac"),
        ("audio/mpeg", "mp3"), ("audio/wav", "wav"), ("audio/x-wav", "wav"), ("audio/aiff", "aiff"),
        ("audio/x-aiff", "aiff"), ("audio/x-caf", "caf"), ("audio/flac", "flac"),
        ("application/pdf", "pdf"), ("text/plain", "txt"), ("application/json", "json"),
    ]

    /// `heic` for `image/heic`; `bin` for a type this table does not know.
    public static func fileExtension(for type: String) -> String {
        let bare = type.lowercased().split(separator: ";").first.map { $0.trimmingCharacters(in: .whitespaces) } ?? ""
        return table.first { $0.type == bare }?.ext ?? "bin"
    }

    /// `image/heic` for `heic`; `nil` for an extension this table does not know.
    public static func type(forExtension ext: String) -> String? {
        let ext = ext.lowercased()
        if ext == "jpeg" { return "image/jpeg" }
        return table.first { $0.ext == ext }?.type
    }

    /// The role a file of this type has in a record: `photo`, `video`, `audio`, else `file`.
    public static func role(for type: String) -> String {
        if type.hasPrefix("image/") { return "photo" }
        if type.hasPrefix("video/") { return "video" }
        if type.hasPrefix("audio/") { return "audio" }
        return "file"
    }
}
