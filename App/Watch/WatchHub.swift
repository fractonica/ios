import FractonicaClient
import FractonicaRecords

/// The way to one stream (``StreamLink``).
protocol WatchLine: Sendable {
    func start() async
    func stop() async
}

extension StreamLink: WatchLine {}

/// What watching asks of the hub, and what stands in its place on a pinned launch.
protocol WatchHub: Sendable {
    /// `events` is called in order, on no thread of the app's choosing.
    func line(to target: WatchTarget, events: @escaping @Sendable (StreamEvent) -> Void) -> any WatchLine
    /// The board's named captures.
    func captures(of board: String) async throws -> [NamedCapture]
    func take(_ medium: String, of board: String, from instrument: String) async throws -> HubJob
    func run(_ capture: String, of board: String) async throws -> HubJob
    /// Ends a film or a recording and keeps it.
    func finish(_ job: String) async throws -> HubJob
    func wait(for job: String, seconds: Int) async throws -> HubJob
}

/// The paired hub.
struct PairedWatchHub: WatchHub {
    let api: @Sendable () async -> HubAPI?

    func line(to target: WatchTarget, events: @escaping @Sendable (StreamEvent) -> Void) -> any WatchLine {
        StreamLink(device: target.board, instrument: target.instrument, api: api, events: events)
    }

    func captures(of board: String) async throws -> [NamedCapture] { try await paired().captures(of: board) }

    func take(_ medium: String, of board: String, from instrument: String) async throws -> HubJob {
        try await paired().take(medium, of: board, from: instrument)
    }

    func run(_ capture: String, of board: String) async throws -> HubJob { try await paired().run(capture, of: board) }
    func finish(_ job: String) async throws -> HubJob { try await paired().finish(job) }
    func wait(for job: String, seconds: Int) async throws -> HubJob { try await paired().wait(for: job, seconds: seconds) }

    private func paired() async throws -> HubAPI {
        guard let api = await api() else { throw HubError(status: 0, code: "unreachable", message: "no hub is paired") }
        return api
    }
}
