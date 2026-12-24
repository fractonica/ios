import Foundation
import FractonicaClient

/// Something the hub takes from an instrument for this app: a photo, a film,
/// a recording. The hub makes it, so it goes on while the app is away; what
/// is kept of it here is enough to find it again.
struct Taking: Codable, Equatable, Identifiable, Sendable {
    /// The hub's job.
    let job: String
    let target: WatchTarget
    /// `photo`, `video`, `audio`, or what a named capture takes.
    let medium: String
    /// The capture's name, where it has one.
    var capture: String?
    /// When it was asked for, in Unix seconds of this device's clock.
    let began: Double
    /// Whose job it is: nobody else is told of it.
    let hub: String
    let client: String

    var id: String { job }
    /// It takes its time, and can be ended before its own end.
    var runs: Bool { ["video", "audio", "timelapse"].contains(medium) }

    /// `Photo`, `Film`, `Recording`.
    static func word(_ medium: String) -> String {
        switch medium {
        case "video": return "Film"
        case "audio": return "Recording"
        default: return medium.prefix(1).uppercased() + medium.dropFirst()
        }
    }
}

/// What came of the last thing taken from an instrument.
struct TakingOutcome: Equatable, Sendable {
    /// `Photo`.
    let word: String
    /// The record of its entry; `nil` when there is none.
    var entry: String?
    /// Why there is none, in the hub's words or the app's.
    var problem: String?

    static let lost = "The hub no longer knows of it: it is lost."
    /// Somebody ended it at the hub, or the hub was stopped.
    static let thrownAway = "It was ended on the hub, and nothing was kept."

    static func read(_ job: HubJob, of medium: String) -> TakingOutcome {
        let word = Taking.word(medium)
        switch job.state {
        case .completed: return TakingOutcome(word: word, entry: job.entry, problem: job.entry == nil ? "The hub kept no entry." : nil)
        case .cancelled: return TakingOutcome(word: word, problem: TakingOutcome.thrownAway)
        default: return TakingOutcome(word: word, problem: job.message ?? "It failed on the hub.")
        }
    }
}
