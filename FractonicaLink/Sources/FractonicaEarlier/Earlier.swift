import Foundation
import os

// What iOS 16 brought and iOS 15 lacks, written once for the packages that an old phone runs
// (docs/design/device-app.md, D3). On a newer system each does what the system's own does.

/// A moment of a clock that runs evenly and goes on while the device sleeps: the system's
/// `ContinuousClock`, from iOS 15 on.
public struct Tick: Sendable {
    private let nanoseconds: UInt64

    public static var now: Tick { Tick(nanoseconds: clock_gettime_nsec_np(CLOCK_MONOTONIC_RAW)) }

    /// How long ago it was, in seconds.
    public var age: Double { (Double(Tick.now.nanoseconds) - Double(nanoseconds)) / 1e9 }
}

extension Task where Success == Never, Failure == Never {
    /// Waits, and throws when the task is cancelled: `Task.sleep(for:)`, from iOS 15 on.
    public static func pause(seconds: Double) async throws {
        if #available(iOS 16.0, macOS 13.0, *) {
            try await sleep(for: .seconds(max(0, seconds)))
        } else {
            try await sleep(nanoseconds: UInt64(max(0, seconds) * 1e9))
        }
    }
}

/// A value behind a lock: the system's `OSAllocatedUnfairLock`, from iOS 15 on. What is kept in
/// it is touched inside ``withLock(_:)`` only.
public final class Locked<State>: @unchecked Sendable {
    private var state: State
    private let lock: os_unfair_lock_t

    public init(_ state: State) {
        self.state = state
        lock = .allocate(capacity: 1)
        lock.initialize(to: os_unfair_lock())
    }

    deinit {
        lock.deinitialize(count: 1)
        lock.deallocate()
    }

    @discardableResult
    public func withLock<R>(_ body: (inout State) throws -> R) rethrows -> R {
        os_unfair_lock_lock(lock)
        defer { os_unfair_lock_unlock(lock) }
        return try body(&state)
    }
}
