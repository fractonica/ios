import SwiftUI
import FractonicaKit

/// A press that opens the story camera.
struct StoryStart: Identifiable {
    let id = UUID()
}

/// What the journal needs to know of filming, on every platform; the camera
/// itself is the phone's and the tablet's (`StoryCamera`, `StoryScreen`).
enum StoryFilming {
    /// A story stops by itself after this many Flavons
    /// (docs/design/tabs-alarms-stories.md, D24).
    static let flavons = 3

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

    /// The longest a story begun at `start` runs, in seconds: to the moment
    /// the core gives for ``flavons`` Flavons on. A minute where the
    /// catalogue ends.
    static func longest(_ clock: Catalogue, from start: Instant, flavons: Int = flavons) -> Double {
        guard let end = try? clock.instant(byStepping: .flavon, by: flavons, from: start), end.microseconds > start.microseconds else { return 60 }
        return Double(end.microseconds - start.microseconds) / 1_000_000
    }

    /// The same length in the core's words (`3λ`), read at `instant`; empty
    /// where the catalogue ends.
    static func longestText(_ clock: Catalogue, at instant: Instant) -> String {
        guard let before = try? clock.instant(byStepping: .flavon, by: -flavons, from: instant),
              let span = try? clock.span(from: before, to: instant)
        else { return "" }
        return span.text()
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
