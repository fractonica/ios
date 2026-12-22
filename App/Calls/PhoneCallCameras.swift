#if os(iOS)
import AVFoundation
import FractonicaKit

/// A call's cameras: the story camera's own (`StoryCamera`, or the movie
/// that stands in for it), taken from the hub while the call lasts.
@MainActor
final class PhoneCallCameras: CallCameras {
    let stage = StoryStage()
    private(set) var offers: [StoryCameras] = []
    private let live: LiveModel
    private let film: URL?
    /// Whether the device's own cameras may run: never on a pinned launch.
    private let usesDevice: Bool
    private var cameras: StoryCameras
    private var camera: StoryCamera?
    private var standIn: StoryStandIn?
    private var runs = false
    private var since = Date.distantPast

    /// Seconds a camera has to find the light, before a photo of a declined call.
    private static let settles = 0.8

    init(live: LiveModel, film: URL?, usesDevice: Bool, cameras: StoryCameras) {
        (self.live, self.film, self.usesDevice, self.cameras) = (live, film, usesDevice, cameras)
    }

    func start(asks: Bool) async -> CallPicture {
        guard !runs else { return .ready }
        guard film != nil || (usesDevice && StoryCamera.exists) else { return .none }
        if film == nil, !asks, !PhoneCamera.wasAsked(.video) || !PhoneCamera.wasAsked(.audio) { return .notAsked }
        await live.take(.story)
        if let film {
            let source = StoryStandIn(stage: stage, movie: film)
            standIn = source
            guard await source.start() else {
                await stop()
                return .none
            }
            offers = StoryCameras.allCases
        } else {
            let source = StoryCamera(stage: stage)
            camera = source
            switch await source.start(cameras) {
            case .ready(let offers): self.offers = offers
            case .refused:
                await stop()
                return .refused
            case .none:
                await stop()
                return .none
            }
        }
        if !offers.contains(cameras) { cameras = offers.first ?? .back }
        stage.turn(to: cameras)
        (runs, since) = (true, .now)
        return .ready
    }

    func turn(to choice: StoryCameras) {
        guard runs, offers.contains(choice) else { return }
        cameras = choice
        if let camera { camera.turn(to: choice) } else { stage.turn(to: choice) }
    }

    func film(
        longest seconds: Double, lasts: @escaping @Sendable (Instant) -> Double, began: @escaping @Sendable (Instant) -> Void
    ) async -> StoryStage.Film? {
        await stage.film(longest: seconds, lasts: lasts, began: began)
    }

    func stopFilming() { stage.stop() }

    func still(_ side: StorySide) async -> CGImage? {
        guard runs else { return nil }
        // Where one camera runs at a time the other is turned to.
        let wanted: StoryCameras = side == .front ? .front : .back
        if !offers.contains(.both), cameras != wanted {
            guard offers.contains(wanted) else { return nil }
            stage.forget()
            turn(to: wanted)
            since = .now
        }
        let early = PhoneCallCameras.settles - Date.now.timeIntervalSince(since)
        if early > 0 { try? await Task.sleep(for: .seconds(early)) }
        for _ in 0 ..< 30 {
            if let still = await stage.still(side) { return still }
            try? await Task.sleep(for: .milliseconds(100))
        }
        return nil
    }

    func stop() async {
        runs = false
        await camera?.stop()
        await standIn?.stop()
        (camera, standIn) = (nil, nil)
        live.giveBack(.story)
    }
}
#endif
