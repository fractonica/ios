import AVFoundation
import XCTest
import FractonicaKit
import FractonicaRecords
@testable import Fractonica

/// The nodes as calls (docs/design/calls.md), with made-up cameras and a
/// clock the test sets: nothing rings, no camera and no microphone is used,
/// and the journal is one kept in memory.
@MainActor
final class CallTests: XCTestCase {
    private let clock = Catalogue.saros141
    private let a = Instant(unixSeconds: 1_791_460_800)!
    private let utc = TimeZone(identifier: "UTC")!
    private let noQuiet = QuietHours(isOn: false)

    private func nodes(_ count: Int) -> [HelionNode] { NodeAlarms.upcoming(clock, after: a, count: count, quiet: noQuiet, zone: utc) }
    private func moved(_ instant: Instant, _ seconds: Double) -> Instant { StoryFrame.moment(instant, after: seconds) }

    // MARK: How rare a node is

    func testANodeBearsTheLongestPeriodThatHasItThere() throws {
        // A longer period's start and Node fall on a Helion's own.
        for (rank, rarity) in [(NodeRank.nuclide, "epic"), (.delta, "epic"), (.gamma, "legendary"), (.beta, "mythic"), (.alpha, "cosmic")] {
            XCTAssertEqual(rank.rarity, rarity)
            let next = try clock.cycle(rank.unit.level, at: a).index + 1
            let points = try clock.points(rank.unit.level, index: next)
            for (kind, instant) in [(NodeKind.start, try XCTUnwrap(points.start)), (.node, try XCTUnwrap(points.node))] {
                let helion = try clock.cycle(.helion, at: instant)
                let own = kind == .start ? helion.start : try clock.points(of: helion).node
                XCTAssertEqual(own, instant, "\(rank) \(kind)")
                let node = try XCTUnwrap(NodeAlarms.node(clock, kind, at: instant))
                // An odd number of shorter periods each time: it may be a still longer one's too.
                for longer in NodeRank.allCases where longer != .helion {
                    let cycle = try clock.cycle(longer.unit.level, at: instant)
                    let isHere = (kind == .start ? cycle.start : try clock.points(of: cycle).node) == instant
                    let order = NodeRank.allCases
                    if order.firstIndex(of: longer)! > order.firstIndex(of: node.rank)! { XCTAssertFalse(isHere, "\(longer)") }
                    if longer == node.rank || longer == rank { XCTAssertTrue(isHere, "\(longer)") }
                }
            }
        }
        XCTAssertEqual(NodeRank.helion.rarity, "rare")
        // Over a Nuclide of nodes: exactly two of them are more than a Helion's.
        let many = nodes(154)
        XCTAssertEqual(many.filter { $0.rank != .helion }.count, 2)
        XCTAssertEqual(many[0].whatOfRank, "Begins")
        let nuclide = try XCTUnwrap(many.first { $0.rank != .helion && $0.kind == .node })
        XCTAssertEqual(nuclide.whatOfRank, "\(nuclide.rank.unit.name) Node")
        let begins = try XCTUnwrap(many.first { $0.rank != .helion && $0.kind == .start })
        XCTAssertEqual(begins.whatOfRank, "\(begins.rank.unit.name) begins")
    }

    /// It rings a Flavon before the node, a third of a minute: three were too
    /// early (the owner, 2026-12-23).
    func testANodeRingsForFourFlavons() throws {
        let node = nodes(1)[0]
        XCTAssertEqual(try clock.span(from: node.rings, to: node.ends).text(), "4λ")
        XCTAssertEqual(try clock.span(from: node.rings, to: node.instant).text(), "1λ")
        XCTAssertEqual(Double(node.instant.microseconds(since: node.rings)) / 1_000_000, 20.2, accuracy: 0.5)
        XCTAssertFalse(node.isRinging(at: moved(node.rings, -0.001)))
        XCTAssertTrue(node.isRinging(at: node.rings))
        XCTAssertFalse(node.isRinging(at: node.ends))
        XCTAssertEqual(NodeAlarms.ringing(clock, at: node.rings, quiet: noQuiet, zone: utc), node)
        XCTAssertEqual(NodeAlarms.ringing(clock, at: moved(node.ends, -0.001), quiet: noQuiet, zone: utc), node)
        XCTAssertNil(NodeAlarms.ringing(clock, at: node.ends, quiet: noQuiet, zone: utc))
        XCTAssertNil(NodeAlarms.ringing(clock, at: a, quiet: noQuiet, zone: utc))
        let four = nodes(4)
        XCTAssertEqual(NodeAlarms.rungOut(clock, from: a, to: four[2].ends, quiet: noQuiet, zone: utc), Array(four.prefix(3)))
        XCTAssertEqual(NodeAlarms.rungOut(clock, from: a, to: moved(four[0].ends, -1), quiet: noQuiet, zone: utc), [])
        // One rung to try it is no node of the clock.
        let test = try XCTUnwrap(NodeAlarms.madeUp(clock, ringing: a))
        XCTAssertEqual(test.rings, a)
        XCTAssertEqual(test.id, NodeAlarms.testID)
        XCTAssertEqual(test.what, "A test")
    }

    func testTheDistanceIsTheCores() throws {
        let node = nodes(1)[0]
        XCTAssertEqual(CallReading.distance(clock, to: node.instant, from: node.rings), "in 1λ")
        XCTAssertEqual(CallReading.distance(clock, to: node.instant, from: node.instant), "now")
        let after = try clock.instant(byStepping: .flavon, by: 3, from: node.instant)
        XCTAssertEqual(CallReading.distance(clock, to: node.instant, from: after), "3λ ago")
    }

    // MARK: The emoji and the sounds

    func testAnyEmojiOfTheTableCanBeDrawn() {
        XCTAssertEqual(EmojiCatalog.all.count, 1906)
        XCTAssertEqual(Set(EmojiCatalog.all).count, 1906)
        XCTAssertTrue(EmojiCatalog.all.contains("🌒"))
        XCTAssertTrue(EmojiCatalog.all.contains("#️⃣"))
        XCTAssertTrue(EmojiCatalog.all.allSatisfy { $0.count == 1 }, "each is one sign")
        XCTAssertTrue(EmojiCatalog.isDrawn("🌒"))
        XCTAssertTrue(EmojiCatalog.isDrawn("👩‍🚀"))
        XCTAssertFalse(EmojiCatalog.isDrawn("a"))
        XCTAssertFalse(EmojiCatalog.isDrawn("🌒🌒"))
        // Drawn from the whole table, not from one part of it.
        let drawn = Set((0 ..< 400).map { _ in EmojiCatalog.random() })
        XCTAssertGreaterThan(drawn.count, 300)
        XCTAssertTrue(drawn.isSubset(of: Set(EmojiCatalog.all)))
    }

    func testEverySoundIsInTheAppAndShortEnough() throws {
        // The app's own are always there; the owner's eleven where they were made (Tools/import-ringtones.swift).
        XCTAssertTrue(RingTone.shipped.isSuperset(of: RingTone.own))
        for tone in RingTone.shipped {
            let url = try XCTUnwrap(Bundle.main.url(forResource: tone.file, withExtension: nil), tone.file)
            let file = try AVAudioFile(forReading: url)
            let seconds = Double(file.length) / file.processingFormat.sampleRate
            XCTAssertLessThan(seconds, 30, "the system plays no longer one")
            XCTAssertGreaterThan(seconds, 15, "\(tone): it rings on, though the system plays it once")
        }
    }

    /// The first eleven Helions of a Nuclide have the first sound, the next
    /// eleven the second, and so on (the owner, 2026-12-22).
    func testEachZetaRingsWithASoundOfItsOwn() throws {
        let everything = Set(RingTone.allCases)
        XCTAssertEqual(RingTone.chosen.count, 11)
        XCTAssertEqual(RingTone.chosen + RingTone.own, RingTone.allCases)
        XCTAssertEqual((0 ..< 11).map { RingTone.of(group: $0, among: everything) }, RingTone.chosen)
        // Without the files the app's own ring in turn.
        XCTAssertEqual((0 ..< 5).map { RingTone.of(group: $0, among: Set(RingTone.own)) }, [.helion, .bell, .marimba, .pulse, .helion])
        // ALARMS lists the seven, with the Helions the core puts in each.
        let groups = RingGroup.all(clock, at: a)
        XCTAssertEqual(groups.map(\.first), ["1η", "12η", "23η", "34η", "45η", "56η", "67η"])
        XCTAssertEqual(groups.map(\.last), ["11η", "22η", "33η", "44η", "55η", "66η", "77η"])
        // Every node of a Nuclide, its start and its Node, has the sound of its Helion.
        let nuclide = try clock.cycle(.nuclide, at: a)
        let before = try clock.instant(byStepping: .flavon, by: -4, from: nuclide.start)
        let all = NodeAlarms.upcoming(clock, after: before, count: 156, quiet: noQuiet, zone: utc)
            .filter { $0.instant >= nuclide.start && $0.instant < nuclide.end }
        XCTAssertEqual(all.count, 154)
        for node in all {
            let number = try clock.date(at: node.instant).eta
            XCTAssertEqual(node.group, (number - 1) / 11, node.title)
            XCTAssertEqual(node.tone, RingTone.of(group: node.group))
        }
        XCTAssertEqual(try XCTUnwrap(NodeAlarms.madeUp(clock, ringing: a)).group, 3, "34η: a test rings as a node of its Helion")
    }

    func testWhatAnEarlierVersionKeptStillHolds() throws {
        let old = #"{"isOn":true,"quiet":{"isOn":false,"from":22,"to":6}}"#
        let read = try JSONDecoder().decode(AlarmSettings.self, from: Data(old.utf8))
        XCTAssertEqual(read, AlarmSettings(isOn: true, quiet: QuietHours(isOn: false, from: 22, to: 6)))
        XCTAssertTrue(read.tellsEvents, "the events are told of unless switched off")
        let kept = AlarmSettings(isOn: true, quiet: QuietHours(isOn: true, from: 1, to: 2), tellsEvents: false)
        XCTAssertEqual(try JSONDecoder().decode(AlarmSettings.self, from: JSONEncoder().encode(kept)), kept)
        let chosen = #"{"isOn":true,"tone":"marimba"}"#
        XCTAssertEqual(try JSONDecoder().decode(AlarmSettings.self, from: Data(chosen.utf8)), AlarmSettings(isOn: true))
    }

    // MARK: One call

    func testAnAnsweredCallFilmsUntilItIsHungUpAndWritesItsEntry() async throws {
        let world = MadeWorld(now: nodes(1)[0].rings)
        let call = world.session(nodes(1)[0])
        call.open(.ringing)
        XCTAssertEqual(call.phase, .ringing)
        XCTAssertTrue(world.isRinging)
        // The cameras run from the first ring, and nobody is asked for them.
        try await eventually { call.isPictureKnown }
        XCTAssertEqual(world.cameras.asked, [false])
        call.answer()
        XCTAssertFalse(world.isRinging)
        XCTAssertEqual(call.phase, .filming)
        XCTAssertEqual(world.taken, [.answered])
        try await eventually { call.isFilming }
        // A second answer changes nothing.
        call.answer()
        call.decline()
        call.hangUp()
        try await eventually { world.over.count == 1 }
        XCTAssertEqual(world.over, [.answered])
        XCTAssertEqual(call.phase, .ended(.answered))
        let entry = try XCTUnwrap(world.entries.first)
        XCTAssertEqual(world.entries.count, 1)
        XCTAssertEqual(entry.outcome, .answered)
        XCTAssertEqual(entry.emoji, "🌒")
        XCTAssertEqual(entry.node, nodes(1)[0])
        XCTAssertEqual(entry.blobs.map(\.name), ["reel", nil])
        XCTAssertEqual(world.cameras.stops, 1)
        XCTAssertFalse(FileManager.default.fileExists(atPath: world.cameras.url.path), "the clean footage is not kept")
    }

    func testPhotosTakenWhileItFilmsFollowTheStory() async throws {
        let world = MadeWorld(now: nodes(1)[0].rings)
        let call = world.session(nodes(1)[0])
        call.open(.answered)
        await call.takePhoto(.back)
        XCTAssertTrue(call.photos.isEmpty, "nothing is filmed yet")
        try await eventually { call.isFilming }
        await call.takePhoto(.back)
        await call.takePhoto(.front)
        XCTAssertEqual(call.photos.map(\.side), [.back, .front])
        call.hangUp()
        try await eventually { world.entries.count == 1 }
        XCTAssertEqual(world.entries[0].blobs.map(\.name), ["reel", nil, "back", "front"])
    }

    /// It films from the pick-up on, and until it is hung up, for a Preon at the longest (the owner, 2026-12-26).
    func testAnAnsweredCallFilmsAtOnceAndEndsOnlyWhenItIsHungUp() async throws {
        let node = nodes(1)[0]
        let world = MadeWorld(now: node.rings)
        let call = world.session(node)
        XCTAssertNil(call.balance(at: node.instant), "nothing is filmed yet")
        call.open(.answered)
        try await eventually { call.isFilming }
        let longest = try XCTUnwrap(world.cameras.lasts)(.now)
        XCTAssertEqual(longest, StoryFilming.longest(clock, from: node.rings), accuracy: 2)
        XCTAssertGreaterThan(longest, 24 * StoryFilming.flavon(clock, from: node.rings))
        // The ring round the button: half full at the node, full once the node is in the middle.
        let began = try XCTUnwrap(call.began)
        XCTAssertEqual(Double(began.microseconds(since: node.rings)) / 1_000_000, 0, accuracy: 2)
        XCTAssertEqual(try XCTUnwrap(call.balance(at: began)), 0)
        XCTAssertEqual(try XCTUnwrap(call.balance(at: node.instant)), 0.5, accuracy: 1e-6)
        XCTAssertEqual(try XCTUnwrap(call.balance(at: moved(node.instant, 21))), 1)
        // While its cameras film, so does it.
        world.now = moved(node.instant, 3_600)
        try await Task.sleep(for: .milliseconds(50))
        XCTAssertEqual(call.phase, .filming)
        XCTAssertTrue(call.isFilming)
        XCTAssertEqual(call.balance(at: world.now), 1)
        call.hangUp()
        try await eventually { world.entries.count == 1 }

        // Begun after the node, it has no node to stand in its middle.
        world.now = moved(node.instant, 5)
        let late = world.session(node)
        late.open(.answered)
        try await eventually { late.isFilming }
        XCTAssertNil(late.balance(at: world.now))
        late.hangUp()
        try await eventually { world.entries.count == 2 }
    }

    /// The system may ring an alarm late on a locked phone: its Answer films.
    func testAnAlarmAnsweredLateStillFilms() async throws {
        let node = nodes(1)[0]
        let world = MadeWorld(now: moved(node.ends, 30))
        XCTAssertLessThan(world.now, node.closes)
        let calls = await world.model(clock, zone: utc)
        RingingPresses.pressed(.init(node: node.instant.microseconds, kind: node.kind, answers: true))
        let call = try XCTUnwrap(calls.session)
        XCTAssertEqual(call.phase, .filming)
        try await eventually { call.isFilming }
        XCTAssertNotNil((call.cameras as? MadeCameras)?.lasts)
        call.hangUp()
        try await eventually { world.entries.map(\.outcome) == [.answered] && calls.session == nil }
        // Later than a Preon after the node it does not.
        world.now = moved(nodes(2)[1].closes, 1)
        RingingPresses.pressed(.init(node: nodes(2)[1].instant.microseconds, kind: nodes(2)[1].kind, answers: true))
        XCTAssertNil(calls.session)
        RingingPresses.take = nil
    }

    /// Nobody looks at a muted call: its film ends a Flavon after the node, as the first app's did.
    func testAMutedCallEndsByItselfAFlavonAfterTheNode() async throws {
        let node = nodes(1)[0]
        let world = MadeWorld(now: node.rings)
        let call = world.session(node)
        call.open(.ringing)
        call.mute()
        XCTAssertTrue(call.isMuted)
        XCTAssertFalse(world.isRinging)
        try await eventually { call.isFilming }
        let flavon = StoryFilming.flavon(clock, from: node.instant), lead = Double(node.instant.microseconds(since: node.rings)) / 1_000_000
        XCTAssertEqual(call.mutedLength(node.rings), lead + flavon, accuracy: 1e-5)
        XCTAssertEqual(call.mutedLength(moved(node.instant, 7)), flavon, accuracy: 0.3, "a Flavon's length varies a little")
        // It is reckoned from the first frame, wherever it falls.
        let lasts = try XCTUnwrap(world.cameras.lasts)
        XCTAssertEqual(lasts(moved(.now, 5)), lead + flavon - 5, accuracy: 0.5)
        world.cameras.stopFilming()
        try await eventually { world.entries.count == 1 }
        XCTAssertEqual(world.entries[0].outcome, .muted)
        XCTAssertEqual(world.taken, [.muted])
    }

    func testADeclinedCallKeepsAPhotoFromEachCamera() async throws {
        let world = MadeWorld(now: nodes(1)[0].rings)
        let call = world.session(nodes(1)[0])
        call.open(.ringing)
        call.decline()
        XCTAssertEqual(call.phase, .ended(.declined))
        XCTAssertFalse(world.isRinging)
        try await eventually { world.over == [.declined] }
        XCTAssertEqual(world.entries.map(\.outcome), [.declined])
        XCTAssertEqual(world.entries[0].blobs.map(\.name), ["front", "back"])
        XCTAssertFalse(world.cameras.hasFilmed)
    }

    func testACallNobodyTakesRingsOut() async throws {
        let node = nodes(1)[0]
        let world = MadeWorld(now: moved(node.ends, -0.05))
        let call = world.session(node)
        call.open(.ringing)
        XCTAssertEqual(call.phase, .ringing)
        world.now = node.ends
        try await eventually { world.over == [.missed] }
        XCTAssertEqual(call.phase, .ended(.missed))
        XCTAssertFalse(world.isRinging)
        XCTAssertTrue(world.taken.isEmpty)
        XCTAssertTrue(world.entries.isEmpty, "the missed calls are written together (CallModel)")
        // Pressed on the alarm long after it rang out: the same.
        world.now = node.closes
        let late = world.session(node)
        late.open(.answered)
        XCTAssertEqual(late.phase, .ended(.missed))
    }

    func testACallHungUpAtOnceStillWritesItsEntry() async throws {
        let world = MadeWorld(now: nodes(1)[0].rings, settle: 60)
        let call = world.session(nodes(1)[0])
        call.open(.answered)
        call.hangUp()
        try await eventually { world.entries.count == 1 }
        XCTAssertEqual(world.entries[0].outcome, .answered)
        XCTAssertTrue(world.entries[0].blobs.isEmpty)
        XCTAssertFalse(world.cameras.hasFilmed)
    }

    func testWithoutACameraTheEntryIsWrittenWithoutAFilm() async throws {
        for picture in [CallPicture.none, .refused] {
            let world = MadeWorld(now: nodes(1)[0].rings)
            world.cameras.picture = picture
            let call = world.session(nodes(1)[0])
            call.open(.answered)
            try await eventually { call.isPictureKnown }
            XCTAssertEqual(call.picture, picture)
            XCTAssertNotNil(CallReading.said(call))
            try await Task.sleep(for: .milliseconds(50))
            XCTAssertEqual(call.phase, .filming, "it goes on until it is hung up")
            call.hangUp()
            try await eventually { world.entries.count == 1 }
            XCTAssertTrue(world.entries[0].blobs.isEmpty)
        }
    }

    func testTheCamerasAreAskedForWhenItIsPickedUp() async throws {
        let world = MadeWorld(now: nodes(1)[0].rings)
        world.cameras.wasAsked = false
        let call = world.session(nodes(1)[0])
        call.open(.ringing)
        try await eventually { world.cameras.asked == [false] }
        try await Task.sleep(for: .milliseconds(30))
        XCTAssertFalse(call.isPictureKnown)
        call.answer()
        try await eventually { call.isFilming }
        XCTAssertEqual(world.cameras.asked, [false, true])
        call.hangUp()
        try await eventually { world.entries.count == 1 }
    }

    func testAFilmThatMakesNoStoryIsKeptAsItIs() async throws {
        let world = MadeWorld(now: nodes(1)[0].rings)
        world.writes = false
        let call = world.session(nodes(1)[0])
        call.open(.answered)
        try await eventually { call.isFilming }
        call.hangUp()
        try await eventually { world.entries.count == 1 }
        XCTAssertEqual(world.tries, 2, "it is tried once more first")
        XCTAssertEqual(world.entries[0].blobs.map(\.type), ["video/quicktime"])
    }

    /// Held while its story is written, a call is let go at once, though the
    /// writing hangs: no entry, no film, nothing for the next launch.
    func testACallIsLetGoWhileItsStoryIsWritten() async throws {
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("fx-shelf-\(UUID().uuidString)")
        defer { try? FileManager.default.removeItem(at: folder) }
        let world = MadeWorld(now: nodes(1)[0].rings)
        (world.shelf, world.isStuck) = (CallShelf(folder: folder), true)
        let call = world.session(nodes(1)[0])
        call.open(.answered)
        try await eventually { call.isFilming }
        await call.takePhoto(.back)
        call.discard()
        XCTAssertEqual(call.phase, .filming, "only a story that is written is let go")
        call.hangUp()
        try await eventually { world.tries == 1 }
        XCTAssertEqual(world.shelf.waiting(clock).count, 1)
        call.discard()
        XCTAssertEqual(world.over, [nil])
        XCTAssertEqual(try FileManager.default.contentsOfDirectory(atPath: folder.path), [])
        call.discard()
        XCTAssertEqual(world.over.count, 1)
        // The writing comes to its end after all: what it made is dropped.
        world.isStuck = false
        try await eventually { world.dropped == ["1", "2"] }
        XCTAssertEqual(world.tries, 1)
        XCTAssertTrue(world.entries.isEmpty)
        XCTAssertEqual(world.over.count, 1)
    }

    func testAnEntryThatCouldNotBeKeptIsTriedAgainOrDropped() async throws {
        let world = MadeWorld(now: nodes(1)[0].rings)
        world.keeps = false
        let call = world.session(nodes(1)[0])
        call.open(.answered)
        try await eventually { call.isFilming }
        await call.takePhoto(.back)
        call.hangUp()
        try await eventually { call.phase == .failed }
        XCTAssertTrue(world.over.isEmpty, "the call stays on screen and says so")
        world.keeps = true
        call.again()
        try await eventually { world.over == [.answered] }
        // The film was not written twice, and nothing of it is lost.
        XCTAssertEqual(world.tries, 1)
        XCTAssertEqual(world.entries.map { $0.blobs.map(\.name) }, [["reel", nil, "back"]])

        world.keeps = false
        let other = world.session(nodes(1)[0])
        other.open(.declined)
        try await eventually { other.phase == .failed }
        other.giveUp()
        XCTAssertEqual(world.over, [.answered, nil])
        XCTAssertEqual(world.entries.count, 1)
    }

    // MARK: All of them

    func testInFrontTheAppRingsANodeItselfAndOnce() async throws {
        let node = nodes(1)[0]
        let world = MadeWorld(now: a)
        let calls = await world.model(clock, zone: utc)
        calls.activate()
        try await eventually { world.alarms?.next == node }
        XCTAssertTrue(calls.hushes(node.id), "the app rings it, and not its notification")
        XCTAssertNil(calls.session)
        world.now = node.rings
        calls.look()
        let call = try XCTUnwrap(calls.session)
        XCTAssertEqual(call.node, node)
        XCTAssertTrue(world.isRinging)
        // Another look opens no second one.
        calls.look()
        XCTAssertEqual(calls.session?.id, call.id)
        call.answer()
        XCTAssertEqual(calls.log[node]?.outcome, .answered)
        try await eventually { call.isFilming }
        call.hangUp()
        try await eventually { calls.session == nil }
        XCTAssertEqual(world.shown, 1, "the journal shows it")
        calls.look()
        XCTAssertNil(calls.session, "it was taken")
        world.now = node.ends
        calls.sweepMissed()
        try await Task.sleep(for: .milliseconds(50))
        XCTAssertEqual(world.entries.map(\.outcome), [.answered])
        calls.rest()
        XCTAssertFalse(calls.hushes(node.id))
    }

    func testACallWaitsForAStoryThatIsFilmed() async throws {
        let node = nodes(1)[0]
        let world = MadeWorld(now: a)
        let calls = await world.model(clock, zone: utc)
        calls.activate()
        try await eventually { world.alarms?.next == node }
        world.isBusy = true
        world.now = moved(node.rings, 1)
        calls.look()
        XCTAssertNil(calls.session)
        // The cameras are free again while it still rings.
        world.isBusy = false
        calls.look()
        let call = try XCTUnwrap(calls.session)
        call.decline()
        try await eventually { calls.session == nil }
        // Or they are not: the person was filming at the node, and missed nothing.
        let second = nodes(2)[1]
        world.isBusy = true
        world.now = second.rings
        calls.look()
        world.now = second.ends
        world.isBusy = false
        calls.look()
        try await Task.sleep(for: .milliseconds(50))
        XCTAssertNil(calls.session)
        XCTAssertEqual(world.entries.map(\.outcome), [.declined])
        calls.rest()
    }

    func testWhatRangOutWhileTheAppWasAwayIsWrittenAsMissed() async throws {
        let four = nodes(4)
        let world = MadeWorld(now: a)
        let calls = await world.model(clock, zone: utc)
        calls.activate()
        try await eventually { calls.log.since == a }
        calls.rest()
        // Another device took the second; the fourth still rings.
        world.captured = [four[1].instant]
        world.now = moved(four[3].rings, 2)
        calls.activate()
        try await eventually { world.entries.count == 2 && calls.session != nil }
        XCTAssertEqual(calls.session?.node, four[3])
        XCTAssertEqual(world.entries.map(\.node), [four[0], four[2]])
        XCTAssertEqual(Set(world.entries.map(\.outcome)), [.missed])
        XCTAssertEqual(Set(world.entries.map(\.emoji)), ["🔴"])
        XCTAssertTrue(world.entries.allSatisfy(\.blobs.isEmpty))
        calls.session?.decline()
        try await eventually { calls.session == nil }
        // Nothing is written twice.
        calls.sweepMissed()
        try await Task.sleep(for: .milliseconds(50))
        XCTAssertEqual(world.entries.count, 3)
        // Switched off and on again, what rang before is no longer looked for.
        world.now = moved(nodes(8)[7].ends, 1)
        calls.beginAnew()
        calls.sweepMissed()
        try await Task.sleep(for: .milliseconds(50))
        XCTAssertEqual(world.entries.count, 3)
        calls.rest()
    }

    func testACallTheAppDidNotComeToWriteIsWrittenAtTheNextLaunch() async throws {
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("fx-shelf-\(UUID().uuidString)")
        defer { try? FileManager.default.removeItem(at: folder) }
        let node = nodes(1)[0]
        // Hung up, and the app is ended while the story is being made.
        let ended = MadeWorld(now: node.rings)
        (ended.shelf, ended.isStuck) = (CallShelf(folder: folder), true)
        let calls = await ended.model(clock, zone: utc)
        XCTAssertTrue(calls.open(node, .answered))
        let call = try XCTUnwrap(calls.session), emoji = call.emoji
        try await eventually { call.isFilming }
        await call.takePhoto(.front)
        call.hangUp()
        try await eventually { ended.tries == 1 }
        XCTAssertEqual(ended.entries.count, 0)

        // The next launch, long after the node.
        let next = MadeWorld(now: moved(node.ends, 50_000))
        next.shelf = CallShelf(folder: folder)
        XCTAssertEqual(next.shelf.waiting(clock).count, 1)
        let again = await next.model(clock, zone: utc)
        again.activate()
        try await eventually { next.entries.contains { $0.node == node } }
        let entry = try XCTUnwrap(next.entries.first { $0.node == node })
        XCTAssertEqual(entry.outcome, .answered)
        XCTAssertEqual(entry.emoji, emoji)
        XCTAssertEqual(entry.blobs.map(\.name), ["reel", nil, "front"])
        XCTAssertEqual(next.films, ["film"], "the very film")
        try await eventually { again.session == nil }
        XCTAssertEqual(next.shelf.waiting(clock).count, 0)
        XCTAssertEqual(try FileManager.default.contentsOfDirectory(atPath: folder.path), [])
        ended.isStuck = false
    }

    func testAnAlarmPressedWhileTheLastCallIsWrittenWaitsForIt() async throws {
        let two = nodes(2)
        let world = MadeWorld(now: two[0].rings)
        world.isStuck = true
        let calls = await world.model(clock, zone: utc)
        calls.open(two[0], .answered)
        let first = try XCTUnwrap(calls.session)
        try await eventually { first.isFilming }
        first.hangUp()
        try await eventually { world.tries == 1 }
        world.now = two[1].rings
        RingingPresses.take?(.init(node: two[1].instant.microseconds, kind: two[1].kind, answers: true))
        XCTAssertEqual(calls.session?.id, first.id)
        world.isStuck = false
        try await eventually { calls.session?.node == two[1] }
        let second = try XCTUnwrap(calls.session)
        XCTAssertEqual(second.phase, .filming, "it was answered on the alarm")
        try await eventually { second.isFilming }
        second.hangUp()
        try await eventually { world.entries.count == 2 }
        XCTAssertEqual(world.entries.map(\.node), two)
    }

    func testOnlyOneDeviceWritesWhatWasMissed() async throws {
        let world = MadeWorld(now: a)
        world.writesMissed = false
        let calls = await world.model(clock, zone: utc)
        calls.activate()
        try await eventually { calls.log.since == a }
        world.now = nodes(3)[2].instant
        calls.sweepMissed()
        try await Task.sleep(for: .milliseconds(50))
        XCTAssertTrue(world.entries.isEmpty)
        calls.rest()
    }

    func testAPressedAlarmOpensItsCallWhileItRings() async throws {
        let node = nodes(1)[0]
        let world = MadeWorld(now: moved(node.rings, 3))
        let calls = await world.model(clock, zone: utc)
        // A notification says only which node: the call rings on in the app.
        calls.open(alarmAt: node.instant.microseconds, node.kind)
        let call = try XCTUnwrap(calls.session)
        XCTAssertEqual(call.phase, .ringing)
        // The alarm's own Answer, a moment later, answers that same call.
        RingingPresses.pressed(.init(node: node.instant.microseconds, kind: node.kind, answers: true))
        XCTAssertEqual(calls.session?.id, call.id)
        XCTAssertEqual(call.phase, .filming)
        // The decline the system sends with an answer is none.
        RingingPresses.pressed(.init(node: node.instant.microseconds, kind: node.kind, answers: false))
        XCTAssertFalse(RingingPresses.isDeclining(node))
        call.hangUp()
        try await eventually { calls.session == nil }
        // Pressed once more, long after: the journal, where its entry is.
        world.now = moved(node.ends, 60)
        let shown = world.shown
        calls.open(alarmAt: node.instant.microseconds, node.kind)
        XCTAssertNil(calls.session)
        XCTAssertEqual(world.shown, shown + 1)
        RingingPresses.take = nil
    }

    func testADeclineOnTheAlarmDeclinesTheCall() async throws {
        let node = nodes(1)[0]
        let world = MadeWorld(now: moved(node.rings, 3))
        let calls = await world.model(clock, zone: utc)
        // Another test's answer of the same node is not to outweigh it.
        let other = nodes(3)[2]
        world.now = moved(other.rings, 3)
        RingingPresses.pressed(.init(node: other.instant.microseconds, kind: other.kind, answers: false))
        XCTAssertTrue(RingingPresses.isDeclining(other))
        calls.activate()
        try await eventually { world.alarms?.rings == true }
        calls.look()
        XCTAssertNil(calls.session, "it is not rung again while the decline waits to be sure")
        try await eventually { world.entries.contains { $0.node == other } }
        XCTAssertEqual(world.entries.first { $0.node == other }?.outcome, .declined)
        calls.rest()
        RingingPresses.take = nil
    }

    func testADeclineGivesWayToAnAnswer() {
        var rule = PressRule()
        XCTAssertTrue(rule.declines("one", at: 0))
        rule.outweigh("one", at: 0)
        XCTAssertFalse(rule.declines("one", at: 60))
        XCTAssertTrue(rule.declines("two", at: 60))
        XCTAssertTrue(rule.declines("one", at: 121))
    }

    func testTheLogKeepsWhatBecameOfTheLatestCalls() {
        var log = CallLog(keeps: false)
        let many = nodes(130)
        XCTAssertNil(log.since)
        for node in many { log.mark(node, .answered) }
        XCTAssertNil(log[many[0]], "the oldest are let go")
        XCTAssertEqual(log[many[129]], CallLog.Mark(outcome: .answered, node: many[129].instant.microseconds))
        log.mark(NodeAlarms.madeUp(clock, ringing: a)!, .answered)
        XCTAssertNil(log[NodeAlarms.madeUp(clock, ringing: a)!], "a test is not a node")
    }

    // MARK: The system's alarms

    func testTheNextNodesRingAsAlarmsAndTheOthersAsNotifications() async throws {
        let ringing = MemoryRingingAlarms(permission: .notAsked), centre = MemoryAlarmCentre()
        let alarms = AlarmModel(clock: clock, centre: centre, ringing: ringing, asCalls: true, keeps: false)
        var askedToFilm = 0
        alarms.askToFilm = { askedToFilm += 1 }
        await alarms.setQuiet(noQuiet, now: a, zone: utc)
        await alarms.setOn(true, now: a, zone: utc)
        let asked = await ringing.asked
        XCTAssertEqual([asked, askedToFilm], [1, 1], "all is asked when the alarms are switched on")
        XCTAssertTrue(alarms.ringsAsAlarms)
        let all = nodes(32)
        var set = await ringing.alarms.map(\.id), waiting = await centre.alarms.filter { !$0.isEvent }.map(\.id)
        XCTAssertEqual(set, all.prefix(8).map(\.id))
        XCTAssertEqual(Set(waiting), Set(all.dropFirst(8).map(\.id)))
        let tones = await ringing.alarms.map(\.tone)
        XCTAssertEqual(tones, all.prefix(8).map(\.tone), "each with the sound of its Helion")
        let later = await centre.alarms.filter { !$0.isEvent }.map(\.tone)
        XCTAssertEqual(Set(later), Set(all.dropFirst(8).map(\.tone)))
        XCTAssertGreaterThan(Set(later).count, 1)
        // In front, the app takes back what rings next, just before it does.
        alarms.isInFront = true
        await alarms.refill(now: moved(all[0].rings, -10), zone: utc)
        set = await ringing.alarms.map(\.id)
        XCTAssertEqual(set, all[1 ..< 8].map(\.id))
        // Left meanwhile, the system rings it after all.
        alarms.isInFront = false
        await alarms.refill(now: moved(all[0].rings, -8), zone: utc)
        set = await ringing.alarms.map(\.id)
        XCTAssertEqual(set, all.prefix(8).map(\.id))
        // One rung to hear it is an alarm too.
        await alarms.test(now: a, zone: utc)
        set = await ringing.alarms.map(\.id)
        XCTAssertEqual(set.last, NodeAlarms.testID)
        XCTAssertEqual(alarms.tried?.rings, try clock.instant(byStepping: .flavon, by: 1, from: a))
        await alarms.setOn(false, now: a, zone: utc)
        waiting = await centre.alarms.map(\.id)
        XCTAssertTrue(waiting.isEmpty)
        // Each has one name for the system, always the same.
        XCTAssertEqual(NodeAlarms.ringingID(all[0].id), NodeAlarms.ringingID(all[0].id))
        XCTAssertEqual(Set(all.map { NodeAlarms.ringingID($0.id) }).count, 32)
    }

    func testAlarmsRefusedStillComeAsNotifications() async {
        let alarms = AlarmModel(
            clock: clock, centre: MemoryAlarmCentre(), ringing: MemoryRingingAlarms(permission: .notAsked, answer: .refused), asCalls: true,
            keeps: false)
        await alarms.setOn(true, now: a, zone: utc)
        XCTAssertFalse(alarms.ringsAsAlarms)
        XCTAssertTrue(alarms.rings)
        XCTAssertEqual(alarms.queued, 32)
        func read(_ ringing: RingingPermission?, _ permission: AlarmPermission) -> AlarmsReading {
            AlarmsReading.read(
                settings: AlarmSettings(isOn: true), permission: permission, next: nil, queued: 0, testLead: nil, ringing: ringing,
                clock: clock, now: a, mode: .pure)
        }
        XCTAssertNil(read(nil, .allowed).how, "a Mac does not call")
        XCTAssertTrue(read(.notAsked, .allowed).canAllowRinging)
        XCTAssertFalse(read(.refused, .allowed).canAllowRinging)
        XCTAssertEqual(read(.allowed, .refused).state, "ON", "the alarms ring without the notifications")
        XCTAssertEqual(read(.refused, .refused).state, "REFUSED")
        XCTAssertTrue(read(.allowed, .allowed).what.hasPrefix("A call 1λ before each Helion begins"))
    }

    // MARK: The entry

    func testTheEntryOfACallIsTheOldJournals() async throws {
        let journal = JournalModel(source: .empty, now: a)
        let node = try XCTUnwrap(nodes(154).first { $0.rank != .helion })
        let now = moved(node.instant, 60)
        for outcome in CallOutcome.allCases {
            let kept = await journal.keep(CallEntry(node: node, outcome: outcome, emoji: "🦑"), at: now, zone: utc)
            XCTAssertTrue(kept)
        }
        journal.activate()
        try await eventually { journal.entries.count == CallOutcome.allCases.count }
        for stored in journal.entries {
            let record = stored.record
            let capture = try XCTUnwrap(record.data["capture"]?.object), outcome = try XCTUnwrap(capture["outcome"]?.string)
            // It stands at the node, not where it was filmed.
            XCTAssertEqual(record.time, RecordTime.seconds(node.instant))
            XCTAssertEqual(capture["at"]?.number, record.time)
            XCTAssertEqual(record.created, RecordTime.seconds(now))
            XCTAssertEqual(record.data["title"]?.string, outcome.capitalized)
            XCTAssertEqual(record.data["emoji"]?.string, "🦑")
            XCTAssertEqual(record.data["markdown"]?.string, "")
            XCTAssertEqual(Set(capture.keys), ["at", "level", "boundary", "rarity", "outcome"])
            XCTAssertEqual(capture["level"]?.string, node.rank.rawValue)
            XCTAssertEqual(capture["boundary"]?.string, node.kind.rawValue)
            XCTAssertEqual(capture["rarity"]?.string, outcome == "missed" ? "common" : "epic")
        }
        let captured = await journal.captured(since: a)
        XCTAssertEqual(captured, Array(repeating: node.instant, count: CallOutcome.allCases.count))
        let later = await journal.captured(since: moved(node.instant, 1))
        XCTAssertTrue(later.isEmpty)
        // One rung to try it is written, and says nothing of a node.
        let test = try XCTUnwrap(NodeAlarms.madeUp(clock, ringing: a))
        _ = await journal.keep(CallEntry(node: test, outcome: .answered, emoji: "🦑"), at: now, zone: utc)
        try await eventually { journal.entries.count == CallOutcome.allCases.count + 1 }
        XCTAssertNil(journal.entries.first { $0.time == RecordTime.seconds(test.instant) }?.record.data["capture"])
        journal.rest()
    }

    func testAPinnedLaunchCanRingACallThatStandsStillUntilItDoes() {
        let model = AppModel(arguments: LaunchArguments(["--t", "1791460800", "--zone", "UTC", "--call", "ring", "--journal", "empty"]))
        XCTAssertEqual(model.pinnedCall, nodes(1)[0])
        XCTAssertGreaterThanOrEqual(model.callNow, nodes(1)[0].rings)
        XCTAssertLessThan(model.callNow, nodes(1)[0].instant)
        XCTAssertFalse(model.calls.hushes(nodes(1)[0].id))
        XCTAssertFalse(model.alarms.reachesSystem)
        XCTAssertNil(LaunchArguments(["--call", "loud"]).call)
        // Without it a frozen moment stands still for the calls too.
        XCTAssertEqual(AppModel(arguments: LaunchArguments(["--t", "1791460800"])).callNow, a)
        XCTAssertNil(AppModel().pinnedCall)
    }

    /// Waits until `holds` does.
    private func eventually(_ holds: @MainActor () -> Bool, file: StaticString = #filePath, line: UInt = #line) async throws {
        for _ in 0 ..< 1_000 {
            if holds() { return }
            try await Task.sleep(for: .milliseconds(10))
        }
        XCTFail("it never came to hold", file: file, line: line)
    }
}

/// Cameras that film nothing: they answer as a test tells them to.
@MainActor
final class MadeCameras: CallCameras {
    let stage = StoryStage()
    let offers = StoryCameras.allCases
    var picture = CallPicture.ready
    /// Whether the person was asked for the cameras before.
    var wasAsked = true
    private(set) var asked: [Bool] = []
    private(set) var hasFilmed = false
    private(set) var lasts: (@Sendable (Instant) -> Double)?
    private(set) var stops = 0
    let url = FileManager.default.temporaryDirectory.appendingPathComponent("fx-call-\(UUID().uuidString).mov")
    private var filming: CheckedContinuation<StoryStage.Film?, Never>?

    func start(asks: Bool) async -> CallPicture {
        asked.append(asks)
        if !wasAsked, !asks { return .notAsked }
        wasAsked = true
        return picture
    }

    func turn(to cameras: StoryCameras) {}

    func film(lasts: (@Sendable (Instant) -> Double)?, began: @escaping @Sendable (Instant) -> Void) async -> StoryStage.Film? {
        (hasFilmed, self.lasts) = (true, lasts)
        try? Data("film".utf8).write(to: url)
        began(.now)
        return await withCheckedContinuation { filming = $0 }
    }

    func stopFilming() {
        filming?.resume(returning: StoryStage.Film(url: url, start: .now))
        filming = nil
    }

    func still(_ side: StorySide) async -> CGImage? {
        let context = CGContext(
            data: nil, width: 8, height: 8, bitsPerComponent: 8, bytesPerRow: 0, space: CGColorSpaceCreateDeviceRGB(),
            bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)
        return context?.makeImage()
    }

    func stop() async { stops += 1 }
}

/// What a call asks of the app, as a test has it.
@MainActor
final class MadeWorld {
    /// Standby, switched off until a test switches it on.
    let standby = StandbyModel(clock: .saros141, isOffered: true, keeps: false)
    /// The countdowns that clicked, `nil` for each end of one.
    private(set) var counted: [StandbyShot?] = []
    /// The cameras each call asked for.
    private(set) var wanted: [StoryCameras?] = []
    private(set) var made: [MadeCameras] = []
    private(set) var savers = 0
    var now: Instant
    let settle: Double
    var cameras = MadeCameras()
    var isRinging = false
    var writes = true
    var keeps = true
    var isBusy = false
    var writesMissed = true
    var captured: [Instant] = []
    /// The story's writing does not end while this holds.
    var isStuck = false
    var shelf = CallShelf(folder: nil)
    private(set) var tries = 0
    private(set) var entries: [CallEntry] = []
    /// The files of calls that were let go.
    private(set) var dropped: [String] = []
    private(set) var taken: [CallOutcome] = []
    private(set) var over: [CallOutcome?] = []
    private(set) var shown = 0
    /// What was in each film a story was made of.
    private(set) var films: [String?] = []
    private(set) var alarms: AlarmModel?

    init(now: Instant, settle: Double = 0.01) {
        (self.now, self.settle) = (now, settle)
    }

    var hands: CallHands {
        CallHands(
            now: { self.now }, ring: { self.isRinging = $0 != nil }, count: { self.counted.append($0) },
            write: { film, _, _ in
                self.tries += 1
                self.films.append((try? Data(contentsOf: film.url)).map { String(decoding: $0, as: UTF8.self) })
                while self.isStuck { try? await Task.sleep(for: .milliseconds(10)) }
                guard self.writes else { return nil }
                return [
                    BlobRef(hash: "1", type: "video/mp4", size: 1, role: "video", name: "reel"),
                    BlobRef(hash: "2", type: "image/heic", size: 1, role: "poster"),
                ]
            },
            keepFilm: { _ in [BlobRef(hash: "3", type: "video/quicktime", size: 1, role: "video", name: "reel")] },
            keepPhotos: { photos in
                photos.map { BlobRef(hash: UUID().uuidString, type: "image/heic", size: 1, role: "photo", name: $0.side == .front ? "front" : "back") }
            },
            drop: { self.dropped += $0.map(\.hash) },
            keep: { entry in
                if self.keeps { self.entries.append(entry) }
                return self.keeps
            }, shelve: { self.shelf.put($0) }, unshelve: { self.shelf.clear($0) })
    }

    func session(_ node: HelionNode) -> CallSession {
        cameras = MadeCameras.like(cameras)
        let call = CallSession(node: node, emoji: "🌒", cameras: cameras, clock: .saros141, hands: hands, settle: settle)
        call.onTaken = { self.taken.append($0) }
        call.onOver = { self.over.append($0) }
        return call
    }

    /// The calls with the alarms switched on, and no quiet hours.
    /// - Parameter asCalls: whether a node rings as a call; on a Mac it is a notification.
    func model(_ clock: Catalogue, zone: TimeZone, asCalls: Bool = true, centre: MemoryAlarmCentre = MemoryAlarmCentre()) async -> CallModel {
        let alarms = AlarmModel(clock: clock, centre: centre, asCalls: asCalls, keeps: false)
        self.alarms = alarms
        await alarms.setQuiet(QuietHours(isOn: false), now: now, zone: zone)
        await alarms.setOn(true, now: now, zone: zone)
        return CallModel(clock: clock, alarms: alarms, standby: standby, log: CallLog(keeps: false), ringsItself: true, world: .init(
            now: { self.now }, zone: { zone }, hands: hands, makeCameras: { wanted in
                self.wanted.append(wanted)
                self.made.append(MadeCameras.like(self.cameras))
                return self.made[self.made.count - 1]
            }, isBusy: { self.isBusy },
            captured: { _ in self.captured }, unwritten: { self.shelf.waiting(clock) }, writesMissed: writesMissed, showJournal: { self.shown += 1 }, showSaver: { self.savers += 1 }))
    }
}

extension MadeCameras {
    /// New ones that answer as `cameras` do.
    static func like(_ cameras: MadeCameras) -> MadeCameras {
        let made = MadeCameras()
        (made.picture, made.wasAsked) = (cameras.picture, cameras.wasAsked)
        return made
    }
}
