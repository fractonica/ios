import Foundation
import Observation
import FractonicaClient
import FractonicaInstruments
import FractonicaKit
import FractonicaRecords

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
/// - the **device** (`DeviceModel` of FractonicaInstruments, which the small
///   app Fractonica Device stands on as well): the app is there for the hub
///   while it is on screen, with its battery, and answers "identify";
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
    /// The app as a device of the hub.
    let device: DeviceModel
    /// The board and the instrument whose pages are shown.
    var shownBoard: String?
    var shownInstrument: String?
    /// What was set and not answered yet: shown hollow.
    private(set) var pending: [ControlKey: JSONValue] = [:]
    /// What came of the last command given at each place.
    private(set) var answers: [ControlKey: CommandAnswer] = [:]
    /// The commands that wait for their answer.
    private(set) var running: Set<ControlKey> = []

    typealias Standing = DeviceModel.Standing

    /// What the hub lets this app do; `nil` until it was asked once.
    var standing: Standing? { device.standing }
    /// Why the hub did not make the app a device, in the hub's words.
    var nodeProblem: String? { device.problem }
    /// Whether the hub has the app among its devices now.
    var isDevice: Bool { device.isDevice }
    /// The name the app shows itself with while someone looks for it.
    var identity: String? { device.identity }

    @ObservationIgnored private let engine: SyncEngine
    @ObservationIgnored private let fleetLink: FleetLink
    @ObservationIgnored private var watchers: [Task<Void, Never>] = []
    @ObservationIgnored private var isFront = false
    @ObservationIgnored private var isOpen = false

    /// Whether a screen of BOARDS is shown: the link is open only then.
    var isWatched = false {
        didSet { if isWatched != oldValue { openOrClose() } }
    }

    /// Where a live fleet keeps what it knows between runs.
    static func folder(of journal: JournalModel) -> URL? { journal.home?.appendingPathComponent("fleet", isDirectory: true) }

    /// `page`: what a made-up hub has for the screen (`--screen-page`).
    init(source: FleetSource, journal: JournalModel, live: LiveModel, now: Instant, page: URL? = nil) {
        self.source = source
        engine = journal.engine
        let folder = source == .live ? FleetModel.folder(of: journal) : nil
        let engine = journal.engine
        fleetLink = FleetLink(catalogFile: folder?.appendingPathComponent("catalog.json")) { await engine.api() }
        if let folder {
            device = DeviceModel(profile: FleetModel.profile, folder: folder, vault: journal.vault, live: live) { await engine.api() }
        } else {
            device = DeviceModel(
                shownAs: source == .demo ? Standing(hub: "demo", client: "demo", scopes: Standing.wanted, alias: FleetDemo.thisDevice) : nil,
                profile: FleetModel.profile, live: live, page: page)
        }
        if source == .demo {
            link.state = .open
            link.fleet = FleetDemo.fleet(at: RecordTime.seconds(now))
        }
        device.onStanding = { [weak self] in self?.openOrClose() }
        device.onEnd = { [weak self] in self?.forget() }
        journal.onPaired = { [weak self] in
            self?.device.pairedAnew { DeviceModel.Pairing(await engine.status) }
        }
    }

    /// Whether BOARDS is among the tabs: a paired hub lets the app see its
    /// boards. It stays while that hub is out of reach.
    var showsTab: Bool { source != .off && standing?.mayBoards == true }

    /// Whether the hub is known not to let this app see its boards, or be a
    /// device: it was paired before the hub knew either.
    var lacksRights: Bool { standing.map { !$0.mayBoards || !$0.mayBeDevice } ?? false }

    /// The id the app has among the devices.
    var deviceID: String { source == .demo ? FleetDemo.thisDeviceID : device.deviceID }

    func board(_ id: String?) -> Board? { id.flatMap { link.fleet.boards[$0] } }

    /// Whether a command can reach the board now.
    func canReach(_ board: Board) -> Bool { link.state == .open && board.isHere }

    // MARK: Front and background

    /// The app came to the front (or never left it).
    func activate() {
        // Nobody is told of a made-up device, but it has its screen.
        guard source == .live else { return device.activate() }
        guard !isFront else { return }
        isFront = true
        if watchers.isEmpty {
            let engine = engine, fleetLink = fleetLink
            watchers.append(Task { [weak self] in
                await engine.load()
                for await status in await engine.statusUpdates() { self?.device.took(DeviceModel.Pairing(status)) }
            })
            watchers.append(Task { [weak self] in
                for await status in await fleetLink.updates() { self?.took(status) }
            })
        }
        device.activate()
        openOrClose()
    }

    /// The app left the screen: the boards are not listened to, and on a phone
    /// the hub is told that the device sleeps.
    func rest() {
        guard source == .live else { return device.rest() }
        guard isFront else { return }
        isFront = false
        openOrClose()
        device.rest()
    }

    /// The hub's scopes are asked again, and with them everything else: after
    /// the person pressed `Sync now`, or changed something on the hub.
    func askAgain() { device.askAgain() }

    // MARK: The pairing

    /// The boards' link changed, or something on a board did.
    private func took(_ status: FleetLink.Status) {
        let wasRefused = link.state == .refused
        link = status
        // The hub took back what it allowed: ask what is left.
        if status.state == .refused, !wasRefused { askAgain() }
    }

    /// What was between the app and its hub is over: its boards are forgotten.
    private func forget() {
        shownBoard = nil
        shownInstrument = nil
        isOpen = false
        let fleetLink = fleetLink
        Task { await fleetLink.forgetFleet() }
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

    /// Which app it is.
    static let profile = FleetNodeProfile.app
}

extension DeviceModel.Standing {
    /// What this app wants to be allowed (what a new pairing gives).
    static let wanted = ["read", "write", "search", "devices", "node"]
}

extension DeviceModel.Pairing {
    /// The journal's link to the hub. A hub that revoked the app has ended
    /// what was between them, as if it had been unpaired here.
    init?(_ status: SyncEngine.Status) {
        guard status.state != .unpaired, status.state != .revoked, let link = status.link else { return nil }
        self.init(hub: link.hub, client: link.client, isReached: status.state == .idle)
    }
}
