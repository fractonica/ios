import FractonicaClient
import FractonicaKit

/// How a watched camera or microphone stands: what a person must know of its
/// stream. The dashboard's `packages/dashboard/src/state/kept.ts` (devices):
/// keep the two alike.
///
/// The rule it keeps: the page never lies and never goes blank. It is `live`
/// only while blocks arrive. The moment they do not, the last picture stands
/// dimmed and the page says why, and since when: the moment of the last
/// block, kept through every wait until the next one.
struct WatchState: Equatable, Sendable {
    enum Phase: Equatable, Sendable {
        /// Not asked for.
        case off
        /// The way opens, or the stream was asked for and no block came yet.
        case starting
        case live
        /// A stream runs, but no block came for a while.
        case still
        /// No stream runs; the hub starts it when it can. The hub's word for
        /// what it waits for.
        case waiting(String)
        /// The hub does not answer; it is tried again by itself.
        case lost
        /// The hub refuses this app or this instrument, with the code of the close.
        case refused(Int)
    }

    private(set) var phase = Phase.off
    private(set) var stream: StreamInfo?
    /// The hub's sentence, where it gave one.
    private(set) var message: String?
    /// When the last block came; `nil` before the first.
    private(set) var last: Instant?
    /// When the stream that runs began.
    private var began: Instant?

    /// A stream is still after so long without a block, one paced slower than
    /// that after two and a half of its intervals. In seconds.
    static let still = 1.5
    /// How long a stream that began may take to its first block: a camera wakes up.
    static let first = 5.0

    mutating func open() {
        (phase, stream, message, began) = (.starting, nil, nil, nil)
    }

    mutating func close() {
        (phase, stream, message, began) = (.off, nil, nil, nil)
    }

    mutating func took(_ event: StreamEvent, at now: Instant) {
        guard phase != .off else { return }
        switch event {
        case .welcome(let running):
            // Without a stream the hub says next what it waits for.
            (phase, stream, message, began) = (.starting, running, nil, running == nil ? nil : now)
        case .started(let running):
            (phase, stream, message, began) = (.starting, running, nil, now)
        case .ended(_, _, let why):
            // What follows comes as a wait; a stream that never ran says why.
            (phase, stream, message, began) = (.starting, nil, why, nil)
        case .waiting(let reason, let why):
            (phase, stream, message, began) = (.waiting(reason), nil, why ?? message, nil)
        case .lost:
            (phase, stream, message, began) = (.lost, nil, nil, nil)
        case .refused(let code, let why):
            (phase, stream, message, began) = (.refused(code), nil, why, nil)
        case .unpaired:
            (phase, stream, message, began) = (.refused(4401), nil, nil, nil)
        case .picture, .sound:
            (phase, message, last) = (.live, nil, now)
        case .gap:
            break
        }
    }

    /// Nothing tells that blocks stopped coming: it is looked at now and then.
    mutating func look(at now: Instant) {
        func quiet(since: Instant?, _ seconds: Double) -> Bool {
            since.map { Double(now.microseconds - $0.microseconds) / 1_000_000 > seconds } ?? false
        }
        let patience = max(WatchState.still, Double(stream?.interval ?? 0) * 2.5 / 1000)
        switch phase {
        case .live where quiet(since: last, patience): phase = .still
        case .starting where stream != nil && quiet(since: began, WatchState.first + patience): phase = .still
        default: break
        }
    }
}

/// What holds the camera or the microphone that is watched.
enum WatchedOn: Sendable {
    case board
    /// This app on someone's phone or tablet, or on their Mac.
    case phone, mac

    var word: String {
        switch self {
        case .board: return "board"
        case .phone: return "phone"
        case .mac: return "Mac"
        }
    }

    /// A picture's shape before the first one came: a phone is held upright.
    var usualShape: Double {
        switch self {
        case .board: return 4.0 / 3
        case .phone: return 9.0 / 16
        case .mac: return 16.0 / 9
        }
    }
}

/// What is said of it.
struct WatchWords: Equatable, Sendable {
    /// `Live`, `Off on the board`.
    let word: String
    /// A sentence under it, where the word does not say enough.
    var line: String?
    var isLive = false
    /// "Since when" makes sense after the word.
    var hasSince = true
    /// START may help: it was stopped, or refused.
    var canStart = false

    /// - Parameters:
    ///   - on: a board, or an app on someone's phone or Mac.
    ///   - isAway: the hub does not see the device now.
    static func read(_ state: WatchState, of medium: WatchTarget.Medium?, on device: WatchedOn, isAway: Bool) -> WatchWords {
        let isApp = device != .board
        switch state.phase {
        case .off: return WatchWords(word: "Not started", canStart: true)
        case .live: return WatchWords(word: "Live", isLive: true, hasSince: false)
        case .starting: return WatchWords(word: "Starting")
        case .still: return WatchWords(word: isAway ? "No network" : medium == .sound ? "No sound comes" : "No picture comes")
        case .lost: return WatchWords(word: "The hub does not answer")
        case .refused(let code): return refused(code, state.message)
        case .waiting(let reason):
            switch reason {
            case "sleep": return WatchWords(word: isApp ? "Left the app" : "Asleep")
            case "offline": return WatchWords(word: isApp ? "No network" : "Offline")
            case "off": return WatchWords(word: "Off on the \(device.word)", line: isApp ? "Its switch in the app is off." : nil)
            case "busy": return WatchWords(word: isApp ? "In use on the \(device.word)" : "Busy", line: isApp ? nil : state.message)
            case "stopped": return WatchWords(word: "Stopped", canStart: true)
            case "refused": return WatchWords(word: "Not possible", line: state.message, canStart: true)
            default: return WatchWords(word: "Starting again", line: state.message)
            }
        }
    }

    private static func refused(_ code: Int, _ message: String?) -> WatchWords {
        switch code {
        case 404: return WatchWords(word: "Not possible", line: "This hub is older than the app: it shows no live picture and no sound to apps.")
        case 4401: return WatchWords(word: "Not allowed", line: "The hub no longer takes this app. Pair with it again, under Hub.")
        case 4409: return WatchWords(word: "Not possible", line: "The hub and the app are of different versions.")
        default: return WatchWords(word: "Not possible", line: message, canStart: true)
        }
    }
}

/// An instrument whose page is shown, and what it gives live.
struct WatchTarget: Hashable, Codable, Sendable {
    enum Medium: String, Codable, Sendable { case picture, sound }

    /// The board's id.
    let board: String
    let instrument: String
    /// `nil` for one that gives nothing live: it may have named captures all the same.
    let medium: Medium?

    init(board: String, instrument: String, capability: String) {
        self.board = board
        self.instrument = instrument
        switch capability {
        case "fr.camera": medium = .picture
        case "fr.audio_in": medium = .sound
        default: medium = nil
        }
    }
}

/// Why a camera shows less than it was asked for (`less` of `fr.camera`).
enum WatchLess {
    static func words(_ less: String?, on device: WatchedOn) -> String? {
        switch less {
        case "network": return "Less detail: slow network"
        case "heat": return "Less detail: the \(device.word) is hot"
        default: return nil
        }
    }
}
