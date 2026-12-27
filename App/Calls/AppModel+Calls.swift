import CoreGraphics
import Foundation
import FractonicaInstruments
import FractonicaKit
#if os(iOS)
import UIKit
#endif

/// What the calls are given of the app (`CallModel.World`).
extension AppModel {
    func makeCalls(keeps: Bool, ringsItself: Bool) -> CallModel {
        #if os(iOS)
        let ringer = CallRinger()
        #endif
        var hands = CallHands(
            now: { [weak self] in self?.callNow ?? .now },
            write: { [weak self] film, node, progress in
                guard let self else { return nil }
                return await journal.addStory(
                    plain: film.url, start: callMoment(film.start), clock: clock, theme: coverTheme, node: node, name: "reel", keepsPlain: true,
                    progress: progress)
            },
            keepFilm: { [weak self] film in await self?.journal.addFilm(film.url, name: "reel") },
            keepPhotos: { [weak self] photos in await self?.journal.keep(photos) ?? [] },
            drop: { [weak self] in self?.journal.forgetFiles($0) },
            keep: { [weak self] entry in
                guard let self else { return false }
                return await journal.keep(entry, at: callNow, zone: timeZone)
            })
        // In the journal's folder, where it has one.
        let shelf = CallShelf(folder: journal.home?.appendingPathComponent("calls", isDirectory: true))
        hands.shelve = { shelf.put($0) }
        hands.unshelve = { shelf.clear($0) }
        #if os(iOS)
        // A pinned launch never rings.
        if ringsItself {
            hands.ring = { tone in
                if let tone { ringer.ring(tone) } else { ringer.stop() }
            }
        }
        hands.untilActive = {
            while UIApplication.shared.applicationState != .active, !Task.isCancelled { try? await Task.sleep(for: .milliseconds(200)) }
        }
        #endif
        var world = CallModel.World(
            now: { [weak self] in self?.callNow ?? .now },
            zone: { [weak self] in self?.timeZone ?? .current },
            hands: hands,
            makeCameras: { [weak self] in
                #if os(iOS)
                if let self { return PhoneCallCameras(live: live, film: storyFilm, usesDevice: ringsItself, cameras: storyCameras) }
                #endif
                return NoCallCameras()
            },
            isBusy: { [weak self] in self?.live.isFilming == true },
            captured: { [weak self] start in
                // Another device may have taken the call: its entry comes with the hub's.
                try? await Task.sleep(for: .seconds(2))
                await self?.journal.settled(within: 20)
                return await self?.journal.captured(since: start) ?? []
            },
            writesMissed: AppModel.isPhone,
            showJournal: { [weak self] in self?.screen = .journal })
        if ringsItself { world.unwritten = { [clock] in shelf.waiting(clock) } }
        #if os(iOS)
        if ringsItself { world.preview = { ringer.preview($0) } }
        let time = BackgroundTime()
        world.stays = { stays in
            if stays { time.begin() } else { time.end() }
        }
        #endif
        return CallModel(clock: clock, alarms: alarms, log: CallLog(keeps: keeps), ringsItself: ringsItself, world: world)
    }

    /// One of a person's devices writes the missed calls: the phone.
    private static var isPhone: Bool {
        #if os(iOS)
        return UIDevice.current.userInterfaceIdiom == .phone
        #else
        return false
        #endif
    }

    /// The calls' own time: the device's, or, on a launch pinned with
    /// `--call ring`, that of the next node's ring at the launch.
    var callNow: Instant { isTimeFrozen && pinnedCall == nil ? now : callMoment(.now) }

    func callMoment(_ moment: Instant) -> Instant {
        guard let pinnedCall else { return moment }
        return StoryFrame.moment(pinnedCall.rings, after: Double(moment.microseconds - launched.microseconds) / 1_000_000)
    }

    /// Rings the call a launch is pinned to (`--call ring`), once.
    func openPinnedCall() {
        guard let pinnedCall, !hasOpenedPinnedCall else { return }
        hasOpenedPinnedCall = true
        calls.open(pinnedCall, .ringing)
    }
}

/// Where nothing films.
@MainActor
final class NoCallCameras: CallCameras {
    let stage = StoryStage()
    let offers: [StoryCameras] = []
    func start(asks: Bool) async -> CallPicture { .none }
    func turn(to cameras: StoryCameras) {}
    func film(lasts: (@Sendable (Instant) -> Double)?, began: @escaping @Sendable (Instant) -> Void) async -> StoryStage.Film? { nil }
    func stopFilming() {}
    func still(_ side: StorySide) async -> CGImage? { nil }
    func stop() async {}
}
