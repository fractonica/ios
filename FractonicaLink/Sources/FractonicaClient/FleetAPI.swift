import Foundation
import FractonicaRecords

/// What an app says of itself to become a device of the fleet (spec 13 §13.10): the `node`
/// block of a pairing and of `PUT /v1/me/node`.
public struct NodeBlock: Sendable, Hashable {
    /// 12 hex digits, made once by the app and kept (``TokenVault/nodeID()``).
    public let deviceID: String
    /// What it runs on (`apple-iphone`) and which app it is: 1 to 48 of `a-z 0-9 . _ -`.
    public let board: String
    public let profile: String
    /// The name to ask for. Without one the hub makes one of the client's name; a device the
    /// fleet knows keeps the name it has.
    public let alias: String?

    public init(deviceID: String, board: String, profile: String, alias: String? = nil) {
        self.deviceID = deviceID
        self.board = board
        self.profile = profile
        self.alias = alias
    }

    var json: JSONValue {
        var object: JSONObject = ["device_id": .string(deviceID), "board": .string(board), "profile": .string(profile)]
        if let alias { object["alias"] = .string(alias) }
        return .object(object)
    }
}

/// What the hub answers a device: its address and name, and where the hub's node port is.
/// Asked again before every start of the node, because the name and the boot counter's floor
/// may have changed.
public struct NodeEnrolment: Sendable, Hashable {
    public let deviceID: String
    public let alias: String
    public let aliasRevision: UInt32
    public let address: UInt16
    public let network: UInt16
    public let epochFloor: UInt16
    public let host: String
    /// The hub's IPv4, for when its name has no answer.
    public let ip: String
    public let port: UInt16

    /// `nil` for anything that is not the hub's `node` object, or holds a number no node can have.
    public init?(json: JSONValue?) {
        func whole<T: FixedWidthInteger>(_ key: String) -> T? { json?[key]?.integer.flatMap { T(exactly: $0) } }
        guard let deviceID = json?["device_id"]?.string, let alias = json?["alias"]?.string,
              let address: UInt16 = whole("addr"), let network: UInt16 = whole("net"), let port: UInt16 = whole("port") else { return nil }
        self.deviceID = deviceID
        self.alias = alias
        self.address = address
        self.network = network
        self.port = port
        aliasRevision = whole("alias_rev") ?? 0
        epochFloor = whole("epoch_floor") ?? 1
        ip = json?["ip"]?.string ?? ""
        host = json?["host"]?.string ?? ip
    }
}

/// The device a client is, as the hub lists it.
public struct ClientNode: Sendable, Hashable {
    public let deviceID: String
    public let alias: String

    init?(json: JSONValue?) {
        guard let id = json?["device_id"]?.string else { return nil }
        deviceID = id
        alias = json?["alias"]?.string ?? ""
    }
}

/// The answer of one of the hub's operations. A refusal is an answer too: the operation ran
/// and said no (`DEVICE_OFFLINE`). What never reached it is thrown as ``HubError``.
public struct OpAnswer: Sendable {
    public let ok: Bool
    /// What it answers, when it went well.
    public let data: JSONValue
    /// Its own code and sentence, when it did not.
    public let code: String?
    public let message: String?
}

extension HubAPI {
    /// `PUT /v1/me/node`: this client is a device of the fleet. The same block answers the same
    /// device, with the name and address it has now. Needs the scope `node`; `404` is a hub from
    /// before it knew this.
    public func enrol(_ block: NodeBlock, timeout: TimeInterval = HubAPI.timeout) async throws -> NodeEnrolment {
        let (status, json) = try await send(request("PUT", "v1/me/node", timeout: timeout), json: block.json)
        // The answer is the node object, alone or under its name.
        guard let node = NodeEnrolment(json: json["node"] ?? json) else { throw HubError.badAnswer(status, "no node") }
        return node
    }

    /// `DELETE /v1/me/node`: a device no more, and still paired.
    public func leaveFleet() async throws {
        _ = try await send(request("DELETE", "v1/me/node"))
    }

    /// `POST /v1/me/screen`: the address of the hub's page as this device's screen (spec 13
    /// §13.13), with the page's own key in it. The key is the same each time, and opens only what
    /// this screen shows: keep the address out of logs. Needs `node`, and the app to be a device.
    public func screen(timeout: TimeInterval = HubAPI.timeout) async throws -> URL {
        let (status, json) = try await send(request("POST", "v1/me/screen", timeout: timeout), json: [:])
        guard let key = json["key"]?.string, !key.isEmpty, let page = json["page"]?.string, page.hasPrefix("/"),
              var parts = URLComponents(url: address.url, resolvingAgainstBaseURL: false) else { throw HubError.badAnswer(status, "no page") }
        parts.path += page
        parts.fragment = "screen=" + key
        guard let url = parts.url else { throw HubError.badAnswer(status, "no page") }
        return url
    }

    /// `POST /v1/op/{name}`: one of the operations spec 13a opens to clients. Needs `devices`.
    public func op(_ name: String, _ input: JSONObject = [:]) async throws -> OpAnswer {
        let (status, json) = try await send(request("POST", "v1/op/\(name)", timeout: 40), json: .object(input))
        guard let ok = json["ok"]?.bool else { throw HubError.badAnswer(status, "no result") }
        return OpAnswer(ok: ok, data: json["data"] ?? .null, code: json["error"]?["code"]?.string, message: json["error"]?["message"]?.string)
    }
}

extension TokenVault {
    /// The id this app has as a device of the fleet, made once and kept: 12 hex digits marked as
    /// made up ("locally administered"), which the id of a board never is (spec 13 §13.10).
    public func nodeID() -> String {
        if let id = read("node"), id.count == 12 { return id }
        var bytes = (0..<6).map { _ in UInt8.random(in: 0...255) }
        bytes[0] = (bytes[0] & 0xFC) | 0x02
        let id = bytes.map { String(format: "%02x", $0) }.joined()
        try? write(id, for: "node")
        return id
    }
}
