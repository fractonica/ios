import AVFoundation
import XCTest
import FractonicaKit
import FractonicaRecords
@testable import Fractonica

/// Video stories (docs/design/tabs-alarms-stories.md, stage C) on a made-up
/// movie: no camera is used, and the journal is one kept in memory.
@MainActor
final class StoryTests: XCTestCase {
    private let clock = Catalogue.saros141
    private let a = Instant(unixSeconds: 1_791_460_800)!
    private var folder: URL!

    override func setUp() async throws {
        folder = FileManager.default.temporaryDirectory.appendingPathComponent("fx-story-\(UUID().uuidString)")
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
    }

    override func tearDown() async throws {
        try? FileManager.default.removeItem(at: folder)
    }

    // MARK: The two lines and the band

    func testTheLinesOfAMomentAreTheCores() throws {
        let reading = try XCTUnwrap(StoryReading.read(clock, at: a))
        XCTAssertEqual(reading.name, "Jesse")
        // The name is the running Helion's: it changes with it.
        let helion = try clock.cycle(.helion, at: a)
        XCTAssertEqual(StoryReading.read(clock, at: helion.end)?.name, try clock.date(at: helion.end).helionName)
        XCTAssertNotEqual(StoryReading.read(clock, at: helion.end)?.name, "Jesse")
        XCTAssertEqual(reading.date, "δ#2 ε#7")
        XCTAssertEqual(reading.time, "34η 29ι 8λ 8ν")
        // Joined they are the core's own date down to the Blink.
        XCTAssertEqual("\(reading.date) \(reading.time)", try clock.date(at: a).text(.shortLetters, finest: .blink))
        // A Blink later the time has moved on, the date has not.
        let next = try XCTUnwrap(StoryReading.read(clock, at: try clock.instant(byStepping: .blink, by: 1, from: a)))
        XCTAssertEqual(next.date, reading.date)
        XCTAssertEqual(next.time, "34η 29ι 8λ 9ν")
        XCTAssertEqual(StoryFrame.moment(a, after: 1.5).microseconds, a.microseconds + 1_500_000)
        XCTAssertEqual(StoryFrame.size, CGSize(width: 360, height: 804))
    }

    func testTheStripIsBlackWithTheEarthAndTheMoment() throws {
        let theme = Theme.named(nil)
        let reading = try XCTUnwrap(StoryReading.read(clock, at: a))
        let earths = StoryOverlay.earths(clock, at: a, theme: theme)
        let left = try XCTUnwrap(earths.left, "the core has a view of the Earth at vector A")
        XCTAssertNotNil(earths.right)
        XCTAssertFalse(earths.left === earths.right)
        // Each disc is one half of the Earth beside its mirror image.
        let disc = try Pixels(left)
        for y in stride(from: 8, to: disc.height - 8, by: 16) {
            for x in stride(from: 8, to: disc.width / 2 - 8, by: 16) {
                XCTAssertEqual(disc.light(x: x, y: y), disc.light(x: disc.width - 1 - x, y: y), accuracy: 2, "\(x), \(y)")
            }
        }
        let band = try XCTUnwrap(StoryOverlay.image(reading, earths: earths, theme: theme, picture: CGSize(width: 1080, height: 2412)))
        XCTAssertEqual([band.width, band.height], [1080, 252])
        let pixels = try Pixels(band)
        // Black from edge to edge: nothing of the picture shows through it.
        for (x, y) in [(2, 2), (1077, 2), (2, 249), (1077, 249), (540, 2), (540, 249)] {
            XCTAssertEqual(pixels.alpha(x: x, y: y), 255, "\(x), \(y)")
            XCTAssertLessThan(pixels.light(x: x, y: y), 12, "\(x), \(y)")
        }
        // A disc at each side, and the name and the two lines between them.
        let side = GlobeRenderer.box * StoryFrame.earth * 3, margin = StoryFrame.margin * 3
        XCTAssertGreaterThan(pixels.brightest(in: CGRect(x: margin, y: 18, width: side, height: side)), 200, "the left disc")
        XCTAssertGreaterThan(pixels.brightest(in: CGRect(x: 1080 - margin - side, y: 18, width: side, height: side)), 200, "the right disc")
        for (line, rows) in [("name", 30.0 ... 100), ("date", 110.0 ... 150), ("time", 165.0 ... 215)] {
            let place = CGRect(x: margin + side + 6, y: rows.lowerBound, width: 1080 - 2 * (margin + side) - 12, height: rows.upperBound - rows.lowerBound)
            XCTAssertGreaterThan(pixels.brightest(in: place), 170, line)
        }
        // Nothing runs into a disc: a clear column stands at each side of the lines.
        XCTAssertLessThan(pixels.brightest(in: CGRect(x: margin + side + 2, y: 0, width: 6, height: 240)), 40)
        // The longest name still fits between the discs.
        for number in 0 ..< 100 where (Fractonica.helionName(number) ?? "").count > 9 {
            let long = StoryReading(name: Fractonica.helionName(number) ?? "", date: "δ#10 ε#12", time: "100η 35ι 26λ 88ν")
            let drawn = try Pixels(try XCTUnwrap(StoryOverlay.image(long, earths: StoryEarths(left: nil, right: nil), theme: theme, picture: CGSize(width: 1080, height: 2412))))
            XCTAssertLessThan(drawn.brightest(in: CGRect(x: 0, y: 0, width: margin + side, height: 240)), 40, long.name)
        }
        // Without the Earth (outside the core's view) the lines are still drawn.
        XCTAssertNotNil(StoryOverlay.image(reading, earths: StoryEarths(left: nil, right: nil), theme: theme, picture: CGSize(width: 540, height: 960)))
    }

    /// A strip and two squares, whole under the phone's own camera (the owner, 2026-12-23).
    func testAStoryLiesWholeUnderThePhonesCamera() throws {
        let story = CGSize(width: StoryFrame.pixels.width, height: StoryFrame.pixels.height)
        XCTAssertEqual(story.height / story.width, StoryFrame.size.height / StoryFrame.size.width)
        XCTAssertEqual(StoryFrame.strip(of: story.height), 252)
        XCTAssertEqual(story.height - 252, 2 * story.width, "two squares")
        XCTAssertEqual(StoryFrame.pixels.height % 2, 0, "HEVC knows no other")
        for (phone, top) in [(CGSize(width: 402, height: 874), 62.0), (CGSize(width: 393, height: 852), 59), (CGSize(width: 440, height: 956), 62), (CGSize(width: 375, height: 667), 0)] {
            let place = StoryFrame.place(story, on: phone, top: top)
            XCTAssertGreaterThanOrEqual(place.minY, top - 0.001)
            XCTAssertLessThanOrEqual(place.maxY, phone.height + 0.001)
            XCTAssertGreaterThanOrEqual(place.minX, -0.001)
            XCTAssertEqual(place.midX, phone.width / 2, accuracy: 0.001)
            XCTAssertEqual(place.height / place.width, story.height / story.width, accuracy: 0.001)
            if top > 0 { XCTAssertGreaterThan(place.width / phone.width, 0.89, "nearly as wide as the phone") }
        }
        // On a tablet it is as tall as the display.
        XCTAssertEqual(StoryFrame.place(story, on: CGSize(width: 1180, height: 820), top: 24).height, 796, accuracy: 0.001)
        // A story filmed before in the shape of the screen still fills it.
        let phone = CGSize(width: 402, height: 874)
        let before = StoryFrame.place(CGSize(width: 886, height: 1920), on: phone, top: 62)
        XCTAssertLessThanOrEqual(before.minX, 0.001)
        XCTAssertLessThanOrEqual(before.minY, 0.001)
        XCTAssertGreaterThanOrEqual(before.maxX, phone.width - 0.001)
        XCTAssertGreaterThanOrEqual(before.maxY, phone.height - 0.001)
        // Any other shape is shown whole, in the middle.
        let old = StoryFrame.place(CGSize(width: 1080, height: 1920), on: phone, top: 62)
        XCTAssertEqual(old.width, 402, accuracy: 0.001)
        XCTAssertEqual(old.midY, 437, accuracy: 0.001)
        XCTAssertEqual(old.height, 402 * 16 / 9, accuracy: 0.001)
        let wide = StoryFrame.place(CGSize(width: 1280, height: 720), on: phone, top: 62)
        XCTAssertEqual(wide.width, 402, accuracy: 0.001)
        XCTAssertEqual(wide.height, 402 * 9 / 16, accuracy: 0.001)
    }

    /// Nothing says how long a story may run; how long it runs is said by the core.
    func testHowLongAStoryRunsIsTheCores() throws {
        let preon = try clock.instant(byStepping: .preon, by: 1, from: a)
        XCTAssertEqual(StoryFilming.longest(clock, from: a), Double(preon.microseconds(since: a)) / 1_000_000, accuracy: 1e-6, "the longest there is")
        let end = try clock.instant(byStepping: .flavon, by: 1, from: a)
        XCTAssertEqual(StoryFilming.flavon(clock, from: a), Double(end.microseconds(since: a)) / 1_000_000, accuracy: 0.000_001)
        for seconds in [0.9, 45, 3_600] {
            let now = StoryFrame.moment(a, after: seconds), said = StoryFilming.ran(clock, from: a, to: now)
            XCTAssertEqual(said, try clock.span(from: a, to: now).text(maxParts: 2))
            XCTAssertFalse(said.isEmpty)
        }
        XCTAssertEqual(StoryFilming.ran(clock, from: a, to: a), "")
        // A Mac films no story: the camera's mark is not in its journal.
        XCTAssertFalse(StoryFilming.isOffered(AppModel(arguments: LaunchArguments(["--t", "1791460800", "--journal", "empty"]))))
    }

    func testTheCamerasMarkStandsBesideTheComposers() {
        for layout in [LayoutClass.phone, .desktop] {
            let plain = JournalPlaces(layout: layout), places = JournalPlaces(layout: layout, films: true)
            let mode = ChromePlaces(layout: layout).modeHitFrame(on: .journal)
            let compose = CGRect(x: places.compose.x - 24, y: places.compose.y - 24, width: 48, height: 48)
            let film = CGRect(x: places.film.x - 24, y: places.film.y - 24, width: 48, height: 48)
            // The composer's mark stays where it was; the camera's is left of it, and the two do not overlap.
            XCTAssertEqual(places.compose, plain.compose)
            XCTAssertEqual(film.maxX, compose.minX, "\(layout)")
            XCTAssertEqual(places.film.y, places.compose.y)
            XCTAssertFalse(film.intersects(mode), "\(layout)")
            if layout == .phone { XCTAssertGreaterThanOrEqual(min(film.width, film.height) * 0.88, 33) }
            // The line to search on is shorter by it, and still a line.
            XCTAssertLessThanOrEqual(places.search.maxX, film.minX, "\(layout)")
            XCTAssertLessThan(places.search.width, plain.search.width)
            XCTAssertGreaterThan(places.search.width, 200, "\(layout)")
            XCTAssertEqual(places.search.minX, plain.search.minX)
            XCTAssertFalse(places.hubFrame.intersects(film), "\(layout)")
        }
    }

    // MARK: The two cameras

    /// One camera fills what is under the strip; both have a square each, the front one above.
    func testThePictureOfOneCameraAndOfBoth() throws {
        let mixer = StoryMixer(width: 360, height: 804)
        let back = try Frame.of(width: 540, height: 960, red: 200, green: 20, blue: 20)
        let front = try Frame.of(width: 540, height: 960, red: 20, green: 20, blue: 200)
        func colours(_ cameras: StoryCameras, _ back: CVPixelBuffer?, _ front: CVPixelBuffer?) throws -> [Frame.Seen] {
            let picture = try XCTUnwrap(mixer.picture(cameras, back: back, front: front))
            XCTAssertEqual([CVPixelBufferGetWidth(picture), CVPixelBufferGetHeight(picture)], [360, 804])
            // The strip is left black, whatever is seen.
            XCTAssertEqual([2, 81].map { Frame.seen(in: picture, x: 180, y: $0) }, [.dark, .dark])
            return [87, 441, 447, 801].map { Frame.seen(in: picture, x: 180, y: $0) }
        }
        XCTAssertEqual(try colours(.back, back, front), [.back, .back, .back, .back])
        XCTAssertEqual(try colours(.front, back, front), [.front, .front, .front, .front])
        XCTAssertEqual(try colours(.both, back, front), [.front, .front, .back, .back])
        // Before the front camera has shown anything its square is dark.
        XCTAssertEqual(try colours(.both, back, nil), [.dark, .dark, .back, .back])
        XCTAssertNil(mixer.picture(.front, back: back, front: nil))
        XCTAssertNil(mixer.picture(.back, back: nil, front: front))
        XCTAssertNil(mixer.picture(.both, back: nil, front: nil))
        // A frame lying on its side fills the picture with its middle, not squeezed into it.
        let wide = try Frame.of(width: 960, height: 540, red: 200, green: 20, blue: 20, edge: 200)
        XCTAssertEqual(try colours(.back, wide, nil), [.back, .back, .back, .back])
    }

    /// The cameras are turned while the story runs: one film, without a gap.
    func testTheCamerasTurnWhileAStoryRuns() async throws {
        let stage = StoryStage(width: 360, height: 804)
        let back = try Frame.of(width: 270, height: 480, red: 200, green: 20, blue: 20)
        let front = try Frame.of(width: 270, height: 480, red: 20, green: 20, blue: 200)
        let clock = CMClockGetHostTimeClock()
        stage.queue.sync { stage.set(hears: true, clock: clock) }
        let shown = Counter()
        stage.onPicture { _ in shown.count() }
        let before = Instant.now
        async let filmed = stage.film { _ in shown.begin() }
        // Both cameras run all the time, as on a phone; the sound beside them.
        let turns: [(StoryCameras, Int)] = [(.back, 15), (.both, 15), (.front, 15), (.back, 15)]
        var number = 0
        let first = clock.time
        for (cameras, frames) in turns {
            stage.turn(to: cameras)
            for _ in 0 ..< frames {
                let time = first + CMTime(value: CMTimeValue(number), timescale: 30)
                let wait = (time - clock.time).seconds
                if wait > 0 { try await Task.sleep(for: .seconds(wait)) }
                let sound = try Frame.tone(at: time, count: 1600, rate: 48_000)
                let pair = Pair(back: back, front: front, sound: sound)
                stage.queue.sync {
                    stage.frame(pair.front, from: .front, at: time)
                    stage.frame(pair.back, from: .back, at: time)
                    if let sound = pair.sound { stage.sound(sound) }
                }
                number += 1
            }
        }
        stage.stop()
        let made = await filmed
        let film = try XCTUnwrap(made)
        defer { try? FileManager.default.removeItem(at: film.url) }
        XCTAssertTrue(shown.hasBegun)
        XCTAssertEqual(shown.counted, 60, "one picture for each frame of the camera that leads")
        // It began at its first frame.
        XCTAssertGreaterThanOrEqual(film.start.microseconds, before.microseconds - 100_000)
        XCTAssertLessThan(film.start.microseconds, before.microseconds + 1_500_000)

        let asset = AVURLAsset(url: film.url)
        let sounds = try await asset.loadTracks(withMediaType: .audio)
        XCTAssertEqual(sounds.count, 1)
        let length = try await asset.load(.duration).seconds
        XCTAssertEqual(length, 2, accuracy: 0.15)
        let generator = AVAssetImageGenerator(asset: asset)
        generator.requestedTimeToleranceBefore = .zero
        generator.requestedTimeToleranceAfter = .zero
        for (seconds, expected) in [(0.2, [Frame.Seen.back, .back]), (0.75, [.front, .back]), (1.25, [.front, .front]), (1.75, [.back, .back])] {
            let picture = try await generator.image(at: CMTime(seconds: seconds, preferredTimescale: 600)).image
            let pixels = try Pixels(picture)
            XCTAssertEqual([Frame.Seen(pixels.colour(x: 180, y: 260)), Frame.Seen(pixels.colour(x: 180, y: 620))], expected, "\(seconds)")
        }

        // The story made of it has the strip over whichever camera is seen.
        let url = folder.appendingPathComponent("story.mp4"), theme = Theme.named(nil), saros = self.clock
        let story = try await StoryWriter.write(
            plain: film.url, to: url, start: a, clock: self.clock,
            band: { StoryOverlay.image($0, earths: StoryOverlay.earths(saros, at: $1, theme: theme), theme: theme, picture: $2) })
        XCTAssertEqual([story.width, story.height], [360, 804])
        XCTAssertTrue(story.hasSound)
        XCTAssertGreaterThan(story.frames, 50)
    }

    /// A film nobody stops (a muted call's) ends when it is told to, and one without a frame is none.
    func testAFilmNobodyStopsEndsAndNothingMakesNoFilm() async throws {
        let stage = StoryStage(width: 270, height: 480)
        let back = try Frame.of(width: 270, height: 480, red: 200, green: 20, blue: 20)
        async let filmed = stage.film(lasts: { _ in 0.5 }) { _ in }
        try await Task.sleep(for: .milliseconds(50))
        for number in 0 ..< 30 {
            let pair = Pair(back: back, front: back, sound: nil)
            // Every third frame comes a second time, late: it is let go.
            stage.queue.sync {
                stage.frame(pair.back, from: .back, at: CMTime(value: CMTimeValue(number), timescale: 30))
                if number % 3 == 2 { stage.frame(pair.back, from: .back, at: CMTime(value: CMTimeValue(number - 1), timescale: 30)) }
            }
            try await Task.sleep(for: .milliseconds(20))
        }
        let made = await filmed
        let film = try XCTUnwrap(made)
        let length = try await AVURLAsset(url: film.url).load(.duration).seconds
        XCTAssertEqual(length, 0.5, accuracy: 0.001)
        try? FileManager.default.removeItem(at: film.url)

        // Its length may be reckoned from the first frame; frames dropped at
        // its end do not shorten it, nor the story made of it.
        async let halved = stage.film(lasts: { _ in 0.9 }) { _ in }
        try await Task.sleep(for: .milliseconds(50))
        for number in [0, 1, 2, 3, 6, 10, 15, 28] {
            let pair = Pair(back: back, front: back, sound: nil)
            stage.queue.sync { stage.frame(pair.back, from: .back, at: CMTime(value: CMTimeValue(number), timescale: 30)) }
            try await Task.sleep(for: .milliseconds(20))
        }
        let short = await halved
        let gappy = try XCTUnwrap(short), url = folder.appendingPathComponent("gappy.mp4")
        let gappyLength = try await AVURLAsset(url: gappy.url).load(.duration).seconds
        XCTAssertEqual(gappyLength, 0.9, accuracy: 0.001)
        let story = try await StoryWriter.write(plain: gappy.url, to: url, start: a, clock: clock, band: { _, _, _ in nil }, chime: { _ in (.rare, 0.45) })
        XCTAssertEqual(story.duration, 0.9, accuracy: 0.001)
        let storyLength = try await AVURLAsset(url: url).load(.duration).seconds
        XCTAssertEqual(storyLength, 0.9, accuracy: 0.03)
        try? FileManager.default.removeItem(at: gappy.url)

        async let none = stage.film { _ in }
        try await Task.sleep(for: .milliseconds(50))
        stage.stop()
        let nothing = await none
        XCTAssertNil(nothing)
        // Cameras that fall silent do not leave it running for ever.
        let silent = await stage.film(lasts: { _ in 0.1 }) { _ in }
        XCTAssertNil(silent)
    }

    /// An alarm takes the microphone and the cameras for a while: the film
    /// goes on, and what comes after stands at its own moment, in picture and
    /// in sound (the owner, 2026-12-23: a story does not end by itself).
    func testAFilmOutlastsAnInterruption() async throws {
        let stage = StoryStage(width: 360, height: 804)
        let back = try Frame.of(width: 270, height: 480, red: 200, green: 20, blue: 20)
        let front = try Frame.of(width: 270, height: 480, red: 20, green: 20, blue: 200)
        stage.queue.sync { stage.set(hears: true, clock: nil) }
        async let filmed = stage.film { _ in }
        try await Task.sleep(for: .milliseconds(50))
        // Heard and seen to 1.0; nothing at all to 2.5; seen alone to 4.0; then both again, to 5.0.
        for number in 0 ..< 150 where !(30 ..< 75).contains(number) {
            let time = CMTime(value: CMTimeValue(number), timescale: 30)
            let hears = number < 30 || number >= 120
            let sound = hears ? try Frame.tone(at: time, count: 1600, rate: 48_000) : nil
            let pair = Pair(back: number < 30 ? back : front, front: front, sound: sound)
            stage.queue.sync {
                stage.frame(pair.back, from: .back, at: time)
                if let sound = pair.sound { stage.sound(sound) }
            }
            try await Task.sleep(for: .milliseconds(12))
        }
        stage.stop()
        let made = await filmed
        let film = try XCTUnwrap(made), url = folder.appendingPathComponent("whole.mp4")
        defer { try? FileManager.default.removeItem(at: film.url) }
        let story = try await StoryWriter.write(plain: film.url, to: url, start: a, clock: clock, band: { _, _, _ in nil })
        for file in [film.url, url] {
            let asset = AVURLAsset(url: file)
            let length = try await asset.load(.duration).seconds
            XCTAssertEqual(length, 5, accuracy: 0.1)
            let generator = AVAssetImageGenerator(asset: asset)
            generator.requestedTimeToleranceBefore = .zero
            generator.requestedTimeToleranceAfter = .zero
            for (seconds, seen) in [(0.5, Frame.Seen.back), (1.8, .back), (2.6, .front), (4.5, .front)] {
                let picture = try Pixels(try await generator.image(at: CMTime(seconds: seconds, preferredTimescale: 600)).image)
                XCTAssertEqual(Frame.Seen(picture.colour(x: 180, y: 600)), seen, "\(seconds)")
            }
            // In twentieths of a second: heard, silent, heard again at its own time.
            let loud = try Heard.loudness(of: file)
            XCTAssertGreaterThan(loud.count, 95)
            XCTAssertGreaterThan(loud[2 ..< 18].min() ?? 0, 0.02)
            XCTAssertLessThan(loud[24 ..< 76].max() ?? 1, 0.01)
            XCTAssertGreaterThan(loud[84 ..< 95].min() ?? 0, 0.02)
        }
        XCTAssertTrue(story.hasSound)
    }

    /// A disk that is nearly full ends the film before it is spoilt: what there is of it is kept.
    func testAFullDiskEndsAFilmAndKeepsIt() async throws {
        let left = Room()
        let stage = StoryStage(width: 360, height: 804, free: { left.bytes })
        let back = try Frame.of(width: 270, height: 480, red: 200, green: 20, blue: 20)
        async let filmed = stage.film { _ in }
        try await Task.sleep(for: .milliseconds(50))
        for number in 0 ..< 40 {
            // A frame every half second: the disk is looked at every five.
            if number == 25 { left.bytes = 400_000_000 }
            let pair = Pair(back: back, front: back, sound: nil)
            stage.queue.sync { stage.frame(pair.back, from: .back, at: CMTime(value: CMTimeValue(number), timescale: 2)) }
            try await Task.sleep(for: .milliseconds(5))
        }
        let made = await filmed
        let film = try XCTUnwrap(made)
        defer { try? FileManager.default.removeItem(at: film.url) }
        let length = try await AVURLAsset(url: film.url).load(.duration).seconds
        XCTAssertGreaterThan(length, 12)
        XCTAssertLessThan(length, 16)
    }

    /// Whole 1080 × 2412 pictures of both cameras, in the cameras' own
    /// format and at their own pace: next to none is dropped.
    func testBothCamerasAtFullSizeKeepTheirPace() async throws {
        let stage = StoryStage()
        let back = try Frame.camera(width: 1080, height: 1920, light: 180), front = try Frame.camera(width: 1080, height: 1920, light: 60)
        let clock = CMClockGetHostTimeClock()
        stage.queue.sync { stage.set(hears: false, clock: clock) }
        stage.turn(to: .both)
        async let filmed = stage.film { _ in }
        let first = clock.time
        for number in 0 ..< 90 {
            let time = first + CMTime(value: CMTimeValue(number), timescale: 30)
            let wait = (time - clock.time).seconds
            if wait > 0 { try await Task.sleep(for: .seconds(wait)) }
            let pair = Pair(back: back, front: front, sound: nil)
            stage.queue.sync {
                stage.frame(pair.front, from: .front, at: time)
                stage.frame(pair.back, from: .back, at: time)
            }
        }
        let late = (clock.time - first).seconds - 89.0 / 30
        stage.stop()
        let made = await filmed
        let film = try XCTUnwrap(made)
        defer { try? FileManager.default.removeItem(at: film.url) }
        XCTAssertLessThan(late, 0.1, "the last picture was made in time")
        let url = folder.appendingPathComponent("story.mp4")
        let story = try await StoryWriter.write(plain: film.url, to: url, start: a, clock: self.clock, band: { _, _, _ in nil })
        XCTAssertEqual([story.width, story.height], [1080, 2412])
        XCTAssertGreaterThanOrEqual(story.frames, 84, "of 90")
        let still = try Pixels(story.poster)
        XCTAssertGreaterThan(still.light(x: 540, y: 1800), still.light(x: 540, y: 700) + 60, "the back camera below, the front one above")
    }

    func testTheCamerasLastUsedAreKept() {
        // A pinned launch begins with both, and keeps nothing.
        let model = AppModel(arguments: LaunchArguments(["--t", "1791460800", "--journal", "empty"]))
        XCTAssertEqual(model.storyCameras, .both)
        model.storyCameras = .front
        XCTAssertEqual(AppModel(arguments: LaunchArguments(["--t", "1791460800", "--journal", "empty"])).storyCameras, .both)
        XCTAssertEqual(StoryCameras.allCases.map(\.word), ["Back", "Both", "Front"])
    }

    // MARK: The writer

    func testAStoryIsThePlainMovieWithTheBandOnEveryFrame() async throws {
        let theme = Theme.named(nil)
        let plain = folder.appendingPathComponent("plain.mov"), url = folder.appendingPathComponent("story.mp4")
        try await Movie.make(at: plain, width: 540, height: 960, frames: 60, sound: true)
        let earths = StoryOverlay.earths(clock, at: a, theme: theme)
        let asked = Asked()
        let story = try await StoryWriter.write(
            plain: plain, to: url, start: a, clock: clock,
            band: { reading, _, picture in
                asked.readings.append(reading)
                asked.widths.insert(Int(picture.width))
                return StoryOverlay.image(reading, earths: earths, theme: theme, picture: picture)
            })
        XCTAssertEqual([story.width, story.height, story.frames], [540, 960, 60])
        XCTAssertEqual(story.duration, 2, accuracy: 0.1)
        XCTAssertTrue(story.hasSound)
        XCTAssertEqual(asked.widths, [540])

        // Every frame bears its own moment: the band was asked for once for
        // each reading the frames pass through, in order, the first the
        // story's start.
        var expected: [StoryReading] = []
        for frame in 0 ..< 60 {
            let reading = try XCTUnwrap(StoryReading.read(clock, at: StoryFrame.moment(a, after: Double(frame) / 30)))
            if reading != expected.last { expected.append(reading) }
        }
        XCTAssertEqual(asked.readings, expected)
        XCTAssertEqual(asked.readings.first?.time, "34η 29ι 8λ 8ν")
        XCTAssertGreaterThan(expected.count, 5, "two seconds pass through several Blinks")

        // The file: MP4, HEVC picture, AAC sound, of the same length, and
        // nothing in it of where or with what it was filmed.
        let asset = AVURLAsset(url: url)
        let pictures = try await asset.loadTracks(withMediaType: .video), sounds = try await asset.loadTracks(withMediaType: .audio)
        let picture = try XCTUnwrap(pictures.first), sound = try XCTUnwrap(sounds.first)
        let pictureCodec = try await codec(of: picture), soundCodec = try await codec(of: sound)
        let size = try await picture.load(.naturalSize), length = try await asset.load(.duration).seconds
        XCTAssertEqual(pictureCodec, kCMVideoCodecType_HEVC)
        let formats = try await picture.load(.formatDescriptions)
        let bits = CMFormatDescriptionGetExtension(try XCTUnwrap(formats.first), extensionKey: kCMFormatDescriptionExtension_BitsPerComponent) as? Int
        XCTAssertTrue(bits == nil || bits == 8, "eight bits a colour, not \(bits ?? 0)")
        XCTAssertEqual(soundCodec, kAudioFormatMPEG4AAC)
        XCTAssertEqual(size, CGSize(width: 540, height: 960))
        XCTAssertEqual(length, 2, accuracy: 0.15)
        let head = try FileHandle(forReadingFrom: url).read(upToCount: 4096) ?? Data()
        XCTAssertEqual(String(decoding: head[4 ..< 8], as: UTF8.self), "ftyp")
        XCTAssertNotNil(head.range(of: Data("moov".utf8)), "laid out to play while it is fetched")
        let said = try await asset.load(.metadata)
        for item in said {
            let key = item.commonKey?.rawValue ?? "\(item.identifier?.rawValue ?? "")"
            XCTAssertFalse(["location", "make", "model", "creationDate", "software"].contains { key.localizedCaseInsensitiveContains($0) }, key)
        }

        // The still is the first frame with the band; the picture under the band is untouched.
        XCTAssertEqual([story.poster.width, story.poster.height], [540, 960])
        let still = try Pixels(story.poster)
        XCTAssertLessThan(still.light(x: 500, y: 3), 60, "dark at the top")
        XCTAssertGreaterThan(still.brightest(in: CGRect(x: 170, y: 15, width: 200, height: 90)), 170, "the lines")
        XCTAssertEqual(still.light(x: 270, y: 700), Movie.light, accuracy: 6)
        // So are the frames of the file, the last as the first.
        let generator = AVAssetImageGenerator(asset: asset)
        generator.requestedTimeToleranceBefore = .zero
        generator.requestedTimeToleranceAfter = .zero
        for seconds in [0.0, 1.0, 1.9] {
            let frame = try Pixels(try await generator.image(at: CMTime(seconds: seconds, preferredTimescale: 600)).image)
            XCTAssertLessThan(frame.light(x: 500, y: 3), 20, "\(seconds)")
            XCTAssertGreaterThan(frame.brightest(in: CGRect(x: 170, y: 15, width: 200, height: 90)), 150, "\(seconds)")
            XCTAssertEqual(frame.light(x: 270, y: 700), Movie.light, accuracy: 14, "\(seconds)")
        }
    }

    /// Let go in the middle, the writing stops and leaves no file.
    func testAWritingThatIsCancelledLeavesNothing() async throws {
        let stage = StoryStage(width: 270, height: 480)
        let back = try Frame.of(width: 270, height: 480, red: 200, green: 20, blue: 20)
        async let filmed = stage.film { _ in }
        try await Task.sleep(for: .milliseconds(50))
        for number in 0 ..< 60 {
            let pair = Pair(back: back, front: back, sound: nil)
            stage.queue.sync { stage.frame(pair.back, from: .back, at: CMTime(value: CMTimeValue(number), timescale: 30)) }
            try await Task.sleep(for: .milliseconds(5))
        }
        stage.stop()
        let made = await filmed
        let film = try XCTUnwrap(made), url = folder.appendingPathComponent("let-go.mp4"), clock = clock, a = a
        defer { try? FileManager.default.removeItem(at: film.url) }
        let work = Task {
            // Cancelled as its first frame is written.
            try await StoryWriter.write(
                plain: film.url, to: url, start: a, clock: clock, band: { _, _, _ in nil },
                progress: { _ in withUnsafeCurrentTask { $0?.cancel() } })
        }
        let result = await work.result
        XCTAssertThrowsError(try result.get())
        XCTAssertFalse(FileManager.default.fileExists(atPath: url.path))
    }

    func testAMovieWithoutSoundOrWithoutPicture() async throws {
        let silent = folder.appendingPathComponent("silent.mov"), url = folder.appendingPathComponent("story.mp4")
        try await Movie.make(at: silent, width: 360, height: 640, frames: 12, sound: false)
        let story = try await StoryWriter.write(plain: silent, to: url, start: a, clock: clock, band: { _, _, _ in nil })
        XCTAssertFalse(story.hasSound)
        XCTAssertEqual(story.frames, 12)
        // No band could be drawn: the picture is written as it was.
        XCTAssertEqual(try Pixels(story.poster).light(x: 100, y: 3), Movie.light, accuracy: 6)

        let nothing = folder.appendingPathComponent("nothing.mov"), out = folder.appendingPathComponent("none.mp4")
        try Data("not a movie".utf8).write(to: nothing)
        do {
            _ = try await StoryWriter.write(plain: nothing, to: out, start: a, clock: clock, band: { _, _, _ in nil })
            XCTFail("a file that is no movie made a story")
        } catch {}
        XCTAssertFalse(FileManager.default.fileExists(atPath: out.path))
    }

    // MARK: The sound at a node

    /// A Helion's node has one sound, a longer period's another, both short.
    func testTheTwoSoundsOfANode() {
        XCTAssertEqual(NodeChime.of(.helion), .rare)
        for rank in NodeRank.allCases where rank != .helion { XCTAssertEqual(NodeChime.of(rank), .epic) }
        for chime in NodeChime.allCases {
            let samples = chime.samples(rate: 48_000)
            XCTAssertGreaterThan(samples.count, 4_800, "\(chime)")
            XCTAssertLessThan(samples.count, 96_000, "\(chime)")
            XCTAssertGreaterThan(samples.map(abs).max() ?? 0, 0.3, "\(chime)")
        }
    }

    /// It is laid over what was heard at its place, and the rest is left as it was.
    func testTheSoundOfANodeIsLaidOverWhatWasHeard() async throws {
        for heard in [true, false] {
            let plain = folder.appendingPathComponent("plain-\(heard).mov")
            try await Movie.make(at: plain, width: 360, height: 640, frames: 90, sound: heard)
            var tracks: [[Float]] = []
            for chime in [NodeChime?.none, .epic] {
                let url = folder.appendingPathComponent("story-\(heard)-\(chime?.rawValue ?? "none").mp4")
                let story = try await StoryWriter.write(
                    plain: plain, to: url, start: a, clock: clock, band: { _, _, _ in nil },
                    chime: { length in
                        XCTAssertEqual(length, 3, accuracy: 0.1)
                        return chime.map { ($0, 1.5) }
                    })
                XCTAssertEqual(story.hasSound, heard || chime != nil)
                XCTAssertEqual(story.duration, 3, accuracy: 0.1)
                tracks.append(story.hasSound ? try Heard.loudness(of: url) : [Float](repeating: 0, count: 60))
            }
            // Loudness in twentieths of a second.
            let (without, with) = (tracks[0], tracks[1])
            XCTAssertGreaterThan(with.count, 55)
            for part in 0 ..< 28 { XCTAssertEqual(with[part], without[part], accuracy: 0.02, "\(heard), before: \(part)") }
            let at = (30 ..< 36).map { with[$0] - without[$0] }.max() ?? 0
            XCTAssertGreaterThan(at, 0.05, "\(heard): it is heard as the node passes")
            for part in 50 ..< 58 { XCTAssertEqual(with[part], without[part], accuracy: 0.02, "\(heard), after: \(part)") }
        }
    }

    /// The journal finds the node that passes in a story by itself.
    func testAStoryFilmedOverANodeHasItsSound() async throws {
        let node = NodeAlarms.upcoming(clock, after: a, count: 1, quiet: QuietHours(isOn: false), zone: TimeZone(identifier: "UTC")!)[0]
        XCTAssertEqual(NodeAlarms.passing(clock, from: StoryFrame.moment(node.instant, after: -1), to: StoryFrame.moment(node.instant, after: 1)), node)
        XCTAssertNil(NodeAlarms.passing(clock, from: StoryFrame.moment(node.instant, after: -3), to: StoryFrame.moment(node.instant, after: -1)))
        XCTAssertNil(NodeAlarms.passing(clock, from: node.instant, to: StoryFrame.moment(node.instant, after: 1)))
        let journal = JournalModel(source: .empty, now: a)
        for (before, sounds) in [(0.5, true), (5, false)] {
            let plain = folder.appendingPathComponent("over-\(before).mov")
            try await Movie.make(at: plain, width: 360, height: 640, frames: 30, sound: false)
            let made = await journal.addStory(
                plain: plain, start: StoryFrame.moment(node.instant, after: -before), clock: clock, theme: Theme.named(nil))
            let video = try XCTUnwrap(made?.first), file = try XCTUnwrap(journal.files.localURL(for: video))
            let tracks = try await AVURLAsset(url: file).loadTracks(withMediaType: .audio)
            XCTAssertEqual(!tracks.isEmpty, sounds)
        }
    }

    // MARK: The journal

    func testTheJournalKeepsAStoryWithItsStillAndNotThePlainMovie() async throws {
        let journal = JournalModel(source: .empty, now: a)
        let plain = folder.appendingPathComponent("plain.mov")
        try await Movie.make(at: plain, width: 540, height: 960, frames: 30, sound: true)
        let made = await journal.addStory(plain: plain, start: a, clock: clock, theme: Theme.named(nil))
        let blobs = try XCTUnwrap(made, journal.problem ?? "")
        XCTAssertEqual(blobs.map(\.role), ["video", "poster"])
        let video = blobs[0], poster = blobs[1]
        XCTAssertEqual(video.type, "video/mp4")
        XCTAssertEqual([video.width, video.height], [540, 960])
        XCTAssertEqual(try XCTUnwrap(video.duration), 1, accuracy: 0.1)
        XCTAssertEqual(video.poster, poster.hash)
        XCTAssertTrue(poster.type.hasPrefix("image/"))
        XCTAssertEqual([poster.width, poster.height], [540, 960])
        // Both are among the journal's own files, named by their bytes.
        let file = try XCTUnwrap(journal.files.localURL(for: video))
        XCTAssertEqual(file.pathExtension, "mp4")
        XCTAssertEqual(try SHA256Text.hex(ofFileAt: file), video.hash)
        XCTAssertEqual(try file.resourceValues(forKeys: [.fileSizeKey]).fileSize, video.size)
        XCTAssertNotNil(journal.files.localURL(for: poster))
        let whole = await journal.file(video)
        XCTAssertEqual(whole, file)
        // The clean footage is not kept.
        XCTAssertFalse(FileManager.default.fileExists(atPath: plain.path))

        // The entry bears the moment the filming began, whenever it is saved.
        let later = Instant(microseconds: a.microseconds + 90_000_000)
        let kept = await journal.save(EntryDraft(blobs: blobs, time: a), at: later, zone: TimeZone(identifier: "UTC")!)
        XCTAssertTrue(kept)
        journal.activate()
        try await eventually { journal.entries.count == 1 }
        let record = try XCTUnwrap(journal.entries.first).record
        XCTAssertEqual(record.time, RecordTime.seconds(a))
        XCTAssertEqual(record.created, RecordTime.seconds(later))
        XCTAssertEqual(record.blobs, blobs)
        journal.rest()

        // A story filmed and not kept leaves no file; the kept one's stay.
        let second = folder.appendingPathComponent("second.mov")
        try await Movie.make(at: second, width: 360, height: 640, frames: 12, sound: false)
        let again = await journal.addStory(plain: second, start: later, clock: clock, theme: Theme.named(nil))
        let dropped = try XCTUnwrap(again, journal.problem ?? "")
        XCTAssertNotEqual(dropped[0].hash, video.hash)
        XCTAssertNotNil(journal.files.localURL(for: dropped[0]))
        journal.forgetStory(in: dropped)
        try await eventually { journal.files.localURL(for: dropped[0]) == nil && journal.files.localURL(for: dropped[1]) == nil }
        journal.forgetStory(in: [BlobRef(hash: "a", type: "image/heic", size: 1, role: "photo")])        // a photo is not a story's
        XCTAssertNotNil(journal.files.localURL(for: video))
        XCTAssertNotNil(journal.files.localURL(for: poster))

        // A movie that cannot be read leaves a word of why, and nothing else.
        let broken = folder.appendingPathComponent("broken.mov")
        try Data("not a movie".utf8).write(to: broken)
        let none = await journal.addStory(plain: broken, start: a, clock: clock, theme: Theme.named(nil))
        XCTAssertNil(none)
        XCTAssertTrue(journal.problem?.hasPrefix("The story could not be written: ") == true, journal.problem ?? "")
        XCTAssertFalse(journal.problem?.contains("cannotRead") == true, "said in words, not in the code's")
        XCTAssertFalse(FileManager.default.fileExists(atPath: broken.path))
    }

    func testAVideoIsShownWithItsStillAndTheStillNotByItself() {
        let photo = BlobRef(hash: "a", type: "image/heic", size: 1, role: "photo")
        let still = BlobRef(hash: "p", type: "image/heic", size: 1, role: "poster")
        let video = BlobRef(hash: "v", type: "video/mp4", size: 9, role: "video", poster: "p")
        let old = BlobRef(hash: "o", type: "video/quicktime", size: 9, role: "video", poster: "q")
        let oldStill = BlobRef(hash: "q", type: "image/jpeg", size: 1, role: "photo")       // named by a video, whatever its role
        let alone = BlobRef(hash: "w", type: "video/mp4", size: 9, role: "video")
        let shown = [photo, video, still, old, oldStill, alone].shown
        XCTAssertEqual(shown.map(\.blob), [photo, video, old, alone])
        XCTAssertEqual(shown.map(\.poster), [nil, still, oldStill, nil])
        XCTAssertEqual(shown.map(\.isVideo), [false, true, true, true])
        // Taking a video out takes its still with it; a photo goes alone.
        XCTAssertEqual([photo, video, still].removing(video), [photo])
        XCTAssertEqual([photo, video, still].removing(photo), [video, still])
        XCTAssertTrue([BlobRef]().shown.isEmpty)
    }

    // MARK: Playing

    func testAStoryPlaysToItsEndAndStandsAtItsBeginningAgain() async throws {
        let movie = folder.appendingPathComponent("short.mov")
        try await Movie.make(at: movie, width: 360, height: 640, frames: 24, sound: false)
        let playback = StoryPlayback()
        playback.toggle()                                   // nothing is open: nothing happens
        XCTAssertFalse(playback.isPlaying)
        playback.open(movie)
        XCTAssertNotNil(playback.player)
        XCTAssertFalse(playback.isPlaying)
        playback.toggle()
        XCTAssertTrue(playback.isPlaying)
        try await eventually { playback.part > 0.2 }
        // A press stops it where it is, and another plays on.
        playback.toggle()
        XCTAssertFalse(playback.isPlaying)
        let stopped = playback.part
        XCTAssertGreaterThan(stopped, 0)
        playback.toggle()
        try await eventually { !playback.isPlaying }
        XCTAssertEqual(playback.part, 0)
        XCTAssertFalse(playback.hasFailed)
        // A file that is no movie says so.
        let nothing = folder.appendingPathComponent("nothing.mp4")
        try Data("not a movie".utf8).write(to: nothing)
        playback.open(nothing)
        playback.toggle()
        try await eventually { playback.hasFailed }
        XCTAssertFalse(playback.isPlaying)
        playback.close()
        XCTAssertNil(playback.player)
        XCTAssertFalse(playback.hasFailed)
    }

    // MARK: Helpers

    private func codec(of track: AVAssetTrack) async throws -> FourCharCode {
        let formats = try await track.load(.formatDescriptions)
        return CMFormatDescriptionGetMediaSubType(try XCTUnwrap(formats.first))
    }

    private func eventually(_ holds: @MainActor () -> Bool, file: StaticString = #filePath, line: UInt = #line) async throws {
        for _ in 0 ..< 400 {
            if holds() { return }
            try await Task.sleep(for: .milliseconds(10))
        }
        XCTFail("it never came to hold", file: file, line: line)
    }
}

/// A camera's frame of one colour, and what is seen of it.
private enum Frame {
    enum Seen: Equatable {
        case back, front, dark, other

        init(_ colour: (red: Int, green: Int, blue: Int)) {
            switch colour {
            case (150..., ..<90, ..<90): self = .back
            case (..<90, ..<90, 150...): self = .front
            case (..<30, ..<30, ..<30): self = .dark
            default: self = .other
            }
        }
    }

    /// - Parameter edge: how many columns at each side are green (seen only
    ///   where a frame is squeezed instead of cut).
    static func of(width: Int, height: Int, red: UInt8, green: UInt8, blue: UInt8, edge: Int = 0) throws -> CVPixelBuffer {
        var made: CVPixelBuffer?
        CVPixelBufferCreate(nil, width, height, kCVPixelFormatType_32BGRA, [
            kCVPixelBufferIOSurfacePropertiesKey: [String: Any](),
        ] as CFDictionary, &made)
        let buffer = try XCTUnwrap(made)
        CVPixelBufferLockBaseAddress(buffer, [])
        defer { CVPixelBufferUnlockBaseAddress(buffer, []) }
        let row = CVPixelBufferGetBytesPerRow(buffer)
        let base = try XCTUnwrap(CVPixelBufferGetBaseAddress(buffer)).assumingMemoryBound(to: UInt8.self)
        for y in 0 ..< height {
            for x in 0 ..< width {
                let at = y * row + x * 4, isEdge = x < edge || x >= width - edge
                (base[at], base[at + 1], base[at + 2], base[at + 3]) = isEdge ? (0, 255, 0, 255) : (blue, green, red, 255)
            }
        }
        return buffer
    }

    /// A grey frame in the format the phone's cameras hand over.
    static func camera(width: Int, height: Int, light: UInt8) throws -> CVPixelBuffer {
        var made: CVPixelBuffer?
        CVPixelBufferCreate(nil, width, height, kCVPixelFormatType_420YpCbCr8BiPlanarFullRange, [
            kCVPixelBufferIOSurfacePropertiesKey: [String: Any](),
        ] as CFDictionary, &made)
        let buffer = try XCTUnwrap(made)
        CVPixelBufferLockBaseAddress(buffer, [])
        defer { CVPixelBufferUnlockBaseAddress(buffer, []) }
        for (plane, value) in [(0, light), (1, 128)] {
            let size = CVPixelBufferGetBytesPerRowOfPlane(buffer, plane) * CVPixelBufferGetHeightOfPlane(buffer, plane)
            memset(try XCTUnwrap(CVPixelBufferGetBaseAddressOfPlane(buffer, plane)), Int32(value), size)
        }
        CVBufferSetAttachment(buffer, kCVImageBufferYCbCrMatrixKey, kCVImageBufferYCbCrMatrix_ITU_R_709_2, .shouldPropagate)
        return buffer
    }

    static func seen(in buffer: CVPixelBuffer, x: Int, y: Int) -> Seen {
        CVPixelBufferLockBaseAddress(buffer, .readOnly)
        defer { CVPixelBufferUnlockBaseAddress(buffer, .readOnly) }
        guard let base = CVPixelBufferGetBaseAddress(buffer)?.assumingMemoryBound(to: UInt8.self) else { return .other }
        let at = y * CVPixelBufferGetBytesPerRow(buffer) + x * 4
        return Seen((red: Int(base[at + 2]), green: Int(base[at + 1]), blue: Int(base[at])))
    }

    /// `count` samples of a tone, as a microphone hands them over.
    static func tone(at time: CMTime, count: Int, rate: Int) throws -> CMSampleBuffer {
        var described = AudioStreamBasicDescription(
            mSampleRate: Float64(rate), mFormatID: kAudioFormatLinearPCM,
            mFormatFlags: kLinearPCMFormatFlagIsSignedInteger | kLinearPCMFormatFlagIsPacked, mBytesPerPacket: 2, mFramesPerPacket: 1,
            mBytesPerFrame: 2, mChannelsPerFrame: 1, mBitsPerChannel: 16, mReserved: 0)
        var format: CMAudioFormatDescription?
        CMAudioFormatDescriptionCreate(
            allocator: nil, asbd: &described, layoutSize: 0, layout: nil, magicCookieSize: 0, magicCookie: nil, extensions: nil,
            formatDescriptionOut: &format)
        let wave = (0 ..< count).map { Int16(6000 * sin(Double($0) * 2 * .pi * 480 / Double(rate))) }
        var block: CMBlockBuffer?
        CMBlockBufferCreateWithMemoryBlock(
            allocator: nil, memoryBlock: nil, blockLength: count * 2, blockAllocator: nil, customBlockSource: nil, offsetToData: 0,
            dataLength: count * 2, flags: 0, blockBufferOut: &block)
        let data = try XCTUnwrap(block)
        wave.withUnsafeBytes { _ = CMBlockBufferReplaceDataBytes(with: $0.baseAddress!, blockBuffer: data, offsetIntoDestination: 0, dataLength: count * 2) }
        var sample: CMSampleBuffer?
        CMAudioSampleBufferCreateReadyWithPacketDescriptions(
            allocator: nil, dataBuffer: data, formatDescription: try XCTUnwrap(format), sampleCount: count,
            presentationTimeStamp: time, packetDescriptions: nil, sampleBufferOut: &sample)
        return try XCTUnwrap(sample)
    }
}

/// What both cameras and the microphone hand over at one moment.
private struct Pair: @unchecked Sendable {
    let back: CVPixelBuffer
    let front: CVPixelBuffer
    let sound: CMSampleBuffer?
}

/// How loud a movie's sound is, twenty times a second.
private enum Heard {
    static func loudness(of url: URL) throws -> [Float] {
        let file = try AVAudioFile(forReading: url)
        let buffer = try XCTUnwrap(AVAudioPCMBuffer(pcmFormat: file.processingFormat, frameCapacity: AVAudioFrameCount(file.length)))
        try file.read(into: buffer)
        let samples = try XCTUnwrap(buffer.floatChannelData)[0], part = Int(file.processingFormat.sampleRate / 20)
        return (0 ..< Int(buffer.frameLength) / part).map { at in
            let sum = (at * part ..< (at + 1) * part).reduce(Float(0)) { $0 + samples[$1] * samples[$1] }
            return (sum / Float(part)).squareRoot()
        }
    }
}

private final class Counter: @unchecked Sendable {
    private let lock = NSLock()
    private var pictures = 0, begun = false

    func count() { lock.withLock { pictures += 1 } }
    func begin() { lock.withLock { begun = true } }
    var counted: Int { lock.withLock { pictures } }
    var hasBegun: Bool { lock.withLock { begun } }
}

/// A disk with as much room as a test gives it.
private final class Room: @unchecked Sendable {
    private let lock = NSLock()
    private var left: Int64 = 100_000_000_000

    var bytes: Int64 {
        get { lock.withLock { left } }
        set { lock.withLock { left = newValue } }
    }
}

/// What the writer asked the band for.
@MainActor
private final class Asked {
    var readings: [StoryReading] = []
    var widths: Set<Int> = []
}

/// A picture's pixels, top row first.
private struct Pixels {
    let width: Int
    let height: Int
    private let bytes: [UInt8]

    init(_ image: CGImage) throws {
        width = image.width
        height = image.height
        var bytes = [UInt8](repeating: 0, count: image.width * image.height * 4)
        let space = try XCTUnwrap(CGColorSpace(name: CGColorSpace.sRGB))
        let drawn = bytes.withUnsafeMutableBytes { buffer -> Bool in
            guard let context = CGContext(
                data: buffer.baseAddress, width: image.width, height: image.height, bitsPerComponent: 8, bytesPerRow: image.width * 4,
                space: space, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)
            else { return false }
            context.draw(image, in: CGRect(x: 0, y: 0, width: image.width, height: image.height))
            return true
        }
        XCTAssertTrue(drawn)
        self.bytes = bytes
    }

    func alpha(x: Int, y: Int) -> Int { Int(bytes[(y * width + x) * 4 + 3]) }

    /// How light the pixel is, 0 ... 255 (the mean of its three colours).
    func light(x: Int, y: Int) -> Double {
        let at = (y * width + x) * 4
        return (Double(bytes[at]) + Double(bytes[at + 1]) + Double(bytes[at + 2])) / 3
    }

    func colour(x: Int, y: Int) -> (red: Int, green: Int, blue: Int) {
        let at = (y * width + x) * 4
        return (Int(bytes[at]), Int(bytes[at + 1]), Int(bytes[at + 2]))
    }

    func brightest(in frame: CGRect) -> Double {
        var most = 0.0
        for y in max(Int(frame.minY), 0) ..< min(Int(frame.maxY), height) {
            for x in max(Int(frame.minX), 0) ..< min(Int(frame.maxX), width) { most = max(most, light(x: x, y: y)) }
        }
        return most
    }
}

/// A made-up movie as a camera would leave it: frames of one colour, and a tone.
enum Movie {
    /// Waits, but not for ever, until the writer takes more.
    private static func ready(_ input: AVAssetWriterInput) async throws {
        for _ in 0 ..< 2000 where !input.isReadyForMoreMediaData { try await Task.sleep(for: .milliseconds(2)) }
        XCTAssertTrue(input.isReadyForMoreMediaData, "the writer never took more")
    }

    /// The colour of every frame, and how light that is.
    static let colour: (blue: UInt8, green: UInt8, red: UInt8) = (150, 120, 90)
    static let light = 120.0

    static func make(at url: URL, width: Int, height: Int, frames: Int, sound: Bool) async throws {
        let writer = try AVAssetWriter(outputURL: url, fileType: .mov)
        let picture = AVAssetWriterInput(mediaType: .video, outputSettings: [
            AVVideoCodecKey: AVVideoCodecType.h264, AVVideoWidthKey: width, AVVideoHeightKey: height,
        ])
        let adaptor = AVAssetWriterInputPixelBufferAdaptor(assetWriterInput: picture, sourcePixelBufferAttributes: [
            kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA, kCVPixelBufferWidthKey as String: width,
            kCVPixelBufferHeightKey as String: height,
        ])
        writer.add(picture)
        var tone: AVAssetWriterInput?
        if sound {
            let input = AVAssetWriterInput(mediaType: .audio, outputSettings: [
                AVFormatIDKey: kAudioFormatMPEG4AAC, AVSampleRateKey: 44_100, AVNumberOfChannelsKey: 1, AVEncoderBitRateKey: 64_000,
            ])
            writer.add(input)
            tone = input
        }
        // As a camera hands them over: in step, each as its moment comes.
        picture.expectsMediaDataInRealTime = true
        tone?.expectsMediaDataInRealTime = true
        XCTAssertTrue(writer.startWriting(), writer.error?.localizedDescription ?? "")
        writer.startSession(atSourceTime: .zero)
        let rate = 44_100
        var described = AudioStreamBasicDescription(
            mSampleRate: Float64(rate), mFormatID: kAudioFormatLinearPCM,
            mFormatFlags: kLinearPCMFormatFlagIsSignedInteger | kLinearPCMFormatFlagIsPacked, mBytesPerPacket: 2, mFramesPerPacket: 1,
            mBytesPerFrame: 2, mChannelsPerFrame: 1, mBitsPerChannel: 16, mReserved: 0)
        var format: CMAudioFormatDescription?
        CMAudioFormatDescriptionCreate(
            allocator: nil, asbd: &described, layoutSize: 0, layout: nil, magicCookieSize: 0, magicCookie: nil, extensions: nil,
            formatDescriptionOut: &format)
        var written = 0
        for frame in 0 ..< frames {
            try await ready(picture)
            var made: CVPixelBuffer?
            CVPixelBufferPoolCreatePixelBuffer(nil, try XCTUnwrap(adaptor.pixelBufferPool), &made)
            let buffer = try XCTUnwrap(made)
            CVPixelBufferLockBaseAddress(buffer, [])
            let row = CVPixelBufferGetBytesPerRow(buffer)
            let base = try XCTUnwrap(CVPixelBufferGetBaseAddress(buffer)).assumingMemoryBound(to: UInt8.self)
            for y in 0 ..< height {
                for x in 0 ..< width {
                    let at = y * row + x * 4
                    (base[at], base[at + 1], base[at + 2], base[at + 3]) = (colour.blue, colour.green, colour.red, 255)
                }
            }
            CVPixelBufferUnlockBaseAddress(buffer, [])
            XCTAssertTrue(adaptor.append(buffer, withPresentationTime: CMTime(value: CMTimeValue(frame), timescale: 30)))
            guard let tone else { continue }
            // The tone up to the end of this frame.
            let count = (frame + 1) * rate / 30 - written
            try await ready(tone)
            let wave = (0 ..< count).map { Int16(6000 * sin(Double(written + $0) * 2 * .pi * 440 / Double(rate))) }
            var block: CMBlockBuffer?
            CMBlockBufferCreateWithMemoryBlock(
                allocator: nil, memoryBlock: nil, blockLength: count * 2, blockAllocator: nil, customBlockSource: nil, offsetToData: 0,
                dataLength: count * 2, flags: 0, blockBufferOut: &block)
            let data = try XCTUnwrap(block)
            wave.withUnsafeBytes { _ = CMBlockBufferReplaceDataBytes(with: $0.baseAddress!, blockBuffer: data, offsetIntoDestination: 0, dataLength: count * 2) }
            var sample: CMSampleBuffer?
            CMAudioSampleBufferCreateReadyWithPacketDescriptions(
                allocator: nil, dataBuffer: data, formatDescription: try XCTUnwrap(format), sampleCount: count,
                presentationTimeStamp: CMTime(value: CMTimeValue(written), timescale: CMTimeScale(rate)), packetDescriptions: nil,
                sampleBufferOut: &sample)
            XCTAssertTrue(tone.append(try XCTUnwrap(sample)))
            written += count
        }
        picture.markAsFinished()
        tone?.markAsFinished()
        await writer.finishWriting()
        XCTAssertEqual(writer.status, .completed, writer.error?.localizedDescription ?? "")
    }
}
