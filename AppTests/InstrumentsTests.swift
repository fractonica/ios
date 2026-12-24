import Combine
import FractonicaEarlier
import Observation
import XCTest
@testable import FractonicaInstruments

/// What the module FractonicaInstruments brings for phones from iOS 15 on, in
/// the place of what newer systems have (docs/design/device-app.md, D3).
@MainActor
final class InstrumentsTests: XCTestCase {
    private final class Model: Telling {
        @Told private(set) var name = "one"
        @Told private(set) var other: Int?
        func call(_ name: String) { self.name = name }
        func set(_ other: Int?) { self.other = other }
    }

    /// The big app's views are drawn by Observation, the small app's by
    /// `ObservableObject`: a change tells both, and once.
    func testAChangeIsToldToBothKindsOfViews() {
        let model = Model(), told = Locked(0), sent = Locked(0)
        let following = model.objectWillChange.sink { sent.withLock { $0 += 1 } }
        defer { following.cancel() }
        func follow() { withObservationTracking { _ = model.name } onChange: { told.withLock { $0 += 1 } } }
        follow()
        model.set(4)
        XCTAssertEqual(told.withLock { $0 }, 0, "what was not read is not followed")
        XCTAssertEqual(sent.withLock { $0 }, 1)
        model.call("one")
        XCTAssertEqual([told.withLock { $0 }, sent.withLock { $0 }], [0, 1], "nothing changed")
        model.call("two")
        XCTAssertEqual([told.withLock { $0 }, sent.withLock { $0 }], [1, 2])
        XCTAssertEqual(model.name, "two")
        follow()
        model.call("three")
        XCTAssertEqual(told.withLock { $0 }, 2)
        model.set(nil)
        XCTAssertNil(model.other)
    }

    func testAPauseLastsAndEndsWithItsTask() async throws {
        let began = Tick.now
        try await Task.pause(seconds: 0.05)
        XCTAssertGreaterThanOrEqual(began.age, 0.05)
        let long = Task { try await Task.pause(seconds: 60) }
        long.cancel()
        let ended = await long.result
        XCTAssertThrowsError(try ended.get())
        XCTAssertLessThan(began.age, 30)
    }

    /// Which edge is down, as an old phone feels it: home button below is upright.
    func testThePhoneFeelsHowItIsHeld() {
        XCTAssertEqual(Hold.felt(x: 0, y: -1, before: .leftDown), .upright)
        XCTAssertEqual(Hold.felt(x: 0.1, y: 0.95, before: .upright), .upsideDown)
        XCTAssertEqual(Hold.felt(x: -1, y: 0, before: .upright), .leftDown)
        XCTAssertEqual(Hold.felt(x: 0.9, y: -0.2, before: .upright), .rightDown)
        for hold in [Hold.upright, .upsideDown, .leftDown, .rightDown] {
            XCTAssertEqual(Hold.felt(x: 0.05, y: 0.1, before: hold), hold, "it lies flat")
            XCTAssertEqual(Hold.felt(x: -0.7, y: -0.7, before: hold), hold, "half-way")
        }
    }
}
