import Foundation

/// A record as its producer writes it (spec 12 §12.2): something that happened, with a time,
/// a kind, the kind's own JSON object, optional text and tags, and optional files.
///
/// These twelve fields are what the **canonical form** covers (``canonicalJSON``,
/// ``contentHash``), and so what the last-writer rule compares. Times are Unix seconds, as
/// everywhere in API version 1.
///
/// A value made by ``init(json:id:)`` is checked and normalised exactly as a hub does it. One
/// built in code is checked by ``normalized()``, which a store calls before it keeps it.
public struct Record: Sendable, Hashable, Identifiable {
    /// Chosen by the producer, unique in a store: `[A-Za-z0-9._:-]{1,128}`.
    public var id: String
    /// Dotted lowercase: `journal.entry`, `sensor.temperature`.
    public var kind: String
    /// When the thing happened.
    public var time: Double
    /// The end of a span, if it is one.
    public var end: Double?
    /// The IANA zone of the producer at `time`.
    public var zone: String?
    /// The kind's own fields.
    public var data: JSONObject
    /// Searchable text, for a kind a hub does not know how to read.
    public var text: String?
    public var tags: [String]
    /// The record's files, in display order.
    public var blobs: [BlobRef]
    /// The producer's clock when it was made.
    public var created: Double
    /// The producer's clock at this version: the record's **version**.
    public var updated: Double
    /// A tombstone: the record was deleted, and carries no data, text, tags or blobs.
    public var deleted: Bool

    public init(
        id: String, kind: String, time: Double, end: Double? = nil, zone: String? = nil, data: JSONObject = [:],
        text: String? = nil, tags: [String] = [], blobs: [BlobRef] = [], created: Double, updated: Double,
        deleted: Bool = false
    ) {
        self.id = id
        self.kind = kind
        self.time = time
        self.end = end
        self.zone = zone
        self.data = data
        self.text = text
        self.tags = tags
        self.blobs = blobs
        self.created = created
        self.updated = updated
        self.deleted = deleted
    }

    /// `data` as JSON text, at most (1 MB).
    public static let maxDataBytes = 1024 * 1024

    /// This record deleted (spec 12 §12.4): a tombstone that wins over the version it
    /// replaces, `now` or just after that version when its clock was ahead.
    public func tombstone(at now: Double) -> Record {
        var record = self
        record.deleted = true
        record.data = [:]
        record.text = nil
        record.tags = []
        record.blobs = []
        record.updated = max(now, updated + 0.001)
        return record
    }

    /// The `updated` of an edit made at `now`: strictly newer than this version, whatever
    /// clock wrote it.
    public func nextUpdated(at now: Double) -> Double { max(now, updated + 0.001) }

    /// Every file the record names: its blobs and their posters.
    public var blobHashes: Set<String> {
        var hashes = Set<String>()
        for blob in blobs {
            hashes.insert(blob.hash)
            if let poster = blob.poster { hashes.insert(poster) }
        }
        return hashes
    }
}

/// A file of a record: its bytes are a blob named by `hash` (spec 12 §12.5).
public struct BlobRef: Sendable, Hashable {
    /// Lowercase hex SHA-256 of the bytes.
    public var hash: String
    /// MIME type.
    public var type: String
    public var size: Int
    /// `photo`, `video`, `audio`, `poster`, `file`, or one of the kind's own.
    public var role: String
    public var name: String?
    public var width: Int?
    public var height: Int?
    /// Seconds.
    public var duration: Double?
    /// For a video: the hash of its still, itself listed with role `poster`.
    public var poster: String?

    public init(
        hash: String, type: String, size: Int, role: String, name: String? = nil, width: Int? = nil,
        height: Int? = nil, duration: Double? = nil, poster: String? = nil
    ) {
        self.hash = hash
        self.type = type
        self.size = size
        self.role = role
        self.name = name
        self.width = width
        self.height = height
        self.duration = duration
        self.poster = poster
    }
}

/// A record as a store answers it: the written fields and what the store sets.
///
/// Its written fields read through: `stored.kind`, `stored.data`.
@dynamicMemberLookup
public struct StoredRecord: Sendable, Hashable, Identifiable {
    public var record: Record
    /// The client that made it, as the hub names it; `nil` until a hub has said.
    public var source: String?
    /// The client that wrote it last.
    public var editor: String?
    /// The change number of its latest change, in the store that answered it.
    public var rev: Int64
    /// The Fractonica reading of `time` a hub's temporal core made; `nil` until a hub has said.
    public var fx: Fx?

    public init(_ record: Record, source: String? = nil, editor: String? = nil, rev: Int64 = 0, fx: Fx? = nil) {
        self.record = record
        self.source = source
        self.editor = editor
        self.rev = rev
        self.fx = fx
    }

    public var id: String { record.id }

    public subscript<T>(dynamicMember path: KeyPath<Record, T>) -> T { record[keyPath: path] }
}

/// The Fractonica reading of a record's `time` (spec 12 §12.2), in a hub's own words. Every
/// field is `nil` outside the eclipse catalogue. It is for display: an app shows these texts
/// as they are, or asks the temporal core itself, and never builds one.
public struct Fx: Sendable, Hashable {
    /// The letter address down to the Preon: `α#6 β#4 γ#4 δ#2 ε#7 34η 29ι`.
    public var stamp: String?
    /// The minor clock: `34η 29ι 8λ`.
    public var clock: String?
    public var pentad: Pentad?
    public var helion: Helion?

    /// The Pentad of the solar sync.
    public struct Pentad: Sendable, Hashable {
        /// 0 to 3; 3 is the Hypopentad.
        public var index: Int
        /// `Pentad II`.
        public var name: String
        /// `⬠II`, for plain text.
        public var short: String
        /// The Helion's place in it.
        public var helion: Int

        public init(index: Int, name: String, short: String, helion: Int) {
            self.index = index
            self.name = name
            self.short = short
            self.helion = helion
        }
    }

    /// The Helion's number in its Nuclide and its name.
    public struct Helion: Sendable, Hashable {
        public var number: Int
        public var name: String

        public init(number: Int, name: String) {
            self.number = number
            self.name = name
        }
    }

    public init(stamp: String? = nil, clock: String? = nil, pentad: Pentad? = nil, helion: Helion? = nil) {
        self.stamp = stamp
        self.clock = clock
        self.pentad = pentad
        self.helion = helion
    }
}

/// Why a record is refused, in the API's own two words for it (spec 13 §13.1).
public struct RecordError: Error, Sendable, Equatable, CustomStringConvertible {
    public enum Code: String, Sendable {
        /// A malformed record: HTTP 400.
        case badRequest = "bad_request"
        /// `data` over its limit: HTTP 413.
        case tooLarge = "too_large"
    }

    public let code: Code
    public let message: String
    public var description: String { message }

    static func bad(_ message: String) -> RecordError { RecordError(code: .badRequest, message: message) }
}
