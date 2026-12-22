import Foundation
import FractonicaKit

/// One of the four points of a period, told of by a notification as it
/// passes, without a call (the owner, 2026-12-22): where it begins, its
/// Peak, its Node and its Valley. Every Fractonica word in it is the core's.
struct PeriodEvent: Hashable, Sendable {
    let instant: Instant
    /// Which of the four; `.end` stands for a start, as in the core's
    /// thresholds: one period's End is where the next begins.
    let quarter: Quarter
    /// The longest period that has it here. The shorter ones have theirs
    /// here too, and are not told of one by one.
    let rank: NodeRank
    /// The global index of the Helion it falls in.
    let helion: UInt64
    /// `Helion Peak`, `Nuclide begins`.
    let title: String
    /// `35η David`.
    let subtitle: String
    let stamp: String

    /// One name for one event, whenever it is asked for.
    var id: String { "\(PeriodEvents.idPrefix)\(helion).\(quarter == .end ? "start" : quarter.name.lowercased())" }
}

/// Which events are told of, and when. The core says when each is.
enum PeriodEvents {
    static let idPrefix = "event."
    /// How many are queued: with the nodes' (`NodeAlarms.budget`) and the one
    /// rung by hand, no more than the 64 the system keeps.
    static let budget = 30

    /// The next `count` events after `now`, soonest first: each Helion's Peak
    /// and Valley, and all four points of every longer period. A Helion's own
    /// start and Node ring instead (`NodeAlarms`). None in the quiet hours.
    static func upcoming(_ clock: Catalogue, after now: Instant, count: Int, quiet: QuietHours, zone: TimeZone) -> [PeriodEvent] {
        var events: [PeriodEvent] = []
        var at = now
        for _ in 0 ..< max(count, 1) * 12 where events.count < count {
            guard let threshold = try? clock.nextThreshold(.helion, after: at), let instant = threshold.instant, instant > at else { break }
            at = instant
            guard !quiet.holds(instant, zone: zone), let event = event(clock, threshold.quarter, at: instant) else { continue }
            events.append(event)
        }
        return events
    }

    /// The event at a Helion's point; `nil` where the Helion itself rings
    /// and no longer period has a point there.
    static func event(_ clock: Catalogue, _ quarter: Quarter, at instant: Instant) -> PeriodEvent? {
        let rank = NodeRank.of(clock, quarter, at: instant)
        if rank == .helion, quarter == .end || quarter == .node { return nil }
        guard let date = try? clock.date(at: instant), let helion = try? clock.cycle(.helion, at: instant) else { return nil }
        let name = date.helionName ?? "", term = date.term(.helion)
        return PeriodEvent(
            instant: instant, quarter: quarter, rank: rank, helion: helion.index,
            title: "\(rank.unit.name) \(quarter == .end ? "begins" : quarter.name)", subtitle: name.isEmpty ? term : "\(term) \(name)",
            stamp: date.text(.shortLetters, finest: .preon))
    }
}
