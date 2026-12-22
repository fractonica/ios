import XCTest
import FractonicaKit
import FractonicaRecords
@testable import Fractonica

/// The alarms at Helion nodes (docs/design/tabs-alarms-stories.md, stage B),
/// at SPEC vector A. Every test has a queue kept in memory: none reaches the
/// system's notifications, and none asks the person for anything.
@MainActor
final class AlarmTests: XCTestCase {
    private let clock = Catalogue.saros141
    private let a = Instant(unixSeconds: 1_791_460_800)!
    private let utc = TimeZone(identifier: "UTC")!
    private let noQuiet = QuietHours(isOn: false)

    // MARK: Which nodes ring, and when

    func testTheStartAndTheNodeOfEveryHelionRing() throws {
        let nodes = NodeAlarms.upcoming(clock, after: a, count: 40, quiet: noQuiet, zone: utc)
        XCTAssertEqual(nodes.count, 40)
        // With the events and one rung by hand, no more than the system keeps.
        XCTAssertEqual(NodeAlarms.budget, 32)
        XCTAssertLessThan(NodeAlarms.budget + PeriodEvents.budget + 1, 64)
        // A is in 34η: the first to ring is the start of 35η, then its Node,
        // then the start of 36η, and so on; no Peak and no Valley.
        XCTAssertEqual(nodes.map(\.kind), (0 ..< 40).map { $0 % 2 == 0 ? NodeKind.start : .node })
        let here = try clock.cycle(.helion, at: a).index
        XCTAssertEqual(nodes.map(\.helion), (0 ..< 40).map { here + 1 + UInt64($0 / 2) })
        for node in nodes {
            // Each is where the core says that Helion's point is.
            let points = try clock.points(.helion, index: node.helion)
            XCTAssertEqual(node.instant, node.kind == .start ? points.start : points.node, node.id)
            // It rings three Flavons before, as the core steps back, and films the later half of them.
            XCTAssertEqual(node.rings, try clock.instant(byStepping: .flavon, by: -3, from: node.instant))
            XCTAssertEqual(node.films.microseconds, node.instant.microseconds - (node.instant.microseconds - node.rings.microseconds) / 2)
            XCTAssertLessThan(node.rings, node.instant)
            XCTAssertEqual(try clock.span(from: node.rings, to: node.instant).text(), "3λ")
        }
        XCTAssertEqual(nodes.map(\.instant), nodes.map(\.instant).sorted())
        XCTAssertEqual(Set(nodes.map(\.id)).count, 40)
        XCTAssertEqual(NodeAlarms.leadFlavons, 3)
        XCTAssertEqual(NodeAlarms.lead(clock, at: a), "3λ")
    }

    func testTheWordsOfANodeAreTheCores() throws {
        let nodes = NodeAlarms.upcoming(clock, after: a, count: 3, quiet: noQuiet, zone: utc)
        let start = nodes[0], node = nodes[1]
        XCTAssertEqual(start.id, "node.\(start.helion).start")
        XCTAssertEqual(start.title, "35η David")
        XCTAssertEqual(start.subtitle, "Begins in 3λ")
        XCTAssertEqual(start.stamp, "δ#2 ε#7 35η 0ι")
        XCTAssertEqual(start.what, "Begins")
        XCTAssertEqual(node.id, "node.\(start.helion).node")
        XCTAssertEqual(node.title, "35η David")
        XCTAssertEqual(node.subtitle, "Node in 3λ")
        XCTAssertEqual(node.stamp, "δ#2 ε#7 35η 18ι")
        XCTAssertEqual(node.what, Quarter.node.name)
        XCTAssertEqual(nodes[2].title, "36η Nathan")
        // The title is the core's term and name for the Helion at the node.
        let date = try clock.date(at: node.instant)
        XCTAssertEqual(node.title, "\(date.term(.helion)) \(date.helionName ?? "")")
        XCTAssertEqual(node.stamp, date.text(.shortLetters, finest: .preon))
        // The same node, asked for by its moment, is the same.
        XCTAssertEqual(NodeAlarms.node(clock, .node, at: node.instant), node)
        // A node whose ring has passed is not queued, though it is still ahead.
        let late = NodeAlarms.upcoming(clock, after: Instant(microseconds: start.rings.microseconds + 1), count: 1, quiet: noQuiet, zone: utc)
        XCTAssertEqual(late.first?.id, node.id)
    }

    func testNothingRingsInTheQuietHours() throws {
        let quiet = QuietHours()
        XCTAssertTrue(quiet.isOn)
        XCTAssertEqual([quiet.from, quiet.to], [23, 7])
        func at(_ hour: Int, _ minute: Int = 0, zone: TimeZone) throws -> Instant {
            try XCTUnwrap(CivilTime(year: 2026, month: 10, day: 8, hour: hour, minute: minute, second: 0).instant(in: zone))
        }
        // Over midnight: from 23 up to, not with, 7.
        for (hour, held) in [(22, false), (23, true), (0, true), (6, true), (7, false), (12, false)] {
            XCTAssertEqual(quiet.holds(try at(hour, 30, zone: utc), zone: utc), held, "\(hour)")
        }
        // Within a day, the same hour twice (none), and switched off.
        let day = QuietHours(isOn: true, from: 1, to: 5)
        XCTAssertEqual([0, 1, 4, 5].map { day.holds(try! at($0, zone: utc), zone: utc) }, [false, true, true, false])
        XCTAssertFalse(QuietHours(isOn: true, from: 4, to: 4).holds(try at(4, zone: utc), zone: utc))
        XCTAssertFalse(QuietHours(isOn: false).holds(try at(2, zone: utc), zone: utc))
        // They are the hours of the zone the device is in.
        let tokyo = try XCTUnwrap(TimeZone(identifier: "Asia/Tokyo"))
        XCTAssertTrue(quiet.holds(try at(15, zone: utc), zone: tokyo))          // midnight there
        XCTAssertFalse(quiet.holds(try at(23, zone: utc), zone: tokyo))         // eight in the morning there

        // The queue is as long, and none of it rings in those hours.
        let all = NodeAlarms.upcoming(clock, after: a, count: 80, quiet: noQuiet, zone: utc)
        let kept = NodeAlarms.upcoming(clock, after: a, count: 40, quiet: quiet, zone: utc)
        XCTAssertEqual(kept.count, 40)
        XCTAssertTrue(kept.allSatisfy { !quiet.holds($0.rings, zone: utc) })
        XCTAssertEqual(kept, Array(all.filter { !quiet.holds($0.rings, zone: utc) }.prefix(40)))
        XCTAssertNotEqual(kept, Array(all.prefix(40)))
        XCTAssertEqual(QuietHours.stepped(23, by: 1), 0)
        XCTAssertEqual(QuietHours.stepped(0, by: -1), 23)
        XCTAssertEqual(QuietHours.text(7), "07:00")
    }

    // MARK: The queue

    func testTheQueueIsFilledWhenTheyAreSwitchedOn() async throws {
        let centre = MemoryAlarmCentre()
        let alarms = AlarmModel(clock: clock, centre: centre, keeps: false)
        // Off until the person says otherwise, and filling asks nothing.
        XCTAssertFalse(alarms.settings.isOn)
        await alarms.refill(now: a, zone: utc)
        var queue = await centre.alarms.filter { !$0.isEvent }
        XCTAssertTrue(queue.isEmpty)
        XCTAssertFalse(alarms.rings)
        XCTAssertNil(alarms.next)

        await alarms.setQuiet(noQuiet, now: a, zone: utc)
        await alarms.setOn(true, now: a, zone: utc)
        queue = await centre.alarms.filter { !$0.isEvent }
        let asked = await centre.asked
        XCTAssertEqual(asked, 0, "the system had allowed it already")
        XCTAssertTrue(alarms.rings)
        XCTAssertEqual(alarms.queued, 32)
        XCTAssertEqual(queue.count, 32)
        let nodes = NodeAlarms.upcoming(clock, after: a, count: 32, quiet: noQuiet, zone: utc)
        XCTAssertEqual(alarms.next, nodes[0])
        XCTAssertEqual(alarms.half, nodes[16].rings)
        XCTAssertEqual(queue.map(\.id), nodes.map(\.id))
        let first = queue[0]
        XCTAssertEqual([first.title, first.subtitle, first.body], ["35η David", "Begins in 3λ", "δ#2 ε#7 35η 0ι"])
        XCTAssertEqual(first.kind, "start")
        XCTAssertEqual(first.node, nodes[0].instant.microseconds)
        // The system counts seconds from now: the ring is that far off.
        for (alarm, node) in zip(queue, nodes) {
            XCTAssertEqual(alarm.delay, Double(node.rings.microseconds(since: a)) / 1_000_000, accuracy: 1e-6)
            XCTAssertGreaterThan(alarm.delay, 0)
        }
        // Only the last one says that the app must be opened.
        XCTAssertEqual(queue.filter { $0.body.contains(AlarmModel.lastLine) }.map(\.id), [nodes[31].id])
        XCTAssertFalse(AlarmModel.lastLine.isEmpty)
    }

    func testFillingAgainReplacesOnlyWhatDiffers() async throws {
        let centre = MemoryAlarmCentre()
        let alarms = AlarmModel(clock: clock, centre: centre, keeps: false)
        await alarms.setQuiet(noQuiet, now: a, zone: utc)
        await alarms.setOn(true, now: a, zone: utc)
        let before = await centre.alarms.filter { !$0.isEvent }
        // Nothing passed: nothing is handed over again (the marks are the same).
        await alarms.refill(now: Instant(microseconds: a.microseconds + 1_000_000), zone: utc)
        var after = await centre.alarms.filter { !$0.isEvent }
        XCTAssertEqual(after.map(\.delay), before.map(\.delay))

        // The first has rung: the queue is as long, one further on.
        let first = try XCTUnwrap(alarms.next)
        XCTAssertFalse(alarms.isDue(at: a))
        XCTAssertTrue(alarms.isDue(at: first.rings))
        let later = Instant(microseconds: first.rings.microseconds + 1)
        await alarms.refill(now: later, zone: utc)
        after = await centre.alarms.filter { !$0.isEvent }
        XCTAssertEqual(after.count, 32)
        XCTAssertEqual(alarms.queued, 32)
        XCTAssertFalse(after.contains { $0.id == first.id })
        XCTAssertEqual(alarms.next?.id, before[1].id)
        XCTAssertEqual(Array(after.map(\.id).prefix(31)), Array(before.map(\.id).dropFirst()))
        // What was the last no longer says so; the new last does.
        XCTAssertEqual(after.filter { $0.body.contains(AlarmModel.lastLine) }.map(\.id), [after[31].id])
        XCTAssertNotEqual(after[31].id, before[31].id)
        // The others were left as they were handed over.
        XCTAssertEqual(after[5].delay, before[6].delay)

        // The quiet hours take some out and put later ones in their place.
        await alarms.setQuiet(QuietHours(), now: later, zone: utc)
        after = await centre.alarms.filter { !$0.isEvent }
        XCTAssertEqual(after.count, 32)
        XCTAssertEqual(after.map(\.id), NodeAlarms.upcoming(clock, after: later, count: 32, quiet: QuietHours(), zone: utc).map(\.id))
        // Switched off, nothing waits.
        await alarms.setOn(false, now: later, zone: utc)
        after = await centre.alarms.filter { !$0.isEvent }
        XCTAssertTrue(after.isEmpty)
        XCTAssertEqual(alarms.queued, 0)
        XCTAssertNil(alarms.next)
        XCTAssertNil(alarms.half)
    }

    func testThePersonIsAskedOnceWhenTheyAreSwitchedOn() async {
        // Allowed when asked: the queue is filled.
        var centre = MemoryAlarmCentre(permission: .notAsked, answer: true)
        var alarms = AlarmModel(clock: clock, centre: centre, keeps: false)
        await alarms.refill(now: a, zone: utc)
        var asked = await centre.asked
        XCTAssertEqual(asked, 0, "nothing is asked before the alarms are switched on")
        XCTAssertEqual(alarms.permission, .notAsked)
        await alarms.setOn(true, now: a, zone: utc)
        await alarms.refill(now: a, zone: utc)
        asked = await centre.asked
        XCTAssertEqual(asked, 1)
        XCTAssertTrue(alarms.rings)
        XCTAssertEqual(alarms.queued, 32)

        // Refused: switched on, yet nothing rings and nothing is queued.
        centre = MemoryAlarmCentre(permission: .notAsked, answer: false)
        alarms = AlarmModel(clock: clock, centre: centre, keeps: false)
        await alarms.setOn(true, now: a, zone: utc)
        asked = await centre.asked
        let queue = await centre.alarms.filter { !$0.isEvent }
        XCTAssertEqual(asked, 1)
        XCTAssertEqual(alarms.permission, .refused)
        XCTAssertFalse(alarms.rings)
        XCTAssertTrue(queue.isEmpty)
        let reading = AlarmsReading.read(
            settings: alarms.settings, permission: alarms.permission, next: alarms.next, queued: alarms.queued,
            testLead: nil, clock: clock, now: a, mode: .pure)
        XCTAssertEqual(reading.state, "REFUSED")
        XCTAssertTrue(reading.isRefused)
        XCTAssertTrue(reading.isOn)
        XCTAssertFalse(reading.isAllowed)
    }

    func testOneCanBeRungToHearIt() async {
        let centre = MemoryAlarmCentre()
        let alarms = AlarmModel(clock: clock, centre: centre, keeps: false)
        XCTAssertNil(alarms.testLead)
        await alarms.test(now: a)
        var queue = await centre.alarms.filter { !$0.isEvent }
        XCTAssertEqual(queue.map(\.id), [NodeAlarms.testID])
        XCTAssertEqual(alarms.testLead, "1λ")
        // A Flavon off, and it names no node.
        let lead = try? clock.instant(byStepping: .flavon, by: 1, from: a)
        XCTAssertEqual(queue[0].delay, Double((lead?.microseconds ?? 0) - a.microseconds) / 1_000_000, accuracy: 1e-6)
        XCTAssertEqual(queue[0].node, 0)
        // Filling the queue leaves it be, switched off or on.
        await alarms.refill(now: a, zone: utc)
        queue = await centre.alarms.filter { !$0.isEvent }
        XCTAssertEqual(queue.map(\.id), [NodeAlarms.testID])
        await alarms.setOn(true, now: a, zone: utc)
        queue = await centre.alarms.filter { !$0.isEvent }
        XCTAssertEqual(queue.count, 33)
    }

    // MARK: The events that do not ring

    /// Every Helion's Peak and Valley, and all four points of each longer
    /// period, each told of once, as it passes (the owner, 2026-12-22).
    func testTheEventsThatDoNotRingAreToldOf() throws {
        let events = PeriodEvents.upcoming(clock, after: a, count: 400, quiet: noQuiet, zone: utc)
        XCTAssertEqual(events.count, 400)
        XCTAssertEqual(events.map(\.instant), events.map(\.instant).sorted())
        XCTAssertEqual(Set(events.map(\.id)).count, 400)
        XCTAssertTrue(events.allSatisfy { $0.instant > a })
        // A Helion's own start and Node are never among them: they ring.
        let own = events.filter { $0.rank == .helion }
        XCTAssertEqual(Set(own.map(\.quarter)), [.peak, .valley])
        for event in own.prefix(20) {
            let points = try clock.points(.helion, index: event.helion)
            XCTAssertEqual(event.instant, event.quarter == .peak ? points.peak : points.valley)
            XCTAssertEqual(event.title, "Helion \(event.quarter.name)")
        }
        // Each longer period has all four of its own, where the core says.
        let next = try clock.cycle(.nuclide, at: a).index + 1
        let points = try clock.points(.nuclide, index: next)
        for (quarter, instant) in [(Quarter.end, points.start), (.peak, points.peak), (.node, points.node), (.valley, points.valley)] {
            let event = try XCTUnwrap(events.first { $0.instant == instant }, "\(quarter)")
            XCTAssertEqual(event.quarter, quarter)
            XCTAssertNotEqual(event.rank, .helion)
        }
        let end = try XCTUnwrap(events.last).instant
        for rank in NodeRank.allCases where rank != .helion {
            var at = a
            while let threshold = try? clock.nextThreshold(rank.unit.level, after: at), let instant = threshold.instant, instant <= end {
                XCTAssertTrue(events.contains { $0.instant == instant }, "\(rank) \(threshold.quarter)")
                at = instant
            }
        }
        // Between two of a longer period's there are the Helions' alone.
        XCTAssertEqual(events.filter { $0.rank != .helion }.count, events.count - own.count)
        XCTAssertTrue(events.contains { $0.title == "Nuclide begins" })
        XCTAssertTrue(events.contains { $0.title == "Nuclide Node" })
        // The words under it are the core's.
        let first = events[0], date = try clock.date(at: first.instant)
        XCTAssertEqual(first.subtitle, "\(date.term(.helion)) \(date.helionName ?? "")")
        XCTAssertEqual(first.stamp, date.text(.shortLetters, finest: .preon))
        // None in the quiet hours.
        let quiet = PeriodEvents.upcoming(clock, after: a, count: 30, quiet: QuietHours(), zone: utc)
        XCTAssertEqual(quiet, Array(events.filter { !QuietHours().holds($0.instant, zone: utc) }.prefix(30)))
    }

    func testTheEventsWaitBesideTheAlarms() async throws {
        let centre = MemoryAlarmCentre()
        let alarms = AlarmModel(clock: clock, centre: centre, keeps: false)
        await alarms.setQuiet(noQuiet, now: a, zone: utc)
        var queue = await centre.alarms
        XCTAssertTrue(queue.isEmpty, "nothing is told while the alarms are off")
        await alarms.setOn(true, now: a, zone: utc)
        XCTAssertTrue(alarms.settings.tellsEvents)
        let events = PeriodEvents.upcoming(clock, after: a, count: PeriodEvents.budget, quiet: noQuiet, zone: utc)
        queue = await centre.alarms.filter(\.isEvent)
        XCTAssertEqual(queue.map(\.id), events.map(\.id))
        XCTAssertEqual(alarms.nextEvent, events[0])
        for (alarm, event) in zip(queue, events) {
            XCTAssertEqual(alarm.delay, Double(event.instant.microseconds(since: a)) / 1_000_000, accuracy: 1e-6)
            XCTAssertEqual([alarm.title, alarm.subtitle, alarm.body], [event.title, event.subtitle, event.stamp])
            XCTAssertNil(alarm.tone, "it does not ring")
        }
        // One has passed: the queue is filled again, though no node rang.
        XCTAssertFalse(alarms.isDue(at: a))
        let node = try XCTUnwrap(alarms.next)
        let first = min(events[0].instant, node.rings)
        XCTAssertTrue(alarms.isDue(at: first))
        await alarms.refill(now: Instant(microseconds: events[0].instant.microseconds + 1), zone: utc)
        queue = await centre.alarms.filter(\.isEvent)
        XCTAssertEqual(queue.count, PeriodEvents.budget)
        XCTAssertEqual(queue.first?.id, events[1].id)
        // Not told of, the nodes ring on.
        await alarms.setTellsEvents(false, now: a, zone: utc)
        queue = await centre.alarms
        XCTAssertEqual(queue.count, NodeAlarms.budget)
        XCTAssertFalse(queue.contains(where: \.isEvent))
        XCTAssertNil(alarms.nextEvent)
        await alarms.setTellsEvents(true, now: a, zone: utc)
        await alarms.setOn(false, now: a, zone: utc)
        queue = await centre.alarms
        XCTAssertTrue(queue.isEmpty)
    }

    func testAlarmsSaysWhatIsToldOf() async throws {
        let alarms = AlarmModel(clock: clock, centre: MemoryAlarmCentre(), keeps: false)
        await alarms.setQuiet(noQuiet, now: a, zone: utc)
        await alarms.setOn(true, now: a, zone: utc)
        func reading() -> AlarmsReading {
            AlarmsReading.read(
                settings: alarms.settings, permission: alarms.permission, next: alarms.next, event: alarms.nextEvent, queued: alarms.queued,
                testLead: nil, clock: clock, now: a, mode: .pure)
        }
        let event = try XCTUnwrap(alarms.nextEvent)
        XCTAssertTrue(reading().tellsEvents)
        XCTAssertEqual(reading().event, "\(event.title), \(event.subtitle)")
        XCTAssertEqual(reading().eventIn, try clock.span(from: a, to: event.instant).text(maxParts: 2))
        XCTAssertTrue(reading().eventsNote.contains("\(Quarter.peak.name) and the \(Quarter.valley.name) of each Helion"))
        await alarms.setTellsEvents(false, now: a, zone: utc)
        XCTAssertFalse(reading().tellsEvents)
        XCTAssertEqual(reading().eventsWord, "Not told")
        XCTAssertNil(reading().event)
    }

    // MARK: Launches

    func testOnlyAnUnpinnedLaunchReachesTheSystem() {
        XCTAssertEqual(AlarmSource(.none, hostsTests: false), .system)
        // The app that hosts these tests, and every launch that pins anything.
        XCTAssertEqual(AlarmSource(.none, hostsTests: true), .memory)
        for pinned in [["--t", "1791460800"], ["--screen", "alarms"], ["--journal", "empty"], ["--alarms", "off"]] {
            XCTAssertEqual(AlarmSource(LaunchArguments(pinned), hostsTests: false), .memory, "\(pinned)")
        }
        XCTAssertEqual(AlarmSource(LaunchArguments(["--alarms", "on"]), hostsTests: false), .shownOn)
        XCTAssertEqual(AlarmSource(LaunchArguments(["--t", "1791460800", "--alarms", "system"]), hostsTests: true), .system)
        XCTAssertNil(LaunchArguments(["--alarms", "loud"]).alarms)

        let pinned = AppModel(arguments: LaunchArguments(["--t", "1791460800", "--screen", "alarms"]))
        XCTAssertEqual(pinned.screen, .alarms)
        XCTAssertFalse(pinned.alarms.reachesSystem)
        XCTAssertFalse(pinned.alarms.settings.isOn)
        XCTAssertFalse(AppModel().alarms.reachesSystem, "the tests' host reaches no system")
        // Shown switched on: as at that moment, with nothing asked.
        let shown = AppModel(arguments: LaunchArguments(["--t", "1791460800", "--zone", "UTC", "--alarms", "on"]))
        XCTAssertFalse(shown.alarms.reachesSystem)
        XCTAssertTrue(shown.alarms.rings)
        XCTAssertEqual(shown.alarms.queued, 32)
        XCTAssertNotNil(shown.alarms.nextEvent)
        XCTAssertEqual(shown.alarms.next?.title, "35η David")
    }

    // MARK: A pressed alarm and the journal

    func testAPressedAlarmOpensTheJournalAtItsNode() throws {
        let model = AppModel(arguments: LaunchArguments(["--t", "1791460800", "--screen", "ladder"]))
        let node = NodeAlarms.upcoming(clock, after: a, count: 2, quiet: noQuiet, zone: utc)[1]
        model.open(alarmAt: node.instant.microseconds, .node)
        XCTAssertEqual(model.screen, .journal)
        XCTAssertEqual(model.alarms.opened, node)
        XCTAssertEqual(model.alarms.node(at: node.instant.microseconds, .node), node)
    }

    func testAnEntryWrittenAtANodeSaysWhichOne() async throws {
        let journal = JournalModel(source: .empty, now: a)
        let node = NodeAlarms.upcoming(clock, after: a, count: 2, quiet: noQuiet, zone: utc)[1]
        var draft = EntryDraft(capture: node)
        XCTAssertTrue(draft.isEmpty, "a node alone is not an entry yet")
        draft.text = "At the node."
        let written = Instant(microseconds: node.instant.microseconds + 5_000_000)
        let kept = await journal.save(draft, at: written, zone: utc)
        XCTAssertTrue(kept)
        journal.activate()
        try await eventually { journal.entries.count == 1 }
        let stored = try XCTUnwrap(journal.entries.first)
        let record = stored.record
        // The entry stands at its node, as in the old journal, whenever it was written.
        XCTAssertEqual(record.time, RecordTime.seconds(node.instant))
        XCTAssertEqual(record.created, RecordTime.seconds(written))
        let capture = try XCTUnwrap(record.data["capture"]?.object)
        XCTAssertEqual(capture.keys, ["at", "boundary", "level", "rarity"])
        XCTAssertEqual(capture["rarity"]?.string, "rare")
        XCTAssertEqual(capture["at"]?.number, RecordTime.seconds(node.instant))
        XCTAssertEqual(capture["level"]?.string, "helion")
        XCTAssertEqual(capture["boundary"]?.string, "node")
        XCTAssertEqual(JournalModel.capture(of: NodeAlarms.upcoming(clock, after: a, count: 1, quiet: noQuiet, zone: utc)[0])["boundary"]?.string, "start")
        XCTAssertEqual(record.data["markdown"]?.string, "At the node.")
        // Corrected later, it still says so: what the app does not rewrite stays.
        let corrected = await journal.save(EntryDraft(id: stored.id, text: "At the node, corrected."), at: written, zone: utc)
        XCTAssertTrue(corrected)
        try await eventually { journal.entries.first?.record.data["markdown"]?.string == "At the node, corrected." }
        XCTAssertNotNil(journal.entries.first?.record.data["capture"]?.object)
        XCTAssertEqual(journal.entries.count, 1)
        // An entry written without an alarm has none.
        _ = await journal.save(EntryDraft(text: "Plain."), at: a, zone: utc)
        try await eventually { journal.entries.count == 2 }
        let plain = try XCTUnwrap(journal.entries.first { $0.id != stored.id })
        XCTAssertNil(plain.record.data["capture"])
        journal.rest()
    }

    /// Waits until `holds` does: the journal shows what its store tells it of.
    private func eventually(_ holds: @MainActor () -> Bool, file: StaticString = #filePath, line: UInt = #line) async throws {
        for _ in 0 ..< 400 {
            if holds() { return }
            try await Task.sleep(for: .milliseconds(10))
        }
        XCTFail("it never came to hold", file: file, line: line)
    }

    // MARK: The screen

    func testAlarmsIsOneOfTheThingsSettingsHolds() {
        XCTAssertEqual(Screen.alarms.word, "ALARMS")
        XCTAssertEqual(Screen.alarms.tab, .settings)
        XCTAssertNil(Screen.alarms.key)
        XCTAssertFalse(Screen.tabs(boards: true).contains(.alarms))
        for layout in LayoutClass.allCases {
            let places = AlarmsPlaces(layout: layout), chrome = ChromePlaces(layout: layout), hub = HubPlaces(layout: layout)
            XCTAssertTrue(chrome.isLit(.settings, on: .alarms))
            // Laid out as HUB is: the way back at the same place, large enough.
            XCTAssertEqual(places.back, hub.back)
            XCTAssertEqual(places.content, hub.content)
            XCTAssertGreaterThanOrEqual(places.back.height, 44)
            XCTAssertFalse(places.back.intersects(chrome.modeHitFrame(on: .alarms)))
        }
    }

    func testTheReadingAtVectorA() async throws {
        let centre = MemoryAlarmCentre()
        let alarms = AlarmModel(clock: clock, centre: centre, keeps: false)
        func reading(_ mode: DisplayMode, test: String? = nil) -> AlarmsReading {
            AlarmsReading.read(
                settings: alarms.settings, permission: alarms.permission, next: alarms.next, queued: alarms.queued,
                testLead: test, clock: clock, now: a, mode: mode)
        }
        var pure = reading(.pure)
        XCTAssertEqual(pure.state, "OFF")
        XCTAssertFalse(pure.isOn)
        XCTAssertEqual(pure.switchWord, "Switch on")
        XCTAssertEqual(pure.what, "A ring 3λ before each Helion begins, and 3λ before its Node.")
        XCTAssertNil(pure.next)
        XCTAssertNil(pure.ringsIn)
        XCTAssertNil(pure.test)
        await alarms.setOn(true, now: a, zone: utc)
        pure = reading(.pure, test: "1λ")
        XCTAssertEqual(pure.state, "ON")
        XCTAssertTrue(pure.rings)
        XCTAssertEqual(pure.switchWord, "Switch off")
        XCTAssertEqual(pure.next, "35η David, Begins")
        XCTAssertEqual(pure.ringsIn, "6ι 13λ")
        XCTAssertEqual(pure.ringsIn, try clock.span(from: a, to: try XCTUnwrap(alarms.next).rings).text(maxParts: 2))
        XCTAssertEqual(pure.queued, 32)
        XCTAssertEqual(pure.test, "A test rings in 1λ.")
        XCTAssertTrue(pure.quietOn)
        XCTAssertEqual(pure.quietWord, "Kept")
        // Pure mode shows no hour of the Earth's day; Earth mode shows them, led by its sign.
        XCTAssertNil(pure.quietHours)
        for text in [pure.what, pure.next ?? "", pure.ringsIn ?? "", pure.note, pure.quietNote, pure.state] {
            XCTAssertNil(text.range(of: #"\d\d:\d\d|hour of|minute|second"#, options: .regularExpression), text)
        }
        let earth = reading(.earth)
        XCTAssertEqual(earth.quietHours, "⊕ 23:00 to 07:00")
        XCTAssertEqual(earth.next, pure.next)
    }
}
