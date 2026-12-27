import Foundation
import FractonicaKit

/// One event that standby films by itself (docs/design/standby.md, D3):
/// when the countdown begins, when the film does and when it ends. The event
/// stands in the film's very middle.
struct StandbyShot: Hashable, Sendable {
    let node: HelionNode
    /// Two Flavons before it: the camera wakes, and the Blinks are counted.
    let counts: Instant
    /// A Flavon before it.
    let films: Instant
    /// A Flavon after it.
    let ends: Instant
}

/// Which events are filmed, and when. The core says when each is and steps
/// the Flavons; nothing is computed here (AGENTS.md, rule 1).
enum StandbyShots {
    /// The film runs this many Flavons on either side of its event.
    static let filmFlavons = 1
    /// The countdown takes this many before it.
    static let countFlavons = 1

    static func of(_ clock: Catalogue, _ node: HelionNode) -> StandbyShot? {
        guard let counts = try? clock.instant(byStepping: .flavon, by: -filmFlavons - countFlavons, from: node.instant),
              let films = try? clock.instant(byStepping: .flavon, by: -filmFlavons, from: node.instant),
              let ends = try? clock.instant(byStepping: .flavon, by: filmFlavons, from: node.instant)
        else { return nil }
        return StandbyShot(node: node, counts: counts, films: films, ends: ends)
    }

    /// The next event of the kinds asked for that lies after `now`, but for
    /// those in the quiet hours and the one named `done`.
    static func next(
        _ clock: Catalogue, after now: Instant, events: Set<NodeKind>, quiet: QuietHours, zone: TimeZone, done: String? = nil
    ) -> StandbyShot? {
        guard !events.isEmpty else { return nil }
        var at = now
        // Some weeks of a Helion's points: further than any quiet hours reach.
        for _ in 0 ..< 400 {
            guard let threshold = try? clock.nextThreshold(.helion, after: at), let instant = threshold.instant, instant > at else { return nil }
            at = instant
            let kind = NodeKind(threshold.quarter)
            guard events.contains(kind), let node = NodeAlarms.node(clock, kind, at: instant), node.id != done,
                  !quiet.holds(node.rings, zone: zone), let shot = of(clock, node)
            else { continue }
            return shot
        }
        return nil
    }

    /// The Blinks still to come before `films`, the running one among them,
    /// as the core counts them: 65 at first and 1 at last; 0 from then on.
    static func blinks(_ clock: Catalogue, to films: Instant, from now: Instant) -> Int {
        guard now < films, let blink = try? clock.cycle(.blink, at: now), let span = try? clock.span(from: blink.start, to: films) else { return 0 }
        return Int(span.blinks)
    }

    /// Where each Blink of the countdown begins.
    static func ticks(_ clock: Catalogue, of shot: StandbyShot) -> [Instant] {
        var ticks: [Instant] = [], at = shot.counts
        while at < shot.films {
            ticks.append(at)
            guard let next = try? clock.instant(byStepping: .blink, by: 1, from: at), next > at else { break }
            at = next
        }
        return ticks
    }
}
