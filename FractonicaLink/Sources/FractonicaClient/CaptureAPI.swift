import Foundation
import FractonicaRecords

/// Something the hub works on for this app (spec 13a): a photo, a film, a recording.
public struct HubJob: Sendable, Hashable {
    public enum State: String, Sendable {
        case queued, working, completed, failed, cancelled
        /// It ended, one way or another.
        public var isOver: Bool { self != .queued && self != .working }
    }

    public let id: String
    public let state: State
    /// What it does now, in the hub's word: `filming`, `recording`, `video`.
    public let stage: String?
    /// When it was asked for and when it began, in Unix seconds.
    public let created: Double?
    public let started: Double?
    /// What came of it: a capture's `entry` (a record's id), `type` and `medium`.
    public let result: JSONValue
    /// Why it failed, in the hub's code and sentence.
    public let code: String?
    public let message: String?

    public init(
        id: String, state: State, stage: String? = nil, created: Double? = nil, started: Double? = nil, result: JSONValue = .null, code: String? = nil,
        message: String? = nil
    ) {
        self.id = id
        self.state = state
        self.stage = stage
        self.created = created
        self.started = started
        self.result = result
        self.code = code
        self.message = message
    }

    init?(json: JSONValue) {
        guard let id = json["job_id"]?.string, let status = json["status"]?.string else { return nil }
        self.init(
            // A word this app does not know is a job that goes on.
            id: id, state: State(rawValue: status) ?? .working, stage: json["stage"]?.string, created: json["created_at"]?.string.flatMap(HubJob.time),
            started: json["started_at"]?.string.flatMap(HubJob.time), result: json["result"] ?? .null, code: json["error"]?["code"]?.string,
            message: json["error"]?["message"]?.string)
    }

    /// The record of the entry it wrote.
    public var entry: String? { result["entry"]?.string }

    private static func time(_ text: String) -> Double? {
        let style = Date.ISO8601FormatStyle(includingFractionalSeconds: text.contains("."))
        return (try? style.parse(text))?.timeIntervalSince1970
    }
}

/// A capture the owner made for a board and gave a name (`fr capture set`): a button on the board's page.
public struct NamedCapture: Sendable, Hashable, Identifiable {
    public let name: String
    /// `photo`, `timelapse`, `video`, `audio`, `value` or `curve`.
    public let take: String
    /// The instrument, or the reading, it is taken from; `nil` for the board's only one.
    public let from: String?
    /// Why it cannot run now, in the hub's words.
    public let problem: String?

    public var id: String { name }

    public init(name: String, take: String, from: String? = nil, problem: String? = nil) {
        self.name = name
        self.take = take
        self.from = from
        self.problem = problem
    }

    init?(json: JSONValue) {
        guard let name = json["name"]?.string, let take = json["take"]?.string else { return nil }
        self.init(name: name, take: take, from: json["spec"]?["from"]?.string, problem: json["problem"]?.string)
    }
}

/// Watching a board and capturing from it (WATCH-1): what `POST /v1/op/…` of these names does. All need `devices`.
extension HubAPI {
    /// Takes something from a device now, without a capture of its own. A video or a recording
    /// runs until ``finish(_:)`` ends it; the hub's own limit is ten minutes.
    public func take(_ medium: String, of device: String, from instrument: String) async throws -> HubJob {
        try await job("capture_take", ["device": .string(device), "take": .string(medium), "from": .string(instrument)])
    }

    /// Runs one of a board's named captures.
    public func run(_ capture: String, of device: String) async throws -> HubJob {
        try await job("capture_run", ["device": .string(device), "name": .string(capture)])
    }

    /// Ends a film or a recording and keeps it.
    public func finish(_ job: String) async throws -> HubJob {
        try await self.job("job_finish", ["job_id": .string(job)])
    }

    /// How a job of this app's stands: at once when it is over, else after `seconds` at the latest.
    public func wait(for job: String, seconds: Int = 25) async throws -> HubJob {
        try await self.job("job_wait", ["job_id": .string(job), "timeout_s": .number(Double(seconds))])
    }

    /// The named captures of a board.
    public func captures(of device: String) async throws -> [NamedCapture] {
        try await asked("capture_list", ["device": .string(device)])["captures"]?.array?.compactMap(NamedCapture.init(json:)) ?? []
    }

    private func job(_ name: String, _ input: JSONObject) async throws -> HubJob {
        guard let job = HubJob(json: try await asked(name, input)) else { throw HubError.badAnswer(200, "no job") }
        return job
    }

    /// An operation's answer; a refusal is thrown in the hub's code and words.
    private func asked(_ name: String, _ input: JSONObject) async throws -> JSONValue {
        let answer = try await op(name, input)
        guard answer.ok else { throw HubError(status: 200, code: answer.code ?? "refused", message: answer.message ?? "the hub said no") }
        return answer.data
    }
}
