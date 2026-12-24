import Foundation
import FractonicaNode

/// The page that draws what the hub puts on the screen, as ``ScreenModel`` sees it.
@MainActor
protocol ScreenPage: AnyObject {
    /// What it says by itself.
    var onEvent: ((ScreenEvent) -> Void)? { get set }
    /// Loads the page in the place of the one before. Answers whether it can be
    /// told what to show.
    func load(_ address: URL) async -> Bool
    /// Lets the page go.
    func drop()
    /// Answers how it went, or `nil`: the page is gone.
    func show(_ show: NodeShow) async -> NodeShowed?
    /// EARTH, or PURE.
    func set(earth: Bool)
    /// The person put it away: an open question ends as declined, and the clock is there again.
    func close() async
    /// How a recording it asked for stands.
    func tell(_ state: VoiceState, of id: String)
    /// A recording it asked for, or none.
    func give(voice: VoiceRecording?, for id: String)
    /// Its films and sounds wait, or go on.
    func hush(_ on: Bool)
    /// Whether a person's finger was on it just now.
    var wasTouched: Bool { get }
    /// Forgets all a page ever kept here.
    func erase()
}

/// What the page says (spec 13, §13.13).
enum ScreenEvent: Equatable {
    /// What is on the screen now, and the words for it.
    case showing(NodeShow.What, String)
    /// Somebody presses where there is nothing to press, or lets go.
    case press(Bool)
    case voice(String, Voice)
    /// The page is gone: its process ended, the hub did not take its key, it wants to be loaded anew.
    case gone

    enum Voice: String { case start, stop, drop }

    /// Reads a message of the page's. `nil`: one this version does not know, or `ready`.
    init?(_ message: Any) {
        guard let message = message as? [String: Any], let kind = message["t"] as? String else { return nil }
        switch kind {
        case "showing":
            guard let what = (message["what"] as? String).flatMap(NodeShow.What.init(word:)) else { return nil }
            self = .showing(what, message["words"] as? String ?? "")
        case "press":
            guard let isDown = message["down"] as? Bool else { return nil }
            self = .press(isDown)
        case "voice":
            guard let id = message["id"].flatMap({ ($0 as? String) ?? ($0 as? NSNumber)?.stringValue }),
                  let voice = (message["do"] as? String).flatMap(Voice.init) else { return nil }
            self = .voice(id, voice)
        case "key": self = .gone
        default: return nil
        }
    }
}

/// How a recording stands, in the page's words (spec 13, §13.13): it counts from ``runs`` on.
enum VoiceState: String {
    /// The microphone is opened, or the system asks the person.
    case wait
    case runs
    /// It ended by itself. What there is waits for the page's `stop`.
    case over
}

/// A spoken answer.
struct VoiceRecording: Equatable, Sendable {
    /// A whole file, AAC in m4a, mono.
    let data: Data
    let milliseconds: Int
    static let type = "audio/mp4"
}
