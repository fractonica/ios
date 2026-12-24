import Foundation
import os
import FractonicaClient

/// The sound that has come and is not played yet. Playing begins when a
/// little of it is there, so that a block that comes late is not heard as a
/// hole; when too much piles up, what is played jumps to now, so that one
/// hears what happens and not what happened.
final class SoundReserve: Sendable {
    /// How much there is before it plays, and the most it may fall behind, in
    /// seconds. Proposed numbers, to be set by ear (watch-w1, D10).
    static let lead = 0.3, most = 1.5

    private struct State {
        var samples: [Float] = []
        /// How many of them were played.
        var played = 0
        var rate = 0
        var isFilling = true

        var count: Int { samples.count - played }
    }

    private let state = OSAllocatedUnfairLock(initialState: State())

    /// The rate of the sound that comes; 0 before any did.
    var rate: Int { state.withLock { $0.rate } }
    /// How much waits, in seconds.
    var seconds: Double { state.withLock { $0.rate > 0 ? Double($0.count) / Double($0.rate) : 0 } }

    func put(_ sound: SoundBlock) {
        let new = sound.samples.map { Float($0) / 32_768 }
        state.withLock { state in
            if state.rate != sound.rate { state = State(rate: sound.rate) }
            state.samples.removeFirst(state.played)
            state.played = 0
            state.samples.append(contentsOf: new)
            if Double(state.count) > SoundReserve.most * Double(state.rate) {
                state.played = state.samples.count - Int(SoundReserve.lead * Double(state.rate))
            }
        }
    }

    /// Fills `room` with what comes next, and with silence where nothing is
    /// there. Called by the system's sound thread: it takes no memory.
    func take(into room: UnsafeMutableBufferPointer<Float>) {
        state.withLockUnchecked { state in
            if state.isFilling, state.count >= Int(SoundReserve.lead * Double(state.rate)), state.count > 0 { state.isFilling = false }
            let count = state.isFilling ? 0 : min(room.count, state.count)
            for index in 0 ..< count { room[index] = state.samples[state.played + index] }
            for index in count ..< room.count { room[index] = 0 }
            state.played += count
            // It ran dry: a little has to be there again before it goes on.
            if count < room.count { state.isFilling = true }
        }
    }

    func empty() { state.withLock { $0 = State(rate: $0.rate) } }
}

/// How loud it was, over the last while: one level for every 40 ms.
final class SoundTrace: Sendable {
    /// Seconds a level stands for.
    static let step = 0.04
    /// The quietest that is drawn, in decibels under the loudest there is.
    static let floor = 72.0

    private struct State {
        var levels: [Float?] = []
        /// The next sample's number, as the stream counts them.
        var next: UInt32?
        /// The sum of squares of a level that is not whole yet, and of how many samples.
        var sum = 0.0
        var count = 0
    }

    private let state = OSAllocatedUnfairLock(initialState: State())
    private let length: Int

    /// - Parameter seconds: how far back it reaches.
    init(seconds: Double) { length = max(1, Int((seconds / SoundTrace.step).rounded())) }

    /// How many levels a full trace has.
    var most: Int { length }
    /// Each 0 (silent) to 1, the newest last; `nil` where nothing was heard.
    var levels: [Float?] { state.withLock { $0.levels } }

    func put(_ sound: SoundBlock) {
        let step = max(1, Int(SoundTrace.step * Double(sound.rate)))
        state.withLock { state in
            // What was lost on the way is a gap of its own length.
            let lost = state.next.map { Int(Int32(bitPattern: sound.first &- $0)) } ?? 0
            if lost > step {
                state.levels.append(contentsOf: Array(repeating: nil, count: min(lost / step, length)))
                (state.sum, state.count) = (0, 0)
            }
            state.next = sound.first &+ UInt32(truncatingIfNeeded: sound.samples.count)
            for sample in sound.samples {
                let value = Double(sample) / 32_768
                state.sum += value * value
                state.count += 1
                guard state.count >= step else { continue }
                state.levels.append(SoundTrace.level(of: state.sum / Double(state.count)))
                (state.sum, state.count) = (0, 0)
            }
            if state.levels.count > length { state.levels.removeFirst(state.levels.count - length) }
        }
    }

    /// Another stream begins: a mark's width of nothing before it.
    func `break`() {
        state.withLock { state in
            if !state.levels.isEmpty, state.levels.last! != nil { state.levels.append(contentsOf: Array(repeating: nil, count: 6)) }
            (state.next, state.sum, state.count) = (nil, 0, 0)
        }
    }

    /// Where the mean square of a sound stands between the floor and the loudest.
    static func level(of power: Double) -> Float {
        guard power > 0 else { return 0 }
        return Float(min(max(1 + 10 * log10(power) / floor, 0), 1))
    }
}
