import Foundation
import os
import FractonicaRecords

/// A viewer of one instrument's live stream, as a window of the hub's dashboard is one
/// (`/app/stream`, devices spec 08 §8.13), on a private hub's own loopback port.
final class StreamViewer: Sendable {
    struct Seen: Sendable {
        /// `started`, `ended interrupted`, `waiting off`, in the order they came.
        var said: [String] = []
        var pictures = 0
        /// The newest picture: its head's sides and quality, and its bytes.
        var width = 0, height = 0, quality = 0
        var jpeg = Data()
        /// The sound's rate, and the newest block of it.
        var rate = 0, samples = 0
        var sound: [Int16] = []
        /// A sensor's samples: how many came, the newest one, and the time between the first of
        /// its block and the last, in seconds a sample.
        var measured = 0, values: [Int32] = [], step = 0.0
    }

    private let state = OSAllocatedUnfairLock(initialState: Seen())
    private let socket: URLSessionWebSocketTask
    private let hears: Bool
    private let measures: Bool

    var seen: Seen { state.withLock { $0 } }

    /// Watches `instrument` of `device` and keeps its stream going, as an open window does.
    init(_ hub: TestHub, device: String, instrument: String, hears: Bool = false, measures: Bool = false, start: JSONObject = [:]) async throws {
        let secrets = try JSONValue(parsing: Data(contentsOf: hub.home.appendingPathComponent("secrets.json")))
        self.hears = hears
        self.measures = measures
        var request = URLRequest(url: URL(string: "ws://127.0.0.1:\(hub.apiPort)/app/stream")!)
        request.setValue("http://127.0.0.1:\(hub.apiPort)", forHTTPHeaderField: "Origin")
        socket = URLSession.shared.webSocketTask(with: request)
        socket.maximumMessageSize = 1 << 20
        socket.resume()
        let hello: JSONValue = [
            "t": "stream.hello", "v": 1, "token": secrets["app_token"] ?? .null, "device": .string(device), "instance": .string(instrument),
            "start": .object(start), "keep": true,
        ]
        try await socket.send(.string(hello.text))
        Task { [weak self] in
            while let message = try? await self?.socket.receive() { self?.take(message) }
        }
    }

    func close() { socket.cancel(with: .normalClosure, reason: nil) }

    private func take(_ message: URLSessionWebSocketTask.Message) {
        switch message {
        case .string(let text):
            guard let frame = try? JSONValue(parsing: text), let kind = frame["t"]?.string else { return }
            if kind == "ping" {
                // Not answered for some seconds, the hub takes the window for closed.
                let pong: JSONValue = ["t": "pong", "id": frame["id"] ?? .null]
                return socket.send(.string(pong.text)) { _ in }
            }
            let why = frame["reason"]?.string ?? frame["why"]?.string ?? frame["code"]?.string
            state.withLock { $0.said.append([kind.replacingOccurrences(of: "stream.", with: ""), why].compactMap { $0 }.joined(separator: " ")) }
        case .data(let block):
            // Little-endian, of so many bytes.
            @Sendable func number(_ at: Int, _ bytes: Int) -> Int { (0 ..< bytes).reduce(0) { $0 | Int(block[block.startIndex + at + $1]) << (8 * $1) } }
            if measures {
                // A block of `smp1` (devices, packages/sdk/src/wire.ts): 12 bytes, then a time and the values of each sample.
                let channels = number(8, 1), size = 4 + 4 * channels, count = (block.count - 12) / size
                guard count > 0 else { return }
                func at(_ sample: Int, _ field: Int) -> UInt32 { UInt32(number(12 + sample * size + 4 * field, 4)) }
                let values = (0 ..< channels).map { Int32(bitPattern: at(count - 1, 1 + $0)) }
                let took = Double(at(count - 1, 0) &- at(0, 0)) / 1e6
                state.withLock {
                    $0.measured += count
                    $0.values = values
                    if count > 1 { $0.step = took / Double(count - 1) }
                }
            } else if hears {
                guard block.count > 16 else { return }
                let sound = block.dropFirst(16).withUnsafeBytes { raw in
                    (0 ..< raw.count / 2).map { Int16(littleEndian: raw.loadUnaligned(fromByteOffset: $0 * 2, as: Int16.self)) }
                }
                state.withLock {
                    $0.rate = number(8, 4)
                    $0.samples += sound.count
                    $0.sound = sound
                }
            } else {
                guard block.count > 24 else { return }
                state.withLock {
                    $0.pictures += 1
                    ($0.width, $0.height, $0.quality) = (number(12, 2), number(14, 2), number(16, 1))
                    $0.jpeg = Data(block.dropFirst(24))
                }
            }
        @unknown default: break
        }
    }
}
