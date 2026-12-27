import Foundation
import FractonicaKit

/// Which point of a Helion: its start, where its wave rises through zero, or
/// its Node (the core's `Quarter.node`), where it falls through zero. These
/// two ring. Its Peak and its Valley, between them, are told of
/// (`PeriodEvents`) and can be captured in standby (`StandbyShots`). The raw
/// value is what an entry's `capture.boundary` says.
enum NodeKind: String, Sendable, Codable, CaseIterable {
    case start, peak, node, valley

    /// The core's quarter: one Helion's End is where the next one starts.
    var quarter: Quarter {
        switch self {
        case .start: return .end
        case .peak: return .peak
        case .node: return .node
        case .valley: return .valley
        }
    }

    init(_ quarter: Quarter) {
        switch quarter {
        case .end: self = .start
        case .peak: self = .peak
        case .node: self = .node
        case .valley: self = .valley
        }
    }

    /// Whether it rings, or is only told of.
    var rings: Bool { self == .start || self == .node }

    /// `Begins`, or the core's word for the quarter.
    var what: String { self == .start ? "Begins" : quarter.name }

    /// How STANDBY names them, by the way the wave goes there (the owner, 2026-12-25).
    var way: String {
        switch self {
        case .start: return "Ascent"
        case .peak: return "Peak"
        case .node: return "Descent"
        case .valley: return "Valley"
        }
    }
}

/// One node of a Helion that rings, or a point of it that standby captures:
/// when it is, when it rings, and what the notification says. Every
/// Fractonica word in it is the core's.
struct HelionNode: Hashable, Sendable {
    let kind: NodeKind
    /// The node itself.
    let instant: Instant
    /// When it rings: the lead before the node.
    let rings: Instant
    /// When it has rung out (``NodeAlarms/ringFlavons`` after ``rings``).
    let ends: Instant
    /// Until when an alarm's Answer still films: the system may ring one
    /// late on a locked phone.
    let closes: Instant
    /// The longest period that has its start, or its Node, here too.
    let rank: NodeRank
    /// The global index of the Helion: the one that begins, for a start.
    let helion: UInt64
    /// Which ζ of its Nuclide that Helion is in, from 0: what it sounds like.
    let group: Int
    /// `35η Obed`.
    let title: String
    /// `Begins in 3λ`, `Node in 3λ`.
    let subtitle: String
    /// The node's own stamp, `δ#2 ε#7 35η 0ι`.
    let stamp: String
    /// Rung by hand to try it (ALARMS, `Ring once`): its moment is made up.
    var isTest = false

    /// One name for one node, whenever it is asked for: a queue is compared by it.
    var id: String { isTest ? NodeAlarms.testID : "\(NodeAlarms.idPrefix)\(helion).\(kind.rawValue)" }

    /// Whether it rings at `instant`.
    func isRinging(at instant: Instant) -> Bool { rings <= instant && instant < ends }
}

/// The hours of the Earth day in which nothing rings. They are Earth hours
/// by nature (sleep follows the Sun), in the zone the device is in.
struct QuietHours: Equatable, Sendable, Codable {
    var isOn = true
    /// The hour it begins, 0 ... 23.
    var from = 23
    /// The hour it ends (the first hour that rings again), 0 ... 23.
    var to = 7

    /// Whether `instant` falls in the quiet hours. They may pass midnight
    /// (23 to 7) or not (1 to 5); the same hour twice means none.
    func holds(_ instant: Instant, zone: TimeZone) -> Bool {
        guard isOn, from != to else { return false }
        let hour = CivilTime(instant, timeZone: zone).hour
        return from < to ? (from ..< to).contains(hour) : hour >= from || hour < to
    }

}

/// What the person has set about the alarms; kept on the device.
struct AlarmSettings: Equatable, Sendable, Codable {
    /// Off until the person switches them on.
    var isOn = false
    var quiet = QuietHours()
    /// Whether the events that do not ring are told of (`PeriodEvents`).
    var tellsEvents = true

    init(isOn: Bool = false, quiet: QuietHours = QuietHours(), tellsEvents: Bool = true) {
        (self.isOn, self.quiet, self.tellsEvents) = (isOn, quiet, tellsEvents)
    }

    /// What another version kept (one had a sound in it) still holds.
    init(from decoder: any Decoder) throws {
        let kept = try decoder.container(keyedBy: CodingKeys.self)
        isOn = try kept.decodeIfPresent(Bool.self, forKey: .isOn) ?? false
        quiet = try kept.decodeIfPresent(QuietHours.self, forKey: .quiet) ?? QuietHours()
        tellsEvents = try kept.decodeIfPresent(Bool.self, forKey: .tellsEvents) ?? true
    }
}

/// The alarms at Helion nodes (docs/design/tabs-alarms-stories.md, stage B):
/// which nodes ring, and when. The core says when a node is
/// (`Catalogue.nextThreshold`) and steps back the lead; nothing is computed
/// here (AGENTS.md, rule 1).
enum NodeAlarms {
    /// It rings this many Flavons before the node: the time to take the
    /// phone. It is filmed from the pick-up on, so the node comes soon after
    /// (the owner, 2026-12-23: three were too early). The first Fractonica
    /// app rang as long before, in seconds: its Flavon was shorter.
    static let leadFlavons = 1
    /// It rings on for this many Flavons in all, then it was missed: as long
    /// as the first app's calls did.
    static let ringFlavons = 4
    /// One rung by hand comes this many Flavons later.
    static let testFlavons = 1
    /// How many are queued. iOS keeps at most 64 waiting notifications for
    /// an app, and the events (`PeriodEvents.budget`) are among them; 32 are
    /// more than three days of nodes, nearly five with quiet hours.
    static let budget = 32
    static let idPrefix = "node."
    /// The one rung by hand from ALARMS, to hear it.
    static let testID = "node.test"

    /// The next `count` nodes that ring after `now`, soonest first: the
    /// start and the Node of every Helion (the owner, 2026-12-21), but for
    /// those in the quiet hours. Fewer where the catalogue ends.
    static func upcoming(_ clock: Catalogue, after now: Instant, count: Int, quiet: QuietHours, zone: TimeZone) -> [HelionNode] {
        var nodes: [HelionNode] = []
        var at = now
        // No more thresholds are read than a queue of `count` can need with
        // sixteen hours of every day quiet.
        for _ in 0 ..< max(count, 1) * 12 where nodes.count < count {
            guard let threshold = try? clock.nextThreshold(.helion, after: at), let instant = threshold.instant, instant > at else { break }
            at = instant
            // A Helion's End is the next one's start; its Peak and Valley do not ring.
            let kind = NodeKind(threshold.quarter)
            guard kind.rings, let node = node(clock, kind, at: instant), node.rings > now, !quiet.holds(node.rings, zone: zone) else { continue }
            nodes.append(node)
        }
        return nodes
    }

    /// The node at `instant`, read by the core; `nil` where the catalogue has none.
    static func node(_ clock: Catalogue, _ kind: NodeKind, at instant: Instant) -> HelionNode? {
        guard let date = try? clock.date(at: instant), let helion = try? clock.cycle(.helion, at: instant),
              let rings = try? clock.instant(byStepping: .flavon, by: -leadFlavons, from: instant),
              let ends = try? clock.instant(byStepping: .flavon, by: ringFlavons, from: rings),
              let closes = try? clock.instant(byStepping: .preon, by: 1, from: instant),
              let lead = try? clock.span(from: rings, to: instant)
        else { return nil }
        let name = date.helionName ?? ""
        return HelionNode(
            kind: kind, instant: instant, rings: rings, ends: ends, closes: closes, rank: NodeRank.of(clock, kind, at: instant),
            helion: helion.index,
            group: RingGroup.of(clock, at: instant),
            title: name.isEmpty ? date.term(.helion) : "\(date.term(.helion)) \(name)",
            subtitle: "\(kind.what) in \(lead.text())", stamp: date.text(.shortLetters, finest: .preon)
        )
    }

    /// The node that rings at `now`, if one does.
    static func ringing(_ clock: Catalogue, at now: Instant, quiet: QuietHours, zone: TimeZone) -> HelionNode? {
        guard let before = try? clock.instant(byStepping: .flavon, by: -ringFlavons, from: now) else { return nil }
        return upcoming(clock, after: before, count: 1, quiet: quiet, zone: zone).first { $0.isRinging(at: now) }
    }

    /// The node that passes between two moments, if one does.
    static func passing(_ clock: Catalogue, from start: Instant, to end: Instant) -> HelionNode? {
        var at = start
        while let threshold = try? clock.nextThreshold(.helion, after: at), let instant = threshold.instant, instant > at, instant < end {
            if threshold.quarter == .end { return node(clock, .start, at: instant) }
            if threshold.quarter == .node { return node(clock, .node, at: instant) }
            at = instant
        }
        return nil
    }

    /// The nodes that have rung out between two moments, soonest first.
    static func rungOut(_ clock: Catalogue, from start: Instant, to now: Instant, quiet: QuietHours, zone: TimeZone) -> [HelionNode] {
        var nodes: [HelionNode] = [], at = start
        while let node = upcoming(clock, after: at, count: 1, quiet: quiet, zone: zone).first, node.ends <= now {
            nodes.append(node)
            at = node.instant
        }
        return nodes
    }

    /// A made-up node that rings at `rings`, to try a call: it stands as far
    /// after its ring as a real one, bears the running Helion's name, and is
    /// no node of the clock.
    static func madeUp(_ clock: Catalogue, ringing rings: Instant) -> HelionNode? {
        guard let instant = try? clock.instant(byStepping: .flavon, by: leadFlavons, from: rings),
              let ends = try? clock.instant(byStepping: .flavon, by: ringFlavons, from: rings), let node = node(clock, .node, at: instant)
        else { return nil }
        return HelionNode(
            kind: .node, instant: instant, rings: rings, ends: ends, closes: node.closes, rank: .helion, helion: node.helion,
            group: node.group, title: node.title,
            subtitle: "A test: so a node rings", stamp: node.stamp, isTest: true)
    }

    /// How long an alarm leads its node, in the core's words (`3λ`), read
    /// at `instant`; empty where the catalogue ends.
    static func lead(_ clock: Catalogue, at instant: Instant, flavons: Int = leadFlavons) -> String {
        guard let before = try? clock.instant(byStepping: .flavon, by: -flavons, from: instant),
              let span = try? clock.span(from: before, to: instant)
        else { return "" }
        return span.text()
    }
}

extension HelionNode {
    /// What it rings with: the sound of its ζ.
    var tone: RingTone { RingTone.of(group: group) }

    /// `Begins`, or the core's `Node`, `Peak`, `Valley`: which it is, as a word.
    var what: String { isTest ? "A test" : kind.what }

    /// The same of the longest period here: `Delta begins`, `Nuclide Node`;
    /// `Begins`, `Node` where it is the Helion alone.
    var whatOfRank: String {
        guard rank != .helion, !isTest else { return what }
        return kind == .start ? "\(rank.unit.name) begins" : "\(rank.unit.name) \(kind.what)"
    }
}
