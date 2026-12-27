import AVFoundation
import XCTest
@testable import FractonicaInstruments
import FractonicaKit
@testable import Fractonica

/// Standby and the screen saver (docs/design/standby.md), with made-up
/// cameras and a clock the test sets: nothing clicks, nothing is filmed.
@MainActor
final class StandbyTests: XCTestCase {
    private let clock = Catalogue.saros141
    private let a = Instant(unixSeconds: 1_791_460_800)!
    private let utc = TimeZone(identifier: "UTC")!
    private let noQuiet = QuietHours(isOn: false)

    private func moved(_ instant: Instant, _ seconds: Double) -> Instant { StoryFrame.moment(instant, after: seconds) }

    private func shots(_ count: Int, _ events: Set<NodeKind> = Set(NodeKind.allCases)) -> [StandbyShot] {
        var shots: [StandbyShot] = [], at = a
        while shots.count < count, let shot = StandbyShots.next(clock, after: at, events: events, quiet: noQuiet, zone: utc) {
            shots.append(shot)
            at = shot.node.instant
        }
        return shots
    }

    // MARK: Which, and when

    func testTheFourPointsOfAHelionComeInTurnWithTheFilmAboutThem() throws {
        let many = shots(9)
        XCTAssertEqual(many.map(\.node.kind), [.start, .peak, .node, .valley, .start, .peak, .node, .valley, .start])
        for shot in many {
            let points = try clock.points(.helion, index: shot.node.helion)
            let own: [NodeKind: Instant?] = [.start: points.start, .peak: points.peak, .node: points.node, .valley: points.valley]
            XCTAssertEqual(own[shot.node.kind]!, shot.node.instant, shot.node.id)
            // The event stands in the film's middle, and the countdown is as long as either half.
            XCTAssertEqual(try clock.span(from: shot.films, to: shot.node.instant).text(), "1λ")
            XCTAssertEqual(try clock.span(from: shot.node.instant, to: shot.ends).text(), "1λ")
            XCTAssertEqual(try clock.span(from: shot.counts, to: shot.films).text(), "1λ")
        }
        XCTAssertEqual(shots(4, [.valley]).map(\.node.kind), Array(repeating: .valley, count: 4))
        XCTAssertNil(StandbyShots.next(clock, after: a, events: [], quiet: noQuiet, zone: utc))
        // One that was filmed or let pass is not begun again; the quiet hours hold here too.
        XCTAssertEqual(StandbyShots.next(clock, after: a, events: Set(NodeKind.allCases), quiet: noQuiet, zone: utc, done: many[0].node.id), many[1])
        let quiet = QuietHours(isOn: true, from: 0, to: 23)
        for shot in [StandbyShots.next(clock, after: a, events: [.start], quiet: quiet, zone: utc)].compactMap({ $0 }) {
            XCTAssertFalse(quiet.holds(shot.node.rings, zone: utc))
        }
        XCTAssertEqual(NodeKind.allCases.map(\.way), ["Ascent", "Peak", "Descent", "Valley"])
    }

    func testTheCountdownRunsFromSixtyFiveBlinksToOne() throws {
        for shot in shots(4) {
            let ticks = StandbyShots.ticks(clock, of: shot)
            XCTAssertEqual(ticks.count, 65)
            XCTAssertEqual(ticks.first, shot.counts)
            for (index, tick) in ticks.enumerated() {
                XCTAssertEqual(StandbyShots.blinks(clock, to: shot.films, from: moved(tick, 0.15)), 65 - index, "\(shot.node.id) \(index)")
            }
            XCTAssertEqual(StandbyShots.blinks(clock, to: shot.films, from: shot.films), 0)
        }
    }

    func testTheClicksStandWhereTheBlinksBeginAndAreSoft() throws {
        let shot = shots(1)[0], file = ClickTrack.file(clock, of: shot)
        XCTAssertEqual(String(decoding: file.prefix(4), as: UTF8.self), "RIFF")
        let samples = file.dropFirst(44).withUnsafeBytes { Array($0.bindMemory(to: Int16.self)) }
        let lasts = ClickTrack.seconds(from: shot.counts, to: shot.films)
        XCTAssertEqual(Double(samples.count) / ClickTrack.rate, lasts, accuracy: 0.001)
        XCTAssertLessThanOrEqual(samples.map { abs(Int($0)) }.max()!, Int(ClickTrack.level * 32_767) + 1)
        var from = 0, clicks = 0
        for tick in StandbyShots.ticks(clock, of: shot) {
            let first = Int((ClickTrack.seconds(from: shot.counts, to: tick) * ClickTrack.rate).rounded())
            // Silent up to the click, and then it sounds.
            let gone = min(from + ClickTrack.click.count, first)
            if from > 0 { XCTAssertTrue(samples[gone ..< first].allSatisfy { $0 == 0 }) }
            XCTAssertGreaterThan(samples[first ..< min(first + 100, samples.count)].map { abs(Int($0)) }.max()!, 1_000)
            (from, clicks) = (first, clicks + 1)
        }
        XCTAssertEqual(clicks, 65)
        // Nothing sounds as the film begins.
        XCTAssertTrue(samples.suffix(200).allSatisfy { $0 == 0 })
    }

    func testWhatIsSetIsReadBackAndUnknownEventsAreLeftOut() throws {
        XCTAssertEqual(StandbySettings(), StandbySettings(isOn: false, events: [.start, .node]))
        let set = StandbySettings(isOn: true, events: [.peak, .valley])
        XCTAssertEqual(try JSONDecoder().decode(StandbySettings.self, from: JSONEncoder().encode(set)), set)
        let older = Data(#"{"isOn":true,"events":["peak","eclipse"]}"#.utf8)
        XCTAssertEqual(try JSONDecoder().decode(StandbySettings.self, from: older), StandbySettings(isOn: true, events: [.peak]))
        XCTAssertEqual(try JSONDecoder().decode(StandbySettings.self, from: Data("{}".utf8)), StandbySettings())
        // Without a camera it cannot stand switched on.
        let none = StandbyModel(clock: clock, isOffered: false, keeps: false)
        none.setOn(true)
        XCTAssertFalse(none.isOn)
    }

    // MARK: One capture

    func testItCountsThenFilmsByItselfRoundTheEvent() async throws {
        let shot = shots(2)[1], world = MadeWorld(now: moved(shot.films, -0.2))
        let call = world.session(shot.node)
        call.open(.standby(shot))
        XCTAssertEqual(call.phase, .counting)
        XCTAssertFalse(world.isRinging)
        try await eventually { call.isPictureKnown }
        XCTAssertEqual(world.cameras.asked, [false], "nobody is there to be asked")
        XCTAssertFalse(world.cameras.hasFilmed)
        world.now = shot.films
        try await eventually { call.isFilming }
        XCTAssertEqual(world.taken, [.standby])
        XCTAssertEqual(world.counted.last!, nil, "no click is in the film")
        XCTAssertEqual(world.counted.first!, shot)
        let lasts = try XCTUnwrap(world.cameras.lasts)
        XCTAssertEqual(lasts(.now), ClickTrack.seconds(from: shot.films, to: shot.ends), accuracy: 0.5)
        world.cameras.stopFilming()
        try await eventually { world.over == [.standby] }
        XCTAssertEqual(world.entries.map(\.node), [shot.node])
        XCTAssertEqual(world.entries.map(\.outcome), [.standby])
        XCTAssertEqual(world.entries[0].blobs.map(\.name), ["reel", nil])
        XCTAssertEqual(world.cameras.stops, 1)
    }

    func testComeLateItFilmsToTheSameEndOrLetsItPass() async throws {
        let shot = shots(1)[0], world = MadeWorld(now: moved(shot.node.instant, -5))
        let call = world.session(shot.node)
        call.open(.standby(shot))
        try await eventually { call.isFilming }
        let half = ClickTrack.seconds(from: shot.node.instant, to: shot.ends)
        XCTAssertEqual(try XCTUnwrap(world.cameras.lasts)(.now), half + 5, accuracy: 0.5)
        call.hangUp()
        try await eventually { world.over == [.standby] }
        // Hardly anything of it is left: it passes.
        world.now = moved(shot.ends, -0.5)
        world.session(shot.node).open(.standby(shot))
        try await eventually { world.over == [.standby, nil] }
        XCTAssertFalse(world.cameras.hasFilmed)
    }

    func testOneIsLetPassAndNothingIsWritten() async throws {
        let shot = shots(1)[0], world = MadeWorld(now: moved(shot.films, -10))
        let call = world.session(shot.node)
        call.open(.standby(shot))
        try await eventually { call.picture == .ready }
        call.letPass()
        try await eventually { world.over == [nil] }
        XCTAssertNil(call.trouble)
        XCTAssertTrue(world.entries.isEmpty)
        XCTAssertFalse(world.cameras.hasFilmed)
        XCTAssertEqual(world.cameras.stops, 1)
        XCTAssertEqual(world.counted.last!, nil)
    }

    func testNothingWaitsForAPressWhereNobodyIs() async throws {
        let shot = shots(1)[0], world = MadeWorld(now: moved(shot.films, -10))
        for (picture, trouble) in [(CallPicture.refused, StandbyTrouble.refused), (.none, .noCamera)] {
            world.cameras.picture = picture
            let call = world.session(shot.node)
            call.open(.standby(shot))
            try await eventually { world.over.count == (trouble == .refused ? 1 : 2) }
            XCTAssertEqual(call.trouble, trouble)
        }
        XCTAssertTrue(world.entries.isEmpty)
        // Not kept: it stays on the shelf for the next launch, and no page waits.
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("fx-shelf-\(UUID().uuidString)")
        defer { try? FileManager.default.removeItem(at: folder) }
        world.shelf = CallShelf(folder: folder)
        world.cameras.picture = .ready
        (world.keeps, world.now) = (false, shot.films)
        let call = world.session(shot.node)
        call.open(.standby(shot))
        try await eventually { call.isFilming }
        call.hangUp()
        try await eventually { world.over.count == 3 }
        XCTAssertEqual(call.trouble, .notKept)
        let waiting = world.shelf.waiting(clock)
        XCTAssertEqual(waiting.map(\.entry.outcome), [.standby])
        XCTAssertEqual(waiting.map(\.entry.node), [shot.node])
    }

    // MARK: All of them

    func testInStandbyNothingRingsAndTheChosenEventIsCaptured() async throws {
        let four = shots(4), world = MadeWorld(now: a)
        world.standby.setOn(true)
        world.standby.set(.start, false)
        XCTAssertEqual(world.standby.settings.events, [.node])
        let calls = await world.model(clock, zone: utc)
        calls.activate()
        try await eventually { calls.log.since == a && world.standby.next == four[2] }
        // The Helion's beginning would ring: it passes in silence, and is not missed.
        world.now = four[0].node.rings
        calls.look()
        XCTAssertNil(calls.session)
        world.now = moved(four[0].node.ends, 1)
        calls.look()
        // Nothing yet at the Peak, which was not chosen.
        world.now = four[1].films
        calls.look()
        XCTAssertNil(calls.session)
        // The Descent, from its countdown on.
        world.now = four[2].counts
        calls.look()
        let call = try XCTUnwrap(calls.session)
        XCTAssertEqual([call.phase], [.counting])
        XCTAssertEqual(world.wanted, [.front])
        try await eventually { call.picture == .ready }
        world.now = four[2].films
        try await eventually(30) { call.isFilming }
        XCTAssertEqual(calls.log[four[2].node]?.outcome, .standby)
        call.hangUp()
        try await eventually { calls.session == nil }
        XCTAssertEqual([world.savers, world.shown], [1, 0], "the screen saver, and not the journal")
        XCTAssertEqual(world.standby.next?.node.kind, .node)
        XCTAssertGreaterThan(try XCTUnwrap(world.standby.next).node.instant, four[2].node.instant)
        world.now = moved(four[3].node.instant, 1)
        calls.sweepMissed()
        try await Task.sleep(for: .milliseconds(80))
        XCTAssertEqual(world.entries.map(\.outcome), [.standby])
        XCTAssertFalse(world.isRinging)
        calls.rest()
    }

    func testLeftInTheCountdownItIsNotDoneWith() async throws {
        let shot = shots(1)[0], world = MadeWorld(now: a)
        world.standby.setOn(true)
        let calls = await world.model(clock, zone: utc)
        calls.activate()
        try await eventually { world.standby.next == shot }
        world.now = moved(shot.counts, 2)
        calls.look()
        XCTAssertEqual(calls.session?.phase, .counting)
        // The app leaves the front: the system rings that node, as without standby.
        calls.rest()
        try await eventually { calls.session == nil }
        XCTAssertNil(calls.log[shot.node])
        XCTAssertEqual(world.savers, 0)
        // Back in time, it counts on; pressed away, it is over.
        calls.activate()
        try await eventually { calls.session?.phase == .counting }
        calls.session?.letPass()
        try await eventually { calls.session == nil }
        calls.look()
        XCTAssertNil(calls.session)
        XCTAssertNotEqual(world.standby.next, shot)
        // Switched off, what is still to ring rings again.
        world.standby.setOn(false)
        world.now = shot.node.rings
        calls.standbyChanged()
        XCTAssertEqual(calls.session?.phase, .ringing)
        calls.session?.decline()
        try await eventually { calls.session == nil }
        calls.rest()
    }

    func testANodeTheSystemRangBeforeRingsOnAndCanBeAnswered() async throws {
        let shot = shots(1)[0], world = MadeWorld(now: a)
        world.standby.setOn(true)
        let calls = await world.model(clock, zone: utc)
        world.now = moved(shot.node.instant, 1)
        calls.open(shot.node, .ringing)
        calls.activate()
        try await Task.sleep(for: .milliseconds(80))
        XCTAssertEqual(calls.session?.phase, .ringing)
        XCTAssertNil(calls.log[shot.node], "not marked as passed")
        calls.session?.decline()
        try await eventually { calls.session == nil }
        calls.rest()
    }

    func testItsEntryBearsTheDevicesName() async throws {
        let shot = shots(2)[1], journal = JournalModel(source: .empty, now: a)
        let kept = await journal.keep(CallEntry(node: shot.node, outcome: .standby, emoji: "🦑"), title: "pocket", at: shot.ends, zone: utc)
        XCTAssertTrue(kept)
        journal.activate()
        try await eventually { journal.entries.count == 1 }
        let data = journal.entries[0].record.data
        XCTAssertEqual(data["title"]?.string, "pocket")
        XCTAssertEqual(data["capture"]?.object?["boundary"]?.string, "peak")
        XCTAssertEqual(data["capture"]?.object?["outcome"]?.string, "standby")
        journal.rest()
        XCTAssertEqual(AppModel(arguments: LaunchArguments(["--t", "1791460800"])).deviceName, FleetDemo.thisDevice)
    }

    func testAPinnedLaunchCountsDownToItsCapture() throws {
        let model = AppModel(arguments: LaunchArguments(["--t", "1791460800", "--zone", "UTC", "--call", "count", "--journal", "empty"]))
        let shot = try XCTUnwrap(model.pinnedShot)
        XCTAssertEqual(shot, shots(1, [.start, .node])[0])
        XCTAssertGreaterThanOrEqual(model.callNow, shot.counts)
        XCTAssertLessThan(model.callNow, shot.films)
        XCTAssertFalse(model.saver.isUp)
        XCTAssertNil(AppModel(arguments: LaunchArguments(["--t", "1791460800", "--call", "ring"])).pinnedShot)
        let shown = AppModel(arguments: LaunchArguments(["--t", "1791460800", "--zone", "UTC", "--standby", "on", "--saver", "flower"]))
        XCTAssertTrue(shown.standby.isOn && shown.saver.isUp)
        XCTAssertEqual(shown.saver.showing(3).variant, .flower)
        let reading = StandbyReading.read(shown.standby, name: "pocket", clock: clock, now: a)
        XCTAssertEqual([reading.state, reading.next, reading.name], ["ON", "35η David, Ascent", "pocket"])
        XCTAssertEqual(reading.filmsIn, try clock.span(from: a, to: shot.films).text(maxParts: 2))
        XCTAssertTrue(reading.what.contains("65ν"))
        XCTAssertNil(LaunchArguments(["--saver", "clock"]).saver)
    }

    // MARK: A Mac

    private let own = LiveCamera(id: "own", name: "Built-in"), desk = LiveCamera(id: "desk", name: "Desk camera")

    func testAMacFilmsWithTheCameraItWasGivenAndNoOther() throws {
        XCTAssertTrue(StoryFilming.standsBy(film: nil), "a camera may be connected at any moment")
        let mac = StandbyModel(clock: clock, isOffered: true, keeps: false)
        XCTAssertFalse(mac.isCameraGone, "nobody has looked yet")
        mac.found([own, desk])
        XCTAssertEqual(mac.camera, own)
        XCTAssertNil(mac.settings.camera, "it is given to one as it is switched on")
        mac.setOn(true)
        XCTAssertEqual(mac.settings.camera, own)
        // The lid is closed, and the other one still sees.
        var shut = own
        shut.isShut = true
        mac.found([desk, shut])
        XCTAssertEqual(mac.camera?.id, own.id)
        XCTAssertTrue(mac.isCameraGone)
        mac.found([desk])
        XCTAssertEqual([mac.camera], [own])
        XCTAssertTrue(mac.isCameraGone)
        let reading = StandbyReading.read(mac, name: "desk", clock: clock, now: a, isMac: true)
        XCTAssertEqual([reading.camera, reading.others.map(\.name).joined()], ["Built-in", "Desk camera"])
        XCTAssertTrue(try XCTUnwrap(reading.trouble).hasPrefix("Built-in is not connected"))
        XCTAssertTrue(reading.what.contains("window") && !reading.what.contains("front camera"))
        mac.use(desk)
        XCTAssertFalse(mac.isCameraGone)
        XCTAssertNil(StandbyReading.read(mac, name: "desk", clock: clock, now: a, isMac: true).trouble)
        XCTAssertEqual(try JSONDecoder().decode(StandbySettings.self, from: JSONEncoder().encode(mac.settings)).camera, desk)
        // Switched on without any, it takes the first that comes.
        let bare = StandbyModel(clock: clock, isOffered: true, keeps: false)
        bare.found([])
        bare.setOn(true)
        XCTAssertTrue(bare.isCameraGone)
        XCTAssertTrue(try XCTUnwrap(StandbyReading.read(bare, name: "", clock: clock, now: a, isMac: true).trouble).hasPrefix("No camera"))
        bare.found([desk])
        XCTAssertEqual(bare.settings.camera, desk)
        // A phone has nothing to say of cameras.
        let phone = StandbyReading.read(mac, name: "pocket", clock: clock, now: a, isMac: false)
        XCTAssertNil(phone.camera)
        XCTAssertTrue(phone.others.isEmpty && phone.what.contains("The front camera films"))
    }

    /// Nodes are notifications there, which sound behind another app too: in
    /// standby they are taken back in time, and given back when it is left.
    func testOnAMacNothingSoundsIntoTheFilmAndLeftItRingsAgain() async throws {
        let four = shots(4), centre = MemoryAlarmCentre(), world = MadeWorld(now: a)
        world.writesMissed = false
        let calls = await world.model(clock, zone: utc, asCalls: false, centre: centre)
        let alarms = try XCTUnwrap(world.alarms)
        calls.activate()
        try await eventually { alarms.isInFront }
        // Switched off, it is the system that rings, and nothing opens.
        world.now = four[0].node.rings
        calls.look()
        XCTAssertNil(calls.session)
        XCTAssertFalse(calls.hushes(four[0].node.id))
        world.now = moved(four[0].counts, -30)
        await alarms.refill(now: world.now, zone: utc)
        var queue = await centre.queue
        XCTAssertNotNil(queue[four[0].node.id])
        // Switched on, those that would ring soon are gone.
        world.standby.setOn(true)
        world.now = four[0].counts
        calls.standbyChanged()
        XCTAssertEqual(calls.session?.phase, .counting)
        XCTAssertEqual(world.wanted, [.front])
        await alarms.refill(now: world.now, zone: utc)
        queue = await centre.queue
        XCTAssertNil(queue[four[0].node.id])
        XCTAssertNotNil(queue[four[2].node.id], "a later one waits")
        XCTAssertTrue(calls.hushes(four[0].node.id))
        XCTAssertFalse(calls.hushes(NodeAlarms.testID), "it was asked for by hand")
        // The window is closed in the countdown: the system rings it after all.
        calls.rest()
        await alarms.refill(now: world.now, zone: utc)
        queue = await centre.queue
        XCTAssertNotNil(queue[four[0].node.id])
        try await eventually { calls.session == nil }
        // Open again in time, the event is captured.
        world.now = moved(four[0].films, -1)
        calls.activate()
        try await eventually { calls.session?.picture == .ready }
        world.now = four[0].films
        try await eventually { calls.session?.isFilming == true }
        calls.session?.hangUp()
        try await eventually { calls.session == nil }
        XCTAssertEqual(world.entries.map(\.outcome), [.standby])
        XCTAssertEqual([world.savers, world.shown], [1, 0])
        XCTAssertFalse(world.isRinging)
        calls.rest()
    }

    /// A Peak does not ring, it is told of: in standby without a sound, chosen
    /// or not, which is seen to before it comes.
    func testWhatIsOnlyToldOfLosesItsSoundInTime() async throws {
        let peak = try XCTUnwrap(shots(4).first { $0.node.kind == .peak }), centre = MemoryAlarmCentre()
        let world = MadeWorld(now: moved(peak.node.instant, -70))
        let calls = await world.model(clock, zone: utc, asCalls: false, centre: centre)
        let alarms = try XCTUnwrap(world.alarms)
        world.standby.set(.node, false)
        calls.activate()
        try await eventually { alarms.nextEvent?.instant == peak.node.instant }
        XCTAssertGreaterThan(calls.untilNext(), 71, "switched off, it comes with its sound")
        world.standby.setOn(true)
        calls.standbyChanged()
        XCTAssertEqual(calls.untilNext(), 70 - AlarmModel.handover, accuracy: 0.1)
        func quiet(_ before: Double) async -> [Bool] {
            world.now = moved(peak.node.instant, -before)
            await alarms.refill(now: world.now, zone: utc)
            return await centre.queue.values.filter(\.isEvent).sorted { $0.delay < $1.delay }.prefix(2).map(\.isQuiet)
        }
        let early = await quiet(65), late = await quiet(AlarmModel.handover)
        XCTAssertEqual(early, [false, false])
        XCTAssertEqual(late, [true, false], "that one alone")
        XCTAssertNil(calls.session, "it was not chosen")
        calls.rest()
        let left = await quiet(AlarmModel.handover)
        XCTAssertEqual(left, [false, false])
    }

    func testAnEventToldOfInAFilmHasNoSound() {
        let event = QueuedAlarm(id: "event.1", title: "", subtitle: "", body: "", delay: 1, node: 0, kind: "")
        var quiet = event
        quiet.isQuiet = true
        XCTAssertNotEqual(event.mark, quiet.mark, "the one that waits is replaced")
    }

    /// The Mac's own way from the camera to the plain film, with a movie in
    /// the camera's place: the hub gives the camera and the microphone up for it.
    func testAMacsFilmIsAStoryInItsOwnSize() async throws {
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("fx-mac-\(UUID().uuidString)")
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: folder) }
        let movie = folder.appendingPathComponent("room.mov")
        try await Movie.make(at: movie, width: 640, height: 360, frames: 30, sound: false)
        let live = LiveModel(source: .demo, folder: nil, table: .mac)
        await live.setSwitch(true, of: .cam)
        await live.setSwitch(true, of: .mic)
        let cameras = DeviceCallCameras(live: live, film: movie, usesDevice: false, cameras: .front, chosen: "own")
        let picture = await cameras.start(asks: false)
        XCTAssertEqual(picture, .ready)
        XCTAssertTrue(live.isFilming)
        XCTAssertEqual([live.access(of: .cam), live.access(of: .mic)], [.taken, .taken])
        // As after a countdown, the pictures run when the film begins.
        var seen: CGImage?
        for _ in 0 ..< 10 where seen == nil { seen = await cameras.still(.front) }
        XCTAssertNotNil(seen)
        let made = await cameras.film(lasts: { _ in 2 }, began: { _ in })
        await cameras.stop()
        XCTAssertEqual([live.access(of: .cam), live.access(of: .mic)], [.open, .open])
        let film = try XCTUnwrap(made)
        defer { try? FileManager.default.removeItem(at: film.url) }
        let asset = AVURLAsset(url: film.url), tracks = try await asset.loadTracks(withMediaType: .video)
        let size = try await XCTUnwrap(tracks.first).load(.naturalSize), length = try await asset.load(.duration).seconds
        XCTAssertEqual(size, CGSize(width: StoryFrame.filmed.width, height: StoryFrame.filmed.height))
        XCTAssertEqual(size.height / size.width, StoryFrame.size.height / StoryFrame.size.width, accuracy: 0.0001)
        XCTAssertEqual(StoryFrame.strip(of: size.height), 168)
        XCTAssertEqual(length, 2, accuracy: 0.1)
        // Without a movie, a launch that may not open the camera has none.
        let none = await DeviceCallCameras(live: live, film: nil, usesDevice: false, cameras: .front).start(asks: false)
        XCTAssertEqual(none, .none)
        XCTAssertFalse(live.isFilming)
    }

    func testOnAMacKeysAndClicksGoToTheCountdownAndEndTheSaver() async throws {
        let model = AppModel(arguments: LaunchArguments(["--t", "1791460800", "--zone", "UTC", "--call", "count", "--saver", "ring", "--journal", "empty"]))
        func takes(_ isPress: Bool, key: Bool = false, command: Bool = false, escape: Bool = false) -> Bool {
            SaverWindow.takes(model, isPress: isPress, isKey: key, isCommand: command, isEscape: escape)
        }
        model.openPinnedCall()
        XCTAssertEqual(model.calls.session?.phase, .counting)
        XCTAssertTrue(takes(true), "a click is for its button")
        XCTAssertFalse(takes(true, key: true), "no key is heard in a film")
        XCTAssertTrue(takes(true, key: true, command: true))
        XCTAssertTrue(model.saver.isUp)
        XCTAssertFalse(takes(true, key: true, escape: true))
        try await eventually { model.calls.session == nil }
        // Over, the saver alone is there.
        XCTAssertTrue(model.saver.isUp)
        XCTAssertTrue(takes(false), "the pointer that moves ends nothing")
        XCTAssertTrue(model.saver.isUp)
        XCTAssertFalse(takes(true), "the click that ends it does nothing else")
        XCTAssertFalse(model.saver.isUp)
        XCTAssertTrue(takes(true))
    }

    // MARK: The screen saver

    func testEachFaceComesToEveryPlaceAndStaysOnTheDisplay() {
        let faces = SaverVariant.allCases.count, places = SaverShowing.places.count
        let round = (0 ..< faces * places).map(SaverShowing.at)
        for variant in SaverVariant.allCases {
            XCTAssertEqual(Set(round.filter { $0.variant == variant }.map { "\($0.x) \($0.y)" }).count, places, variant.rawValue)
        }
        for (one, next) in zip(round, round.dropFirst()) {
            XCTAssertNotEqual(one.variant, next.variant)
            XCTAssertNotEqual(one.y, next.y)
        }
        for display in [CGSize(width: 393, height: 759), CGSize(width: 375, height: 667), CGSize(width: 1_280, height: 800), CGSize(width: 1_024, height: 1_366)] {
            for showing in round {
                let place = SaverFace.place(showing, on: display), size = SaverRenderer.size(showing.variant, wide: place.wide)
                let frame = CGRect(
                    x: place.center.x - size.width * place.scale / 2, y: place.center.y - size.height * place.scale / 2,
                    width: size.width * place.scale, height: size.height * place.scale)
                XCTAssertTrue(CGRect(origin: .zero, size: display).contains(frame), "\(display) \(showing)")
                XCTAssertGreaterThan(max(frame.width / display.width, frame.height / display.height), 0.6, "\(display) \(showing)")
            }
        }
    }

    func testItComesBackWhenNobodyTouchedTheDisplayForAWhile() async throws {
        let saver = SaverModel(idle: 0.2)
        final class Free { var isFree = false }
        let free = Free()
        saver.mayStart = { free.isFree }
        saver.comesBack(true)
        try await Task.sleep(for: .milliseconds(500))
        XCTAssertFalse(saver.isUp, "something is filmed")
        free.isFree = true
        try await eventually { saver.isUp }
        saver.end()
        XCTAssertFalse(saver.isUp)
        try await eventually { saver.isUp }
        saver.end()
        saver.comesBack(false)
        try await Task.sleep(for: .milliseconds(500))
        XCTAssertFalse(saver.isUp)
    }

    /// Waits until `holds` does, for some ten seconds or as many as given.
    private func eventually(_ seconds: Int = 10, _ holds: @MainActor () -> Bool, file: StaticString = #filePath, line: UInt = #line) async throws {
        for _ in 0 ..< seconds * 100 {
            if holds() { return }
            try await Task.sleep(for: .milliseconds(10))
        }
        XCTFail("it never came to hold", file: file, line: line)
    }
}
