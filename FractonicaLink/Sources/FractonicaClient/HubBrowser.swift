import Foundation
import Network

/// A hub seen on the local network (spec 13 §13.1, Discovery).
public struct NearbyHub: Sendable, Hashable, Identifiable {
    /// The hub's name, as its advert says it.
    public let name: String
    /// The hub's record store id, when the advert carries it.
    public let hub: String?
    /// The advert's own name on the network.
    public let service: String
    let endpoint: NWEndpoint

    public var id: String { service }

    init?(_ result: NWBrowser.Result) {
        guard case .service(let service, _, _, _) = result.endpoint else { return nil }
        var text: NWTXTRecord?
        if case .bonjour(let record) = result.metadata { text = record }
        self.service = service
        name = text?["name"].flatMap { $0.isEmpty ? nil : $0 } ?? service
        hub = text?["hub"]
        endpoint = result.endpoint
    }
}

/// Looks for hubs that advertise their client port with Bonjour. A hub started with
/// `--no-advert`, and a test hub, is not found this way: it is given by its address.
///
/// On iOS the first look asks the person to allow the local network, and the app's
/// Info.plist must name the service (`NSBonjourServices`) and say why (`NSLocalNetworkUsageDescription`).
public struct HubBrowser: Sendable {
    public static let serviceType = "_fractonica-hub._tcp"

    private let type: String

    public init(type: String = HubBrowser.serviceType) {
        self.type = type
    }

    /// The hubs in sight now, and again whenever that changes. Looking stops when the
    /// stream is let go.
    public func hubs() -> AsyncStream<[NearbyHub]> {
        let type = type
        return AsyncStream(bufferingPolicy: .bufferingNewest(1)) { continuation in
            let browser = NWBrowser(for: .bonjourWithTXTRecord(type: type, domain: nil), using: NWParameters())
            browser.browseResultsChangedHandler = { results, _ in
                continuation.yield(results.compactMap(NearbyHub.init).sorted { ($0.name, $0.service) < ($1.name, $1.service) })
            }
            browser.stateUpdateHandler = { state in
                if case .failed = state { continuation.finish() }
            }
            let box = Box(browser)
            continuation.onTermination = { _ in box.value.cancel() }
            browser.start(queue: HubBrowser.queue)
        }
    }

    /// Finds the address a hub in sight answers at, by connecting to it. `nil` when it does
    /// not answer in time.
    public func address(of hub: NearbyHub, timeout: Double = 5) async -> HubAddress? {
        let parameters = NWParameters.tcp
        // An IPv4 address where there is one: it can be written in a link as it is.
        (parameters.defaultProtocolStack.internetProtocol as? NWProtocolIP.Options)?.version = .v4
        let connection = Box(NWConnection(to: hub.endpoint, using: parameters))
        let done = Once()
        return await withCheckedContinuation { (continuation: CheckedContinuation<HubAddress?, Never>) in
            let finish: @Sendable (HubAddress?) -> Void = { address in
                guard done.first() else { return }
                connection.value.cancel()
                continuation.resume(returning: address)
            }
            connection.value.stateUpdateHandler = { state in
                switch state {
                case .ready:
                    guard case .hostPort(let host, let port)? = connection.value.currentPath?.remoteEndpoint else { return finish(nil) }
                    finish(HubBrowser.address(host: host, port: port.rawValue))
                case .failed, .cancelled:
                    finish(nil)
                default:
                    break
                }
            }
            connection.value.start(queue: HubBrowser.queue)
            HubBrowser.queue.asyncAfter(deadline: .now() + timeout) { finish(nil) }
        }
    }

    static func address(host: NWEndpoint.Host, port: UInt16) -> HubAddress? {
        // An address may carry its interface (`fe80::1%en0`): a URL cannot.
        func bare(_ text: String) -> String { String(text.prefix { $0 != "%" }) }
        switch host {
        case .ipv4(let address): return HubAddress("http://\(bare("\(address)")):\(port)")
        case .ipv6(let address): return HubAddress("http://[\(bare("\(address)"))]:\(port)")
        case .name(let name, _): return HubAddress("http://\(name):\(port)")
        @unknown default: return nil
        }
    }

    private static let queue = DispatchQueue(label: "org.fractonica.link.browser")
}

/// A value Network's own queue hands around: used only on that queue.
private final class Box<Value>: @unchecked Sendable {
    let value: Value
    init(_ value: Value) { self.value = value }
}

/// True the first time it is asked, and never again.
private final class Once: @unchecked Sendable {
    private var used = false
    private let lock = NSLock()
    func first() -> Bool {
        lock.withLock {
            if used { return false }
            used = true
            return true
        }
    }
}
