import Foundation

/// The record store of an app: one SQLite file (or none, in memory), written through one
/// actor.
///
/// Every record is kept as its canonical JSON with the columns the queries need beside it.
/// `rev` is this store's own change number. `pending` marks a version that waits: the linked
/// hub's feed has not passed it. `sent` is the change number the hub answered when it took
/// that version, and is empty while the version is still to send. A record is never
/// removed: a deletion is a tombstone, as on a hub.
public actor SQLiteRecordStore: RecordStore {
    private let database: SQLiteDatabase
    private var lastRevision: Int64 = 0
    private var listeners: [UUID: AsyncStream<Int64>.Continuation] = [:]

    /// 2 added `records.sent`.
    private static let schemaVersion: Int64 = 2
    private static let columns = "json, source, editor, fx, rev, chash, pending"

    /// Opens the store in the file at `url`, making it and its folder when they are not
    /// there; with no `url` the store lives in memory and ends with the value.
    public init(url: URL? = nil) throws {
        if let url {
            try FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
        }
        database = try SQLiteDatabase(path: url?.path)
        if url != nil {
            try database.execute("PRAGMA journal_mode = WAL; PRAGMA synchronous = NORMAL;")
        }
        let version = try database.first("PRAGMA user_version") { $0.integer(0) } ?? 0
        guard version <= SQLiteRecordStore.schemaVersion else {
            throw SQLiteError(code: 0, message: "the store was written by a later version of the app (schema \(version))")
        }
        try database.execute("""
            CREATE TABLE IF NOT EXISTS records (
              id TEXT PRIMARY KEY, kind TEXT NOT NULL, time REAL NOT NULL, updated REAL NOT NULL,
              deleted INTEGER NOT NULL, chash TEXT NOT NULL, rev INTEGER NOT NULL, json TEXT NOT NULL,
              search TEXT NOT NULL, source TEXT, editor TEXT, fx TEXT, pending INTEGER NOT NULL, sent INTEGER
            ) WITHOUT ROWID;
            CREATE UNIQUE INDEX IF NOT EXISTS records_rev ON records (rev);
            CREATE INDEX IF NOT EXISTS records_time ON records (deleted, time DESC, id DESC);
            CREATE INDEX IF NOT EXISTS records_pending ON records (rev) WHERE pending = 1;
            CREATE TABLE IF NOT EXISTS parked (
              id TEXT PRIMARY KEY, chash TEXT NOT NULL, code TEXT NOT NULL, message TEXT NOT NULL
            ) WITHOUT ROWID;
            CREATE TABLE IF NOT EXISTS meta (key TEXT PRIMARY KEY, value TEXT NOT NULL) WITHOUT ROWID;
            """)
        if version == 1 {
            // A store of schema 1 cleared `pending` on the hub's answer: what it holds as
            // settled stays so, and from here on a sent record waits for the feed.
            try database.execute("ALTER TABLE records ADD COLUMN sent INTEGER")
        }
        try database.execute("PRAGMA user_version = \(SQLiteRecordStore.schemaVersion)")
        lastRevision = try database.first("SELECT COALESCE(MAX(rev), 0) FROM records") { $0.integer(0) } ?? 0
    }

    // MARK: Rows

    private struct Row {
        var stored: StoredRecord
        var hash: String
        var pending: Bool
    }

    private func read(_ row: SQLiteRow) throws -> Row {
        guard let text = row.text(0), let hash = row.text(5) else { throw SQLiteError(code: 0, message: "a record row without its text") }
        var stored = StoredRecord(try Record(json: try JSONValue(parsing: text)))
        stored.source = row.text(1)
        stored.editor = row.text(2)
        stored.fx = try row.text(3).flatMap { Fx(json: try JSONValue(parsing: $0)) }
        stored.rev = row.integer(4)
        return Row(stored: stored, hash: hash, pending: row.integer(6) != 0)
    }

    private func row(_ id: String) throws -> Row? {
        try database.first("SELECT \(SQLiteRecordStore.columns) FROM records WHERE id = ?", [.text(id)], read)
    }

    /// Keeps `stored` as the record's one version, under the next change number.
    private func save(_ stored: StoredRecord, hash: String, pending: Bool) throws -> StoredRecord {
        var stored = stored
        lastRevision += 1
        stored.rev = lastRevision
        let record = stored.record
        try database.run("""
            INSERT INTO records (id, kind, time, updated, deleted, chash, rev, json, search, source, editor, fx, pending)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (id) DO UPDATE SET kind = excluded.kind, time = excluded.time, updated = excluded.updated,
              deleted = excluded.deleted, chash = excluded.chash, rev = excluded.rev, json = excluded.json,
              search = excluded.search, source = excluded.source, editor = excluded.editor, fx = excluded.fx,
              pending = excluded.pending, sent = NULL
            """, [
                .text(record.id), .text(record.kind), .real(record.time), .real(record.updated),
                .integer(record.deleted ? 1 : 0), .text(hash), .integer(stored.rev), .text(record.canonicalJSON),
                .text(record.deleted ? "" : SearchText.folded(record)), .optional(stored.source), .optional(stored.editor),
                .optional(stored.fx.map { JSONValue.object($0.json).text }), .integer(pending ? 1 : 0),
            ])
        return stored
    }

    /// What the hub alone says of a record: who made it, who wrote it last, its reading.
    /// With `sentAt`, the hub's change number for it, the record goes on waiting until the
    /// feed reaches that number; without, the feed has carried this very version.
    private func setHubFields(of id: String, from hub: StoredRecord, sentAt: Int64? = nil) throws {
        try database.run("UPDATE records SET source = ?, editor = ?, fx = ?, pending = ?, sent = ? WHERE id = ?", [
            .optional(hub.source), .optional(hub.editor), .optional(hub.fx.map { JSONValue.object($0.json).text }),
            .integer(sentAt == nil ? 0 : 1), sentAt.map(SQLiteValue.integer) ?? .null, .text(id),
        ])
    }

    private func told() {
        for listener in listeners.values { listener.yield(lastRevision) }
    }

    // MARK: Records

    public func write(_ record: Record) throws -> WriteResult {
        let record = try record.normalized()
        let hash = record.contentHash
        let result = try database.transaction { () -> WriteResult in
            let current = try row(record.id)
            let outcome = LastWriter.decide(
                stored: current.map { (updated: $0.stored.updated, hash: $0.hash) }, incoming: (updated: record.updated, hash: hash))
            if let current, outcome == .same || outcome == .keep { return WriteResult(record: current.stored, outcome: outcome) }
            // The hub's reading belongs to the time it was made for.
            let fx = current.flatMap { $0.stored.time == record.time ? $0.stored.fx : nil }
            let stored = try save(StoredRecord(record, source: current?.stored.source, editor: nil, fx: fx), hash: hash, pending: true)
            try database.run("DELETE FROM parked WHERE id = ?", [.text(record.id)])
            return WriteResult(record: stored, outcome: outcome)
        }
        if result.changed { told() }
        return result
    }

    public func delete(id: String, at now: Double) throws -> StoredRecord? {
        guard let current = try row(id) else { return nil }
        if current.stored.deleted { return current.stored }
        return try write(current.stored.record.tombstone(at: now)).record
    }

    public func record(id: String) throws -> StoredRecord? { try row(id)?.stored }

    private func filter(_ query: RecordQuery) -> (sql: String, values: [SQLiteValue]) {
        var parts: [String] = [], values: [SQLiteValue] = []
        if !query.includeDeleted { parts.append("deleted = 0") }
        if !query.kinds.isEmpty {
            parts.append("(" + query.kinds.map { kind in
                // `feed.*`: whatever begins with `feed.` and goes on.
                guard kind.hasSuffix(".*") else { values.append(.text(kind)); return "kind = ?" }
                let family = String(kind.dropLast())
                values += [.text(family), .text(family)]
                return "(substr(kind, 1, length(?)) = ? AND length(kind) > \(family.unicodeScalars.count))"
            }.joined(separator: " OR ") + ")")
        }
        for term in SearchText.terms(query.search) { parts.append("instr(search, ?) > 0"); values.append(.text(term)) }
        return (parts.isEmpty ? "" : " WHERE " + parts.joined(separator: " AND "), values)
    }

    public func records(_ query: RecordQuery = RecordQuery()) throws -> [StoredRecord] {
        var (sql, values) = filter(query)
        sql = "SELECT \(SQLiteRecordStore.columns) FROM records" + sql + " ORDER BY time DESC, id DESC"
        if query.limit != nil || query.offset > 0 {
            sql += " LIMIT ? OFFSET ?"
            values += [.integer(Int64(query.limit ?? -1)), .integer(Int64(max(0, query.offset)))]
        }
        return try database.query(sql, values) { try read($0).stored }
    }

    public func count(_ query: RecordQuery = RecordQuery()) throws -> Int {
        let (sql, values) = filter(query)
        return Int(try database.first("SELECT COUNT(*) FROM records" + sql, values) { $0.integer(0) } ?? 0)
    }

    public func revision() -> Int64 { lastRevision }

    public func updates() -> AsyncStream<Int64> {
        let id = UUID()
        let (stream, continuation) = AsyncStream<Int64>.makeStream(bufferingPolicy: .bufferingNewest(1))
        listeners[id] = continuation
        continuation.onTermination = { [weak self] _ in Task { await self?.forget(id) } }
        return stream
    }

    private func forget(_ id: UUID) { listeners[id] = nil }

    // MARK: The linked hub

    private func meta(_ key: String) throws -> String? {
        try database.first("SELECT value FROM meta WHERE key = ?", [.text(key)]) { $0.text(0) } ?? nil
    }

    private func setMeta(_ key: String, _ value: String) throws {
        try database.run("INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT (key) DO UPDATE SET value = excluded.value", [.text(key), .text(value)])
    }

    public func link() throws -> RemoteLink? {
        guard let text = try meta("link"), let json = try? JSONValue(parsing: text),
              let hub = json["hub"]?.string, let address = json["address"]?.string else { return nil }
        return RemoteLink(
            hub: hub, name: json["name"]?.string ?? "", address: address, client: json["client"]?.string ?? "",
            cursor: json["cursor"]?.integer ?? 0, epoch: json["epoch"]?.string, synced: json["synced"]?.number)
    }

    private func keep(_ link: RemoteLink) throws {
        let json: JSONValue = [
            "hub": .string(link.hub), "name": .string(link.name), "address": .string(link.address), "client": .string(link.client),
            "cursor": .number(Double(link.cursor)), "epoch": link.epoch.map(JSONValue.string) ?? .null,
            "synced": link.synced.map(JSONValue.number) ?? .null,
        ]
        try setMeta("link", json.text)
    }

    public func setLink(hub: String, name: String, address: String, client: String) throws {
        try database.transaction {
            var link = RemoteLink(hub: hub, name: name, address: address, client: client)
            if let old = try self.link(), old.hub == hub {
                // The same hub. As the same client it goes on where it was; a new client may
                // see other kinds, so it reads the feed again, and sends nothing twice.
                if old.client == client {
                    link.cursor = old.cursor
                    link.epoch = old.epoch
                }
                link.synced = old.synced
                // What the old token sent and the feed never passed is sent once more.
                try database.run("UPDATE records SET sent = NULL WHERE pending = 1")
            } else {
                try database.run("UPDATE records SET pending = 1, sent = NULL")
                try database.run("DELETE FROM parked")
            }
            try keep(link)
        }
        told()
    }

    public func restartLink() throws {
        try database.transaction {
            guard var link = try self.link() else { return }
            link.cursor = 0
            link.epoch = nil
            try keep(link)
            try database.run("UPDATE records SET pending = 1, sent = NULL WHERE id NOT IN (SELECT id FROM parked)")
        }
        told()
    }

    public func setCursor(_ cursor: Int64, epoch: String?) throws {
        // The cursor passing a sent record's number settles nothing: `merge` does, when the
        // feed tells of the record itself.
        guard var link = try self.link(), link.cursor != cursor || link.epoch != epoch else { return }
        link.cursor = cursor
        link.epoch = epoch
        try keep(link)
    }

    public func setSynced(_ time: Double) throws {
        guard var link = try self.link() else { return }
        link.synced = time
        try keep(link)
        told()
    }

    @discardableResult
    public func merge(_ records: [StoredRecord]) throws -> Int {
        var changed = 0, touched = false
        try database.transaction {
            for incoming in records {
                let record = try incoming.record.normalized()
                let hash = record.contentHash
                let current = try row(record.id)
                switch LastWriter.decide(stored: current.map { (updated: $0.stored.updated, hash: $0.hash) }, incoming: (updated: record.updated, hash: hash)) {
                case .create, .replace:
                    var stored = incoming
                    stored.record = record
                    _ = try save(stored, hash: hash, pending: false)
                    try database.run("DELETE FROM parked WHERE id = ?", [.text(record.id)])
                    changed += 1
                case .same:
                    // The hub holds this very version: what it alone says of it is news.
                    if let current, current.pending || current.stored.source != incoming.source || current.stored.editor != incoming.editor || current.stored.fx != incoming.fx {
                        try setHubFields(of: record.id, from: incoming)
                        try database.run("DELETE FROM parked WHERE id = ?", [.text(record.id)])
                        touched = true
                    }
                case .keep:
                    // Ours wins, so the hub must hear of it (unless it already refused it):
                    // also when it was sent before, for the feed carries an older version.
                    try database.run("UPDATE records SET pending = 1, sent = NULL WHERE id = ? AND id NOT IN (SELECT id FROM parked)", [.text(record.id)])
                }
            }
        }
        if changed > 0 || touched { told() }
        return changed
    }

    public func pending(limit: Int) throws -> [StoredRecord] {
        try database.query("SELECT \(SQLiteRecordStore.columns) FROM records WHERE pending = 1 AND sent IS NULL ORDER BY rev LIMIT ?", [.integer(Int64(limit))]) { try read($0).stored }
    }

    public func pendingCount() throws -> Int {
        Int(try database.first("SELECT COUNT(*) FROM records WHERE pending = 1") { $0.integer(0) } ?? 0)
    }

    public func settle(id: String, sentHash: String, hubRecord: StoredRecord) throws {
        let done = try database.transaction { () -> Bool in
            guard let current = try row(id), current.hash == sentHash else { return false }
            let record = try hubRecord.record.normalized()
            guard record.id == id else { return false }
            let hash = record.contentHash
            if hash == current.hash {
                // The hub took ours. It is safe once the feed has told of it, which it may
                // have done already (the feed is also read while a pass sends). A hub that
                // answers no change number is not one of spec 12, and is taken at its word.
                let waits = current.pending && hubRecord.rev > 0
                try setHubFields(of: id, from: hubRecord, sentAt: waits ? hubRecord.rev : nil)
            } else {
                // The hub kept its own version (409). It is taken as it is, also where this
                // store's own rule would have kept ours: the two must end up the same.
                var stored = hubRecord
                stored.record = record
                _ = try save(stored, hash: hash, pending: false)
            }
            try database.run("DELETE FROM parked WHERE id = ?", [.text(id)])
            return true
        }
        if done { told() }
    }

    public func resendUnconfirmed() throws {
        try database.run("UPDATE records SET sent = NULL WHERE pending = 1 AND sent IS NOT NULL")
    }

    public func park(id: String, sentHash: String, code: String, message: String) throws {
        let done = try database.transaction { () -> Bool in
            guard let current = try row(id), current.hash == sentHash else { return false }
            try database.run("UPDATE records SET pending = 0, sent = NULL WHERE id = ?", [.text(id)])
            try database.run("""
                INSERT INTO parked (id, chash, code, message) VALUES (?, ?, ?, ?)
                ON CONFLICT (id) DO UPDATE SET chash = excluded.chash, code = excluded.code, message = excluded.message
                """, [.text(id), .text(sentHash), .text(code), .text(message)])
            return true
        }
        if done { told() }
    }

    public func parked() throws -> [ParkedRecord] {
        try database.query("SELECT id, chash, code, message FROM parked ORDER BY id") {
            ParkedRecord(id: $0.text(0) ?? "", hash: $0.text(1) ?? "", code: $0.text(2) ?? "", message: $0.text(3) ?? "")
        }
    }

    public func retryParked() throws {
        try database.transaction {
            try database.run("UPDATE records SET pending = 1, sent = NULL WHERE id IN (SELECT id FROM parked)")
            try database.run("DELETE FROM parked")
        }
        told()
    }
}
