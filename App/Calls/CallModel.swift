import Foundation
import Observation
import FractonicaKit

/// The calls of the nodes, as the app holds them: which one is on screen,
/// what became of the last ones, and when the next rings by itself.
///
/// In front the app rings a call itself, on whatever screen it shows.
/// Elsewhere the system rings it (`AlarmModel`: an alarm where the system
/// has them, else a notification), and what is pressed there leads here.
/// A call that nobody took is written as missed the next time the app is in
/// front.
@MainActor
@Observable
final class CallModel {
    /// What the model asks of the app round it.
    struct World {
        var now: @MainActor () -> Instant
        var zone: @MainActor () -> TimeZone
        var hands: CallHands
        var makeCameras: @MainActor () -> any CallCameras
        /// The cameras are someone else's now (a story is filmed, a code is
        /// read): the call waits, and is not missed for it.
        var isBusy: @MainActor () -> Bool
        /// The nodes from a moment on that entries of any device already
        /// tell of, by the moment in their `capture`.
        var captured: @MainActor (Instant) async -> [Instant]
        /// The calls an earlier launch did not come to write.
        var unwritten: @MainActor () -> [UnwrittenCall] = { [] }
        /// Asks the system for the time to end a call when the app leaves
        /// the front, or gives it back.
        var stays: @MainActor (Bool) -> Void = { _ in }
        /// Whether this device writes the missed calls: one of a person's
        /// devices does (the phone).
        var writesMissed: Bool
        /// A call is over and kept: the journal shows it.
        var showJournal: @MainActor () -> Void
        /// A few seconds of a sound, to hear it.
        var preview: @MainActor (RingTone) -> Void = { _ in }
    }

    /// The call on screen; `nil` when there is none.
    private(set) var session: CallSession?
    private(set) var log: CallLog

    private let clock: Catalogue
    private let alarms: AlarmModel
    private let world: World
    private var wake: Task<Void, Never>?
    private var sweeping: Task<Void, Never>?
    /// A press on an alarm that came while another call was on screen.
    private var waiting: RingingPresses.Press?
    /// Calls that were written, or tried, in this launch.
    private var unwritable: Set<String> = []
    /// The app rings by itself only for calls that are the device's own.
    private let ringsItself: Bool

    /// How many Helions back a missed call is still written.
    static let sweep = 15

    /// - Parameter ringsItself: whether a node rings by itself when its time
    ///   comes (not on a pinned launch).
    init(clock: Catalogue, alarms: AlarmModel, log: CallLog, ringsItself: Bool, world: World) {
        (self.clock, self.alarms, self.log, self.ringsItself, self.world) = (clock, alarms, log, ringsItself, world)
        guard ringsItself else { return }
        RingingPresses.take = { [weak self] in self?.take($0) }
    }

    /// Whether a node rings as a call here.
    var isOffered: Bool { alarms.asCalls }
    /// Whether the app rings the next node itself, being in front.
    var willRing: Bool { isOffered && ringsItself && alarms.isInFront }

    // MARK: In front, and not

    /// The app came to the front, or something changed that a call waits for.
    func activate() {
        guard ringsItself else { return }
        world.stays(false)
        // Whether or not the alarms are still on.
        guard isOffered else { return writeUnwritten() }
        alarms.isInFront = true
        Task {
            // What the system allows is known from here on.
            await alarms.refill(now: world.now(), zone: world.zone())
            look()
            writeUnwritten()
            wait()
        }
    }

    /// Writes what an earlier launch filmed and did not come to write, one
    /// after another; a node that rings goes first.
    private func writeUnwritten() {
        guard session == nil, let call = world.unwritten().first(where: { !unwritable.contains($0.entry.node.id) }) else { return }
        // Tried once a launch: one that cannot be written does not come back at every look.
        unwritable.insert(call.entry.node.id)
        begin(call.entry.node, emoji: call.entry.emoji, cameras: NoCallCameras()).write(call)
    }

    /// Waits for what rings next, while the app is in front.
    private func wait() {
        wake?.cancel()
        guard alarms.isInFront else { return }
        wake = Task { [weak self] in
            while !Task.isCancelled {
                guard let pause = self?.untilNext() else { return }
                try? await Task.sleep(for: .seconds(pause), tolerance: .milliseconds(50))
                guard !Task.isCancelled else { return }
                await self?.turn()
            }
        }
    }

    /// What rings next has changed: the wait for it begins again.
    func reschedule() { wait() }

    /// The app left the front: the system rings from here on.
    func rest() {
        alarms.isInFront = false
        wake?.cancel()
        wake = nil
        if session != nil { world.stays(true) }
    }

    /// Seconds until there is something to do: the next node's alarm is to
    /// be taken back, or it rings. Looked at again every quarter of an hour:
    /// the device's clock may be set.
    private func untilNext() -> Double {
        let now = world.now()
        let after = [alarms.next?.rings, alarms.tried?.rings, session == nil ? ringing()?.ends : nil].compactMap { $0 }
            .map { Double($0.microseconds - now.microseconds) / 1_000_000 }
        let due = (after + after.map { $0 - AlarmModel.handover }).filter { $0 > 0 }.min() ?? .infinity
        return min(due + 0.01, 900)
    }

    private func turn() async {
        look()
        await alarms.refill(now: world.now(), zone: world.zone())
        look()
    }

    /// Rings what rings now and was not taken, and writes what was missed.
    func look() {
        guard ringsItself, isOffered, alarms.isInFront else { return }
        sweepMissed()
        guard session == nil, let node = ringing(), !RingingPresses.isDeclining(node) else { return }
        guard !world.isBusy() else {
            // Not missed: the person is filming at that very node.
            if !node.isTest { log.mark(node, nil) }
            return
        }
        open(node, .ringing)
    }

    /// The node that rings now and that nobody took.
    private func ringing() -> HelionNode? {
        let now = world.now()
        if let tried = alarms.tried, tried.isRinging(at: now) { return tried }
        guard alarms.rings, let node = NodeAlarms.ringing(clock, at: now, quiet: alarms.settings.quiet, zone: world.zone()),
              log[node] == nil || log[node]?.outcome == nil
        else { return nil }
        return node
    }

    // MARK: A call

    func preview(_ tone: RingTone) {
        guard ringsItself, session == nil, !world.isBusy() else { return }
        world.preview(tone)
    }

    /// Opens a call, unless one is on screen.
    @discardableResult
    func open(_ node: HelionNode, _ start: CallSession.Start) -> Bool {
        guard session == nil else { return false }
        if node.isTest { alarms.forgetTest() }
        let call = begin(node, emoji: EmojiCatalog.random(), cameras: world.makeCameras())
        Task { await alarms.takeOver(node) }
        call.open(start)
        return true
    }

    private func begin(_ node: HelionNode, emoji: String, cameras: any CallCameras) -> CallSession {
        let call = CallSession(node: node, emoji: emoji, cameras: cameras, clock: clock, hands: world.hands)
        call.onTaken = { [weak self] outcome in self?.log.mark(node, outcome) }
        call.onOver = { [weak self] outcome in self?.over(node, outcome) }
        session = call
        return call
    }

    private func over(_ node: HelionNode, _ outcome: CallOutcome?) {
        session = nil
        unwritable.insert(node.id)
        world.stays(false)
        switch outcome {
        case .missed?: sweepMissed()
        case .some: world.showJournal()
        case nil: break
        }
        // Pressed on an alarm while the last call was being written.
        if let press = waiting {
            waiting = nil
            take(press)
        }
        look()
        writeUnwritten()
    }

    /// A button of an alarm was pressed.
    private func take(_ press: RingingPresses.Press) {
        guard let node = node(press.node, press.kind) else { return }
        if let session, session.node.id == node.id {
            // It rang in the app already as the app came to the front.
            if press.answers { session.answer() } else { session.decline() }
            return
        }
        guard session == nil else { return waiting = press }
        guard node.isTest || log[node]?.outcome == nil else { return }
        // One the system rang late films all the same.
        guard node.isRinging(at: world.now()) || (press.answers && node.rings <= world.now() && world.now() < node.closes)
        else { return world.showJournal() }
        open(node, press.answers ? .answered : .declined)
    }

    /// A notification was pressed: its call while it rings, else the journal,
    /// where it stands as missed.
    func open(alarmAt microseconds: Int64, _ kind: NodeKind) {
        guard session == nil else { return }
        if let node = node(microseconds, kind), node.isRinging(at: world.now()), node.isTest || log[node]?.outcome == nil {
            open(node, .ringing)
        } else {
            world.showJournal()
        }
    }

    private func node(_ microseconds: Int64, _ kind: NodeKind) -> HelionNode? {
        microseconds == 0 ? alarms.tried : alarms.node(at: microseconds, kind)
    }

    // MARK: Missed calls

    /// Writes an entry for every node that rang out and that nobody took,
    /// since the alarms are on and at most ``sweep`` Helions back.
    func sweepMissed() {
        guard alarms.settings.isOn else { return log.since = nil }
        guard alarms.rings else {
            // Refused by the system, no node rings, and none is missed.
            if alarms.permission == .refused { log.since = nil }
            return
        }
        let now = world.now()
        guard let since = log.since else { return log.since = now }
        guard world.writesMissed, sweeping == nil else { return }
        let far = (try? clock.instant(byStepping: .helion, by: -CallModel.sweep, from: now)) ?? now
        let nodes = NodeAlarms.rungOut(clock, from: max(since, far), to: now, quiet: alarms.settings.quiet, zone: world.zone())
            .filter { log[$0] == nil && session?.node.id != $0.id }
        guard !nodes.isEmpty else { return }
        sweeping = Task {
            let captured = await world.captured(nodes[0].instant)
            for node in nodes where log[node] == nil {
                // Another device, or the first app, took it.
                let isCaptured = captured.contains { abs($0.microseconds - node.instant.microseconds) < 1_000_000 }
                if !isCaptured {
                    guard await world.hands.keep(CallEntry(node: node, outcome: .missed, emoji: CallModel.missedSign)) else { continue }
                }
                log.mark(node, isCaptured ? nil : .missed)
            }
            sweeping = nil
        }
    }

    /// What was asked to ring changed (the quiet hours): what rang before is
    /// no longer known.
    func beginAnew() {
        log.since = alarms.settings.isOn ? world.now() : nil
        reschedule()
    }

    /// A missed call's emoji, as in the old journal.
    static let missedSign = "🔴"
}
