import Foundation
import FractonicaKit

/// The sounds nodes ring with. The first eleven are the owner's choice
/// (2026-12-22), in the owner's order: each ζ of a Nuclide, which is eleven
/// Helions, has one. They are other people's sounds, so they are not in this
/// repository: Tools/import-ringtones.swift makes them on the machine that
/// has them. An app built without them rings with its own four
/// (Tools/make-ringtones.swift).
enum RingTone: String, CaseIterable, Sendable {
    case scanner, razorTrain, manhack, bank, citySiren, apc, citizen, alarm, siren, klaxon, trainHorn
    case helion, bell, marimba, pulse

    /// In the order of the ζ. A Nuclide has seven of them: the last four wait.
    static let chosen: [RingTone] = [.scanner, .razorTrain, .manhack, .bank, .citySiren, .apc, .citizen, .alarm, .siren, .klaxon, .trainHorn]
    static let own: [RingTone] = [.helion, .bell, .marimba, .pulse]

    /// The file's name in the app: shorter than the half minute the system
    /// lets an alarm sound, and whole times round, so that it loops.
    var file: String { "ring-\(rawValue).caf" }

    /// Those this app was built with.
    static let shipped = Set(allCases.filter { Bundle.main.url(forResource: $0.file, withExtension: nil) != nil })

    /// What the nodes of a ζ ring with, by its place in the Nuclide from 0.
    static func of(group: Int, among shipped: Set<RingTone> = shipped) -> RingTone {
        if chosen.indices.contains(group), shipped.contains(chosen[group]) { return chosen[group] }
        return own[max(group, 0) % own.count]
    }
}

/// One ζ of a Nuclide, as ALARMS lists it with its sound. The core says which
/// Helions are in it.
struct RingGroup: Equatable, Sendable, Identifiable {
    /// Its place in the Nuclide, from 0.
    let id: Int
    /// Its first Helion and its last, `12η` and `22η`.
    let first: String
    let last: String

    var tone: RingTone { RingTone.of(group: id) }

    /// The place of the ζ that runs at `instant`; the first where the
    /// catalogue has none.
    static func of(_ clock: Catalogue, at instant: Instant) -> Int {
        guard let level = Level.nuclide.child, let zeta = try? clock.cycle(level, at: instant) else { return 0 }
        return zeta.local
    }

    /// Those of the Nuclide that runs at `instant`.
    static func all(_ clock: Catalogue, at instant: Instant) -> [RingGroup] {
        guard let nuclide = try? clock.cycle(.nuclide, at: clock.clamped(instant)), let groups = try? clock.children(of: nuclide) else { return [] }
        return groups.compactMap { zeta in
            guard let helions = try? clock.children(of: zeta), let first = helions.first, let last = helions.last,
                  let from = try? clock.date(at: first.start), let to = try? clock.date(at: last.start)
            else { return nil }
            return RingGroup(id: zeta.local, first: from.term(.helion), last: to.term(.helion))
        }
    }
}
