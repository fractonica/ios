import Foundation
import FractonicaEarlier
import FractonicaRecords

/// What a watched camera or microphone tells, in the order it came.
public enum StreamEvent: Sendable, Equatable {
    /// The hub took the subscription. Without a stream it says next what it waits for.
    case welcome(StreamInfo?)
    case started(StreamInfo)
    /// The stream ended: `stopped`, `done`, `net_lost`, `overflow`, `error`, `interrupted` or `timeout`, and why
    /// it never ran when its start was refused. What follows comes as ``waiting(_:_:)``.
    case ended(String, code: String?, message: String?)
    /// No stream runs: `offline`, `sleep`, `off`, `busy`, `again`, `stopped` or `refused`, and the refusal in words.
    case waiting(String, String?)
    case picture(PictureBlock)
    case sound(SoundBlock)
    /// The hub left out so many blocks for this app, whose way was too slow for them.
    case gap(Int)
    /// The way to the hub ended. It is opened again by itself.
    case lost(String?)
    /// The hub does not let this app watch, or not this instrument. It is not asked again.
    case refused(code: Int, message: String?)
    /// No hub is paired.
    case unpaired
}

/// One camera or microphone watched through a hub: `GET /v1/stream`, a WebSocket (spec 13 §13.9, 08 §8.13).
///
/// `start()` subscribes and asks the hub to keep the stream going; from then on `events` is called for
/// everything that comes, one at a time and in order, on no thread of the caller's choosing. It must return at once: what
/// is slow (a picture to decode) goes elsewhere, and the hub leaves blocks out for an app that does not keep up.
///
/// A way that breaks is opened again by itself, at longer and longer intervals up to 5 seconds. A stream that
/// somebody stopped on purpose stays stopped, also after a break; only a new link begins it again.
public actor StreamLink {
    private let api: @Sendable () async -> HubAPI?
    private let hello: JSONObject
    private let events: @Sendable (StreamEvent) -> Void
    private var runner: Task<Void, Never>?
    private var socket: URLSessionWebSocketTask?
    private var lastHeard = Tick.now
    /// The last thing the hub said it waits for was `stopped`.
    private var isHalted = false

    /// - Parameters:
    ///   - device: a board's id or alias.
    ///   - instrument: the name of its camera or microphone (`cam`).
    ///   - start: how it is to run (`frame_size`, `quality`, `interval_ms`, `sample_hz`); empty for the device's own way.
    ///   - api: the hub's API with the token, asked for each time the way is opened (``SyncEngine/api()``).
    public init(
        device: String, instrument: String, start: JSONObject = [:], api: @escaping @Sendable () async -> HubAPI?,
        events: @escaping @Sendable (StreamEvent) -> Void
    ) {
        self.api = api
        self.events = events
        hello = ["t": "stream.hello", "v": 1, "device": .string(device), "instance": .string(instrument), "start": .object(start), "keep": true]
    }

    public func start() {
        guard runner == nil else { return }
        runner = Task { await self.run() }
    }

    /// Ends the subscription. Nothing more is told, and the board stops when nobody else watches.
    public func stop() {
        runner?.cancel()
        runner = nil
        socket?.cancel(with: .goingAway, reason: nil)
        socket = nil
    }

    private func run() async {
        var delay = 0.25
        while !Task.isCancelled {
            let opened = Tick.now
            let ending = await once()
            if Task.isCancelled { return }
            events(ending)
            guard case .lost = ending else { return }
            if opened.age > 10 { delay = 0.25 }
            try? await Task.pause(seconds: delay)
            delay = min(5, delay * 2)
        }
    }

    /// Opens the way once and follows it to its end.
    private func once() async -> StreamEvent {
        guard let api = await api(), let token = api.token else { return .unpaired }
        guard !Task.isCancelled else { return .lost(nil) }
        var parts = URLComponents(url: api.address.endpoint("v1/stream"), resolvingAgainstBaseURL: false)
        parts?.scheme = api.address.url.scheme == "https" ? "wss" : "ws"
        guard let url = parts?.url else { return .lost("the hub's address has no socket") }
        let socket = api.connection.webSocketTask(with: url)
        socket.maximumMessageSize = 2 << 20                        // a picture is half a megabyte at most
        self.socket = socket
        lastHeard = .now
        socket.resume()
        let watch = Task { await self.watch(socket) }
        defer {
            watch.cancel()
            socket.cancel(with: .goingAway, reason: nil)
            if self.socket === socket { self.socket = nil }
        }
        // What the hub said last before it closed: the reason of a close is short.
        var fault: String?
        do {
            // The token goes in the first frame, never into the address.
            var hello = hello
            hello["token"] = .string(token)
            if isHalted { hello["held"] = true }
            try await socket.send(.string(JSONValue.object(hello).text))
            while true {
                let message = try await socket.receive()
                try Task.checkCancellation()
                lastHeard = .now
                switch message {
                case .data(let block): take(block)
                case .string(let text):
                    guard let frame = try? JSONValue(parsing: text) else { continue }
                    if frame["t"]?.string == "error" { fault = frame["message"]?.string }
                    if frame["t"]?.string == "ping" {
                        // Not answered for six seconds, the hub takes the app for gone.
                        try await socket.send(.string(JSONValue.object(["t": "pong", "id": frame["id"] ?? 0]).text))
                    }
                    take(frame)
                @unknown default: continue
                }
            }
        } catch {
            return StreamLink.ending(socket, error, fault)
        }
    }

    private static func ending(_ socket: URLSessionWebSocketTask, _ error: any Error, _ fault: String?) -> StreamEvent {
        let said = fault ?? socket.closeReason.map { String(decoding: $0, as: UTF8.self) }.flatMap { $0.isEmpty ? nil : $0 }
        let code = socket.closeCode.rawValue
        switch code {
        case 4400, 4401, 4403, 4409: return .refused(code: code, message: said)
        case 0:
            // An upgrade that was answered with a status instead of a socket: a hub from before this.
            if let answer = socket.response as? HTTPURLResponse, answer.statusCode == 404 { return .refused(code: 404, message: nil) }
            return .lost(error.localizedDescription)
        default: return .lost(said ?? error.localizedDescription)
        }
    }

    /// The hub asks every 2 s; one that has been silent for 6 is not there.
    private func watch(_ socket: URLSessionWebSocketTask) async {
        while !Task.isCancelled {
            try? await Task.pause(seconds: 1)
            guard !Task.isCancelled else { return }
            if lastHeard.age > 6 { return socket.cancel(with: .goingAway, reason: nil) }
        }
    }

    private var isSound = false

    private func take(_ block: Data) {
        if isSound {
            if let sound = SoundBlock(block) { events(.sound(sound)) }
        } else if let picture = PictureBlock(block) {
            events(.picture(picture))
        }
    }

    private func take(_ frame: JSONValue) {
        func runs(_ info: StreamInfo?) -> StreamInfo? {
            guard let info else { return nil }
            isSound = info.kind == "audio"
            isHalted = false
            return info
        }
        switch frame["t"]?.string {
        case "stream.welcome": events(.welcome(runs(StreamInfo(json: frame["stream"]))))
        case "stream.started":
            if let info = runs(StreamInfo(json: frame["stream"])) { events(.started(info)) }
        case "stream.ended": events(.ended(frame["reason"]?.string ?? "error", code: frame["code"]?.string, message: frame["message"]?.string))
        case "stream.waiting":
            let reason = frame["reason"]?.string ?? "again"
            isHalted = reason == "stopped"
            events(.waiting(reason, frame["message"]?.string))
        case "stream.gap": events(.gap(Int(frame["blocks"]?.integer ?? 0)))
        default: break
        }
    }
}
