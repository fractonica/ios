import CoreGraphics
import FractonicaClient
import FractonicaKit
import FractonicaRecords
import os
import XCTest
@testable import Fractonica
@testable import FractonicaInstruments

/// A board's camera and microphone, live, and what is taken of them (WATCH-1):
/// what is said of a stream, what is shown and heard of it, and the model with
/// a hub played by the test. The way to a real hub is `WatchHubTests`.
@MainActor
final class WatchTests: XCTestCase {
    private let clock = Catalogue.saros141
    /// SPEC vector A.
    private let a = Instant(unixSeconds: 1_791_460_800)!
    private let utc = TimeZone(identifier: "UTC")!
    private var folder: URL!

    override func setUp() async throws {
        folder = FileManager.default.temporaryDirectory.appendingPathComponent("fx-watched-\(UUID().uuidString.prefix(8))")
    }

    override func tearDown() async throws {
        try? FileManager.default.removeItem(at: folder)
    }

    // MARK: How it stands

    private let picture = StreamEvent.picture(PictureBlock(index: 0, width: 4, height: 3, jpeg: Data()))
    private let info = StreamInfo(id: 1, kind: "jpeg")

    private func at(_ seconds: Double) -> Instant { a.advanced(byMicroseconds: Int64(seconds * 1_000_000)) }

    private func words(_ state: WatchState, on device: WatchedOn = .board, isAway: Bool = false) -> WatchWords {
        WatchWords.read(state, of: .picture, on: device, isAway: isAway)
    }

    func testItIsLiveOnlyWhilePicturesCome() {
        var state = WatchState()
        XCTAssertEqual(words(state).word, "Not started")
        state.open()
        state.took(.welcome(info), at: at(0))
        XCTAssertEqual(words(state).word, "Starting")
        // A camera wakes up: some seconds are nothing to speak of.
        state.look(at: at(6))
        XCTAssertEqual(state.phase, .starting)
        state.look(at: at(7))
        XCTAssertEqual(words(state).word, "No picture comes")
        state.took(picture, at: at(8))
        XCTAssertTrue(words(state).isLive)
        state.look(at: at(9.4))
        XCTAssertEqual(state.phase, .live)
        state.look(at: at(9.6))
        XCTAssertEqual(words(state).word, "No picture comes")
        XCTAssertEqual(words(state, isAway: true).word, "No network")
        XCTAssertFalse(words(state).isLive)
        // Since when: the moment of the last picture, kept through every wait.
        for event in [StreamEvent.ended("net_lost", code: nil, message: nil), .waiting("offline", nil), .lost("gone"), .welcome(nil)] {
            state.took(event, at: at(12))
            XCTAssertEqual(state.last, at(8), "\(event)")
            XCTAssertFalse(words(state).isLive, "\(event)")
        }
        // One paced slowly is given two and a half of its intervals.
        var slow = WatchState()
        slow.open()
        slow.took(.started(StreamInfo(id: 2, kind: "jpeg", interval: 2000)), at: at(0))
        slow.took(picture, at: at(1))
        slow.look(at: at(5.9))
        XCTAssertEqual(slow.phase, .live)
        slow.look(at: at(6.1))
        XCTAssertEqual(slow.phase, .still)
    }

    /// The dashboard's words (devices, `state/kept.ts`): keep the two alike.
    func testItSaysWhyThereIsNone() {
        func after(_ events: StreamEvent..., on device: WatchedOn = .board) -> WatchWords {
            var state = WatchState()
            state.open()
            for event in events { state.took(event, at: a) }
            return words(state, on: device)
        }
        let said: [(StreamEvent, String, String)] = [
            (.waiting("sleep", nil), "Asleep", "Left the app"), (.waiting("offline", nil), "Offline", "No network"),
            (.waiting("off", nil), "Off on the board", "Off on the phone"), (.waiting("busy", "cam is taken"), "Busy", "In use on the phone"),
            (.waiting("stopped", nil), "Stopped", "Stopped"), (.waiting("refused", "too large"), "Not possible", "Not possible"),
            (.waiting("again", nil), "Starting again", "Starting again"), (.lost(nil), "The hub does not answer", "The hub does not answer"),
        ]
        for (event, board, phone) in said {
            XCTAssertEqual(after(event).word, board)
            XCTAssertEqual(after(event, on: .phone).word, phone)
        }
        XCTAssertEqual(after(.waiting("busy", "cam is taken")).line, "cam is taken")
        XCTAssertNil(after(.waiting("busy", "cam is taken"), on: .phone).line)
        XCTAssertEqual(after(.waiting("busy", nil), on: .mac).word, "In use on the Mac")
        XCTAssertEqual(after(.waiting("off", nil), on: .mac).word, "Off on the Mac")
        XCTAssertEqual(after(.ended("error", code: "sensor", message: "the sensor is silent"), .waiting("again", nil)).line, "the sensor is silent")
        // Only what the person can end by asking again offers START.
        XCTAssertTrue(after(.waiting("stopped", nil)).canStart)
        XCTAssertFalse(after(.waiting("offline", nil)).canStart)
        XCTAssertEqual(after(.refused(code: 4400, message: "no such device")).line, "no such device")
        XCTAssertEqual(after(.refused(code: 4401, message: nil)).word, "Not allowed")
        XCTAssertEqual(after(.unpaired).word, "Not allowed")
        XCTAssertFalse(after(.refused(code: 404, message: nil)).canStart)
        XCTAssertEqual(WatchLess.words("heat", on: .board), "Less detail: the board is hot")
        XCTAssertNil(WatchLess.words("none", on: .board))
        // No word names an Earth unit or a share in percent.
        for word in said.flatMap({ [$0.1, $0.2] }) { XCTAssertFalse(word.contains("%") || word.contains("second"), word) }
    }

    // MARK: Pictures and sound

    func testTheNewestPictureWins() async throws {
        let shown = OSAllocatedUnfairLock(initialState: [Int]())
        let decoder = PictureDecoder { image in shown.withLock { $0.append(image.width) } }
        // Each of its own width: which of them were shown?
        let blocks = try (1 ... 40).map { width in
            PictureBlock(index: UInt32(width), width: width, height: 8, jpeg: try XCTUnwrap(jpeg(width: width, height: 8)))
        }
        // The main thread is held while they come: none can be shown meanwhile.
        for block in blocks { decoder.take(block) }
        await eventually("the last is shown") { shown.withLock { $0.last } == 40 }
        let all = shown.withLock { $0 }
        XCTAssertLessThan(all.count, 4, "\(all)")
        XCTAssertEqual(all, all.sorted())
        XCTAssertNil(PictureDecoder.image(Data([0xFF, 0xD8, 1, 2])))
        // One that cannot be read is no end: the next is shown.
        decoder.take(PictureBlock(index: 41, width: 1, height: 1, jpeg: Data([0xFF, 0xD8, 0])))
        try await Task.sleep(for: .milliseconds(50))
        decoder.take(blocks[4])
        await eventually("the one after it") { shown.withLock { $0.last } == 5 }
    }

    private func jpeg(width: Int, height: Int) -> Data? {
        let context = CGContext(
            data: nil, width: width, height: height, bitsPerComponent: 8, bytesPerRow: 0, space: CGColorSpaceCreateDeviceRGB(),
            bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue)
        return context?.makeImage().flatMap { PhotoEncoder.encode($0)?.data }
    }

    private func block(_ first: Int, count: Int = 1600, _ value: Int16 = 8192) -> SoundBlock {
        SoundBlock(first: UInt32(first), rate: 16_000, samples: Array(repeating: value, count: count))
    }

    private func take(_ reserve: SoundReserve, _ count: Int) -> [Float] {
        var room = [Float](repeating: 9, count: count)
        room.withUnsafeMutableBufferPointer { reserve.take(into: $0) }
        return room
    }

    func testTheReserveWaitsForALittleAndNeverFallsFarBehind() {
        let reserve = SoundReserve()
        XCTAssertEqual(take(reserve, 4), [0, 0, 0, 0], "nothing came")
        for index in 0 ..< 2 { reserve.put(block(index * 1600)) }
        XCTAssertEqual(take(reserve, 4), [0, 0, 0, 0], "two tenths of a second are too little")
        reserve.put(block(3200))
        XCTAssertEqual(take(reserve, 4), [0.25, 0.25, 0.25, 0.25])
        XCTAssertEqual(reserve.seconds, 0.3, accuracy: 0.001)
        // It runs dry, and waits for a little again.
        XCTAssertEqual(take(reserve, 4800).suffix(4), [0, 0, 0, 0])
        reserve.put(block(4800))
        XCTAssertEqual(take(reserve, 4), [0, 0, 0, 0])
        // Two seconds at once: what is heard is the last of them.
        for index in 0 ..< 20 { reserve.put(block(index * 1600, index == 19 ? 16_384 : 8192)) }
        XCTAssertLessThanOrEqual(reserve.seconds, SoundReserve.most)
        XCTAssertGreaterThanOrEqual(reserve.seconds, SoundReserve.lead)
        // Another rate begins anew.
        reserve.put(SoundBlock(first: 0, rate: 48_000, samples: [1, 2]))
        XCTAssertEqual(reserve.rate, 48_000)
        XCTAssertLessThan(reserve.seconds, 0.001)
    }

    /// The real way out, with silence in it: the engine takes what a board's
    /// microphone sends, at each rate one has, and another after it.
    func testTheEngineTakesFromTheReserve() async throws {
        let output = SoundOutput()
        for rate in [16_000, 48_000, 8_000] {
            let reserve = SoundReserve(), second = SoundBlock(first: 0, rate: rate, samples: Array(repeating: 0, count: rate))
            output.play(reserve, rate: rate)
            // It begins with an empty reserve: what comes after that is what it takes.
            try await Task.sleep(for: .milliseconds(300))
            reserve.put(second)
            XCTAssertGreaterThan(reserve.seconds, 0.9)
            let from = ContinuousClock.now
            await eventually("\(rate) is taken") { reserve.seconds < 0.4 }
            // In its own time: neither faster nor slower than it was heard.
            XCTAssertEqual((ContinuousClock.now - from) / .seconds(1), 0.6, accuracy: 0.3, "\(rate)")
        }
        output.play(nil, rate: 0)
        let left = SoundReserve()
        left.put(SoundBlock(first: 0, rate: 16_000, samples: Array(repeating: 0, count: 16_000)))
        try await Task.sleep(for: .milliseconds(300))
        XCTAssertEqual(left.seconds, 1, accuracy: 0.001, "nothing is played any more")
    }

    func testTheTraceIsAsLoudAsTheSoundAndShowsWhatIsMissing() {
        let trace = SoundTrace(seconds: 2)
        XCTAssertEqual(trace.most, 50)
        trace.put(block(0, .max))
        trace.put(block(1600, 0))
        // A level for every 640 samples, two and a half to a block.
        XCTAssertEqual(trace.levels.count, 5)
        XCTAssertEqual(try XCTUnwrap(trace.levels.first ?? nil), 1, accuracy: 0.001)
        XCTAssertEqual(trace.levels.last, 0)
        // Half a second was lost on the way.
        trace.put(block(3200 + 8000))
        XCTAssertEqual(trace.levels.filter { $0 == nil }.count, 12)
        // It keeps what it has room for.
        for index in 0 ..< 40 { trace.put(block(12_800 + index * 1600)) }
        XCTAssertEqual(trace.levels.count, 50)
        XCTAssertFalse(trace.levels.contains(nil))
        // A quarter of the loudest is 12 dB under it, of 72.
        XCTAssertEqual(try XCTUnwrap(trace.levels.last ?? nil), 1 - 12.04 / 72, accuracy: 0.001)
        XCTAssertEqual(SoundTrace.level(of: 0), 0)
    }

    // MARK: The model

    /// The hub's part, played by the test.
    private final class FakeHub: WatchHub, @unchecked Sendable {
        final class Line: WatchLine, @unchecked Sendable {
            let target: WatchTarget
            let tell: @Sendable (StreamEvent) -> Void
            private let running = OSAllocatedUnfairLock(initialState: false)
            private let ran = OSAllocatedUnfairLock(initialState: false)
            var isRunning: Bool { running.withLock { $0 } }
            var wasRunning: Bool { ran.withLock { $0 } }

            init(_ target: WatchTarget, _ tell: @escaping @Sendable (StreamEvent) -> Void) { (self.target, self.tell) = (target, tell) }
            func start() async {
                running.withLock { $0 = true }
                ran.withLock { $0 = true }
            }
            func stop() async { running.withLock { $0 = false } }
        }

        struct State {
            var lines: [Line] = []
            var asked: [String] = []
            var jobs: [String: HubJob] = [:]
            /// What the next question is answered with instead.
            var refusal: HubError?
        }

        let state = OSAllocatedUnfairLock(uncheckedState: State())
        var lines: [Line] { state.withLockUnchecked { $0.lines } }
        var asked: [String] { state.withLock { $0.asked } }
        func set(_ job: HubJob) { state.withLock { $0.jobs[job.id] = job } }
        func refuse(_ error: HubError?) { state.withLock { $0.refusal = error } }

        func line(to target: WatchTarget, events: @escaping @Sendable (StreamEvent) -> Void) -> any WatchLine {
            let line = Line(target, events)
            state.withLockUnchecked { $0.lines.append(line) }
            return line
        }

        private func ask(_ what: String) throws {
            try state.withLock {
                $0.asked.append(what)
                if let refusal = $0.refusal { throw refusal }
            }
        }

        private func begin(_ what: String) throws -> HubJob {
            try ask(what)
            return state.withLock {
                let job = HubJob(id: "job-\($0.jobs.count + 1)", state: .working)
                $0.jobs[job.id] = job
                return job
            }
        }

        func captures(of board: String) async throws -> [NamedCapture] {
            [NamedCapture(name: "sky", take: "timelapse", from: "cam"), NamedCapture(name: "room", take: "audio"),
             NamedCapture(name: "charge", take: "value", from: "cell.mv", problem: "it is not there")]
        }

        func take(_ medium: String, of board: String, from instrument: String) async throws -> HubJob { try begin("\(medium) \(board) \(instrument)") }
        func run(_ capture: String, of board: String) async throws -> HubJob { try begin("run \(capture)") }

        func finish(_ job: String) async throws -> HubJob {
            try ask("finish \(job)")
            return state.withLock { $0.jobs[job] } ?? HubJob(id: job, state: .working)
        }

        func wait(for job: String, seconds: Int) async throws -> HubJob {
            for _ in 0 ..< 500 {
                guard let now = state.withLock({ $0.jobs[job] }) else { throw HubError(status: 403, code: "forbidden", message: "not yours") }
                if now.state.isOver { return now }
                try await Task.sleep(for: .milliseconds(10))
            }
            return HubJob(id: job, state: .working)
        }
    }

    private final class HeardSound: WatchedSound {
        let rates = OSAllocatedUnfairLock(initialState: [Int]())
        func play(_ reserve: SoundReserve?, rate: Int) { rates.withLock { if $0.last != rate { $0.append(rate) } } }
    }

    private let camera = WatchTarget(board: "b", instrument: "cam", capability: "fr.camera")
    private let microphone = WatchTarget(board: "b", instrument: "mic", capability: "fr.audio_in")
    private let cell = WatchTarget(board: "b", instrument: "cell", capability: "fr.battery")

    private func watch(_ hub: FakeHub, sound: any WatchedSound = NoSound(), client: String = "me") -> WatchModel {
        WatchModel(hub: hub, sound: sound, folder: folder, clock: clock) { ("hub", client) }
    }

    /// Closed in the same moment as it was opened, again and again: nothing goes on being watched.
    func testAPageLeftAtOnceStopsWhatItStarted() async {
        let hub = FakeHub(), model = watch(hub)
        model.activate()
        for _ in 0 ..< 200 {
            model.show(camera)
            model.show(nil)
        }
        XCTAssertEqual(hub.lines.count, 200)
        await eventually("each was opened and closed") { hub.lines.allSatisfy { $0.wasRunning && !$0.isRunning } }
    }

    func testACameraIsWatchedWhileItsPageIsShown() async throws {
        let hub = FakeHub(), model = watch(hub)
        model.show(camera)
        XCTAssertTrue(hub.lines.isEmpty, "the app is not in front")
        model.activate()
        XCTAssertEqual(hub.lines.map(\.target), [camera])
        await eventually("asked for") { hub.lines[0].isRunning }
        let jpeg = try XCTUnwrap(jpeg(width: 8, height: 6))
        hub.lines[0].tell(.welcome(info))
        hub.lines[0].tell(.picture(PictureBlock(index: 0, width: 8, height: 6, jpeg: jpeg)))
        await eventually("a picture is shown") { model.frame.image?.width == 8 && model.state.phase == .live }
        XCTAssertTrue(Awake.shared.reasons.contains(.watch), "the screen stays on")
        // The app leaves the screen, and comes back.
        model.rest()
        await eventually("not watched") { !hub.lines[0].isRunning }
        XCTAssertFalse(Awake.shared.reasons.contains(.watch))
        XCTAssertNotNil(model.frame.image, "the last picture stays")
        model.activate()
        await eventually("watched again") { hub.lines.count == 2 && hub.lines[1].isRunning }
        // What the way of before still tells is not heard.
        hub.lines[0].tell(.lost("late"))
        try await Task.sleep(for: .milliseconds(50))
        XCTAssertEqual(model.state.phase, .starting)
        // START begins it anew.
        hub.lines[1].tell(.waiting("stopped", nil))
        await eventually("stopped") { model.state.phase == .waiting("stopped") }
        model.startAgain()
        XCTAssertEqual(hub.lines.count, 3)
        // Another page: nothing of it is left.
        model.isFull = true
        model.show(nil)
        await eventually("not watched") { hub.lines.allSatisfy { !$0.isRunning } }
        XCTAssertNil(model.frame.image)
        XCTAssertFalse(model.isFull)
        XCTAssertEqual(model.state.phase, .off)
    }

    func testAMicrophoneIsAskedForWithListenOnly() async throws {
        let hub = FakeHub(), sound = HeardSound(), model = watch(hub, sound: sound)
        model.activate()
        model.show(microphone)
        try await Task.sleep(for: .milliseconds(50))
        XCTAssertTrue(hub.lines.isEmpty)
        model.listen(true)
        XCTAssertEqual(hub.lines.count, 1)
        hub.lines[0].tell(.started(StreamInfo(id: 1, kind: "audio", rate: 16_000)))
        hub.lines[0].tell(.sound(block(0)))
        await eventually("it is heard") { sound.rates.withLock { $0 } == [0, 16_000] }
        XCTAssertEqual(model.frame.trace.levels.count, 2)
        XCTAssertEqual(model.frame.heard, 1)
        // A call rings: the sound goes on coming, unheard, and is given back.
        model.isHushed = true
        hub.lines[0].tell(.sound(block(1600)))
        await eventually("it came") { model.frame.heard == 2 }
        XCTAssertEqual(sound.rates.withLock { $0 }, [0, 16_000, 0])
        model.isHushed = false
        XCTAssertEqual(sound.rates.withLock { $0 }, [0, 16_000, 0, 16_000])
        model.listen(false)
        XCTAssertEqual(sound.rates.withLock { $0.last }, 0)
        await eventually("not watched") { !hub.lines[0].isRunning }
        // Left and come back to, it waits for LISTEN again.
        model.listen(true)
        model.rest()
        model.activate()
        XCTAssertFalse(model.isListening)
        XCTAssertEqual(hub.lines.count, 2)
    }

    func testAPhotoLeadsToItsEntry() async throws {
        let hub = FakeHub(), model = watch(hub)
        model.activate()
        model.show(camera)
        model.take("photo")
        model.take("photo")
        XCTAssertTrue(model.isTaking("photo", of: camera))
        await eventually("asked once") { hub.asked == ["photo b cam"] && model.takings.count == 1 }
        XCTAssertNil(model.recording(of: camera), "a photo is nothing to stop")
        hub.set(HubJob(id: "job-1", state: .completed, result: ["entry": "feed:job-1", "medium": "photo"]))
        await eventually("it is there") { model.outcomes[self.camera] == TakingOutcome(word: "Photo", entry: "feed:job-1") }
        XCTAssertFalse(model.isTaking("photo", of: camera))
        // The hub's own words when it did not work.
        model.take("photo")
        await eventually("asked again") { model.takings.count == 1 }
        XCTAssertNil(model.outcomes[camera])
        hub.set(HubJob(id: "job-2", state: .failed, message: "the camera gave no picture"))
        await eventually("it says why") { model.outcomes[self.camera]?.problem == "the camera gave no picture" }
        hub.refuse(HubError(status: 200, code: "DEVICE_OFFLINE", message: "cam is offline"))
        model.take("photo")
        await eventually("refused") { model.outcomes[self.camera]?.problem == "cam is offline" }
        hub.refuse(HubError(status: 0, code: "unreachable", message: "The request timed out."))
        model.take("photo")
        await eventually("no hub") { model.outcomes[self.camera]?.problem == "The hub does not answer." }
        // Read on its page, it is gone with it.
        model.show(nil)
        XCTAssertTrue(model.outcomes.isEmpty)
    }

    func testAFilmGoesOnWithoutTheAppAndIsStoppedLater() async throws {
        let hub = FakeHub()
        do {
            let model = watch(hub)
            model.activate()
            model.show(camera)
            model.take("video")
            await eventually("it runs") { model.recording(of: self.camera)?.job == "job-1" }
            model.rest()
        }
        // The app was closed meanwhile.
        let model = watch(hub)
        XCTAssertEqual(model.recording(of: camera)?.job, "job-1")
        model.activate()
        model.show(camera)
        let film = try XCTUnwrap(model.recording(of: camera))
        // STOP that nobody heard is offered again.
        hub.refuse(HubError(status: 0, code: "unreachable", message: ""))
        model.finish(film)
        XCTAssertTrue(model.ending.contains(film.id), "shown at once")
        await eventually("not heard") { model.ending.isEmpty }
        XCTAssertEqual(model.outcomes[camera]?.problem, "It goes on. The hub does not answer.")
        XCTAssertNotNil(model.recording(of: camera))
        hub.refuse(nil)
        model.finish(film)
        hub.set(HubJob(id: "job-1", state: .completed, result: ["entry": "feed:job-1"]))
        await eventually("kept") { model.outcomes[self.camera] == TakingOutcome(word: "Film", entry: "feed:job-1") }
        XCTAssertNil(model.recording(of: camera))
        XCTAssertFalse(FileManager.default.fileExists(atPath: folder.appendingPathComponent("recordings.json").path))
    }

    func testARecordingTheHubForgotIsSaidToBeLost() async throws {
        let hub = FakeHub(), model = watch(hub)
        model.activate()
        model.show(microphone)
        model.take("audio")
        await eventually("it runs") { model.recording(of: self.microphone) != nil }
        hub.state.withLock { $0.jobs = [:] }                       // the hub was restarted
        await eventually("lost") { model.outcomes[self.microphone] == TakingOutcome(word: "Recording", problem: TakingOutcome.lost) }
        XCTAssertTrue(model.takings.isEmpty)
        // Another client of the hub, or another hub, has nothing to do with it.
        model.take("audio")
        await eventually("another runs") { model.takings.count == 1 }
        model.rest()
        let anew = watch(hub, client: "another")
        XCTAssertEqual(anew.takings.count, 1)
        anew.activate()
        XCTAssertTrue(anew.takings.isEmpty)
        XCTAssertTrue(watch(hub).takings.isEmpty)
    }

    func testTheOwnersCapturesStandOnTheirInstruments() async throws {
        let hub = FakeHub(), model = watch(hub)
        model.activate()
        model.show(camera)
        await eventually("they are known") { !model.captures.isEmpty }
        XCTAssertEqual(model.captures(of: camera).map(\.name), ["sky"])
        XCTAssertEqual(model.captures(of: microphone).map(\.name), ["room"])
        XCTAssertEqual(model.captures(of: cell).map(\.name), ["charge"])
        let sky = try XCTUnwrap(model.captures(of: camera).first)
        model.run(sky)
        XCTAssertTrue(model.isRunning(sky, of: camera))
        await eventually("it runs") { hub.asked == ["run sky"] && model.recording(of: self.camera)?.capture == "sky" }
        XCTAssertFalse(model.isTaking("photo", of: camera))
        // A battery gives nothing live, and nobody asks it to.
        model.show(cell)
        try await Task.sleep(for: .milliseconds(50))
        XCTAssertEqual(hub.lines.map(\.target), [camera])
        XCTAssertEqual(model.captures(of: cell).count, 1, "the same board's are still known")
    }

    // MARK: In the app

    private func app(_ arguments: String...) -> AppModel {
        AppModel(arguments: LaunchArguments(["--t", "1791460800", "--zone", "UTC", "--mode", "pure", "--screen", "boards"] + arguments))
    }

    func testOnlyAnotherDevicesInstrumentIsWatched() {
        let model = app()
        XCTAssertNil(model.watchable)
        model.open(board: FleetDemo.cameraBoardID)
        XCTAssertNil(model.watchable, "the board's page shows no picture")
        model.open(instrument: "cam")
        XCTAssertEqual(model.watchable, WatchTarget(board: FleetDemo.cameraBoardID, instrument: "cam", capability: "fr.camera"))
        XCTAssertEqual(model.watchable?.medium, .picture)
        model.open(instrument: "cell")
        XCTAssertNil(model.watchable?.medium)
        model.screen = .journal
        XCTAssertNil(model.watchable)
        // This device's own page (D13).
        model.open(board: FleetDemo.thisDeviceID)
        model.open(instrument: "battery")
        XCTAssertNil(model.watchable)
        // Where there are no boards nobody is asked for anything.
        let none = app("--boards", "off")
        none.watch.activate()
        none.watch.show(camera)
        XCTAssertNil(none.watch.target)
    }

    func testWhatWasTakenOpensInTheJournal() {
        let model = app()
        model.journal.showing = .journal
        model.journal.search = "sea"
        model.watch.isFull = true
        model.open(entry: "demo-photo")
        XCTAssertEqual(model.screen, .journal)
        XCTAssertEqual(model.journal.wanted, "demo-photo")
        XCTAssertEqual(model.journal.showing, .all)
        XCTAssertEqual(model.journal.search, "")
        XCTAssertFalse(model.watch.isFull)
        XCTAssertNotNil(model.journal.entry("demo-photo"))
    }

    // MARK: A recording in the journal

    private func recording(source: String?) -> StoredRecord {
        let time = RecordTime.seconds(a)
        let data: JSONObject = ["medium": "audio", "title": "Rain", "alias": "porch-mic", "instance": "mic", "cap": "fr.audio_in", "duration": 62, "levels": [0, 50, 100, 120]]
        return StoredRecord(
            Record(id: "r", kind: "feed.audio", time: time, end: time + 62, data: data, blobs: [BlobRef(hash: "h", type: "audio/mp4", size: 1, role: "audio")], created: time, updated: time),
            source: source)
    }

    func testARecordingIsDrawnByItsLoudness() throws {
        let row = try XCTUnwrap(JournalReading.read([recording(source: "me")], clock: clock, mode: .pure, zone: utc).sections.first?.rows.first)
        XCTAssertEqual(row.source, "porch-mic · audio")
        XCTAssertEqual(row.words.feed?.levels, [0, 0.5, 1, 1])
        let span = try clock.span(from: a, to: at(62)).text(maxParts: 2)
        XCTAssertEqual(row.words.feed?.span, span)
        XCTAssertNil(row.words.feed?.measure)
        XCTAssertTrue(JournalTimeline.spoken(row).contains(span))
    }

    func testWhatThisAppHadTakenIsItsToDelete() {
        func canDelete(_ source: String?, _ client: String?) -> Bool {
            EntryReading.read(recording(source: source), client: client, clock: clock, mode: .pure, zone: utc).canDelete
        }
        XCTAssertTrue(canDelete("me", "me"))
        XCTAssertFalse(canDelete("c_local", "me"))
        XCTAssertFalse(canDelete("another", "me"))
        XCTAssertFalse(canDelete(nil, nil), "with no hub nobody knows whose it is")
        XCTAssertFalse(EntryReading.read(recording(source: "me"), client: "me", clock: clock, mode: .pure, zone: utc).canEdit)
    }
}
