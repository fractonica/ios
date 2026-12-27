import Foundation
import Observation

/// What the screen saver shows, one after another (docs/design/standby.md, S1).
enum SaverVariant: String, CaseIterable, Sendable {
    /// The Helion's instrument with the Earth in it.
    case ring
    /// The Helion's name and the reading, large.
    case reading
    /// The mirrored Earth, the name between its two discs.
    case earths
    /// The Nuclide's flower with its stops.
    case flower
    /// The Earth's path through the Moon's frame.
    case sky
    /// The Octant's four glyphs.
    case glyphs
}

/// One showing: what, and where on the display.
struct SaverShowing: Equatable, Sendable {
    let variant: SaverVariant
    /// Where it stands in the room the display leaves it: −1 at the left or
    /// the top, 1 at the right or the bottom.
    let x: Double, y: Double
    /// How large it is, of the largest that fits.
    let scale: Double

    /// The places, one after another. There are seven and the variants are
    /// six, so that a variant comes to each of them in its turn: no pixel is
    /// lit all the time (S3). Nothing is drawn at random: a picture can be
    /// made again.
    static let places: [(x: Double, y: Double, scale: Double)] = [
        (0, -0.5, 0.94), (0.7, 0.4, 0.8), (-0.8, -0.9, 0.86), (0.3, 0.9, 0.9), (-0.5, 0.2, 0.78), (0.9, -0.2, 0.84), (-0.2, 0.7, 0.88),
    ]

    /// The showing numbered `index`, from 0 on, without end.
    static func at(_ index: Int) -> SaverShowing {
        let all = SaverVariant.allCases, place = places[index % places.count]
        return SaverShowing(variant: all[index % all.count], x: place.x, y: place.y, scale: place.scale)
    }
}

/// The screen saver as a clock: faces that fade in and out, one after
/// another, each at another place, against burning in. It is started by
/// hand, or in standby by itself when nobody has touched the display for a
/// while; any touch or key ends it.
@MainActor
@Observable
final class SaverModel {
    private(set) var isUp = false
    /// The one variant shown (`--saver`); `nil`: all of them, in their turn.
    let only: SaverVariant?
    /// It was up from the launch on (`--saver`).
    let isPinned: Bool
    /// Whether it may come by itself now: nothing is filmed, written or played.
    @ObservationIgnored var mayStart: @MainActor () -> Bool = { true }
    /// The time it comes back after, in seconds.
    @ObservationIgnored private let idle: Double
    @ObservationIgnored private var touched = ContinuousClock.now
    @ObservationIgnored private var waiting: Task<Void, Never>?

    /// How many Flavons each variant stands, its fades among them.
    static let showsFlavons = 2
    /// With standby on it comes back after this many Flavons without a touch.
    static let idleFlavons = 3
    /// How long a fade takes, in seconds.
    static let fade = 3.0

    init(idle: Double, isUp: Bool = false, only: SaverVariant? = nil) {
        (self.idle, self.isUp, isPinned, self.only) = (idle, isUp, isUp, only)
    }

    /// The showing numbered `index`, from 0 on.
    func showing(_ index: Int) -> SaverShowing {
        only.map { SaverShowing(variant: $0, x: 0, y: 0, scale: 0.94) } ?? .at(index)
    }

    func start() {
        guard !isUp else { return }
        isUp = true
    }

    func end() {
        touch()
        guard isUp else { return }
        isUp = false
    }

    /// The display was touched, or a key pressed.
    func touch() { touched = .now }

    /// Whether it comes back by itself.
    func comesBack(_ does: Bool) {
        waiting?.cancel()
        waiting = nil
        guard does else { return }
        touch()
        waiting = Task { [weak self] in
            while !Task.isCancelled {
                guard let pause = self?.look() else { return }
                try? await Task.sleep(for: .seconds(pause), tolerance: .milliseconds(200))
            }
        }
    }

    /// Starts when it is time to; answers in how many seconds to look again.
    private func look() -> Double {
        let left = idle - (ContinuousClock.now - touched) / .seconds(1)
        guard left <= 0 else { return left }
        // What is filmed or written is no touch: the wait begins anew after it.
        if mayStart() { start() } else { touch() }
        return idle
    }
}
