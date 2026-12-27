import Foundation
import XCTest
import FractonicaClient
import FractonicaRecords

/// A private hub for one test: the real hub of the `devices` repository, started with Node on
/// random loopback ports, with its own home folder, no serial ports and no Bonjour advert.
/// It is never the lab hub, and it never reads or writes `~/.fractonica`.
///
/// The `devices` checkout is looked for beside the `ios` one, or where `FRACTONICA_DEVICES`
/// says. Without it, or without Node, a test that needs a hub is skipped and says why.
final class TestHub: @unchecked Sendable {
    let home: URL
    let apiPort: Int
    let clientPort: Int
    /// Where nodes connect, and where their streams go.
    let nodePorts: (link: Int, streams: Int)
    private let process: Process
    private let ownsHome: Bool

    static func devicesCheckout() -> URL? {
        if let path = ProcessInfo.processInfo.environment["FRACTONICA_DEVICES"], !path.isEmpty { return URL(fileURLWithPath: path) }
        // …/ios/FractonicaLink/Tests/FractonicaClientTests/TestHub.swift → the folder that holds `ios`.
        var url = URL(fileURLWithPath: #filePath)
        for _ in 0..<5 { url.deleteLastPathComponent() }
        return url.appendingPathComponent("devices")
    }

    /// Starts a hub. `home` set starts it on the data of an earlier one; `port` and `nodePorts`
    /// ask for a client port and for the nodes' ports (those an earlier hub had).
    init(home: URL? = nil, port wantedPort: Int = 0, nodePorts wantedNodePorts: (link: Int, streams: Int) = (0, 0)) throws {
        guard let devices = TestHub.devicesCheckout(),
              FileManager.default.fileExists(atPath: devices.appendingPathComponent("packages/hub/src/main.ts").path) else {
            throw XCTSkip("no devices checkout beside ios (set FRACTONICA_DEVICES): the tests against a hub were not run")
        }
        let scratch = FileManager.default.temporaryDirectory.appendingPathComponent("fx-test-hub-\(UUID().uuidString.prefix(8))")
        self.home = home ?? scratch.appendingPathComponent("home")
        ownsHome = home == nil
        let tmp = self.home.deletingLastPathComponent().appendingPathComponent("tmp")
        try FileManager.default.createDirectory(at: self.home, withIntermediateDirectories: true)
        try FileManager.default.createDirectory(at: tmp, withIntermediateDirectories: true)

        process = Process()
        process.executableURL = URL(fileURLWithPath: "/usr/bin/env")
        process.arguments = [
            "node", "--conditions=@fractonica/source", devices.appendingPathComponent("packages/hub/src/main.ts").path,
            "--port", "0", "--node-host", "127.0.0.1", "--node-port", String(wantedNodePorts.link),
            "--node-http-port", String(wantedNodePorts.streams), "--peer-port", "0", "--client-port", String(wantedPort), "--no-serial", "--no-advert",
        ]
        var environment = ProcessInfo.processInfo.environment
        for name in ["FR_HUB", "FR_PORT", "FR_LEASE", "FR_DEVICE", "FR_CLIENT"] { environment[name] = nil }
        environment["FR_HOME"] = self.home.path
        environment["TMPDIR"] = tmp.path
        process.environment = environment
        process.currentDirectoryURL = devices
        let output = Pipe()
        process.standardOutput = output
        process.standardError = FileHandle.nullDevice
        do { try process.run() } catch { throw XCTSkip("Node could not be started (\(error)): the tests against a hub were not run") }

        // The hub says where it listens in one JSON line. A hub that says nothing is ended.
        let started = process
        let watchdog = DispatchWorkItem { started.terminate() }
        DispatchQueue.global().asyncAfter(deadline: .now() + 30, execute: watchdog)
        var text = "", ports: (api: Int, client: Int, node: (link: Int, streams: Int))?
        while ports == nil {
            let data = output.fileHandleForReading.availableData
            if data.isEmpty { break }
            text += String(decoding: data, as: UTF8.self)
            for line in text.split(separator: "\n") where line.contains("\"listening\"") {
                if let json = try? JSONValue(parsing: String(line)), let api = json["port"]?.integer, let client = json["client_port"]?.integer {
                    ports = (Int(api), Int(client), (Int(json["node_port"]?.integer ?? 0), Int(json["node_http_port"]?.integer ?? 0)))
                }
            }
        }
        watchdog.cancel()
        guard let ports else {
            process.terminate()
            throw XCTSkip("the private hub did not start (is Node 24 installed?): the tests against a hub were not run. It said: \(text.prefix(300))")
        }
        apiPort = ports.api
        clientPort = ports.client
        nodePorts = ports.node
        // Whatever else it prints is read and dropped, so it never waits on a full pipe.
        // At its end the pipe stays readable for good: a handler left there would
        // spin on a thread of its own for every hub a test had started.
        output.fileHandleForReading.readabilityHandler = { handle in
            if handle.availableData.isEmpty { handle.readabilityHandler = nil }
        }
    }

    var address: HubAddress { HubAddress("http://127.0.0.1:\(clientPort)")! }

    /// Calls one of the hub's ops on its own API port, as `fr` does.
    @discardableResult
    func op(_ name: String, _ input: JSONValue = [:]) async throws -> JSONValue {
        var request = URLRequest(url: URL(string: "http://127.0.0.1:\(apiPort)/api/v1/op/\(name)")!)
        request.httpMethod = "POST"
        request.httpBody = input.data
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        let (data, _) = try await URLSession.shared.data(for: request)
        let json = try JSONValue(parsing: data)
        guard json["ok"]?.bool == true else { throw HubError(status: 500, code: "op_failed", message: "\(name): \(json.text)") }
        return json["data"] ?? .null
    }

    /// A pairing code, as `fr records pair` makes one.
    func pairingCode(name: String = "Test", scopes: [String]? = nil, kinds: [String]? = nil) async throws -> String {
        var input: JSONObject = ["name": .string(name)]
        if let scopes { input["scopes"] = .array(scopes.map(JSONValue.string)) }
        if let kinds { input["kinds"] = .array(kinds.map(JSONValue.string)) }
        guard let code = try await op("pairing_make", .object(input))["code"]?.string else { throw HubError(status: 500, code: "op_failed", message: "no code") }
        return code
    }

    /// Another client of the hub, speaking the API directly: what another device would do.
    func otherClient(name: String = "Other", scopes: [String]? = nil, kinds: [String]? = nil) async throws -> (api: HubAPI, id: String) {
        let code = try await pairingCode(name: name, scopes: scopes, kinds: kinds)
        let pairing = try await HubAPI(address: address).pair(code: PairingCode.normalized(code)!, name: name, kind: "service", platform: "test", device: UUID().uuidString)
        return (HubAPI(address: address, token: pairing.token), pairing.client.id)
    }

    /// Ends the hub. Its home stays until ``remove()``, so another can start on it.
    func stop() {
        guard process.isRunning else { return }
        process.terminate()
        process.waitUntilExit()
    }

    func remove() {
        stop()
        if ownsHome { try? FileManager.default.removeItem(at: home.deletingLastPathComponent()) }
    }

    deinit { remove() }
}

/// What one test needs of this side: a store in memory, a folder of files, a vault that
/// forgets, and the engine over them.
struct Device {
    let store: SQLiteRecordStore
    let files: BlobFiles
    let vault: MemoryVault
    let engine: SyncEngine
    let folder: URL

    init(pushDelay: Double = 0.05) throws {
        folder = FileManager.default.temporaryDirectory.appendingPathComponent("fx-test-device-\(UUID().uuidString.prefix(8))")
        store = try SQLiteRecordStore()
        files = BlobFiles(root: folder.appendingPathComponent("blobs"), cache: folder.appendingPathComponent("cache"))
        vault = MemoryVault()
        engine = SyncEngine(store: store, files: files, vault: vault, pushDelay: pushDelay)
    }

    func pair(with hub: TestHub, name: String = "Phone", scopes: [String]? = nil, kinds: [String]? = nil) async throws {
        let code = try await hub.pairingCode(name: name, scopes: scopes, kinds: kinds)
        try await engine.pair(address: hub.address, code: code, name: name, platform: "test")
    }

    func remove() { try? FileManager.default.removeItem(at: folder) }
}

func entry(_ id: String, _ text: String, time: Double = 1791460800, updated: Double? = nil, emoji: String? = nil, blobs: [BlobRef] = []) -> Record {
    JournalEntry(emoji: emoji, markdown: text).record(id: id, time: time, blobs: blobs, now: updated ?? time)
}

/// Waits until `condition` holds, asking every 50 ms; fails the test when it never does.
func eventually(
    _ what: String, within seconds: Double = 15, isolation: isolated (any Actor)? = #isolation, file: StaticString = #filePath, line: UInt = #line,
    _ condition: () async throws -> Bool
) async rethrows {
    let end = Date().addingTimeInterval(seconds)
    while Date() < end {
        if try await condition() { return }
        try? await Task.sleep(for: .milliseconds(50))
    }
    XCTFail("never happened: \(what)", file: file, line: line)
}
