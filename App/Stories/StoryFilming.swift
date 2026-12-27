import AVFoundation
import SwiftUI
import FractonicaInstruments
import FractonicaKit

/// A press that opens the story camera.
struct StoryStart: Identifiable {
    let id = UUID()
}

/// What the journal needs to know of filming, on every platform; the camera
/// itself is the phone's and the tablet's (`StoryCamera`, `StoryScreen`). A
/// story runs until the person stops it, and for a Preon at the longest (the
/// owner, 2026-12-26).
enum StoryFilming {
    /// Whether a story can be filmed here: there is a camera, or a movie
    /// stands in for one (`--story-film`).
    @MainActor
    static func isOffered(_ model: AppModel) -> Bool { isOffered(film: model.storyFilm) }

    static func isOffered(film: URL?) -> Bool {
        #if os(iOS)
        return film != nil || StoryCamera.exists
        #else
        return false
        #endif
    }

    /// Whether an event can film itself here (standby). A Mac films nothing
    /// else, and may be given a camera at any moment.
    static func standsBy(film: URL?) -> Bool {
        #if os(iOS)
        return isOffered(film: film)
        #else
        return true
        #endif
    }

    /// Asks the person for the camera and the microphone, where they were not
    /// asked yet; whether there is a camera that may be used.
    static func ask() async -> Bool {
        guard StoryCamera.exists else { return true }
        let sees = await CaptureAccess.allowed(.video)
        _ = await CaptureAccess.allowed(.audio)
        return sees
    }

    /// How long the Flavon from `start` on is, in seconds, by the core. A
    /// third of a minute where the catalogue ends.
    static func flavon(_ clock: Catalogue, from start: Instant) -> Double {
        guard let end = try? clock.instant(byStepping: .flavon, by: 1, from: start), end.microseconds > start.microseconds else { return 20 }
        return Double(end.microseconds - start.microseconds) / 1_000_000
    }

    /// How many seconds a story that begins at `start` may run: a Preon, by the
    /// core (some eight minutes). A longer one took too long to write.
    static func longest(_ clock: Catalogue, from start: Instant) -> Double {
        guard let end = try? clock.instant(byStepping: .preon, by: 1, from: start), end.microseconds > start.microseconds else { return 500 }
        return Double(end.microseconds - start.microseconds) / 1_000_000
    }

    /// How long a story that began at `start` runs already, in the core's
    /// words (`1λ 12ν`); empty where the catalogue ends.
    static func ran(_ clock: Catalogue, from start: Instant, to now: Instant) -> String {
        guard start < now, let span = try? clock.span(from: start, to: now) else { return "" }
        return span.text(maxParts: 2)
    }
}

/// The mark that opens the story camera, in JOURNAL's head: a ring like the
/// composer's, with a small camera in it (a body, and the lens's cone at
/// its right).
enum StoryMark {
    static func draw(center: CGPoint, radius: CGFloat, in ink: inout Ink) {
        let palette = ink.theme.palette, width = ink.theme.line.sigil
        ink.circle(center, radius: radius, stroke: palette.lumenMid, width: width)
        let body = CGRect(x: center.x - radius * 0.56, y: center.y - radius * 0.32, width: radius * 0.72, height: radius * 0.64)
        ink.stroke(CGPath(roundedRect: body, cornerWidth: radius * 0.1, cornerHeight: radius * 0.1, transform: nil), palette.lumen, width: width)
        let cone = CGMutablePath()
        cone.move(to: CGPoint(x: body.maxX, y: center.y - radius * 0.1))
        cone.addLine(to: CGPoint(x: center.x + radius * 0.56, y: center.y - radius * 0.3))
        cone.addLine(to: CGPoint(x: center.x + radius * 0.56, y: center.y + radius * 0.3))
        cone.addLine(to: CGPoint(x: body.maxX, y: center.y + radius * 0.1))
        ink.stroke(cone, palette.lumen, width: width)
    }
}
