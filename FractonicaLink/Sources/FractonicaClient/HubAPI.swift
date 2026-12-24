import Foundation
import FractonicaRecords

/// What a hub says it is (`GET /v1`, spec 13 §13.1).
public struct HubInfo: Sendable, Hashable {
    /// The record store's identity: the same after a move to another address.
    public let id: String
    public let name: String
    public let version: String
    /// The API's version: 1.
    public let api: Int
    /// Where the hub takes the streams of a device's cameras and microphone
    /// (`network.node_http_port`, spec 13 §13.2); `nil` from a hub that names none.
    public let streamPort: UInt16?
    /// Whether its page can be an app's screen (``HubAPI/screen()``); `false` from an older hub.
    public var screens = false
}

/// This app as a hub knows it (spec 13 §13.2).
public struct HubClient: Sendable, Hashable {
    public let id: String
    public let name: String
    public let kind: String
    public let scopes: [String]
    public let kinds: [String]
    /// When the hub revoked it, in Unix seconds; `nil` while its token is good.
    public let revoked: Double?
    /// The device it is in the fleet, when it is one (``HubAPI/enrol(_:)``).
    public let node: ClientNode?

    init?(json: JSONValue?) {
        guard let json, let id = json["id"]?.string else { return nil }
        self.id = id
        name = json["name"]?.string ?? ""
        kind = json["kind"]?.string ?? ""
        scopes = (json["scopes"]?.array ?? []).compactMap(\.string)
        kinds = (json["kinds"]?.array ?? []).compactMap(\.string)
        revoked = json["revoked"]?.number
        node = ClientNode(json: json["node"])
    }

    /// Whether it has the scope, or `admin`, which has every right over records. Over the
    /// fleet `admin` alone gives nothing (spec 13 §13.9): ask ``scopes`` for `devices` and `node`.
    public func may(_ scope: String) -> Bool { scopes.contains(scope) || scopes.contains("admin") }
}

/// What redeeming a pairing code gives (spec 13 §13.3). The token is shown this once.
public struct Pairing: Sendable {
    public let client: HubClient
    public let token: String
    public let hub: HubInfo
    /// The device the client became, when it asked to be one and the hub could make it one.
    public let node: NodeEnrolment?
    /// Why it did not become one. The pairing stands: ask again with ``HubAPI/enrol(_:)``.
    public let nodeError: HubError?
}

/// One page of a hub's change feed (spec 12 §12.6).
public struct ChangesPage: Sendable {
    public let changes: [StoredRecord]
    public let cursor: Int64
    public let more: Bool
    /// The epoch of the hub's store this cursor belongs to. A client keeps it with the
    /// cursor and hands both back; it never compares epochs itself (a hub begins a new one
    /// each time it starts). `nil` from a hub that names none.
    public let epoch: String?
}

/// A hub's answer for one record of a batch (spec 12 §12.4).
public struct BatchAnswer: Sendable {
    public let id: String
    public let status: Int
    /// The stored record, for `200` and `201`.
    public let record: StoredRecord?
    /// Why not, for anything else.
    public let error: HubError?
}

/// A refusal, in the API's own words (spec 13 §13.1), or the fact that no hub answered.
public struct HubError: Error, Sendable, Equatable, CustomStringConvertible {
    /// The HTTP status; 0 when no answer came.
    public let status: Int
    /// The API's code (`unauthorized`, `conflict`, …), or `unreachable`, or `bad_answer` for
    /// an answer that is not the API's.
    public let code: String
    public let message: String
    public let details: JSONObject

    public init(status: Int, code: String, message: String, details: JSONObject = [:]) {
        self.status = status
        self.code = code
        self.message = message
        self.details = details
    }

    public var description: String { message.isEmpty ? code : message }
    /// No hub answered at the address: off, away, or another network.
    public var isUnreachable: Bool { status == 0 }
    /// The token is not one the hub takes: the client was revoked, or the hub is another.
    public var isUnauthorized: Bool { status == 401 }
    /// `410`: the cursor is not from this store's history (the hub's store was put back from
    /// a copy, or lost its last writes). Forget the cursor and read from 0.
    public var isGone: Bool { status == 410 }
    /// For `409`: the record the hub holds.
    public var current: StoredRecord? { details["current"].flatMap { try? StoredRecord(json: $0) } }
    /// For `422`: the blobs the hub does not have.
    public var missing: [String] { (details["missing"]?.array ?? []).compactMap(\.string) }

    static func unreachable(_ error: any Error) -> HubError {
        HubError(status: 0, code: "unreachable", message: (error as NSError).localizedDescription)
    }

    static func badAnswer(_ status: Int, _ what: String) -> HubError {
        HubError(status: status, code: "bad_answer", message: "the hub's answer was not understood: \(what)")
    }

    init(status: Int, json: JSONValue?) {
        let error = json?["error"]
        self.init(
            status: status, code: error?["code"]?.string ?? "http_\(status)", message: error?["message"]?.string ?? "HTTP \(status)",
            details: error?["details"]?.object ?? [:])
    }
}

/// The API of a hub's client port, version 1: one method a route, nothing kept between calls.
public struct HubAPI: Sendable {
    public let address: HubAddress
    public let token: String?
    let connection: URLSession

    /// How long a plain request may take.
    public static let timeout: TimeInterval = 20

    public init(address: HubAddress, token: String? = nil, session: URLSession = HubAPI.session) {
        self.address = address
        self.token = token
        connection = session
    }

    /// The session every `HubAPI` shares unless given another: no cache, no cookies, and no
    /// waiting for a network that is not there.
    public static let session: URLSession = {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.waitsForConnectivity = false
        configuration.timeoutIntervalForRequest = timeout
        configuration.requestCachePolicy = .reloadIgnoringLocalCacheData
        configuration.httpShouldSetCookies = false
        configuration.urlCache = nil
        return URLSession(configuration: configuration)
    }()

    // MARK: Requests

    func request(_ method: String, _ path: String, _ query: [(String, String)] = [], timeout: TimeInterval = HubAPI.timeout) -> URLRequest {
        var request = URLRequest(url: address.endpoint(path, query), timeoutInterval: timeout)
        request.httpMethod = method
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        if let token { request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization") }
        return request
    }

    /// Sends a request and reads a JSON answer. Anything but 2xx is thrown as the hub's error.
    func send(_ request: URLRequest, json body: JSONValue? = nil) async throws -> (status: Int, json: JSONValue) {
        var request = request
        if let body {
            request.httpBody = body.data
            request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        }
        let (data, response) = try await transport { try await connection.data(for: request) }
        return try HubAPI.answer(data, response)
    }

    private static func answer(_ data: Data, _ response: URLResponse) throws -> (status: Int, json: JSONValue) {
        guard let http = response as? HTTPURLResponse else { throw HubError.badAnswer(0, "not HTTP") }
        let json = try? JSONValue(parsing: data)
        guard (200..<300).contains(http.statusCode) else { throw HubError(status: http.statusCode, json: json) }
        guard let json else { throw HubError.badAnswer(http.statusCode, "not JSON") }
        return (http.statusCode, json)
    }

    /// Runs a transfer; a failure to reach the hub becomes ``HubError`` with status 0, and a
    /// cancelled one stays a cancellation.
    private func transport<T>(_ body: () async throws -> T) async throws -> T {
        do {
            return try await body()
        } catch let error as URLError where error.code == .cancelled {
            throw CancellationError()
        } catch let error as URLError {
            throw HubError.unreachable(error)
        }
    }

    private static func info(_ json: JSONValue, status: Int) throws -> HubInfo {
        guard let id = json["hub"]?["id"]?.string, !id.isEmpty else { throw HubError.badAnswer(status, "no hub id") }
        return HubInfo(
            id: id, name: json["hub"]?["name"]?.string ?? "", version: json["hub"]?["version"]?.string ?? "", api: Int(json["api"]?.integer ?? 0),
            streamPort: json["network"]?["node_http_port"]?.integer.flatMap { UInt16(exactly: $0) }.flatMap { $0 == 0 ? nil : $0 },
            screens: json["screens"]?.bool ?? json["hub"]?["screens"]?.bool ?? false)
    }

    // MARK: Routes

    /// `GET /v1`: who is at the address. Needs no token.
    public func info(timeout: TimeInterval = HubAPI.timeout) async throws -> HubInfo {
        let (status, json) = try await send(request("GET", "v1", timeout: timeout))
        return try HubAPI.info(json, status: status)
    }

    /// `POST /v1/pair`: turns a pairing code into a token. Needs no token. With `node` the
    /// client becomes a device of the fleet in the same step (spec 13 §13.10); when that part
    /// fails the pairing stands and ``Pairing/nodeError`` says why.
    public func pair(code: String, name: String, kind: String = "device", platform: String, device: String, node: NodeBlock? = nil) async throws -> Pairing {
        var body: JSONObject = ["code": .string(code), "name": .string(name), "kind": .string(kind), "platform": .string(platform), "device": .string(device)]
        if let node { body["node"] = node.json }
        let (status, json) = try await send(request("POST", "v1/pair"), json: .object(body))
        guard let token = json["token"]?.string, !token.isEmpty, let client = HubClient(json: json["client"]) else {
            throw HubError.badAnswer(status, "no token")
        }
        return Pairing(
            client: client, token: token, hub: try HubAPI.info(json, status: status), node: NodeEnrolment(json: json["node"]),
            nodeError: json["node_error"].flatMap { $0.object == nil ? nil : HubError(status: status, json: ["error": $0]) })
    }

    /// `GET /v1/me`: this client, as the hub knows it now.
    public func me(timeout: TimeInterval = HubAPI.timeout) async throws -> HubClient {
        let (status, json) = try await send(request("GET", "v1/me", timeout: timeout))
        guard let client = HubClient(json: json["client"] ?? json) else { throw HubError.badAnswer(status, "no client") }
        return client
    }

    /// `DELETE /v1/me`: the client revokes itself, which is what unpairing is. Its token
    /// stops working at once; the hub keeps it listed as revoked, and keeps its records.
    @discardableResult
    public func revokeSelf(timeout: TimeInterval = HubAPI.timeout) async throws -> HubClient {
        let (status, json) = try await send(request("DELETE", "v1/me", timeout: timeout))
        guard let client = HubClient(json: json["client"] ?? json) else { throw HubError.badAnswer(status, "no client") }
        return client
    }

    /// `GET /v1/changes`: the change feed after `after`. With `wait`, the hub holds the
    /// request up to that many seconds (at most 30) while there is nothing to tell.
    ///
    /// `epoch` is the one a page answered with the cursor now passed as `after`. With it the
    /// hub refuses a cursor that is not from its store's history: `410` (``HubError/isGone``).
    /// Without it, and from 0, the hub never refuses.
    public func changes(after: Int64, epoch: String? = nil, limit: Int = 500, wait: Int = 0) async throws -> ChangesPage {
        var query = [("after", String(after)), ("limit", String(limit))]
        if let epoch, after > 0 { query.append(("epoch", epoch)) }
        if wait > 0 { query.append(("wait", String(wait))) }
        let (status, json) = try await send(request("GET", "v1/changes", query, timeout: HubAPI.timeout + TimeInterval(wait)))
        guard let list = json["changes"]?.array, let cursor = json["cursor"]?.integer else { throw HubError.badAnswer(status, "no changes") }
        // A record this version cannot read (a later API's) is left out, not fatal.
        return ChangesPage(
            changes: list.compactMap { try? StoredRecord(json: $0) }, cursor: cursor, more: json["more"]?.bool ?? false,
            epoch: json["epoch"]?.string)
    }

    /// `GET /v1/records/{id}`: one record as the hub holds it, a tombstone too.
    public func record(id: String) async throws -> StoredRecord {
        let (status, json) = try await send(request("GET", "v1/records/\(id)"))
        guard let stored = try? StoredRecord(json: json) else { throw HubError.badAnswer(status, "no record") }
        return stored
    }

    /// `PUT /v1/records/{id}`: writes one record; the hub's stored record comes back.
    public func put(_ record: Record) async throws -> StoredRecord {
        let (status, json) = try await send(request("PUT", "v1/records/\(record.id)"), json: .object(record.json))
        guard let stored = try? StoredRecord(json: json) else { throw HubError.badAnswer(status, "no record") }
        return stored
    }

    /// `POST /v1/records/batch`: up to 500 records, each decided as its own `PUT`.
    public func batch(_ records: [Record]) async throws -> [BatchAnswer] {
        let body: JSONValue = ["records": .array(records.map { .object($0.json) })]
        let (status, json) = try await send(request("POST", "v1/records/batch", timeout: 120), json: body)
        guard let results = json["results"]?.array else { throw HubError.badAnswer(status, "no results") }
        return results.compactMap { item in
            guard let id = item["id"]?.string, let status = item["status"]?.integer.map(Int.init) else { return nil }
            let record = item["record"].flatMap { try? StoredRecord(json: $0) }
            let error = (200..<300).contains(status) ? nil : HubError(status: status, json: item)
            return BatchAnswer(id: id, status: status, record: record, error: error)
        }
    }

    /// `POST /v1/blobs/check`: which of these files the hub does not have.
    public func missingBlobs(_ hashes: [String]) async throws -> [String] {
        guard !hashes.isEmpty else { return [] }
        let (status, json) = try await send(request("POST", "v1/blobs/check"), json: ["hashes": .array(hashes.map(JSONValue.string))])
        guard let missing = json["missing"]?.array else { throw HubError.badAnswer(status, "no list") }
        return missing.compactMap(\.string)
    }

    /// `PUT /v1/blobs/{hash}`: uploads a file. The hub checks the bytes against the hash.
    public func uploadBlob(hash: String, type: String, file: URL) async throws {
        var request = request("PUT", "v1/blobs/\(hash)", timeout: 600)
        request.setValue(type, forHTTPHeaderField: "Content-Type")
        let (data, response) = try await transport { try await connection.upload(for: request, fromFile: file) }
        _ = try HubAPI.answer(data, response)
    }

    /// `GET /v1/blobs/{hash}`: downloads a file, or with `thumb` a JPEG whose long side is at
    /// most that many pixels (64 to 2048). Answers a temporary file, the caller's to move.
    public func downloadBlob(hash: String, thumb: Int? = nil) async throws -> URL {
        let request = request("GET", "v1/blobs/\(hash)", thumb.map { [("thumb", String($0))] } ?? [], timeout: 600)
        let (file, response) = try await transport { try await connection.download(for: request) }
        guard let http = response as? HTTPURLResponse else { throw HubError.badAnswer(0, "not HTTP") }
        guard (200..<300).contains(http.statusCode) else {
            let json = (try? Data(contentsOf: file)).flatMap { try? JSONValue(parsing: $0) }
            try? FileManager.default.removeItem(at: file)
            throw HubError(status: http.statusCode, json: json)
        }
        // Out of the system's own temporary place, under a name that is this call's alone.
        let kept = FileManager.default.temporaryDirectory.appendingPathComponent("fx-blob-\(UUID().uuidString)")
        try FileManager.default.moveItem(at: file, to: kept)
        return kept
    }
}
