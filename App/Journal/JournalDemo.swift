import Foundation
import FractonicaKit
import FractonicaRecords

/// The made-up journal of a pinned launch (`--journal demo`): a few entries
/// in the Helions before the moment shown, so tests and snapshots have
/// something to draw without ever reading the person's own journal. Some
/// entries among them are such as boards send to a hub's Feed.
///
/// The offsets are plain seconds before that moment: bookkeeping of the
/// demo, never shown. What is shown of each entry's time is the core's.
enum JournalDemo {
    private struct Entry {
        let id: String
        let before: Double
        var emoji: String?
        var title: String?
        let text: String
        var photos = 0
    }

    private static let entries: [Entry] = [
        Entry(id: "demo-8", before: 240, emoji: "🌙", title: "Night walk", text: "Saw the **moon** rise over the hill. Cold, clear, very quiet.", photos: 2),
        Entry(id: "demo-7", before: 2_900, text: "The speaker hums when it is turned up. Try the other amplifier board."),
        Entry(id: "demo-6", before: 9_400, emoji: "☕", title: "Slow start", text: "First coffee, then the long list."),
        Entry(id: "demo-5", before: 21_000, title: "Workshop", text: "Soldered the new board. *Both* clocks agree now.", photos: 5),
        Entry(id: "demo-4", before: 23_500, emoji: "📖", text: "Finished the chapter on tides."),
        Entry(id: "demo-3", before: 61_000, title: "Call with Mira", text: "She will print the case and bring it along."),
        Entry(id: "demo-2", before: 96_000, emoji: "🌊", title: "By the sea", text: "Wind from the west. The tide was far out, and the sand held every step.", photos: 1),
        Entry(id: "demo-1", before: 190_000, text: "Sketched the flower again, with the anchor at the top."),
    ]

    static func records(around moment: Instant) -> [Record] {
        written(around: moment) + sent(around: moment)
    }

    /// As a hub writes them (devices, spec 12 §12.14): a photo, a film, a
    /// recording, a value, a curve with a silence in it.
    private static func sent(around moment: Instant) -> [Record] {
        let now = RecordTime.seconds(moment)
        func record(_ id: String, _ type: String, before: Double, lasts: Double? = nil, _ data: JSONObject, text: String? = nil, blobs: [BlobRef] = []) -> Record {
            Record(
                id: id, kind: "feed.\(type)", time: now - before, end: lasts.map { now - before + $0 }, data: data, text: text, blobs: blobs,
                created: now - before, updated: now - before)
        }
        let points = (0 ..< 36).map { index -> JSONValue in
            guard !(20 ..< 24).contains(index) else { return .null }
            let mean = 3_950 - 6 * Double(index) + (index % 5 == 0 ? 14 : 0)
            return [.number(mean - 9), .number(mean), .number(mean + 11), 4]
        }
        let levels = (0 ..< 96).map { index -> JSONValue in
            let loud = 30 + (index * 7) % 23 + (index * index) % 31
            return .number(Double(loud))
        }
        return [
            record(
                "demo-photo", "photo", before: 6_000,
                ["medium": "photo", "emoji": "🌿", "title": "The garden", "alias": "garden-cam", "instance": "cam", "cap": "fr.camera"],
                blobs: [BlobRef(hash: SHA256Text.hex(of: Data("demo-photo".utf8)), type: "image/jpeg", size: 1, role: "photo", width: 4, height: 3)]),
            record(
                "demo-film", "video", before: 7_000, lasts: 48,
                ["medium": "video", "emoji": "🐦", "title": "At the feeder", "alias": "garden-cam", "instance": "cam", "cap": "fr.camera", "frames": 410],
                blobs: [BlobRef(hash: SHA256Text.hex(of: Data("demo-film".utf8)), type: "video/mp4", size: 1, role: "video", width: 4, height: 3)]),
            record(
                "demo-recording", "audio", before: 8_000, lasts: 62,
                ["medium": "audio", "emoji": "🌧️", "title": "Rain", "alias": "porch-mic", "instance": "mic", "cap": "fr.audio_in", "duration": 62,
                 "levels": .array(levels)],
                blobs: [BlobRef(hash: SHA256Text.hex(of: Data("demo-recording".utf8)), type: "audio/mp4", size: 1, role: "audio")]),
            record(
                "demo-value", "value", before: 12_000,
                ["medium": "value", "title": "Flour", "alias": "kitchen-scale", "instance": "scale", "cap": "fr.scale", "member": "weight_mg",
                 "unit": "mg", "measures": "weight", "value": 412_500]),
            record(
                "demo-curve", "curve", before: 40_000, lasts: 14_000,
                ["medium": "curve", "alias": "garden-cam", "instance": "cell", "cap": "fr.battery", "member": "mv", "unit": "mV",
                 "measures": "battery voltage", "points": .array(points)]),
        ]
    }

    private static func written(around moment: Instant) -> [Record] {
        let now = RecordTime.seconds(moment)
        return entries.map { entry in
            let time = now - entry.before
            // The photos are named and not there: a tile shows its empty frame.
            let blobs = (0 ..< entry.photos).map { index in
                BlobRef(
                    hash: SHA256Text.hex(of: Data("\(entry.id)-\(index)".utf8)), type: "image/heic", size: 1, role: "photo",
                    width: 4, height: 3)
            }
            return JournalEntry(emoji: entry.emoji, title: entry.title, markdown: entry.text)
                .record(id: entry.id, time: time, zone: "UTC", blobs: blobs, now: time)
        }
    }
}
