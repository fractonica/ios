import Foundation
import Observation
import FractonicaKit

/// Where a launch's alarms go: to the system, or nowhere.
enum AlarmSource: Equatable, Sendable {
    /// The system's notifications.
    case system
    /// A queue in memory; nothing rings and nothing is asked.
    case memory
    /// The same, shown switched on (`--alarms on`), for a picture or a test.
    case shownOn

    /// A launch that pins anything, and the app that hosts the unit tests,
    /// reach no system unless `--alarms system` asks for it.
    init(_ arguments: LaunchArguments, hostsTests: Bool = JournalSource.isTestHost) {
        switch arguments.alarms {
        case "system": self = .system
        case "on": self = .shownOn
        case "off": self = .memory
        default: self = arguments.pinsState || hostsTests ? .memory : .system
        }
    }
}

/// The alarms at Helion nodes, as the app holds them: what the person set,
/// what the system allows, and the queue of notifications that follows
/// from both (docs/design/tabs-alarms-stories.md, stage B).
///
/// The queue is filled when the app opens, comes to the front and leaves
/// it, and whenever a setting changes: `NodeAlarms.budget` alarms ahead,
/// only what differs replaced. The last one queued says that the app must
/// be opened for the nodes to go on ringing, because the system queues no
/// more and promises no time in the background.
@MainActor
@Observable
final class AlarmModel {
    private(set) var settings: AlarmSettings
    private(set) var permission = AlarmPermission.notAsked
    /// How many wait in the queue.
    private(set) var queued = 0
    /// The next event that is told of and does not ring; `nil` while none is.
    private(set) var nextEvent: PeriodEvent?
    /// The next node that will ring; `nil` while the alarms are off.
    private(set) var next: HelionNode?
    /// A node whose alarm was pressed where nothing films: the journal opens
    /// at it and takes it.
    var opened: HelionNode?
    /// Whether calls may ring as the system's alarms.
    private(set) var ringingPermission = RingingPermission.unsupported
    /// The made-up node of the last `Ring once`, until it was taken or rang out.
    private(set) var tried: HelionNode?
    /// Whether the app is in front: it then rings a call itself.
    @ObservationIgnored var isInFront = false
    /// Whether nothing is to ring while the app is in front (standby).
    @ObservationIgnored var isHushed: @MainActor () -> Bool = { false }
    /// Asks for what a call films with, where the person was not asked yet.
    @ObservationIgnored var askToFilm: (@MainActor () async -> Void)?

    private let clock: Catalogue
    private let centre: any AlarmCentre
    private let ringing: any RingingAlarms
    /// Whether a node rings as a call that films (`CallModel`), and not as a
    /// notification alone: there is a camera to answer it with.
    let asCalls: Bool
    /// Whether the queue is the system's own (not one kept in memory).
    var reachesSystem: Bool { centre is SystemAlarmCentre }
    /// Whether what is set is kept for the next launch (not on a pinned one).
    private let keeps: Bool
    private static let key = "alarms"
    /// In front, a call's alarm is taken back this long before it rings: the
    /// app rings it itself. Seconds.
    static let handover = 20.0
    /// The same in standby on a Mac, longer than a countdown and half a film
    /// together: what is told of in the middle of the film is still queued
    /// when the countdown begins. Seconds.
    static let hush = 60.0
    /// The line the last alarm of a queue ends with.
    static let lastLine = "The last one queued: open Fractonica to keep the nodes ringing."

    /// The name of the system's task that fills the queue in the background.
    nonisolated static let refillTask = "org.fractonica.alarms.refill"

    /// - Parameters:
    ///   - ringing: the system's alarms, where calls may ring as alarms.
    ///   - asCalls: whether a node rings as a call.
    ///   - keeps: whether what is set is kept for the next launch.
    ///   - shownOn: a launch pinned with `--alarms on`: the alarms stand
    ///     switched on, as at that moment, with nothing asked of any system.
    init(
        clock: Catalogue, centre: any AlarmCentre, ringing: any RingingAlarms = MemoryRingingAlarms(), asCalls: Bool = false, keeps: Bool,
        shownOn: (now: Instant, zone: TimeZone)? = nil
    ) {
        self.clock = clock
        self.centre = centre
        self.ringing = ringing
        self.asCalls = asCalls
        self.keeps = keeps
        let kept = keeps ? UserDefaults.standard.data(forKey: AlarmModel.key) : nil
        settings = kept.flatMap { try? JSONDecoder().decode(AlarmSettings.self, from: $0) } ?? AlarmSettings()
        if let shownOn {
            settings.isOn = true
            permission = .allowed
            let nodes = plan(now: shownOn.now, zone: shownOn.zone)
            (queued, next, half) = (nodes.count, nodes.first, nodes.isEmpty ? nil : nodes[nodes.count / 2].rings)
            nextEvent = events(now: shownOn.now, zone: shownOn.zone).first
        }
    }

    /// When half of the queue will have rung: by then it should be filled again.
    private(set) var half: Instant?
    private var wanted: (now: Instant, zone: TimeZone)?
    private var isFilling = false

    /// The nodes the queue should hold now.
    private func plan(now: Instant, zone: TimeZone) -> [HelionNode] {
        // With notifications refused only the system's alarms are left to ring.
        let count = permission == .allowed ? NodeAlarms.budget : NodeAlarms.ringingBudget
        return NodeAlarms.upcoming(clock, after: now, count: count, quiet: settings.quiet, zone: zone)
    }

    /// The events the queue should hold now, beside the nodes.
    private func events(now: Instant, zone: TimeZone) -> [PeriodEvent] {
        guard settings.isOn, settings.tellsEvents, permission == .allowed else { return [] }
        return PeriodEvents.upcoming(clock, after: now, count: PeriodEvents.budget, quiet: settings.quiet, zone: zone)
    }

    /// Whether nodes ring: switched on, and the system allows it.
    var rings: Bool { settings.isOn && (permission == .allowed || ringsAsAlarms) }

    /// Whether calls ring as the system's alarms, not as notifications.
    var ringsAsAlarms: Bool { asCalls && ringingPermission == .allowed }

    /// Switches the alarms on or off. The system is asked the first time
    /// they are switched on, never before.
    func setOn(_ on: Bool, now: Instant, zone: TimeZone) async {
        settings.isOn = on
        keep()
        if on {
            if await centre.permission() == .notAsked { _ = await centre.ask() }
            if asCalls {
                await ringing.ask()
                await askToFilm?()
            }
        }
        await refill(now: now, zone: zone)
    }

    /// Asks for the system's alarms alone: the alarms were on before this
    /// version could ring as one.
    func askToRing(now: Instant, zone: TimeZone) async {
        await ringing.ask()
        await refill(now: now, zone: zone)
    }

    /// Whether the events that do not ring are told of.
    func setTellsEvents(_ tells: Bool, now: Instant, zone: TimeZone) async {
        settings.tellsEvents = tells
        keep()
        await refill(now: now, zone: zone)
    }

    func setQuiet(_ quiet: QuietHours, now: Instant, zone: TimeZone) async {
        settings.quiet = quiet
        keep()
        await refill(now: now, zone: zone)
    }

    /// Brings the queue to what the settings and the system allow now. Asked
    /// for again while it runs, it runs once more with the later moment.
    func refill(now: Instant, zone: TimeZone) async {
        wanted = (now, zone)
        guard !isFilling else { return }
        isFilling = true
        while let turn = wanted {
            wanted = nil
            await fill(now: turn.now, zone: turn.zone)
        }
        isFilling = false
    }

    /// Whether the first of the queue has rung, or was told of, by `now`: time to fill it again.
    func isDue(at now: Instant) -> Bool {
        guard !isFilling else { return false }
        return next.map { now >= $0.rings } ?? false || nextEvent.map { now >= $0.instant } ?? false
    }

    private func fill(now: Instant, zone: TimeZone) async {
        permission = await centre.permission()
        ringingPermission = asCalls ? await ringing.permission() : .unsupported
        if let tried, tried.ends <= now { self.tried = nil }
        let waiting = await centre.waiting().filter { $0.key != NodeAlarms.testID }
        let nodes = rings ? plan(now: now, zone: zone) : []
        var alarms = nodes.enumerated().map { index, node in
            AlarmModel.alarm(for: node, now: now, isLast: index == nodes.count - 1, tone: asCalls ? node.tone : nil)
        }
        (queued, next) = (nodes.count, nodes.first)
        half = nodes.isEmpty ? nil : nodes[(ringsAsAlarms ? min(NodeAlarms.ringingBudget, nodes.count) : nodes.count) / 2].rings
        if asCalls, ringingPermission == .allowed {
            // The first of them ring as alarms, and the test with them.
            var calls = Array(alarms.prefix(NodeAlarms.ringingBudget))
            alarms.removeFirst(calls.count)
            if let tried, tried.rings > now { calls.append(testAlarm(for: tried, now: now)) }
            if isInFront { calls.removeAll { $0.delay < AlarmModel.handover } }
            await ringing.set(calls)
        }
        let events = events(now: now, zone: zone)
        nextEvent = events.first
        alarms += events.map { event in
            QueuedAlarm(
                id: event.id, title: event.title, subtitle: event.subtitle, body: event.stamp,
                delay: AlarmModel.seconds(from: now, to: event.instant), node: event.instant.microseconds, kind: "")
        }
        // A Mac's notifications sound by themselves while another app is the
        // active one, though the window is seen: nobody asks this app first.
        if !asCalls, isInFront, isHushed() {
            alarms.removeAll { !$0.isEvent && $0.delay < AlarmModel.hush }
            for index in alarms.indices where alarms[index].delay < AlarmModel.hush { alarms[index].isQuiet = true }
        }
        let marks = Dictionary(uniqueKeysWithValues: alarms.map { ($0.id, $0.mark) })
        await centre.remove(waiting.filter { marks[$0.key] != $0.value }.map(\.key))
        for alarm in alarms where waiting[alarm.id] != alarm.mark { await centre.add(alarm) }
    }

    /// Rings once, a little later, to hear it: where a node rings as a
    /// call, as a call that can be answered.
    func test(now: Instant, zone: TimeZone = .current) async {
        if await centre.permission() == .notAsked { _ = await centre.ask() }
        permission = await centre.permission()
        guard permission == .allowed || ringsAsAlarms,
              let at = try? clock.instant(byStepping: .flavon, by: NodeAlarms.testFlavons, from: now),
              let node = NodeAlarms.madeUp(clock, ringing: at)
        else { return }
        if asCalls { tried = node }
        if ringsAsAlarms { await refill(now: now, zone: zone) } else { await centre.add(testAlarm(for: node, now: now)) }
        testLead = NodeAlarms.lead(clock, at: now, flavons: NodeAlarms.testFlavons)
    }

    private func testAlarm(for node: HelionNode, now: Instant) -> QueuedAlarm {
        QueuedAlarm(
            id: NodeAlarms.testID, title: "Fractonica", subtitle: node.subtitle, body: "", delay: AlarmModel.seconds(from: now, to: node.rings),
            node: 0, kind: "", tone: asCalls ? node.tone : nil)
    }

    /// The test was taken, or let ring out.
    func forgetTest() {
        (tried, testLead) = (nil, nil)
    }

    /// The app rings `node` itself: whatever the system rings for it ends.
    func takeOver(_ node: HelionNode) async {
        RingingPresses.hushed(node: node.isTest ? 0 : node.instant.microseconds, kind: node.isTest ? .node : node.kind)
        await ringing.hush()
    }

    /// How long until the test rings, in the core's words; `nil` when none was asked for.
    private(set) var testLead: String?

    /// The alarm of a node: its words, and how long until it rings.
    static func alarm(for node: HelionNode, now: Instant, isLast: Bool, tone: RingTone? = nil) -> QueuedAlarm {
        QueuedAlarm(
            id: node.id, title: node.title, subtitle: node.subtitle,
            body: isLast ? "\(node.stamp)\n\(lastLine)" : node.stamp,
            delay: seconds(from: now, to: node.rings), node: node.instant.microseconds, kind: node.kind.rawValue, tone: tone)
    }

    /// The node an alarm's press brought back, read again by the core.
    func node(at microseconds: Int64, _ kind: NodeKind) -> HelionNode? {
        NodeAlarms.node(clock, kind, at: Instant(microseconds: microseconds))
    }

    /// The system counts in seconds: the same two moments on its scale.
    private static func seconds(from start: Instant, to end: Instant) -> TimeInterval {
        Double(end.microseconds(since: start)) / 1_000_000
    }

    private func keep() {
        guard keeps, let data = try? JSONEncoder().encode(settings) else { return }
        UserDefaults.standard.set(data, forKey: AlarmModel.key)
    }
}
