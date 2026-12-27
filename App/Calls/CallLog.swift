import Foundation
import FractonicaKit

/// How a call went. The raw values are what an entry's `capture.outcome`
/// says, as in the old journal (`fractonica/clock`, hub/API.md).
enum CallOutcome: String, Sendable, Codable, CaseIterable {
    case answered, muted, declined, missed
    /// Filmed by itself, with nobody asked (`StandbyModel`).
    case standby

    /// The entry's title; one filmed in standby bears the device's name instead.
    var title: String { rawValue.capitalized }
}

/// What became of the latest calls, so that none rings twice and none is
/// written as missed that was taken. Kept on the device; a pinned launch and
/// the tests keep it in memory.
struct CallLog {
    private struct Kept: Codable {
        /// Missed calls are written for nodes that rang after this (Unix microseconds).
        var since: Int64?
        /// The nodes that were taken or written, by their names, and when they were.
        var marks: [String: Mark] = [:]
    }

    struct Mark: Codable, Equatable {
        /// `nil`: it did not ring, because a story was being filmed.
        var outcome: CallOutcome?
        /// The node, in Unix microseconds.
        var node: Int64
    }

    private var kept: Kept
    private let keeps: Bool
    private static let key = "calls"
    /// Marks kept: more than the nodes that ring in the days a missed call is looked for in.
    private static let limit = 120

    init(keeps: Bool) {
        self.keeps = keeps
        let data = keeps ? UserDefaults.standard.data(forKey: CallLog.key) : nil
        kept = data.flatMap { try? JSONDecoder().decode(Kept.self, from: $0) } ?? Kept()
    }

    subscript(node: HelionNode) -> Mark? { kept.marks[node.id] }

    mutating func mark(_ node: HelionNode, _ outcome: CallOutcome?) {
        guard !node.isTest else { return }
        kept.marks[node.id] = Mark(outcome: outcome, node: node.instant.microseconds)
        if kept.marks.count > CallLog.limit {
            let oldest = kept.marks.sorted { $0.value.node < $1.value.node }.prefix(kept.marks.count - CallLog.limit)
            for (id, _) in oldest { kept.marks[id] = nil }
        }
        save()
    }

    /// From when on a call that rang out is written as missed; `nil` while
    /// no call can have rung.
    var since: Instant? {
        get { kept.since.map(Instant.init(microseconds:)) }
        set {
            guard newValue?.microseconds != kept.since else { return }
            kept.since = newValue?.microseconds
            save()
        }
    }

    private func save() {
        guard keeps, let data = try? JSONEncoder().encode(kept) else { return }
        UserDefaults.standard.set(data, forKey: CallLog.key)
    }
}
