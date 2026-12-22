import Foundation
import FractonicaRecords

/// The live link to a hub's boards: `GET /v1/app`, a WebSocket that speaks `fr-app/1`
/// (spec 13 §13.9, 07 §7.9).
///
/// `start()` opens it and keeps it open; while it is, ``updates()`` hands out a ``Status`` with
/// the ``Fleet`` whenever something changes, and ``send(_:to:of:arguments:wait:)`` commands a
/// board. A link that breaks is opened again, at longer and longer intervals up to 5 seconds;
/// meanwhile the last picture stays, and a command fails at once: it is never kept to be sent
/// later, when nobody expects a light to go on. A hub that says no (`4401`) is not asked again
/// until `start()` is called anew.
public actor FleetLink {
    public enum State: String, Sendable {
        /// Not started, or stopped.
        case closed
        /// Being opened for the first time since ``start()``.
        case connecting
        /// The picture is live.
        case open
        /// The hub cannot be reached, or ended the link. It is tried again.
        case away
        /// The hub does not let this client see its boards: the scope `devices` is missing, or
        /// the client was revoked.
        case refused
        /// No hub is paired.
        case unpaired
    }

    public struct Status: Sendable {
        public var state: State = .closed
        public var fleet = Fleet()
        /// Why the link is not open, in the hub's or the system's words.
        public var problem: String?

        public init() {}
    }

    /// Makes the hub's API with the token, each time the link is opened (``SyncEngine/api()``).
    private let api: @Sendable () async -> HubAPI?
    /// Where the hub's catalog is kept between runs, so that it is sent once and not each time.
    private let catalogFile: URL?
    private let now: @Sendable () -> Double

    public private(set) var status = Status()
    private var listeners: [UUID: AsyncStream<Status>.Continuation] = [:]
    private var runner: Task<Void, Never>?
    private var socket: URLSessionWebSocketTask?
    private var lastHeard = ContinuousClock.now
    private var nextRequest: Int64 = 1
    private var waiting: [Int64: CheckedContinuation<CommandAnswer, Never>] = [:]

    public init(catalogFile: URL? = nil, now: @escaping @Sendable () -> Double = { Date().timeIntervalSince1970 }, api: @escaping @Sendable () async -> HubAPI?) {
        self.api = api
        self.catalogFile = catalogFile
        self.now = now
    }

    // MARK: Status

    /// The status now, and every status after it. A reader that is slow gets the newest.
    public func updates() -> AsyncStream<Status> {
        let id = UUID()
        let (stream, continuation) = AsyncStream<Status>.makeStream(bufferingPolicy: .bufferingNewest(1))
        listeners[id] = continuation
        continuation.onTermination = { [weak self] _ in Task { await self?.forget(id) } }
        continuation.yield(status)
        return stream
    }

    private func forget(_ id: UUID) { listeners[id] = nil }

    private func tell() {
        for listener in listeners.values { listener.yield(status) }
    }

    private func set(_ state: State, problem: String? = nil) {
        guard status.state != state || status.problem != problem else { return }
        status.state = state
        status.problem = problem
        tell()
    }

    // MARK: Open and closed

    /// Opens the link and keeps it open until ``stop()``.
    public func start() {
        guard runner == nil else { return }
        runner = Task { await self.run() }
    }

    /// Closes the link. The last picture stays in ``status``.
    public func stop() {
        runner?.cancel()
        runner = nil
        end(.goingAway)
        set(.closed)
    }

    /// Forgets the boards too: the hub was unpaired.
    public func forgetFleet() {
        stop()
        status = Status()
        if let catalogFile { try? FileManager.default.removeItem(at: catalogFile) }
        tell()
    }

    /// Why one opening of the link came to its end.
    private enum End { case broken(String?), refused(String), unpaired }

    private func run() async {
        if status.fleet.catalog == nil { status.fleet.catalog = keptCatalog() }
        set(.connecting)
        var delay = 0.25
        while !Task.isCancelled {
            let opened = ContinuousClock.now
            let ending = await once()
            if Task.isCancelled { return }
            switch ending {
            case .unpaired: return set(.unpaired)
            case .refused(let why): return set(.refused, problem: why)
            case .broken(let why): set(.away, problem: why)
            }
            // A link that held for a while ends the wait it had grown to.
            if ContinuousClock.now - opened > .seconds(10) { delay = 0.25 }
            try? await Task.sleep(for: .seconds(delay))
            delay = min(5, delay * 2)
        }
    }

    /// Opens the link once and follows it to its end.
    private func once() async -> End {
        guard let api = await api(), let token = api.token else { return .unpaired }
        guard !Task.isCancelled else { return .broken(nil) }
        var parts = URLComponents(url: api.address.endpoint("v1/app"), resolvingAgainstBaseURL: false)
        parts?.scheme = api.address.url.scheme == "https" ? "wss" : "ws"
        guard let url = parts?.url else { return .broken("the hub's address has no socket") }
        let socket = api.connection.webSocketTask(with: url)
        socket.maximumMessageSize = 16 << 20                       // the catalog is 100 KB and grows
        self.socket = socket
        lastHeard = .now
        socket.resume()
        let watch = Task { await self.watch(socket) }
        defer {
            watch.cancel()
            socket.cancel(with: .goingAway, reason: nil)
            if self.socket === socket {
                self.socket = nil
                failWaiting()
            }
        }
        do {
            // The token goes in the first frame, never into the address.
            try await socket.send(.string(JSONValue.object([
                "t": "hello", "v": 1, "token": .string(token), "catalog_hash": .number(Double(status.fleet.catalog?.hash ?? 0)), "registry_rev": .null,
            ]).text))
            while true {
                guard case .string(let text) = try await socket.receive() else { continue }
                try Task.checkCancellation()
                lastHeard = .now
                guard let frame = try? JSONValue(parsing: text) else { continue }
                await take(frame, on: socket, api)
            }
        } catch {
            return FleetLink.ending(socket, error)
        }
    }

    private static func ending(_ socket: URLSessionWebSocketTask, _ error: any Error) -> End {
        let said = socket.closeReason.map { String(decoding: $0, as: UTF8.self) }.flatMap { $0.isEmpty ? nil : $0 }
        switch socket.closeCode.rawValue {
        case 4401: return .refused(said ?? "the hub does not let this app see its boards")
        case 4409: return .refused(said ?? "the hub speaks another version")
        case 0:
            // An upgrade that was answered with a status instead of a socket.
            if let answer = socket.response as? HTTPURLResponse, answer.statusCode == 404 { return .refused("this hub does not show its boards to apps yet") }
            return .broken(error.localizedDescription)
        default: return .broken(said ?? error.localizedDescription)
        }
    }

    /// Asks every 2 s whether the hub is there, and ends a link that has been silent for 6.
    private func watch(_ socket: URLSessionWebSocketTask) async {
        var id = 0
        while !Task.isCancelled {
            try? await Task.sleep(for: .seconds(2))
            guard !Task.isCancelled else { return }
            if ContinuousClock.now - lastHeard > .seconds(6) { return socket.cancel(with: .goingAway, reason: nil) }
            id += 1
            try? await socket.send(.string(JSONValue.object(["t": "ping", "id": .number(Double(id))]).text))
        }
    }

    private func end(_ code: URLSessionWebSocketTask.CloseCode) {
        socket?.cancel(with: code, reason: nil)
        socket = nil
        failWaiting()
    }

    private func failWaiting() {
        let all = waiting
        waiting = [:]
        for one in all.values { one.resume(returning: CommandAnswer(ok: false, status: "lost", message: "the link to the hub ended before the board answered")) }
    }

    // MARK: Frames

    private func take(_ frame: JSONValue, on socket: URLSessionWebSocketTask, _ api: HubAPI) async {
        switch frame["t"]?.string {
        case "ping":
            try? await socket.send(.string(JSONValue.object(["t": "pong", "id": frame["id"] ?? 0]).text))
        case "catalog":
            guard let hash = frame["hash"]?.integer, let json = frame["json"] else { return }
            status.fleet.catalog = Catalog(hash: hash, json: json)
            keep(catalog: frame)
            tell()
        case "result":
            answer(frame["req"]?.integer, CommandAnswer(
                ok: frame["ok"]?.bool ?? false, status: frame["status"]?.string ?? "failed", message: frame["error"]?.string, fields: frame["fields"]?.object ?? [:]))
        case "error":
            answer(frame["req"]?.integer, CommandAnswer(ok: false, status: frame["code"]?.string ?? "error", message: frame["message"]?.string))
        case "welcome":
            _ = status.fleet.take(frame, now: now())
            status.state = .open
            status.problem = nil
            tell()
            // When each board that is away was last there: only the list says. It is asked beside
            // the link, which goes on.
            Task { await self.ask(api) }
        default:
            if status.fleet.take(frame, now: now()) { tell() }
        }
    }

    private func ask(_ api: HubAPI) async {
        guard let answer = try? await api.op("device_list"), answer.ok else { return }
        status.fleet.take(list: answer.data)
        tell()
    }

    // MARK: Commands

    /// Gives a board's instrument a command and waits for what comes of it, `wait` seconds at
    /// most (30 is the hub's limit). `board` is an id or an alias; the board itself, for
    /// `identify`, is the instrument `node`.
    ///
    /// Without a link it answers `away` at once and nothing is sent, now or later.
    public func send(_ command: String, to instrument: String, of board: String, arguments: JSONObject = [:], wait: Double = 5) async -> CommandAnswer {
        guard status.state == .open, let socket else { return CommandAnswer(ok: false, status: "away", message: "the hub is out of reach") }
        let request = nextRequest
        nextRequest += 1
        let frame: JSONValue = [
            "t": "cmd", "req": .number(Double(request)), "dev": .string(board), "inst": .string(instrument), "cmd": .string(command),
            "args": .object(arguments), "ack": "result", "timeout_ms": .number((min(30, max(0.1, wait)) * 1000).rounded()),
        ]
        // The hub answers a board that stays silent with `timeout`. Should the hub itself stay
        // silent, this side ends the wait.
        let limit = Task {
            try? await Task.sleep(for: .seconds(wait + 3))
            if !Task.isCancelled { self.answer(request, CommandAnswer(ok: false, status: "timeout", message: "the hub did not answer")) }
        }
        defer { limit.cancel() }
        let answer = await withCheckedContinuation { continuation in
            waiting[request] = continuation
            // Handed over at once, so commands go out in the order they were given.
            socket.send(.string(frame.text)) { error in
                guard let why = error?.localizedDescription else { return }
                Task { await self.answer(request, CommandAnswer(ok: false, status: "lost", message: why)) }
            }
        }
        if answer.status == "forbidden" {
            let capability = instrument == "node" ? "fr.node" : status.fleet.boards.values.first { $0.id == board || $0.alias == board }?.instrument(instrument)?.capability
            if let capability {
                status.fleet.close(command, capability)
                tell()
            }
        }
        return answer
    }

    private func answer(_ request: Int64?, _ answer: CommandAnswer) {
        guard let request else { return }
        waiting.removeValue(forKey: request)?.resume(returning: answer)
    }

    // MARK: The catalog between runs

    private func keep(catalog frame: JSONValue) {
        guard let catalogFile else { return }
        try? FileManager.default.createDirectory(at: catalogFile.deletingLastPathComponent(), withIntermediateDirectories: true)
        try? frame.data.write(to: catalogFile, options: .atomic)
    }

    private func keptCatalog() -> Catalog? {
        guard let catalogFile, let data = try? Data(contentsOf: catalogFile), let frame = try? JSONValue(parsing: data),
              let hash = frame["hash"]?.integer, let json = frame["json"] else { return nil }
        return Catalog(hash: hash, json: json)
    }
}
