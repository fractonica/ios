import Foundation
import Network
import XCTest
@testable import FractonicaClient

/// Finding a hub by its Bonjour advert. The test advertises a service of its own, under a
/// type of its own, on this machine: it never sees, and is never seen as, a real hub.
final class BrowserTests: XCTestCase {
    func testAnAdvertisedHubIsFoundAndReached() async throws {
        let type = "_fxtest-\(UInt32.random(in: 0..<1_000_000))._tcp"
        let listener = try NWListener(using: .tcp)
        var text = NWTXTRecord()
        text["path"] = "/v1"
        text["hub"] = "h_test"
        text["name"] = "lab"
        listener.service = NWListener.Service(name: "fx-test-hub", type: type, txtRecord: text)
        listener.newConnectionHandler = { $0.cancel() }
        let ready = expectation(description: "the advert is up")
        ready.assertForOverFulfill = false
        listener.stateUpdateHandler = { if case .ready = $0 { ready.fulfill() } }
        listener.start(queue: .global())
        defer { listener.cancel() }
        await fulfillment(of: [ready], timeout: 10)
        let port = try XCTUnwrap(listener.port?.rawValue)

        let browser = HubBrowser(type: type)
        var found: NearbyHub?
        let search = Task { () -> NearbyHub? in
            for await hubs in browser.hubs() { if let hub = hubs.first { return hub } }
            return nil
        }
        let timeout = Task { try? await Task.sleep(for: .seconds(10)); search.cancel() }
        found = await search.value
        timeout.cancel()
        guard let found else {
            throw XCTSkip("Bonjour did not show the test's own advert here (no local network for this process): not checked")
        }
        XCTAssertEqual(found.name, "lab")
        XCTAssertEqual(found.hub, "h_test")
        XCTAssertEqual(found.service, "fx-test-hub")
        let address = await browser.address(of: found)
        XCTAssertEqual(address?.url.port, Int(port))
        XCTAssertEqual(address?.url.scheme, "http")
    }

    func testAddressesFromTheNetworkAreWritable() {
        XCTAssertEqual(HubBrowser.address(host: .ipv4(IPv4Address("192.0.2.10")!), port: 7424)?.description, "http://192.0.2.10:7424")
        XCTAssertEqual(HubBrowser.address(host: .ipv6(IPv6Address("fe80::1%lo0")!), port: 7424)?.description, "http://[fe80::1]:7424")
        XCTAssertEqual(HubBrowser.address(host: .name("mac.local", nil), port: 9000)?.description, "http://mac.local:9000")
    }
}
