import FractonicaKit

/// What a call's screen says, in words. Every span is the core's.
@MainActor
enum CallReading {
    /// `in 0λ 18ν`, `now`, `1λ 2ν ago`.
    static func distance(_ clock: Catalogue, to node: Instant, from now: Instant) -> String {
        let isAhead = now < node
        guard let span = try? clock.span(from: min(now, node), to: max(now, node)) else { return "" }
        let text = span.text(maxParts: 2)
        guard now != node, !text.isEmpty else { return "now" }
        return isAhead ? "in \(text)" : "\(text) ago"
    }

    /// What stands in the picture's place, where there is none.
    static func said(_ call: CallSession) -> String? {
        switch call.phase {
        case .writing: return "The story is being written."
        case .filming where !call.isPictureKnown: return "The cameras are being started."
        case .filming:
            switch call.picture {
            case .ready: return nil
            case .refused: return "The camera is switched off for Fractonica. Hang up, and the entry is written without a film."
            case .none, .notAsked: return "This device has no camera. Hang up, and the entry is written without a film."
            }
        default: return nil
        }
    }

    /// `2 photos kept`; what a press on the picture does, before the first.
    static func kept(_ photos: Int) -> String {
        photos == 0 ? "Press the picture for a photo" : photos == 1 ? "1 photo kept" : "\(photos) photos kept"
    }
}
