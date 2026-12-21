import Foundation

/// Where a hub's client port is: a base address, as a person types it or a pairing link
/// carries it (spec 13 §13.1). The API lives under it at `/v1`.
public struct HubAddress: Sendable, Hashable, CustomStringConvertible {
    /// The client port of spec 13, used when an address names none.
    public static let defaultPort = 7424

    /// `scheme://host:port`, with a path only for a hub behind another server.
    public let url: URL

    /// Reads an address as typed: `mac.local`, `192.0.2.10:7424`, `http://host:7424/v1/`.
    /// Without a scheme it is `http`; `http` without a port is the client port.
    public init?(_ text: String) {
        var text = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty, !text.contains(where: \.isWhitespace) else { return nil }
        if !text.contains("://") { text = "http://" + text }
        guard var parts = URLComponents(string: text), let scheme = parts.scheme?.lowercased(),
              scheme == "http" || scheme == "https", let host = parts.host, !host.isEmpty else { return nil }
        var path = parts.path
        while path.hasSuffix("/") { path.removeLast() }
        if path.hasSuffix("/v1") { path.removeLast(3) }
        parts.scheme = scheme
        parts.path = path
        parts.query = nil
        parts.fragment = nil
        parts.user = nil
        parts.password = nil
        if parts.port == nil, scheme == "http" { parts.port = HubAddress.defaultPort }
        guard let url = parts.url else { return nil }
        self.url = url
    }

    public var description: String { url.absoluteString }

    /// The address of one API route: `endpoint("v1/changes", ["after": "0"])`.
    func endpoint(_ path: String, _ query: [(String, String)] = []) -> URL {
        var parts = URLComponents(url: url, resolvingAgainstBaseURL: false) ?? URLComponents()
        parts.path += "/" + path
        if !query.isEmpty { parts.queryItems = query.map { URLQueryItem(name: $0.0, value: $0.1) } }
        return parts.url ?? url
    }
}

/// A pairing code (spec 13 §13.3): eight characters, shown as `XXXX-XXXX`.
public enum PairingCode {
    public static let alphabet = "23456789ABCDEFGHJKMNPQRSTVWXYZ"

    /// The code as it is sent: capitals, no dash, no spaces. `nil` when it is not a code.
    public static func normalized(_ text: String) -> String? {
        let code = text.uppercased().filter { $0 != "-" && !$0.isWhitespace }
        return code.count == 8 && code.allSatisfy(alphabet.contains) ? code : nil
    }

    /// The code as it is shown: `7VJK-32PX`.
    public static func shown(_ code: String) -> String {
        guard let code = normalized(code) else { return code }
        return code.prefix(4) + "-" + code.suffix(4)
    }
}

/// A pairing link, `fractonica://pair?hub=<address>&code=<code>`: what `fr records pair`
/// prints and a QR code holds.
public struct PairingLink: Sendable, Hashable {
    public static let scheme = "fractonica"

    public let address: HubAddress
    /// Normalised (``PairingCode/normalized(_:)``).
    public let code: String

    public init(address: HubAddress, code: String) {
        self.address = address
        self.code = code
    }

    /// Reads a link. Query parameters it does not know are ignored, as the spec asks.
    public init?(url: URL) {
        guard url.scheme?.lowercased() == PairingLink.scheme, url.host?.lowercased() == "pair",
              let items = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems,
              let hub = items.first(where: { $0.name == "hub" })?.value, let address = HubAddress(hub),
              let code = items.first(where: { $0.name == "code" })?.value.flatMap(PairingCode.normalized) else { return nil }
        self.init(address: address, code: code)
    }

    /// Finds a link in pasted text: the link alone, or the lines `fr records pair` printed.
    public init?(text: String) {
        guard let start = text.range(of: PairingLink.scheme + "://pair", options: .caseInsensitive) else { return nil }
        let rest = text[start.lowerBound...]
        let link = rest.prefix { !$0.isWhitespace && $0 != "\"" && $0 != "'" && $0 != ">" }
        guard let url = URL(string: String(link)) else { return nil }
        self.init(url: url)
    }
}
