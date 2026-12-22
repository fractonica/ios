import Foundation
import FractonicaKit

/// A call that is over and whose entry is not written yet.
struct UnwrittenCall: Sendable {
    let entry: CallEntry
    var film: StoryStage.Film?
    let photos: [CallPhoto]
}

/// Where such calls lie on disk. A story is made while the app is in front,
/// and the system may end an app that was left right after the call was hung
/// up: what was filmed is then found here at the next launch, and its entry
/// is written after all. A folder for each call; gone once it is written.
struct CallShelf {
    /// `nil`: nothing is kept (a pinned launch, a made-up journal).
    let folder: URL?

    private struct Card: Codable {
        struct Photo: Codable {
            let file: String, side: String, type: String
            let width: Int, height: Int
        }

        let node: Int64
        let kind: NodeKind
        let outcome: CallOutcome
        let emoji: String
        /// When its film began, in Unix microseconds.
        let filmed: Int64?
        let photos: [Photo]
    }

    private static let card = "call.json", film = "film.mov"

    private func place(_ node: HelionNode) -> URL? {
        // A test call's entry is worth nothing the day after.
        node.isTest ? nil : folder?.appendingPathComponent("\(node.kind.rawValue)-\(node.instant.microseconds)")
    }

    /// Puts a call here, its film moved and not copied. Answers where the film is now.
    func put(_ call: UnwrittenCall) -> StoryStage.Film? {
        guard let place = place(call.entry.node) else { return call.film }
        let files = FileManager.default
        var film = call.film
        do {
            try files.createDirectory(at: place, withIntermediateDirectories: true)
            if let taken = call.film {
                let url = place.appendingPathComponent(CallShelf.film)
                if taken.url.standardizedFileURL != url.standardizedFileURL {
                    try? files.removeItem(at: url)
                    try files.moveItem(at: taken.url, to: url)
                    film = StoryStage.Film(url: url, start: taken.start)
                }
            }
            let photos = try call.photos.enumerated().map { index, taken in
                try taken.photo.data.write(to: place.appendingPathComponent("photo-\(index)"))
                return Card.Photo(
                    file: "photo-\(index)", side: taken.side == .front ? "front" : "back", type: taken.photo.type, width: taken.photo.width,
                    height: taken.photo.height)
            }
            let card = Card(
                node: call.entry.node.instant.microseconds, kind: call.entry.node.kind, outcome: call.entry.outcome, emoji: call.entry.emoji,
                filmed: film?.start.microseconds, photos: photos)
            try JSONEncoder().encode(card).write(to: place.appendingPathComponent(CallShelf.card), options: .atomic)
        } catch {
            // It is written all the same, if the app lives to.
        }
        return film
    }

    /// The calls that wait here, oldest first. One whose node the clock no
    /// longer finds, or that has no card, is not one.
    func waiting(_ clock: Catalogue) -> [UnwrittenCall] {
        guard let folder, let places = try? FileManager.default.contentsOfDirectory(at: folder, includingPropertiesForKeys: nil) else { return [] }
        return places.compactMap { place in
            guard let data = try? Data(contentsOf: place.appendingPathComponent(CallShelf.card)),
                  let card = try? JSONDecoder().decode(Card.self, from: data),
                  let node = NodeAlarms.node(clock, card.kind, at: Instant(microseconds: card.node))
            else { return nil }
            let url = place.appendingPathComponent(CallShelf.film)
            let film = card.filmed.flatMap { start in
                FileManager.default.fileExists(atPath: url.path) ? StoryStage.Film(url: url, start: Instant(microseconds: start)) : nil
            }
            let photos = card.photos.compactMap { photo in
                (try? Data(contentsOf: place.appendingPathComponent(photo.file))).map {
                    CallPhoto(side: photo.side == "front" ? .front : .back, photo: PhotoEncoder.Photo(data: $0, type: photo.type, width: photo.width, height: photo.height))
                }
            }
            return UnwrittenCall(entry: CallEntry(node: node, outcome: card.outcome, emoji: card.emoji), film: film, photos: photos)
        }
        .sorted { $0.entry.node.instant < $1.entry.node.instant }
    }

    /// Its entry is written, or was let go.
    func clear(_ node: HelionNode) {
        guard let place = place(node) else { return }
        try? FileManager.default.removeItem(at: place)
    }
}
