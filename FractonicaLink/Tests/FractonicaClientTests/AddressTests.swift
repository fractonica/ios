import Foundation
import XCTest
@testable import FractonicaClient
import FractonicaRecords

/// Addresses, codes and links as people type and paste them (spec 13 §13.1, §13.3).
final class AddressTests: XCTestCase {
    func testAddressesAsTyped() {
        XCTAssertEqual(HubAddress("192.0.2.10")?.description, "http://192.0.2.10:7424")
        XCTAssertEqual(HubAddress(" mac.local:7424/ ")?.description, "http://mac.local:7424")
        XCTAssertEqual(HubAddress("http://192.0.2.10:9000/v1/")?.description, "http://192.0.2.10:9000")
        XCTAssertEqual(HubAddress("HTTP://Example.org/v1")?.description, "http://Example.org:7424")
        XCTAssertEqual(HubAddress("https://hub.example.org")?.description, "https://hub.example.org")
        XCTAssertEqual(HubAddress("https://example.org/hub/v1")?.description, "https://example.org/hub")
        XCTAssertEqual(HubAddress("http://[::1]:7424")?.description, "http://[::1]:7424")
        XCTAssertEqual(HubAddress("http://user:secret@host:1?x=1#y")?.description, "http://host:1")
        for bad in ["", "   ", "ftp://host", "http://", "two words", "fractonica://pair?hub=x"] {
            XCTAssertNil(HubAddress(bad), bad)
        }
        let address = HubAddress("https://example.org/hub")!
        XCTAssertEqual(address.endpoint("v1/changes", [("after", "0"), ("wait", "25")]).absoluteString, "https://example.org/hub/v1/changes?after=0&wait=25")
        XCTAssertEqual(HubAddress("10.0.0.1")!.endpoint("v1").absoluteString, "http://10.0.0.1:7424/v1")
    }

    func testCodes() {
        XCTAssertEqual(PairingCode.normalized("7vjk-32px"), "7VJK32PX")
        XCTAssertEqual(PairingCode.normalized(" 7VJK 32PX\n"), "7VJK32PX")
        XCTAssertEqual(PairingCode.shown("7vjk32px"), "7VJK-32PX")
        for bad in ["", "7VJK-32P", "7VJK-32PXX", "7VJK-32P0", "7VJK-32PI", "7VJK-32PL", "7VJK-32PO", "7VJK-32PU", "7VJK-32P1", "7VJK_32PX"] {
            XCTAssertNil(PairingCode.normalized(bad), bad)
        }
        XCTAssertEqual(PairingCode.shown("nonsense"), "nonsense")
    }

    func testLinks() throws {
        // The spec's own example.
        let link = try XCTUnwrap(PairingLink(url: URL(string: "fractonica://pair?hub=http%3A%2F%2F192.0.2.10%3A7424&code=7VJK-32PX")!))
        XCTAssertEqual(link.address.description, "http://192.0.2.10:7424")
        XCTAssertEqual(link.code, "7VJK32PX")
        // Parameters it does not know are ignored.
        XCTAssertEqual(PairingLink(url: URL(string: "FRACTONICA://PAIR?later=1&code=7vjk32px&hub=192.0.2.10")!), link)
        // What `fr records pair` prints, pasted whole.
        let pasted = "code 7VJK-32PX (good for 10 min)\n  hub  http://192.0.2.10:7424\n  link fractonica://pair?hub=http%3A%2F%2F192.0.2.10%3A7424&code=7VJK-32PX\n"
        XCTAssertEqual(PairingLink(text: pasted), link)
        for bad in ["fractonica://pair?hub=http%3A%2F%2F192.0.2.10", "fractonica://pair?code=7VJK-32PX", "fractonica://other?hub=a&code=7VJK-32PX",
                    "https://pair?hub=a&code=7VJK-32PX", "fractonica://pair?hub=a&code=short"] {
            XCTAssertNil(PairingLink(url: URL(string: bad)!), bad)
        }
        XCTAssertNil(PairingLink(text: "no link here"))
    }

    func testVaults() throws {
        let memory = MemoryVault()
        XCTAssertNil(memory.read("token.h_1"))
        try memory.setToken("fxh_secret", for: "h_1")
        XCTAssertEqual(memory.token(for: "h_1"), "fxh_secret")
        let device = memory.deviceID()
        XCTAssertEqual(memory.deviceID(), device)                       // made once
        XCTAssertNotNil(UUID(uuidString: device))
        try memory.setToken(nil, for: "h_1")
        XCTAssertNil(memory.token(for: "h_1"))

        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("fx-vault-\(UUID().uuidString)")
        defer { try? FileManager.default.removeItem(at: folder) }
        let file = FileVault(url: folder.appendingPathComponent("deep/link.json"))
        XCTAssertEqual(file.place, .file)
        XCTAssertNil(file.read("a"))
        try file.write("1", for: "a")
        try file.write("2", for: "b")
        try file.write(nil, for: "a")
        XCTAssertNil(FileVault(url: file.url).read("a"))
        XCTAssertEqual(FileVault(url: file.url).read("b"), "2")
        let mode = try FileManager.default.attributesOfItem(atPath: file.url.path)[.posixPermissions] as? Int
        XCTAssertEqual(mode, 0o600)
        XCTAssertEqual(try file.url.resourceValues(forKeys: [.isExcludedFromBackupKey]).isExcludedFromBackup, true)
    }
}
