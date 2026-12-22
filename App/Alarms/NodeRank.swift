import FractonicaKit

/// The longest period that begins at a Helion's start, or has its Node at a
/// Helion's Node: what an entry's `capture.level` says, and how rare the
/// node is. The raw values are the old journal's words for the levels
/// (`fractonica/clock`, hub/API.md).
///
/// Every longer period holds one Helion more than a multiple of four, so
/// each of its four points falls on a Helion's own of the same kind: its
/// start on a start, its Peak on a Peak.
enum NodeRank: String, CaseIterable, Sendable, Codable {
    case helion, nuclide, delta, gamma, beta, alpha

    var unit: Unit {
        switch self {
        case .helion: return .helion
        case .nuclide: return .nuclide
        case .delta: return .delta
        case .gamma: return .gamma
        case .beta: return .beta
        case .alpha: return .alpha
        }
    }

    /// The old journal's word for how rare such a node is.
    var rarity: String {
        switch self {
        case .helion: return "rare"
        case .nuclide, .delta: return "epic"
        case .gamma: return "legendary"
        case .beta: return "mythic"
        case .alpha: return "cosmic"
        }
    }

    /// What the core has at `instant`: the longest period whose own point of
    /// that kind is this very moment.
    static func of(_ clock: Catalogue, _ kind: NodeKind, at instant: Instant) -> NodeRank {
        of(clock, kind == .start ? .end : .node, at: instant)
    }

    /// The same for any of the four points; a period's End is where the next
    /// one starts.
    static func of(_ clock: Catalogue, _ quarter: Quarter, at instant: Instant) -> NodeRank {
        allCases.reversed().first { rank in
            guard rank != .helion else { return true }
            guard let cycle = try? clock.cycle(rank.unit.level, at: instant) else { return false }
            guard quarter != .end else { return cycle.start == instant }
            guard let points = try? clock.points(of: cycle) else { return false }
            return (quarter == .peak ? points.peak : quarter == .node ? points.node : points.valley) == instant
        } ?? .helion
    }
}
