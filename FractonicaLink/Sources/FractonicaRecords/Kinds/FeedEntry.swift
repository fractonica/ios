import Foundation

/// An entry that was sent to the hub's Feed (spec 12 §12.14): a record of kind `feed.<type>`,
/// written by the hub as a capture or a flow made it: a board's photo, a film, a recording, a value, a curve.
///
/// The type is its owner's word (`feed.sky`); ``medium`` says what the entry is made of, whatever
/// its type, so a type nobody draws yet is drawn as its medium. Its files are the record's blobs
/// (roles `photo`, `video` with a `poster`, `audio`). An app reads these entries and does not write
/// them. Most are the hub's own, and only an `admin` may change another client's record outside
/// `journal.*` (§12.4); one that an app had taken (`capture_take`) has that app for its `source`,
/// and is the app's to delete.
public struct FeedEntry: Sendable, Hashable {
    /// Every kind of the Feed's own, as a ``RecordQuery`` asks for them.
    public static let kinds = "feed.*"
    private static let prefix = "feed."

    public enum Medium: String, Sendable, CaseIterable {
        case photo, timelapse, video, audio, value, curve, note
    }

    /// One part of a curve: the least, the mean and the greatest that was measured in it.
    public struct Point: Sendable, Hashable {
        public var least: Double
        public var mean: Double
        public var greatest: Double

        public init(least: Double, mean: Double, greatest: Double) {
            (self.least, self.mean, self.greatest) = (least, mean, greatest)
        }
    }

    /// The owner's word for it, or its medium's: `photo`, `sky`.
    public var type: String
    public var medium: Medium
    public var emoji: String?
    public var title: String?
    public var text: String
    /// The board by its name then (`cam-esp32-2`), which part of it, and what that is (`fr.camera`).
    public var alias: String?
    public var instance: String?
    public var capability: String?
    /// What was measured: the property (`mv`), the catalog's unit of it, and in words ("battery voltage").
    public var member: String?
    public var unit: String?
    public var measures: String?
    public var value: Double?
    /// The curve's parts, from the record's `time` to its `end`; `nil` where the board was away.
    public var points: [Point?]
    /// How many pictures a timelapse is made of.
    public var frames: Int?
    /// How loud a recording is from its beginning to its end, each 0 (silent) to 100: for drawing it.
    public var levels: [Int]

    /// The entry of a record, if it is one of the Feed's own.
    public init?(_ record: Record) {
        guard record.kind.hasPrefix(FeedEntry.prefix), record.kind.count > FeedEntry.prefix.count else { return nil }
        let data = record.data
        type = String(record.kind.dropFirst(FeedEntry.prefix.count))
        medium = data["medium"]?.string.flatMap(Medium.init) ?? .note
        emoji = FeedEntry.written(data["emoji"])
        title = FeedEntry.written(data["title"])
        text = [record.text, data["text"]?.string, data["summary"]?.string].compactMap { $0 }
            .first { !$0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty } ?? ""
        alias = FeedEntry.written(data["alias"])
        instance = FeedEntry.written(data["instance"])
        capability = FeedEntry.written(data["cap"])
        member = FeedEntry.written(data["member"])
        unit = FeedEntry.written(data["unit"])
        measures = FeedEntry.written(data["measures"])
        value = data["value"]?.number
        frames = data["frames"]?.integer.map(Int.init)
        levels = (data["levels"]?.array ?? []).compactMap { $0.number.map { Int(min(max($0, 0), 100)) } }
        points = (data["points"]?.array ?? []).map { part in
            guard let part = part.array, part.count >= 3, let least = part[0].number, let mean = part[1].number, let greatest = part[2].number
            else { return nil }
            return Point(least: least, mean: mean, greatest: greatest)
        }
    }

    private static func written(_ value: JSONValue?) -> String? {
        value?.string.flatMap { $0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : $0 }
    }
}
