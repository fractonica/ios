import Foundation

/// What a write did to a store.
public struct WriteResult: Sendable, Hashable {
    /// The record as the store now holds it: the one written, or the one that stayed.
    public let record: StoredRecord
    /// `create` and `replace` changed the store; `same` and `keep` left it as it was.
    public let outcome: LastWriter.Decision

    public var changed: Bool { outcome == .create || outcome == .replace }
}

/// Which records to read.
public struct RecordQuery: Sendable, Hashable {
    /// Only records of these kinds: a kind (`journal.entry`) or a family of them (`feed.*`).
    /// Empty reads every kind.
    public var kinds: [String]
    /// Words that must all be found (``SearchText``); empty finds everything.
    public var search: String
    /// Tombstones too.
    public var includeDeleted: Bool
    public var limit: Int?
    public var offset: Int

    public init(kind: String? = nil, search: String = "", includeDeleted: Bool = false, limit: Int? = nil, offset: Int = 0) {
        self.init(kinds: kind.map { [$0] } ?? [], search: search, includeDeleted: includeDeleted, limit: limit, offset: offset)
    }

    public init(kinds: [String], search: String = "", includeDeleted: Bool = false, limit: Int? = nil, offset: Int = 0) {
        self.kinds = kinds
        self.search = search
        self.includeDeleted = includeDeleted
        self.limit = limit
        self.offset = offset
    }
}

/// The hub a store is linked to, and how far the two have got.
public struct RemoteLink: Sendable, Hashable {
    /// The hub's record store id (`hub.id` of `GET /v1`).
    public var hub: String
    /// The hub's name, as it said it.
    public var name: String
    /// The base address the hub was reached at.
    public var address: String
    /// This app's client id at that hub.
    public var client: String
    /// The hub's change number this store has read up to.
    public var cursor: Int64
    /// The epoch the hub answered with that cursor (spec 12 §12.6): kept beside it and
    /// handed back with it, never compared here. `nil` from a hub that names none.
    public var epoch: String?
    /// When the two last agreed, in Unix seconds; `nil` before the first time.
    public var synced: Double?

    public init(hub: String, name: String, address: String, client: String, cursor: Int64 = 0, epoch: String? = nil, synced: Double? = nil) {
        self.hub = hub
        self.name = name
        self.address = address
        self.client = client
        self.cursor = cursor
        self.epoch = epoch
        self.synced = synced
    }
}

/// A record the hub refused for a reason that sending it again will not change.
public struct ParkedRecord: Sendable, Hashable, Identifiable {
    public let id: String
    /// The content hash of the version that was refused.
    public let hash: String
    /// The API's error code: `bad_request`, `forbidden`, `too_large`, `unprocessable`.
    public let code: String
    /// The hub's own sentence.
    public let message: String

    public init(id: String, hash: String, code: String, message: String) {
        self.id = id
        self.hash = hash
        self.code = code
        self.message = message
    }
}

/// A place records are kept on this device: every version by the last-writer rule of spec
/// 12 §12.4, deletions as tombstones, and for one linked hub what still has to be sent.
///
/// A record **waits** from the moment it is written here until the hub's change feed has
/// told of it (spec 12 §12.6): the hub's answer to the write is not enough, because a hub
/// whose store is put back from a copy right after it answered no longer has the record.
/// So a waiting record is in one of two states: *to send*, or *sent*, until ``merge(_:)``
/// meets the record in the feed. The feed's cursor passing the change number the hub
/// answered is not taken as proof: in a store that was put back, another record can have
/// that number.
///
/// ``SQLiteRecordStore`` is the one this package has.
public protocol RecordStore: Sendable {
    // MARK: Records, as an app writes and reads them

    /// Keeps a record made or edited here, unless the store holds a version that wins over
    /// it. A kept record waits to be sent to the linked hub.
    func write(_ record: Record) async throws -> WriteResult
    /// Replaces a record by its tombstone; `nil` when there is none to delete.
    func delete(id: String, at now: Double) async throws -> StoredRecord?
    func record(id: String) async throws -> StoredRecord?
    /// Newest `time` first; records of one time by id, last first.
    func records(_ query: RecordQuery) async throws -> [StoredRecord]
    func count(_ query: RecordQuery) async throws -> Int
    /// The store's own change number: it grows with every change.
    func revision() async throws -> Int64
    /// Tells of every change to the store, with the change number after it.
    func updates() async -> AsyncStream<Int64>

    // MARK: The linked hub

    func link() async throws -> RemoteLink?
    /// Links the store to a hub. Another hub than before starts from nothing: cursor 0, and
    /// every record waits to be sent. The same hub goes on where it was.
    func setLink(hub: String, name: String, address: String, client: String) async throws
    /// Forgets the link's cursor and epoch and marks every record as to send: for a hub whose
    /// store is not the one the cursor came from (`410 gone`), or that lost its data.
    func restartLink() async throws
    /// Keeps how far the hub's feed was read, with the epoch the hub answered beside it.
    func setCursor(_ cursor: Int64, epoch: String?) async throws
    func setSynced(_ time: Double) async throws

    /// Takes in records a hub answered from its change feed, each by the last-writer rule.
    /// A record that waits and is met here in the very version this store holds no longer
    /// waits: the hub holds it. Answers how many changed the store.
    @discardableResult func merge(_ records: [StoredRecord]) async throws -> Int
    /// Records to send now, oldest change first: those that wait and were not sent since
    /// they last changed.
    func pending(limit: Int) async throws -> [StoredRecord]
    /// How many records wait: to send, or sent and not yet told of by the hub's feed.
    func pendingCount() async throws -> Int
    /// Settles a record the hub answered for: `hubRecord` is what the hub now holds.
    /// Where it took ours (`200`, `201`) the record is marked as sent and goes on waiting
    /// until the feed tells of it; it does not wait when the feed already has, or when the
    /// hub answers no `rev` (a hub outside the spec, which cannot be held to this). Where
    /// it kept its own (`409`'s `details.current`) that version becomes ours and nothing waits. Nothing happens when the record changed here since
    /// `sentHash` was sent: it is still to send.
    func settle(id: String, sentHash: String, hubRecord: StoredRecord) async throws
    /// Lets every record that was sent, and that the feed has not told of, be sent again.
    /// Called once the feed was read to its end: such a record is one the hub answered for
    /// and no longer holds. Sending a version the hub does hold changes nothing there.
    func resendUnconfirmed() async throws
    /// Sets aside a record the hub refused, until it changes here or ``retryParked()``.
    func park(id: String, sentHash: String, code: String, message: String) async throws
    func parked() async throws -> [ParkedRecord]
    /// Lets every parked record wait to be sent again.
    func retryParked() async throws
}
