import Foundation
import FractonicaClient
import FractonicaEarlier
import FractonicaNode
import Network
#if os(iOS)
import UIKit
#elseif os(macOS)
import AppKit
#endif

/// The app as a device of the hub it is paired with (UNIFY-1 stage 3,
/// docs/design/unify-u1-stage3.md): it is there for the hub while it is on
/// screen, with its battery and with what it lends (``LiveModel``), and
/// answers "identify".
///
/// The pairing itself is the app's: it says when there is one
/// (``took(_:)``, ``pairedAnew(_:)``) and gives the hub's API with its token.
/// What is kept here is what the hub allowed, so that it is known at once and
/// with the hub away.
@MainActor
public final class DeviceModel: Telling {
    /// What the hub lets this app do; `nil` until it was asked once.
    @Told public private(set) var standing: Standing?
    /// Why the hub did not make the app a device, in the hub's words.
    @Told public private(set) var problem: String?
    /// Whether the hub has the app among its devices now.
    @Told public private(set) var isDevice = false
    /// The name the app shows itself with while someone looks for it.
    @Told public private(set) var identity: String?

    /// What is kept between runs.
    public struct Standing: Codable, Equatable, Sendable {
        public var hub: String
        public var client: String
        public var scopes: [String]
        /// The app's own name among the devices.
        public var alias: String?
        /// Whether the hub has a page for the app's screen; `nil` until it was asked.
        public var screens: Bool?

        public init(hub: String, client: String, scopes: [String], alias: String? = nil, screens: Bool? = nil) {
            self.hub = hub
            self.client = client
            self.scopes = scopes
            self.alias = alias
            self.screens = screens
        }

        public var mayBoards: Bool { scopes.contains("devices") }
        public var mayBeDevice: Bool { scopes.contains("node") }
    }

    /// The pairing the app has.
    public struct Pairing: Equatable, Sendable {
        public var hub: String
        public var client: String
        /// Whether the hub is known to answer now: it is worth asking.
        public var isReached: Bool

        public init(hub: String, client: String, isReached: Bool = true) {
            self.hub = hub
            self.client = client
            self.isReached = isReached
        }
    }

    /// What the hub allows is known, or changed, or is not known any more.
    public var onStanding: (() -> Void)?
    /// What was between the app and its hub is over.
    public var onEnd: (() -> Void)?
    /// The hub does not know the app's token: it was revoked there.
    public var onRefused: (() -> Void)?

    /// What the hub puts on the glass; `nil` where no screen is lent (a Mac).
    public let screen: ScreenModel?

    /// Which app it is among the devices.
    private let profile: String
    private let live: LiveModel
    private let folder: URL?
    private let vault: any TokenVault
    private let api: @Sendable () async -> HubAPI?
    private let node: FleetNode?
    private var battery: Task<Void, Never>?
    private var settling: Task<Void, Never>?
    /// Whether the asking only waits for its next try.
    private var isWaiting = false
    private var network: NWPathMonitor?
    private var showing: Task<Void, Never>?
    private var isFront = false
    private var isSettled = false
    private var isPaired = false

    /// `folder` is where the device keeps what it knows between runs, and
    /// `vault` holds the id it has among the devices. `api` is the hub's, with
    /// the app's token; `nil` when there is no hub. `screen`: what a screen is to the app.
    public init(
        profile: String, folder: URL, vault: any TokenVault, live: LiveModel, screen place: ScreenModel.Place = .comesOver,
        api: @escaping @Sendable () async -> HubAPI?
    ) {
        self.profile = profile
        self.live = live
        self.folder = folder
        self.vault = vault
        self.api = api
        let node = FleetNode(
            folder: folder.appendingPathComponent("node", isDirectory: true), board: ThisDevice.board, profile: profile,
            version: ThisDevice.version, instruments: live.instruments.map(\.entry))
        self.node = node
        screen = ScreenModel.lent(by: live, as: place) { try await api()?.screen() }
        standing = (try? Data(contentsOf: folder.appendingPathComponent("standing.json")))
            .flatMap { try? JSONDecoder().decode(Standing.self, from: $0) }
        isPaired = standing != nil
        node.onLink = { [weak self] up in self?.linked(up) }
        node.onIdentify = { [weak self] in self?.showIdentity() }
        screen?.lend(through: node)
        live.lend(through: node)
        // Its page may be there before the hub was asked anything else.
        if standing?.mayBeDevice == true, standing?.screens == true { screen?.found(hub: true) }
    }

    /// One that only looks like a device (`standing`), or like none: it talks to nobody.
    /// `page`: what its screen shows, in the place of a hub's.
    public init(shownAs standing: Standing?, profile: String, live: LiveModel, screen place: ScreenModel.Place = .comesOver, page: URL? = nil) {
        self.profile = profile
        self.live = live
        self.standing = standing
        isDevice = standing != nil
        folder = nil
        node = nil
        vault = MemoryVault()
        api = { nil }
        screen = ScreenModel.lent(by: live, as: place) { page }
        if standing != nil, page != nil { screen?.found(hub: true) }
    }

    /// The id the app has among the devices.
    public var deviceID: String { vault.nodeID() }

    // MARK: Front and background

    /// The app came to the front (or never left it).
    public func activate() {
        screen?.activate()
        guard let node, !isFront else { return }
        isFront = true
        isSettled = false
        if battery == nil {
            battery = Task { for await battery in SystemBattery.changes() { node.set(battery: battery) } }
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
                MainActor.assumeIsolated { self?.quit() }
            }
            #endif
        } else if isPaired {
            settle()
        }
    }

    /// The app left the screen. On a phone the node says it sleeps, in the few
    /// seconds the system gives for that; a Mac's app goes on being there.
    public func rest() {
        screen?.rest()
        guard node != nil, isFront else { return }
        isFront = false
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

    /// The program ends: the hub is told, and nothing of the node runs when this returns.
    func quit() { node?.stopAndWait(.shutdown) }

    /// The hub's scopes are asked again, and with them everything else: after
    /// the person asked for it, or changed something on the hub.
    public func askAgain() {
        guard node != nil, isPaired else { return }
        isSettled = false
        settle()
    }

    // MARK: The pairing

    /// How the app's pairing stands. `nil`: there is none, or the hub revoked
    /// it, which ends what was between them just the same.
    public func took(_ paired: Pairing?) {
        guard node != nil else { return }
        guard let paired else { return unpaired() }
        isPaired = true
        if let standing, standing.hub != paired.hub || standing.client != paired.client {
            // Another hub, or this one paired anew: what was allowed before says nothing now.
            self.standing = nil
            screen?.forget()
            isSettled = false
            onStanding?()
            // The node still speaks to the hub it was started for.
            let node = node
            Task { await node?.stop(.shutdown) }
        }
        // The switches were given to one hub. One that takes the app for no
        // device gets none, until it says otherwise (`settleOnce`).
        if standing?.mayBeDevice != false { live.belongs(to: LiveModel.Owner(hub: paired.hub, client: paired.client)) }
        if paired.isReached, !isSettled, settling == nil || isWaiting { settle() }
    }

    /// A new code brings its own rights, also at the hub that had the app
    /// before. What is being asked now is asked with the old token: a hub that
    /// allows less ends the node while the pairing is still on its way here.
    /// `pairing` says how it stands now.
    public func pairedAnew(_ pairing: @escaping @MainActor () async -> Pairing?) {
        guard node != nil else { return }
        settling?.cancel()
        settling = nil
        isWaiting = false
        isSettled = false
        Task { took(await pairing()) }
    }

    /// The hub has the app among its devices, or no longer. Lost while the
    /// node runs, it may be the network, or the hub took the right away: then
    /// it answers the node no more, and only says so when it is asked.
    private func linked(_ up: Bool) {
        isDevice = up
        if up { screen?.hurry() }
        if !up, node?.isRunning == true, isHereToStay { askAgain() }
    }

    private func unpaired() {
        isPaired = false
        isSettled = false
        settling?.cancel()
        settling = nil
        problem = nil
        screen?.forget()
        live.belongs(to: nil)
        guard standing != nil || node?.isRunning == true else { return }
        standing = nil
        keepStanding()
        let node = node
        Task { await node?.stop(.shutdown) }
        onEnd?()
    }

    /// Asks the hub what this app may do and makes it a device. A hub that
    /// does not answer is asked again, until the app leaves the front: soon
    /// at first, because a window on the hub may be waiting for this app's
    /// camera, and at once when the network changes or the app reached the
    /// hub (``hurry()``).
    private func settle() {
        settling?.cancel()
        isWaiting = false
        settling = Task { [weak self] in
            var wait = 0.3
            var patience = DeviceModel.firstPatience
            while !Task.isCancelled {
                guard let self, await self.settleOnce(patience: patience) == false, !Task.isCancelled else { break }
                self.isWaiting = true
                try? await Task.pause(seconds: wait)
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
        screen?.hurry()
        if isWaiting, isPaired, isHereToStay { settle() }
    }

    /// Answers whether the hub was heard, whatever it said.
    private func settleOnce(patience: TimeInterval) async -> Bool {
        guard let api = await api(), let node else { return false }
        let block = NodeBlock(deviceID: vault.nodeID(), board: ThisDevice.board, profile: profile)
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
            standing = Standing(hub: hub.id, client: me.id, scopes: me.scopes, alias: me.node?.alias, screens: hub.screens)
            keepStanding()
            onStanding?()
            guard me.scopes.contains("node") else {
                problem = nil
                isSettled = true
                screen?.found(hub: false)
                // Nobody to lend to: given the right again, the app asks the person again.
                live.belongs(to: nil)
                await node.stop(.shutdown)
                return true
            }
            live.belongs(to: LiveModel.Owner(hub: hub.id, client: me.id))
            let enrolment = if let early { try await early.value } else { try await api.enrol(block, timeout: patience) }
            guard !Task.isCancelled, isPaired, isHereToStay else { return true }
            standing?.alias = enrolment.alias
            keepStanding()
            screen?.found(hub: hub.screens, at: api.address.url)
            problem = nil
            let runs = await node.start(with: enrolment, streamPort: hub.streamPort, battery: SystemBattery.now)
            if !runs { problem = "The node could not be started" }
            // Left the screen while it was starting.
            if !isHereToStay { await node.stop(.sleep) }
            isSettled = true
            return true
        } catch let error as HubError where error.status != 0 {
            guard !Task.isCancelled else { return true }
            isSettled = true
            if error.isUnauthorized {
                // What becomes of the pairing is the app's to say.
                onRefused?()
            } else if error.status != 404 {
                // 404: a hub from before apps could be devices.
                problem = error.message
            }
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

    // MARK: Identify

    /// Someone asks which one this is: the phone taps, and its name stands
    /// over whatever is shown for a while. Nothing flashes.
    public func showIdentity() {
        identity = standing?.alias ?? profile
        showing?.cancel()
        showing = Task { [weak self] in
            // It may have been renamed on the hub since: the name that is looked for is that one.
            Task { [weak self] in
                guard let self, let alias = try? await self.api()?.me().node?.alias, alias != self.standing?.alias else { return }
                self.standing?.alias = alias
                self.keepStanding()
                if self.identity != nil { self.identity = alias }
            }
            #if os(iOS)
            let tap = UIImpactFeedbackGenerator(style: .heavy)
            for _ in 0 ..< 6 {
                tap.impactOccurred()
                try? await Task.pause(seconds: 0.3)
                if Task.isCancelled { return }
            }
            #endif
            try? await Task.pause(seconds: DeviceModel.identityStays)
            if !Task.isCancelled { self?.identity = nil }
        }
    }

    /// How long the name stands after the taps, in seconds.
    public static let identityStays = 5.0
}
