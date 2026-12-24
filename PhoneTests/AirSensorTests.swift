import CoreMotion
import XCTest
@testable import FractonicaInstruments
@testable import FractonicaNode

/// The barometer answers on a queue of its own. A simulator has none, so one is
/// played here, called through the system's own Objective-C type: the way the
/// app ended on a phone at the first value, a second after the switch went on.
@MainActor
final class AirSensorTests: XCTestCase {
    /// What the system gives, with values of ours.
    private final class Air: CMAltitudeData, @unchecked Sendable {
        override var pressure: NSNumber { 101.325 }
        override var relativeAltitude: NSNumber { 2 }
        override var timestamp: TimeInterval { ProcessInfo.processInfo.systemUptime }
    }

    private final class Barometer: CMAltimeter {
        private let told: XCTestExpectation
        init(_ told: XCTestExpectation) { self.told = told }

        override func startRelativeAltitudeUpdates(to queue: OperationQueue, withHandler handler: @escaping CMAltitudeHandler) {
            let told = told
            nonisolated(unsafe) let handler = handler
            queue.addOperation {
                XCTAssertFalse(Thread.isMainThread)
                handler(Air(), nil)
                handler(nil, nil)
                told.fulfill()
            }
        }

        override func stopRelativeAltitudeUpdates() {}
    }

    func testItMeasuresOnAQueueOfItsOwn() async {
        let told = expectation(description: "a value was taken")
        let air = AirSensor(feed: LiveFeed(feed: NodeFeed(), table: .phone)) { Barometer(told) }
        air.measure(true)
        await fulfillment(of: [told], timeout: 5)
        air.measure(false)
    }

    func testItAsksOnAQueueOfItsOwn() async {
        let told = expectation(description: "a value was taken")
        let air = AirSensor(feed: LiveFeed(feed: NodeFeed(), table: .phone)) { Barometer(told) }
        // Nobody answers the system's question here.
        let asked = Task { await air.ask() }
        await fulfillment(of: [told], timeout: 5)
        asked.cancel()
        _ = await asked.value
    }
}
