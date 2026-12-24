import Foundation
import XCTest
@testable import FractonicaRecords

/// The store on this device: the last-writer rule on every way in, tombstones, search, and
/// the book it keeps of what the linked hub has not heard.
final class StoreTests: XCTestCase {
    private func entry(_ id: String, _ text: String, time: Double = 1791460800, updated: Double? = nil, title: String? = nil) -> Record {
        JournalEntry(title: title, markdown: text).record(id: id, time: time, now: updated ?? time)
    }

    func testWritesFollowTheLastWriterRule() async throws {
        let store = try SQLiteRecordStore()
        let first = try await store.write(entry("r", "one", updated: 100))
        XCTAssertEqual(first.outcome, .create)
        XCTAssertEqual(first.record.rev, 1)
        let again = try await store.write(entry("r", "one", updated: 100))
        XCTAssertEqual(again.outcome, .same)
        XCTAssertEqual(again.record.rev, 1)
        let older = try await store.write(entry("r", "old", updated: 99))
        XCTAssertEqual(older.outcome, .keep)
        XCTAssertEqual(JournalEntry(older.record.record)?.markdown, "one")
        let newer = try await store.write(entry("r", "new", updated: 101))
        XCTAssertEqual(newer.outcome, .replace)
        XCTAssertEqual(newer.record.rev, 2)
        let revision = await store.revision()
        XCTAssertEqual(revision, 2)

        // A tie goes to the greater hash, whichever comes first.
        let a = entry("tie", "version A", updated: 500), b = entry("tie", "version B", updated: 500)
        let (low, high) = a.contentHash < b.contentHash ? (a, b) : (b, a)
        _ = try await store.write(low)
        let up = try await store.write(high)
        XCTAssertEqual(up.outcome, .replace)
        let down = try await store.write(low)
        XCTAssertEqual(down.outcome, .keep)
        let kept = try await store.record(id: "tie")
        XCTAssertEqual(kept?.record, high)

        // What is not a record is refused, and nothing is kept of it.
        do {
            _ = try await store.write(Record(id: "bad id", kind: "journal.entry", time: 1, created: 1, updated: 1))
            XCTFail("a bad id was kept")
        } catch let error as RecordError {
            XCTAssertEqual(error.code, .badRequest)
        }
        let count = try await store.count()
        XCTAssertEqual(count, 2)
    }

    func testDeletingLeavesATombstone() async throws {
        let store = try SQLiteRecordStore()
        _ = try await store.write(entry("d", "to go", updated: 2000))
        let dead = try await store.delete(id: "d", at: 1000)          // this clock is behind the record's
        XCTAssertEqual(dead?.deleted, true)
        XCTAssertEqual(dead?.updated ?? 0, 2000.001, accuracy: 1e-9)
        let listed = try await store.records()
        XCTAssertEqual(listed.count, 0)
        let all = try await store.records(RecordQuery(includeDeleted: true))
        XCTAssertEqual(all.map(\.id), ["d"])
        XCTAssertTrue(all[0].data.isEmpty)
        let twice = try await store.delete(id: "d", at: 5000)
        XCTAssertEqual(twice?.rev, dead?.rev)
        let none = try await store.delete(id: "never", at: 1)
        XCTAssertNil(none)
        // An older write does not bring it back.
        let back = try await store.write(entry("d", "again", updated: 1500))
        XCTAssertEqual(back.outcome, .keep)
    }

    func testListsNewestFirstAndFindsWords() async throws {
        let store = try SQLiteRecordStore()
        _ = try await store.write(entry("a", "Crème brûlée at the CAFÉ", time: 10, title: "Dessert"))
        _ = try await store.write(entry("b", "Night walk, saw the moon", time: 30))
        _ = try await store.write(entry("c", "Coffee at the cafe", time: 20))
        _ = try await store.write(entry("c2", "Same moment", time: 20))
        _ = try await store.write(Record(id: "s", kind: "sensor.temperature", time: 40, data: ["c": 21.5], text: "cafe sensor", created: 40, updated: 40))
        let all = try await store.records()
        XCTAssertEqual(all.map(\.id), ["s", "b", "c2", "c", "a"])
        let journal = try await store.records(RecordQuery(kind: "journal.entry"))
        XCTAssertEqual(journal.map(\.id), ["b", "c2", "c", "a"])
        let cafe = try await store.records(RecordQuery(kind: "journal.entry", search: "cafe"))
        XCTAssertEqual(cafe.map(\.id), ["c", "a"])
        let both = try await store.records(RecordQuery(search: "CAFÉ creme"))
        XCTAssertEqual(both.map(\.id), ["a"])
        let title = try await store.records(RecordQuery(search: "dessert"))
        XCTAssertEqual(title.map(\.id), ["a"])
        let noWord = try await store.records(RecordQuery(search: "cafe mars"))
        XCTAssertEqual(noWord.count, 0)
        let paged = try await store.records(RecordQuery(limit: 2, offset: 1))
        XCTAssertEqual(paged.map(\.id), ["b", "c2"])
        let counted = try await store.count(RecordQuery(kind: "journal.entry", search: "cafe"))
        XCTAssertEqual(counted, 2)
        // A deleted record is found no more.
        _ = try await store.delete(id: "c", at: 100)
        let after = try await store.records(RecordQuery(search: "cafe", includeDeleted: true))
        XCTAssertEqual(after.map(\.id), ["s", "a"])
    }

    func testAsksForKindsAndFamiliesOfThem() async throws {
        let store = try SQLiteRecordStore()
        _ = try await store.write(entry("a", "written", time: 10))
        for (id, kind, time) in [("p", "feed.photo", 30.0), ("sky", "feed.sky", 20), ("s", "sensor.temperature", 40), ("odd", "feeding.time", 50)] {
            _ = try await store.write(Record(id: id, kind: kind, time: time, data: ["title": "written"], created: time, updated: time))
        }
        let feed = try await store.records(RecordQuery(kinds: ["feed.*"]))
        XCTAssertEqual(feed.map(\.id), ["p", "sky"])
        let both = try await store.records(RecordQuery(kinds: [JournalEntry.kind, FeedEntry.kinds], search: "written"))
        XCTAssertEqual(both.map(\.id), ["p", "sky", "a"])
        let one = try await store.records(RecordQuery(kinds: ["feed.sky"]))
        XCTAssertEqual(one.map(\.id), ["sky"])
        let every = try await store.count(RecordQuery(kinds: []))
        XCTAssertEqual(every, 5)
        let counted = try await store.count(RecordQuery(kinds: [JournalEntry.kind, FeedEntry.kinds]))
        XCTAssertEqual(counted, 3)
    }

    func testTheBookOfWhatTheHubHasNotHeard() async throws {
        let store = try SQLiteRecordStore()
        // With no hub yet, what is written waits all the same.
        _ = try await store.write(entry("one", "first", updated: 10))
        _ = try await store.write(entry("two", "second", updated: 10))
        var waiting = try await store.pending(limit: 10)
        XCTAssertEqual(waiting.map(\.id), ["one", "two"])
        let noLink = try await store.link()
        XCTAssertNil(noLink)

        try await store.setLink(hub: "h_1", name: "lab", address: "http://127.0.0.1:1", client: "c_1")
        let link = try await store.link()
        XCTAssertEqual(link, RemoteLink(hub: "h_1", name: "lab", address: "http://127.0.0.1:1", client: "c_1"))

        // The hub took "one": it answers the same version with its own fields.
        let one = try await store.record(id: "one")!
        var answered = one
        answered.source = "c_1"; answered.editor = "c_1"; answered.rev = 77
        answered.fx = Fx(stamp: "α#6", clock: "34η", helion: .init(number: 34, name: "Jesse"))
        try await store.settle(id: "one", sentHash: one.record.contentHash, hubRecord: answered)
        waiting = try await store.pending(limit: 10)
        XCTAssertEqual(waiting.map(\.id), ["two"])
        let settled = try await store.record(id: "one")!
        XCTAssertEqual(settled.source, "c_1")
        XCTAssertEqual(settled.fx?.helion?.name, "Jesse")
        XCTAssertEqual(settled.rev, one.rev)                               // this store's number, not the hub's
        // The hub's answer does not make it safe: it waits until the feed tells of it, and
        // is not sent again meanwhile.
        var count = try await store.pendingCount()
        XCTAssertEqual(count, 2)
        // The feed's cursor passing the hub's number for it (77) is not the feed telling of
        // it: in a store that was put back, another record has that number.
        try await store.merge([StoredRecord(entry("else", "another client's", updated: 10), source: "c_2", rev: 77)])
        try await store.setCursor(77, epoch: "e_1")
        count = try await store.pendingCount()
        XCTAssertEqual(count, 2)
        // The feed was read to its end without it: the hub lost it, so it is to send again.
        try await store.resendUnconfirmed()
        waiting = try await store.pending(limit: 10)
        XCTAssertEqual(waiting.map(\.id), ["one", "two"])
        answered.rev = 78
        try await store.settle(id: "one", sentHash: one.record.contentHash, hubRecord: answered)
        try await store.merge([answered])                                     // now the feed tells of it
        count = try await store.pendingCount()
        XCTAssertEqual(count, 1)
        waiting = try await store.pending(limit: 10)
        XCTAssertEqual(waiting.map(\.id), ["two"])
        // The hub's answer coming after the feed has told of it (the feed is read while a
        // pass sends) does not make it wait again.
        try await store.settle(id: "one", sentHash: one.record.contentHash, hubRecord: answered)
        count = try await store.pendingCount()
        XCTAssertEqual(count, 1)
        // A hub that answers no change number cannot be held to the rule: settled at once.
        _ = try await store.write(entry("three", "third", updated: 10))
        let three = try await store.record(id: "three")!
        var unnumbered = three
        unnumbered.rev = 0
        try await store.settle(id: "three", sentHash: three.record.contentHash, hubRecord: unnumbered)
        count = try await store.pendingCount()
        XCTAssertEqual(count, 1)

        // The hub kept its own "two" (409): it is taken, even though it is older than ours.
        let two = try await store.record(id: "two")!
        let theirs = StoredRecord(entry("two", "the hub's", updated: 5), source: "c_other", rev: 79)
        try await store.settle(id: "two", sentHash: two.record.contentHash, hubRecord: theirs)
        let adopted = try await store.record(id: "two")!
        XCTAssertEqual(JournalEntry(adopted.record)?.markdown, "the hub's")
        XCTAssertEqual(adopted.source, "c_other")
        count = try await store.pendingCount()
        XCTAssertEqual(count, 0)

        // An answer for a version that has changed here since settles nothing.
        _ = try await store.write(entry("one", "edited", updated: 20))
        try await store.settle(id: "one", sentHash: one.record.contentHash, hubRecord: answered)
        count = try await store.pendingCount()
        XCTAssertEqual(count, 1)
        let edited = try await store.record(id: "one")!
        XCTAssertEqual(JournalEntry(edited.record)?.markdown, "edited")
        XCTAssertEqual(edited.source, "c_1")                               // who made it stays known
        XCTAssertNil(edited.editor)

        // A refused record is set aside, and comes back when it changes or is asked for.
        try await store.park(id: "one", sentHash: edited.record.contentHash, code: "forbidden", message: "kind not allowed")
        count = try await store.pendingCount()
        XCTAssertEqual(count, 0)
        var parked = try await store.parked()
        XCTAssertEqual(parked, [ParkedRecord(id: "one", hash: edited.record.contentHash, code: "forbidden", message: "kind not allowed")])
        try await store.retryParked()
        count = try await store.pendingCount()
        XCTAssertEqual(count, 1)
        try await store.park(id: "one", sentHash: edited.record.contentHash, code: "forbidden", message: "kind not allowed")
        _ = try await store.write(entry("one", "edited again", updated: 30))
        parked = try await store.parked()
        XCTAssertEqual(parked, [])
        count = try await store.pendingCount()
        XCTAssertEqual(count, 1)
    }

    func testMergingWhatTheHubSends() async throws {
        let store = try SQLiteRecordStore()
        try await store.setLink(hub: "h_1", name: "lab", address: "http://127.0.0.1:1", client: "c_1")
        _ = try await store.write(entry("mine", "newer here", updated: 50))
        _ = try await store.write(entry("old", "older here", updated: 10))
        let before = try await store.record(id: "mine")!
        try await store.settle(id: "mine", sentHash: before.record.contentHash, hubRecord: before)
        let old = try await store.record(id: "old")!
        try await store.settle(id: "old", sentHash: old.record.contentHash, hubRecord: old)

        let changed = try await store.merge([
            StoredRecord(entry("new", "from the hub", updated: 5), source: "c_2", rev: 1, fx: Fx(stamp: "α#1")),
            StoredRecord(entry("old", "newer there", updated: 20), source: "c_2", editor: "c_2", rev: 2),
            StoredRecord(entry("mine", "older there", updated: 40), source: "c_2", rev: 3),
            StoredRecord(entry("gone", "x", updated: 1).tombstone(at: 9), source: "c_2", rev: 4),
        ])
        XCTAssertEqual(changed, 3)
        let new = try await store.record(id: "new")
        XCTAssertEqual(new?.fx?.stamp, "α#1")
        let replaced = try await store.record(id: "old")
        XCTAssertEqual(replaced.flatMap { JournalEntry($0.record) }?.markdown, "newer there")
        let mine = try await store.record(id: "mine")
        XCTAssertEqual(mine.flatMap { JournalEntry($0.record) }?.markdown, "newer here")
        // Ours won over the hub's, so the hub must hear of it again; the rest is settled.
        let waiting = try await store.pending(limit: 10)
        XCTAssertEqual(waiting.map(\.id), ["mine"])
        let listed = try await store.records()
        XCTAssertEqual(Set(listed.map(\.id)), ["new", "old", "mine"])
        // The same feed again changes nothing.
        let again = try await store.merge([StoredRecord(entry("new", "from the hub", updated: 5), source: "c_2", rev: 1, fx: Fx(stamp: "α#1"))])
        XCTAssertEqual(again, 0)
    }

    func testAnotherHubStartsFromNothingAndTheSameHubGoesOn() async throws {
        let store = try SQLiteRecordStore()
        try await store.setLink(hub: "h_1", name: "lab", address: "http://a", client: "c_1")
        _ = try await store.write(entry("r", "text", updated: 10))
        let record = try await store.record(id: "r")!
        try await store.settle(id: "r", sentHash: record.record.contentHash, hubRecord: record)
        try await store.merge([record])                                      // the feed tells of it
        try await store.setCursor(41, epoch: "e_a")
        try await store.setSynced(1000)
        var link = try await store.link()
        XCTAssertEqual(link?.cursor, 41)
        XCTAssertEqual(link?.epoch, "e_a")                                  // kept beside the cursor, as the hub said it
        XCTAssertEqual(link?.synced, 1000)

        // The same hub and client at another address: where it was.
        try await store.setLink(hub: "h_1", name: "lab 2", address: "http://b", client: "c_1")
        link = try await store.link()
        XCTAssertEqual(link, RemoteLink(hub: "h_1", name: "lab 2", address: "http://b", client: "c_1", cursor: 41, epoch: "e_a", synced: 1000))
        var count = try await store.pendingCount()
        XCTAssertEqual(count, 0)
        // The same hub as a new client: it reads again, and sends nothing again.
        try await store.setLink(hub: "h_1", name: "lab 2", address: "http://b", client: "c_9")
        link = try await store.link()
        XCTAssertEqual(link?.cursor, 0)
        XCTAssertNil(link?.epoch)
        count = try await store.pendingCount()
        XCTAssertEqual(count, 0)
        // A hub whose store went back: the cursor and its epoch are forgotten, and everything is to send.
        try await store.setCursor(41, epoch: "e_b")
        try await store.restartLink()
        link = try await store.link()
        XCTAssertEqual(link?.cursor, 0)
        XCTAssertNil(link?.epoch)
        count = try await store.pendingCount()
        XCTAssertEqual(count, 1)
        let toSend = try await store.pending(limit: 10)
        XCTAssertEqual(toSend.map(\.id), ["r"])
        try await store.settle(id: "r", sentHash: record.record.contentHash, hubRecord: record)
        // Another hub: from 0, and everything is sent.
        try await store.setLink(hub: "h_2", name: "other", address: "http://c", client: "c_1")
        link = try await store.link()
        XCTAssertEqual(link, RemoteLink(hub: "h_2", name: "other", address: "http://c", client: "c_1"))
        count = try await store.pendingCount()
        XCTAssertEqual(count, 1)
    }

    func testAStoreOfTheFirstSchemaIsTakenOver() async throws {
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("fx-store-\(UUID().uuidString)")
        defer { try? FileManager.default.removeItem(at: folder) }
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        let url = folder.appendingPathComponent("records.sqlite")
        // Schema 1, as the first build made it: no `sent` column, `pending` cleared on the hub's answer.
        let record = entry("old", "from the first schema", updated: 10)
        do {
            let old = try SQLiteDatabase(path: url.path)
            try old.execute("""
                CREATE TABLE records (
                  id TEXT PRIMARY KEY, kind TEXT NOT NULL, time REAL NOT NULL, updated REAL NOT NULL,
                  deleted INTEGER NOT NULL, chash TEXT NOT NULL, rev INTEGER NOT NULL, json TEXT NOT NULL,
                  search TEXT NOT NULL, source TEXT, editor TEXT, fx TEXT, pending INTEGER NOT NULL
                ) WITHOUT ROWID;
                CREATE TABLE parked (id TEXT PRIMARY KEY, chash TEXT NOT NULL, code TEXT NOT NULL, message TEXT NOT NULL) WITHOUT ROWID;
                CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL) WITHOUT ROWID;
                PRAGMA user_version = 1;
                """)
            try old.run("INSERT INTO records VALUES (?, ?, ?, ?, 0, ?, 1, ?, ?, 'c_1', NULL, NULL, 0)", [
                .text(record.id), .text(record.kind), .real(record.time), .real(record.updated), .text(record.contentHash),
                .text(record.canonicalJSON), .text(SearchText.folded(record)),
            ])
            try old.run("INSERT INTO meta VALUES ('link', ?)", [.text(#"{"hub":"h_1","name":"lab","address":"http://a","client":"c_1","cursor":7,"synced":null}"#)])
        }
        let store = try SQLiteRecordStore(url: url)
        let link = try await store.link()
        XCTAssertEqual(link, RemoteLink(hub: "h_1", name: "lab", address: "http://a", client: "c_1", cursor: 7))
        var count = try await store.pendingCount()
        XCTAssertEqual(count, 0)                                             // what was settled stays settled
        // And the new rule works on it.
        _ = try await store.write(entry("new", "after the change", updated: 20))
        let new = try await store.record(id: "new")!
        var answered = new
        answered.rev = 8
        try await store.settle(id: "new", sentHash: new.record.contentHash, hubRecord: answered)
        count = try await store.pendingCount()
        XCTAssertEqual(count, 1)
        try await store.merge([answered])
        try await store.setCursor(8, epoch: "e_1")
        count = try await store.pendingCount()
        XCTAssertEqual(count, 0)
        let all = try await store.records()
        XCTAssertEqual(Set(all.map(\.id)), ["new", "old"])
    }

    func testAStoreInAFileIsThereAgainAndTellsOfChanges() async throws {
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("fx-store-\(UUID().uuidString)")
        defer { try? FileManager.default.removeItem(at: folder) }
        let url = folder.appendingPathComponent("deep/records.sqlite")
        do {
            let store = try SQLiteRecordStore(url: url)
            let updates = await store.updates()
            _ = try await store.write(entry("kept", "🌙 stays — «here»", time: 1791460800.25, updated: 1791460912.8))
            try await store.setLink(hub: "h_1", name: "lab", address: "http://a", client: "c_1")
            var seen: Int64 = 0
            for await revision in updates { seen = revision; break }
            XCTAssertEqual(seen, 1)
        }
        let store = try SQLiteRecordStore(url: url)
        let kept = try await store.record(id: "kept")
        XCTAssertEqual(kept?.record, entry("kept", "🌙 stays — «here»", time: 1791460800.25, updated: 1791460912.8))
        XCTAssertEqual(kept?.rev, 1)
        let link = try await store.link()
        XCTAssertEqual(link?.hub, "h_1")
        let next = try await store.write(entry("more", "x"))
        XCTAssertEqual(next.record.rev, 2)
    }

    func testBlobFilesAreNamedByTheirBytes() throws {
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("fx-blobs-\(UUID().uuidString)")
        defer { try? FileManager.default.removeItem(at: folder) }
        let files = BlobFiles(root: folder.appendingPathComponent("blobs"), cache: folder.appendingPathComponent("cache"))
        let blob = try files.add(Data("hello".utf8), type: "image/jpeg", width: 4, height: 3)
        XCTAssertEqual(blob.hash, "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824")
        XCTAssertEqual(blob.role, "photo")
        XCTAssertEqual(blob.size, 5)
        XCTAssertEqual(files.localURL(for: blob)?.lastPathComponent, blob.hash + ".jpg")
        XCTAssertEqual(try files.add(Data("hello".utf8), type: "image/jpeg"), BlobRef(hash: blob.hash, type: "image/jpeg", size: 5, role: "photo"))
        XCTAssertEqual(try SHA256Text.hex(ofFileAt: files.localURL(for: blob)!), blob.hash)

        // A file made here is moved to its place and named by its bytes, as bytes in memory are.
        let made = folder.appendingPathComponent("story.mp4"), again = folder.appendingPathComponent("story-again.mp4")
        let bytes = Data((0 ..< 3_000_000).map { UInt8(truncatingIfNeeded: $0 &* 31) })
        try bytes.write(to: made)
        try bytes.write(to: again)
        let video = try files.add(fileAt: made, type: "video/mp4", width: 1080, height: 1920, duration: 2.5, poster: blob.hash)
        XCTAssertEqual(video.hash, SHA256Text.hex(of: bytes))
        XCTAssertEqual(video, BlobRef(hash: video.hash, type: "video/mp4", size: 3_000_000, role: "video", width: 1080, height: 1920, duration: 2.5, poster: blob.hash))
        XCTAssertEqual(files.localURL(for: video), files.ownURL(hash: video.hash, type: "video/mp4"))
        XCTAssertEqual(files.localURL(for: video)?.lastPathComponent, video.hash + ".mp4")
        XCTAssertFalse(FileManager.default.fileExists(atPath: made.path), "the file was moved, not copied")
        XCTAssertEqual(try files.add(fileAt: again, type: "video/mp4", width: 1080, height: 1920, duration: 2.5, poster: blob.hash), video)
        XCTAssertFalse(FileManager.default.fileExists(atPath: again.path), "the same bytes are kept once")
        XCTAssertThrowsError(try files.add(fileAt: made, type: "video/mp4"), "there is no such file any more")
        // One that no record came to name can be dropped again; the others stay.
        files.removeOwn(video)
        XCTAssertNil(files.localURL(for: video))
        XCTAssertNotNil(files.localURL(for: blob))
        files.removeOwn(video)

        // A download is kept only when its bytes are the ones asked for.
        let good = folder.appendingPathComponent("download-1"), bad = folder.appendingPathComponent("download-2")
        try Data("fetched".utf8).write(to: good)
        try Data("something else".utf8).write(to: bad)
        let hash = SHA256Text.hex(of: Data("fetched".utf8))
        XCTAssertNil(files.localURL(hash: hash, type: "image/heic"))
        XCTAssertThrowsError(try files.keepFetched(bad, hash: hash, type: "image/heic"))
        XCTAssertFalse(FileManager.default.fileExists(atPath: bad.path))
        let kept = try files.keepFetched(good, hash: hash, type: "image/heic")
        XCTAssertEqual(files.localURL(hash: hash, type: "image/heic"), kept)
        XCTAssertTrue(kept.path.contains("/cache/originals/"))
        XCTAssertNil(files.localThumbnail(hash: hash, size: 512))
        let thumb = folder.appendingPathComponent("download-3")
        try Data("thumb".utf8).write(to: thumb)
        XCTAssertEqual(try files.keepThumbnail(thumb, hash: hash, size: 512), files.localThumbnail(hash: hash, size: 512))
    }
}
