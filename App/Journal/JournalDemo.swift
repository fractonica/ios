import Foundation
import FractonicaKit
import FractonicaRecords

/// The made-up journal of a pinned launch (`--journal demo`): a few entries
/// in the Helions before the moment shown, so tests and snapshots have
/// something to draw without ever reading the person's own journal.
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
