import CryptoKit
import Foundation

// A record to and from JSON, checked and normalised as a hub does it (spec 12 §12.2, §12.4;
// the devices hub's `records/record.ts`, ported function for function), and the canonical
// form whose hash breaks a tie of `updated`.

extension Record {
    /// Reads the written fields of a record from JSON, checked and normalised (spec 12
    /// §12.4): an absent optional field becomes `nil`, `[]` or `false`, an unknown field is
    /// dropped, and a tombstone carries no data, text, tags or blobs.
    /// - Parameter id: the id the caller already has (a path's); `nil` takes the body's. A
    ///   body whose `id` differs from it is refused.
    /// - Throws: ``RecordError``.
    public init(json: JSONValue, id: String? = nil) throws {
        guard let body = json.object else { throw RecordError.bad("the record must be a JSON object") }
        let bodyID = body["id"]?.string
        guard let id = id ?? bodyID, Record.isValidID(id) else {
            throw RecordError.bad("id must match [A-Za-z0-9._:-]{1,128}")
        }
        if let given = body["id"], !(given.string.map { $0.utf16.elementsEqual(id.utf16) } ?? false) {
            throw RecordError.bad("the id in the body differs from the id in the path")
        }
        guard let kind = body["kind"]?.string, Record.isValidKind(kind) else {
            throw RecordError.bad("kind must be dotted lowercase, like journal.entry")
        }
        guard let time = body["time"]?.finite else { throw RecordError.bad("time must be Unix seconds") }
        guard let created = body["created"]?.finite else { throw RecordError.bad("created must be Unix seconds") }
        guard let updated = body["updated"]?.finite else { throw RecordError.bad("updated must be Unix seconds") }
        var end: Double?
        if let value = body["end"], !value.isNull {
            guard let number = value.finite else { throw RecordError.bad("end must be Unix seconds or null") }
            end = number
        }
        var zone: String?
        if let value = body["zone"], !value.isNull {
            guard let name = value.string, name.utf16.count <= 64 else {
                throw RecordError.bad("zone must be an IANA zone name")
            }
            zone = name
        }
        let deleted = body["deleted"]?.bool == true
        self.init(id: id, kind: kind, time: time, end: end, zone: zone, created: created, updated: updated, deleted: deleted)
        guard !deleted else { return }

        guard let data = body["data"]?.object else { throw RecordError.bad("data must be a JSON object") }
        guard JSONValue.object(data).text.utf8.count <= Record.maxDataBytes else {
            throw RecordError(code: .tooLarge, message: "data is larger than 1 MB")
        }
        self.data = data
        if let value = body["text"], !value.isNull {
            guard let text = value.string else { throw RecordError.bad("text must be a string") }
            self.text = text
        }
        if let value = body["tags"], !value.isNull {
            guard let items = value.array, items.count <= 256 else { throw RecordError.bad("tags must be short strings") }
            tags = try items.map {
                guard let tag = $0.string, tag.utf16.count <= 128 else { throw RecordError.bad("tags must be short strings") }
                return tag
            }
        }
        if let value = body["blobs"], !value.isNull {
            guard let items = value.array, items.count <= 1000 else { throw RecordError.bad("blobs must be a list") }
            blobs = try items.enumerated().map { try BlobRef(json: $1, index: $0) }
        }
    }

    /// This record checked and normalised, as ``init(json:id:)`` does for one read from JSON:
    /// what a store keeps and what a hub would store.
    public func normalized() throws -> Record {
        try Record(json: .object(json), id: id)
    }

    /// The written fields as a JSON object: the body of a `PUT`, and what the canonical form
    /// is made of.
    public var json: JSONObject {
        [
            "id": .string(id),
            "kind": .string(kind),
            "time": .number(time),
            "end": end.map(JSONValue.number) ?? .null,
            "zone": zone.map(JSONValue.string) ?? .null,
            "data": .object(data),
            "text": text.map(JSONValue.string) ?? .null,
            "tags": .array(tags.map(JSONValue.string)),
            "blobs": .array(blobs.map { .object($0.json) }),
            "created": .number(created),
            "updated": .number(updated),
            "deleted": .bool(deleted),
        ]
    }

    /// The canonical JSON of the written fields (spec 12 §12.4): what ``contentHash`` hashes.
    /// Meaningful for a normalised record.
    public var canonicalJSON: String { JSONValue.object(json).text }

    /// SHA-256 of the canonical form, lowercase hex: equal content, equal hash; a tie of
    /// `updated` goes to the greater one, compared as text.
    public var contentHash: String { SHA256Text.hex(of: Data(canonicalJSON.utf8)) }

    // MARK: The shapes of an id, a kind, a hash

    /// `[A-Za-z0-9._:-]{1,128}`.
    public static func isValidID(_ id: String) -> Bool {
        let units = id.utf8
        return (1 ... 128).contains(units.count) && units.allSatisfy { isAlphanumeric($0) || $0 == 0x2E || $0 == 0x5F || $0 == 0x3A || $0 == 0x2D }
    }

    /// `[a-z0-9]+(\.[a-z0-9_-]+)+`: dotted lowercase, at least two parts.
    public static func isValidKind(_ kind: String) -> Bool {
        let parts = kind.utf8.split(separator: 0x2E, omittingEmptySubsequences: false)
        guard parts.count >= 2 else { return false }
        for (index, part) in parts.enumerated() {
            guard !part.isEmpty else { return false }
            let allowed: (UInt8) -> Bool = index == 0
                ? { isLowerAlphanumeric($0) }
                : { isLowerAlphanumeric($0) || $0 == 0x5F || $0 == 0x2D }
            guard part.allSatisfy(allowed) else { return false }
        }
        return true
    }

    /// 64 lowercase hex digits: a SHA-256.
    public static func isValidHash(_ hash: String) -> Bool {
        let units = hash.utf8
        return units.count == 64 && units.allSatisfy { ($0 >= 0x30 && $0 <= 0x39) || ($0 >= 0x61 && $0 <= 0x66) }
    }

    private static func isLowerAlphanumeric(_ unit: UInt8) -> Bool {
        (unit >= 0x30 && unit <= 0x39) || (unit >= 0x61 && unit <= 0x7A)
    }

    private static func isAlphanumeric(_ unit: UInt8) -> Bool {
        isLowerAlphanumeric(unit) || (unit >= 0x41 && unit <= 0x5A)
    }
}

extension BlobRef {
    /// One entry of a record's `blobs`, normalised: the hash in lowercase, only the fields
    /// the API names, an optional field kept only when it has its type.
    init(json: JSONValue, index: Int) throws {
        guard let body = json.object else { throw RecordError.bad("blobs[\(index)] must be an object") }
        let hash = (body["hash"]?.string ?? "").lowercased()
        guard Record.isValidHash(hash) else {
            throw RecordError.bad("blobs[\(index)].hash must be a lowercase hex SHA-256")
        }
        guard let type = body["type"]?.string, !type.isEmpty else { throw RecordError.bad("blobs[\(index)].type is required") }
        guard let size = body["size"]?.integer, size >= 0 else {
            throw RecordError.bad("blobs[\(index)].size must be a byte count")
        }
        guard let role = body["role"]?.string, !role.isEmpty else { throw RecordError.bad("blobs[\(index)].role is required") }
        self.init(hash: hash, type: type, size: Int(size), role: role)
        name = body["name"]?.string
        width = body["width"]?.integer.map(Int.init)
        height = body["height"]?.integer.map(Int.init)
        duration = body["duration"]?.finite
        if let poster = body["poster"]?.string?.lowercased(), Record.isValidHash(poster) { self.poster = poster }
    }

    public var json: JSONObject {
        var object: JSONObject = ["hash": .string(hash), "type": .string(type), "size": .number(Double(size)), "role": .string(role)]
        if let name { object["name"] = .string(name) }
        if let width { object["width"] = .number(Double(width)) }
        if let height { object["height"] = .number(Double(height)) }
        if let duration { object["duration"] = .number(duration) }
        if let poster { object["poster"] = .string(poster) }
        return object
    }
}

extension StoredRecord {
    /// Reads a record as a hub answers it: the written fields (normalised) and the hub's own
    /// `source`, `editor`, `rev` and `fx`.
    public init(json: JSONValue) throws {
        self.init(try Record(json: json))
        source = json["source"]?.string
        editor = json["editor"]?.string
        rev = json["rev"]?.integer ?? 0
        fx = json["fx"].flatMap(Fx.init(json:))
    }

    /// The record as a store answers it: the written fields and the store's.
    public var json: JSONObject {
        var object = record.json
        if let source { object["source"] = .string(source) }
        if let editor { object["editor"] = .string(editor) }
        object["rev"] = .number(Double(rev))
        object["fx"] = fx.map { .object($0.json) } ?? .null
        return object
    }
}

extension Fx {
    /// Reads a hub's `fx`; `nil` when it is not an object. A field a newer hub adds is ignored.
    public init?(json: JSONValue) {
        guard let body = json.object else { return nil }
        stamp = body["stamp"]?.string
        clock = body["clock"]?.string
        if let pentad = body["pentad"]?.object, let index = pentad["index"]?.integer {
            self.pentad = Pentad(
                index: Int(index), name: pentad["name"]?.string ?? "", short: pentad["short"]?.string ?? "",
                helion: Int(pentad["helion"]?.integer ?? 0)
            )
        }
        if let helion = body["helion"]?.object, let number = helion["number"]?.integer {
            self.helion = Helion(number: Int(number), name: helion["name"]?.string ?? "")
        }
    }

    public var json: JSONObject {
        var object: JSONObject = ["stamp": stamp.map(JSONValue.string) ?? .null, "clock": clock.map(JSONValue.string) ?? .null]
        object["pentad"] = pentad.map {
            ["index": .number(Double($0.index)), "name": .string($0.name), "short": .string($0.short), "helion": .number(Double($0.helion))]
        } ?? .null
        object["helion"] = helion.map { ["number": .number(Double($0.number)), "name": .string($0.name)] } ?? .null
        return object
    }
}

extension JSONValue {
    /// A number that is finite (what a hub's `Number.isFinite` accepts).
    var finite: Double? {
        guard case .number(let value) = self, value.isFinite else { return nil }
        return value
    }
}

/// SHA-256 as lowercase hex: how API version 1 names a file and compares two versions.
public enum SHA256Text {
    public static func hex(of data: Data) -> String {
        SHA256.hash(data: data).map { byte in
            let text = String(byte, radix: 16)
            return byte < 16 ? "0" + text : text
        }.joined()
    }

    /// The hash of a file, read in pieces: a photo or a video never sits whole in memory.
    public static func hex(ofFileAt url: URL) throws -> String {
        let handle = try FileHandle(forReadingFrom: url)
        defer { try? handle.close() }
        var hasher = SHA256()
        while let chunk = try handle.read(upToCount: 1 << 20), !chunk.isEmpty {
            hasher.update(data: chunk)
        }
        return hasher.finalize().map { byte in
            let text = String(byte, radix: 16)
            return byte < 16 ? "0" + text : text
        }.joined()
    }
}
