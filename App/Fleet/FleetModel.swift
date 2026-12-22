import Foundation
import Observation
import FractonicaClient
import FractonicaKit
import FractonicaNode
import FractonicaRecords
import Network
#if os(iOS)
import UIKit
#elseif os(macOS)
import AppKit
#endif

/// Which boards the app shows (`--boards`).
enum FleetSource: Equatable, Sendable {
    /// The hub's that the journal is paired with. The app is then a device among them.
    case live
    /// Made-up ones, kept in memory. Nothing is sent anywhere.
    case demo
    /// None, and the app is no device.
    case off

    /// A launch that pins anything shows made-up boards when it opens one of
    /// their screens and none otherwise, so a test never sees or drives a
    /// real board. Only a journal of its own folder (`--journal-home`) or the
    /// live one asked for by name brings the hub's.
    init(_ arguments: LaunchArguments, journal: JournalSource) {
        switch arguments.boards {
        case "demo": self = .demo
        case "off": self = .off
        default:
            if case .live = journal {
                self = .live
            } else {
                let shows = arguments.screen.map { $0.tab == .boards || $0 == .device } ?? false
                self = shows ? .demo : .off
            }
        }
    }
}

/// A place on a board: a value of an instrument, or a command of it.
struct ControlKey: Hashable, Sendable {
    let board: String
    let instrument: String
    let member: String
}

/// The boards of the paired hub, and this app as one of them (UNIFY-1 stage
/// 3, docs/design/unify-u1-stage3.md).
///
/// It stands on the journal's pairing: the hub, the token and the address are
/// the journal's (`JournalModel.engine`), and what the hub lets this app do
/// (its scopes) says whether there are boards to show and whether the app may
/// be a device. Two connections come of it, each on its own terms:
///
/// - the **node** (`FleetNode`): the app is there for the hub while it is on
///   screen, with its battery, and answers "identify";
/// - the **link** (`FleetLink`): the boards' values as they change, open only
///   while a screen of BOARDS is shown.
///
/// Neither is needed for the journal, and nothing here holds it up.
@MainActor
@Observable
final class FleetModel {
    let source: FleetSource
    /// The boards as the hub last told them, and how the link stands.
    private(set) var link = FleetLink.Status()
    /// What the hub lets this app do; `nil` until it was asked once.
    private(set) var standing: Standing?
    /// Why the hub did not make the app a device, in the hub's words.
    private(set) var nodeProblem: String?
    /// Whether the hub has the app among its devices now.
    private(set) var isDevice = false
    /// The board and the instrument whose pages are shown.
    var shownBoard: String?
    var shownInstrument: String?
    /// What was set and not answered yet: shown hollow.
    private(set) var pending: [ControlKey: JSONValue] = [:]
    /// What came of the last command given at each place.
    private(set) var answers: [ControlKey: CommandAnswer] = [:]
    /// The commands that wait for their answer.
    private(set) var running: Set<ControlKey> = []
    /// The name the app shows itself with while someone looks for it.
    private(set) var identity: String?

    /// What is kept between runs, so that the tab is there at once and with the hub away.
    struct Standing: Codable, Equatable, Sendable {
        var hub: String
        var client: String
        var scopes: [String]
        /// The app's own name among the devices.
        var alias: String?

        var mayBoards: Bool { scopes.contains("devices") }
        var mayBeDevice: Bool { scopes.contains("node") }
        /// What an app wants to be allowed (what a new pairing gives).
        static let wanted = ["read", "write", "search", "devices", "node"]
    }

    @ObservationIgnored private let engine: SyncEngine
    @ObservationIgnored private let vault: any TokenVault
    @ObservationIgnored private let folder: URL?
    @ObservationIgnored private let fleetLink: FleetLink
    @ObservationIgnored private let node: FleetNode?
    @ObservationIgnored private var watchers: [Task<Void, Never>] = []
    @ObservationIgnored private let live: LiveModel
    @ObservationIgnored private var settling: Task<Void, Never>?
    /// Whether the asking only waits for its next try.
    @ObservationIgnored private var isWaiting = false
    @ObservationIgnored private var network: NWPathMonitor?
    @ObservationIgnored private var showing: Task<Void, Never>?
    @ObservationIgnored private var isFront = false
    @ObservationIgnored private var isSettled = false
    @ObservationIgnored private var isPaired = false
    @ObservationIgnored private var isOpen = false

    /// Whether a screen of BOARDS is shown: the link is open only then.
    var isWatched = false {
        didSet { if isWatched != oldValue { openOrClose() } }
    }

    /// Where a live fleet keeps what it knows between runs.
    static func folder(of journal: JournalModel) -> URL? { journal.home?.appendingPathComponent("fleet", isDirectory: true) }

    init(source: FleetSource, journal: JournalModel, live: LiveModel, now: Instant) {
        self.source = source
        self.live = live
        engine = journal.engine
        vault = journal.vault
        folder = source == .live ? FleetModel.folder(of: journal) : nil
        let engine = journal.engine
        fleetLink = FleetLink(catalogFile: folder?.appendingPathComponent("catalog.json")) { await engine.api() }
        node = folder.map {
            FleetNode(
                folder: $0.appendingPathComponent("node", isDirectory: true), board: FleetModel.board, profile: FleetModel.profile,
                version: Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "0",
                instruments: live.instruments.map(\.entry))
        }
        switch source {
        case .live:
            standing = folder.flatMap { try? Data(contentsOf: $0.appendingPathComponent("standing.json")) }
                .flatMap { try? JSONDecoder().decode(Standing.self, from: $0) }
            isPaired = standing != nil
        case .demo:
            link.state = .open
            link.fleet = FleetDemo.fleet(at: RecordTime.seconds(now))
            standing = Standing(hub: "demo", client: "demo", scopes: Standing.wanted, alias: FleetDemo.thisDevice)
            isDevice = true
        case .off:
            break
        }
        node?.onLink = { [weak self] up in self?.linked(up) }
        node?.onIdentify = { [weak self] in self?.showIdentity() }
        if let node { live.lend(through: node) }
        journal.onPaired = { [weak self] in self?.pairedAnew() }
    }

    /// Whether BOARDS is among the tabs: a paired hub lets the app see its
    /// boards. It stays while that hub is out of reach.
    var showsTab: Bool { source != .off && standing?.mayBoards == true }

    /// Whether the hub is known not to let this app see its boards, or be a
    /// device: it was paired before the hub knew either.
    var lacksRights: Bool { standing.map { !$0.mayBoards || !$0.mayBeDevice } ?? false }

    /// The id the app has among the devices.
    var deviceID: String { source == .demo ? FleetDemo.thisDeviceID : vault.nodeID() }

    func board(_ id: String?) -> Board? { id.flatMap { link.fleet.boards[$0] } }

    /// Whether a command can reach the board now.
    func canReach(_ board: Board) -> Bool { link.state == .open && board.isHere }

    // MARK: Front and background

    /// The app came to the front (or never left it).
    func activate() {
        guard source == .live, !isFront else { return }
        isFront = true
        isSettled = false
        if watchers.isEmpty {
            let engine = engine, fleetLink = fleetLink
            watchers.append(Task { [weak self] in
                await engine.load()
                for await status in await engine.statusUpdates() { self?.took(status) }
            })
            watchers.append(Task { [weak self] in
                for await status in await fleetLink.updates() { self?.took(status) }
            })
            watchers.append(Task { [weak self] in
                for await battery in SystemBattery.changes() { self?.node?.set(battery: battery) }
            })
            // Another network, or one again: whatever waits for its next try has it now.
            let network = NWPathMonitor()
            network.pathUpdateHandler = { [weak self] path in
                guard path.status == .satisfied else { return }
                Task { @MainActor in self?.hurry() }
            }
            network.start(queue: .main)
            self.network = network
            #if os(macOS)
            // Told in the middle of quitting, and waited for: nothing runs after it.
            NotificationCenter.default.addObserver(forName: NSApplication.willTerminateNotification, object: nil, queue: nil) { [weak self] _ in
                MainActor.assumeIsolated { self?.node?.stopAndWait(.shutdown) }
            }
            #endif
        } else if isPaired {
            settle()
        }
        openOrClose()
    }

    /// The app left the screen. On a phone the node says it sleeps, in the few
    /// seconds the system gives for that; a Mac's app goes on being there.
    func rest() {
        guard source == .live, isFront else { return }
        isFront = false
        openOrClose()
        #if os(iOS)
        settling?.cancel()
        guard let node, node.isRunning else { return }
        let time = BackgroundTime()
        time.begin()
        Task {
            await node.stop(.sleep)
            time.end()
        }
        #endif
    }

    /// The hub's scopes are asked again, and with them everything else: after
    /// the person pressed `Sync now`, or changed something on the hub.
    func askAgain() {
        guard source == .live, isPaired else { return }
        isSettled = false
        settle()
    }

    // MARK: The pairing

    /// The journal's link to the hub changed. A hub that revoked the app has
    /// ended what was between them, as if it had been unpaired here.
    private func took(_ status: SyncEngine.Status) {
        guard status.state != .unpaired, status.state != .revoked, let paired = status.link else { return unpaired() }
        isPaired = true
        // The switches of cameras and microphone were given to one hub.
        live.belongs(to: LiveModel.Owner(hub: paired.hub, client: paired.client))
        if let standing, standing.hub != paired.hub || standing.client != paired.client {
            // Another hub, or this one paired anew: what was allowed before says nothing now.
            self.standing = nil
            isSettled = false
            openOrClose()
            // The node still speaks to the hub it was started for.
            let node = node
            Task { await node?.stop(.shutdown) }
        }
        if status.state == .idle, !isSettled, settling == nil || isWaiting { settle() }
    }

    /// A new code brings its own rights, also at the hub that had the app
    /// before. What is being asked now is asked with the old token: a hub that
    /// allows less ends the node while the pairing is still on its way here.
    private func pairedAnew() {
        guard source == .live else { return }
        settling?.cancel()
        settling = nil
        isWaiting = false
        isSettled = false
        Task { took(await engine.status) }
    }

    /// The hub has the app among its devices, or no longer. Lost while the
    /// node runs, it may be the network, or the hub took the right away: then
    /// it answers the node no more, and only says so when it is asked.
    private func linked(_ up: Bool) {
        isDevice = up
        if !up, node?.isRunning == true, isHereToStay { askAgain() }
    }

    /// The boards' link changed, or something on a board did.
    private func took(_ status: FleetLink.Status) {
        let wasRefused = link.state == .refused
        link = status
        // The hub took back what it allowed: ask what is left.
        if status.state == .refused, !wasRefused { askAgain() }
    }

    private func unpaired() {
        isPaired = false
        isSettled = false
        settling?.cancel()
        settling = nil
        nodeProblem = nil
        live.belongs(to: nil)
        guard standing != nil || node?.isRunning == true else { return }
        standing = nil
        keepStanding()
        shownBoard = nil
        shownInstrument = nil
        let node = node, fleetLink = fleetLink
        isOpen = false
        Task {
            await node?.stop(.shutdown)
            await fleetLink.forgetFleet()
        }
    }

    /// Asks the hub what this app may do and makes it a device. A hub that
    /// does not answer is asked again, until the app leaves the front: soon
    /// at first, because a window on the hub may be waiting for this app's
    /// camera, and at once when the network changes or the journal reached
    /// the hub (``hurry()``).
    private func settle() {
        settling?.cancel()
        isWaiting = false
        settling = Task { [weak self] in
            var wait = 0.3
            var patience = FleetModel.firstPatience
            while !Task.isCancelled {
                guard let self, await self.settleOnce(patience: patience) == false, !Task.isCancelled else { break }
                self.isWaiting = true
                try? await Task.sleep(for: .seconds(wait))
                guard !Task.isCancelled else { break }
                self.isWaiting = false
                wait = min(10, wait * 2)
                // A slow way to the hub is given more time, once it showed itself to be one.
                patience = min(HubAPI.timeout, patience + 1)
            }
            if !Task.isCancelled { self?.settling = nil }
        }
    }

    /// How long the first questions may take, in seconds.
    private static let firstPatience = 3.0

    /// The next try, now, if the asking only waits for it.
    private func hurry() {
        if isWaiting, isPaired, isHereToStay { settle() }
    }

    /// Answers whether the hub was heard, whatever it said.
    private func settleOnce(patience: TimeInterval) async -> Bool {
        guard let api = await engine.api(), let node else { return false }
        let block = NodeBlock(deviceID: vault.nodeID(), board: FleetModel.board, profile: FleetModel.profile)
        // A hub that let the app be a device before is asked everything at
        // once: three answers in the time of one.
        let early = standing?.mayBeDevice == true ? Task { try await api.enrol(block, timeout: patience) } : nil
        defer { early?.cancel() }
        async let asked = api.info(timeout: patience)
        async let named = api.me(timeout: patience)
        guard let hub = try? await asked else { return false }
        do {
            let me = try await named
            guard !Task.isCancelled, isPaired else { return true }
            standing = Standing(hub: hub.id, client: me.id, scopes: me.scopes, alias: me.node?.alias)
            keepStanding()
            openOrClose()
            guard me.scopes.contains("node") else {
                nodeProblem = nil
                isSettled = true
                // Nobody to lend to: given the right again, the app asks the person again.
                live.belongs(to: nil)
                await node.stop(.shutdown)
                return true
            }
            let enrolment = if let early { try await early.value } else { try await api.enrol(block, timeout: patience) }
            guard !Task.isCancelled, isPaired, isHereToStay else { return true }
            standing?.alias = enrolment.alias
            keepStanding()
            nodeProblem = nil
            let runs = await node.start(with: enrolment, streamPort: hub.streamPort, battery: SystemBattery.now)
            if !runs { nodeProblem = "The node could not be started" }
            // Left the screen while it was starting.
            if !isHereToStay { await node.stop(.sleep) }
            isSettled = true
            return true
        } catch let error as HubError where error.status != 0 {
            guard !Task.isCancelled else { return true }
            // 404: a hub from before apps could be devices. 401 is the journal's to tell.
            if error.status != 404, !error.isUnauthorized { nodeProblem = error.message }
            isSettled = true
            return true
        } catch {
            return false
        }
    }

    /// On a phone the node lives while the app is on screen, on a Mac as long as the app runs.
    private var isHereToStay: Bool {
        #if os(macOS)
        return true
        #else
        return isFront
        #endif
    }

    private func keepStanding() {
        guard let folder else { return }
        let file = folder.appendingPathComponent("standing.json")
        guard let standing, let data = try? JSONEncoder().encode(standing) else {
            try? FileManager.default.removeItem(at: file)
            return
        }
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        try? data.write(to: file, options: .atomic)
    }

    /// Opens the link while boards are shown and may be seen, and closes it otherwise.
    private func openOrClose() {
        guard source == .live else { return }
        let opens = isWatched && isFront && showsTab
        guard opens != isOpen else { return }
        isOpen = opens
        let fleetLink = fleetLink
        Task { if opens { await fleetLink.start() } else { await fleetLink.stop() } }
    }

    // MARK: Commands

    /// Sets a value of an instrument with the command that sets it. It is
    /// shown as asked for, hollow, until the board says what it is.
    func set(_ property: CatalogField, to value: JSONValue, with setter: PropertySetter, of instrument: Instrument, on board: Board) async {
        let key = ControlKey(board: board.id, instrument: instrument.name, member: property.name)
        guard pending[key] == nil else { return }
        guard let arguments = setter.arguments(value, values: board.values[instrument.name] ?? [:]) else {
            answers[key] = CommandAnswer(ok: false, status: "not_ready", message: "The board has not said its other values yet")
            return
        }
        pending[key] = value
        answers[key] = nil
        let answer = await send(setter.command, arguments, to: instrument, on: board)
        if answer.ok {
            // The board tells its new value beside the answer, a moment before it or after.
            for _ in 0 ..< 20 where self.board(board.id)?.values[instrument.name]?[property.name] != value {
                try? await Task.sleep(for: .milliseconds(50))
            }
        } else {
            answers[key] = answer
        }
        pending[key] = nil
    }

    /// Gives an instrument a command.
    func run(_ command: String, _ arguments: JSONObject = [:], of instrument: Instrument, on board: Board) async {
        let key = ControlKey(board: board.id, instrument: instrument.name, member: command)
        guard !running.contains(key) else { return }
        running.insert(key)
        answers[key] = nil
        answers[key] = await send(command, arguments, to: instrument, on: board)
        running.remove(key)
    }

    /// Asks the board itself to show which one it is.
    func identify(_ board: Board) async {
        await run("identify", of: FleetModel.itself, on: board)
    }

    /// The board as an instrument of itself (`fr.node`).
    nonisolated static let itself = Instrument(name: "node", capability: "fr.node", port: 0)

    func answer(_ board: Board, _ instrument: Instrument, _ member: String) -> CommandAnswer? {
        answers[ControlKey(board: board.id, instrument: instrument.name, member: member)]
    }

    /// Forgets what was answered: another page is opened.
    func forgetAnswers() { answers = [:] }

    private func send(_ command: String, _ arguments: JSONObject, to instrument: Instrument, on board: Board) async -> CommandAnswer {
        if source == .demo { return FleetDemo.answer(command, arguments, of: instrument, on: board, in: &link.fleet) }
        return await fleetLink.send(command, to: instrument.name, of: board.id, arguments: arguments)
    }

    // MARK: Identify

    /// Someone asks which one this is: the phone taps, and its name stands
    /// over whatever is shown for a while. Nothing flashes.
    func showIdentity() {
        identity = standing?.alias ?? FleetModel.profile
        showing?.cancel()
        showing = Task { [weak self] in
            // It may have been renamed on the hub since: the name that is looked for is that one.
            Task { [weak self] in
                guard let self, let alias = try? await self.engine.api()?.me().node?.alias, alias != self.standing?.alias else { return }
                self.standing?.alias = alias
                self.keepStanding()
                if self.identity != nil { self.identity = alias }
            }
            #if os(iOS)
            let tap = UIImpactFeedbackGenerator(style: .heavy)
            for _ in 0 ..< 6 {
                tap.impactOccurred()
                try? await Task.sleep(for: .milliseconds(300))
                if Task.isCancelled { return }
            }
            #endif
            try? await Task.sleep(for: FleetModel.identityStays)
            if !Task.isCancelled { self?.identity = nil }
        }
    }

    /// How long the name stands after the taps.
    static let identityStays = Duration.seconds(5)

    // MARK: What the app is

    /// What it runs on, as a board's kind is written.
    static var board: String {
        #if os(macOS)
        return "apple-mac"
        #else
        return UIDevice.current.userInterfaceIdiom == .pad ? "apple-ipad" : "apple-iphone"
        #endif
    }

    /// Which app it is.
    static let profile = FleetNodeProfile.app
}
