import Foundation
import os
import FractonicaClient
import FractonicaNodeCore

/// The app as a device of a hub's fleet: it stands beside the boards with a name and an
/// address, says whether it is there and how full its battery is, and can be asked to show
/// itself ("identify").
///
///     let node = FleetNode(folder: folder, board: "apple-iphone", profile: "my-app", version: "1.0")
///     node.onIdentify = { /* buzz, show a mark */ }
///     await node.start(with: try await api.enrol(block), battery: SystemBattery.now)
///     …
///     await node.stop(.sleep)                     // the app leaves the screen
///
/// Ask the hub anew (``FractonicaClient/HubAPI/enrol(_:)``) before every start: the name and the
/// boot counter's floor may have changed. The node connects by itself and keeps trying; it needs
/// no socket of ``FractonicaClient/FleetLink``, which is how an app sees *other* devices.
///
/// It can lend the fleet its cameras and its microphone too (``NodeInstrument``): the hub shows
/// them live and starts and stops them, within what ``setAccess(_:of:)`` says.
///
///     node = FleetNode(folder: folder, …, instruments: [NodeInstrument(name: "back", kind: .camera())])
///     node.onCamera = { number, wish in /* run the camera so, or (nil) let it rest */ }
///     node.setAccess(.open, of: 0)                // the person's switch; off until then
///     node.feed.give(picture: jpeg, of: 0)        // each picture as it comes, from any thread
///
/// One node a process: that is a limit of the firmware's code. Starting and stopping happen one
/// after the other, off the main thread.
@MainActor
public final class FleetNode {
    /// Why the node goes; the hub shows it.
    public enum Goodbye: Sendable {
        /// It will be back: an app that leaves the screen.
        case sleep
        /// The app ends, or is a device no more.
        case shutdown
    }

    private let folder: URL
    private let board: String
    private let profile: String
    private let version: String
    /// What it lends the fleet, in the order that is their number.
    public let instruments: [NodeInstrument]
    /// Where the app hands over what they see and hear.
    public nonisolated let feed = NodeFeed()

    /// Someone asked which one this is. Show or buzz something for a while.
    public var onIdentify: (@MainActor () -> Void)?
    /// The hub took the node in, or the session is over.
    public var onLink: (@MainActor (Bool) -> Void)?
    /// Run this camera so from now on, or (`nil`) let it rest. It comes when a stream begins, when
    /// it ends, and in between when the stream asks for less or more. Each one that runs is told
    /// to rest when the node ends, whatever ended it.
    ///
    /// The first picture is the one a photograph takes: let the exposure settle first. No picture
    /// for five seconds ends the stream.
    public var onCamera: (@MainActor (_ instrument: Int, CameraWish?) -> Void)?
    /// Run this microphone at this rate and hand over its sound, or (0) let it rest.
    public var onMicrophone: (@MainActor (_ instrument: Int, _ rate: Int) -> Void)?

    /// Whether the node was started and not stopped.
    public private(set) var isRunning = false
    /// Whether the hub has it now.
    public private(set) var isLinked = false

    private var engine: Engine?
    private var battery: NodeBattery?
    private var access: [NodeAccess]
    private var isHot = false

    /// `folder` is the node's own: its boot counter lives there. It is made if it is missing and
    /// kept out of backups, so that a phone set up from another's backup is not taken for it.
    /// `board` and `profile` are the ones it was enrolled with (``FractonicaClient/NodeBlock``).
    /// `instruments` are switched off until ``setAccess(_:of:)`` says otherwise; eight at the most.
    public init(folder: URL, board: String, profile: String, version: String, instruments: [NodeInstrument] = []) {
        self.folder = folder
        self.board = board
        self.profile = profile
        self.version = version
        self.instruments = instruments
        access = instruments.map { _ in .off }
    }

    /// Starts the node, or does nothing when it runs. Answers whether it runs. `battery` is what
    /// it says first; without one the hub shows no battery. `streamPort` is where the hub takes
    /// what cameras and microphones send (``FractonicaClient/HubInfo/streamPort``); without it
    /// they work only with a hub on the usual ports.
    @discardableResult
    public func start(with enrolment: NodeEnrolment, streamPort: UInt16? = nil, battery: NodeBattery? = nil) async -> Bool {
        guard !isRunning else { return true }
        isRunning = true
        self.battery = battery
        var folder = folder
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? folder.setResourceValues(values)

        let engine = Engine(feed: feed)
        engine.relay.identify = { [weak self, weak engine] in
            Task { @MainActor in if let self, let engine, self.engine === engine { self.onIdentify?() } }
        }
        engine.relay.link = { [weak self, weak engine] up in
            Task { @MainActor in if let self, let engine, self.engine === engine { self.linked(up) } }
        }
        // On the main queue and not in tasks: these must come in the order they were said. They
        // come when the node has gone too: the last one says that the camera may rest.
        engine.relay.camera = { [weak self] number, wish in
            DispatchQueue.main.async { MainActor.assumeIsolated { self?.onCamera?(number, wish) } }
        }
        engine.relay.microphone = { [weak self] number, rate in
            DispatchQueue.main.async { MainActor.assumeIsolated { self?.onMicrophone?(number, rate) } }
        }
        self.engine = engine
        let given = access
        let start = Engine.Start(
            folder: folder.path, board: board, profile: profile, version: version, enrolment: enrolment, streamPort: streamPort ?? 0,
            battery: battery, instruments: Array(zip(instruments, given)))
        let runs = await engine.start(start)
        // Stopped while it was starting: the stop waits its turn behind the start.
        guard self.engine === engine else { return false }
        if !runs {
            self.engine = nil
            isRunning = false
        } else {
            // What changed while it was starting.
            if let now = self.battery, now != battery { engine.set(now) }
            for (number, now) in access.enumerated() where now != given[number] { tell(now, of: number) }
            if isHot { feed.with { fr_node_set_hot($0, true) } }
        }
        return runs
    }

    /// The battery now. Only a change is sent.
    public func set(battery: NodeBattery) {
        guard isRunning, self.battery != nil, battery != self.battery else { return }
        self.battery = battery
        engine?.set(battery)
    }

    // MARK: What it lends

    /// The person's switch of an instrument, or the app taking it for itself and giving it back.
    /// It holds for every start from now on. A stream that may not go on is ended.
    public func setAccess(_ access: NodeAccess, of instrument: Int) {
        guard self.access.indices.contains(instrument), self.access[instrument] != access else { return }
        self.access[instrument] = access
        tell(access, of: instrument)
    }

    /// STOP, pressed by the person: ends what streams from it, for everybody who watches. The hub
    /// does not start it again by itself.
    public func stopStream(of instrument: Int) {
        feed.with { fr_node_stop_stream($0, instrument) }
    }

    /// The device is too warm for what it does, or no longer: cameras are asked for less, and the
    /// hub says why.
    public func set(hot: Bool) {
        guard hot != isHot else { return }
        isHot = hot
        feed.with { fr_node_set_hot($0, hot) }
    }

    private func tell(_ access: NodeAccess, of instrument: Int) {
        feed.with { fr_node_set_access($0, instrument, access.raw) }
    }

    // MARK: Its end

    /// Tells the hub why and ends the node. It takes about a quarter of a second, three when the
    /// network hangs in the middle of a stream, off the main thread. An app that is leaving the screen asks the system for that time
    /// (`UIApplication.beginBackgroundTask`), or the hub finds out only by the silence.
    public func stop(_ why: Goodbye) async {
        guard let engine else { return }
        self.engine = nil
        isRunning = false
        if isLinked { linked(false) }
        await engine.stop(why)
    }

    /// The same, and does not return before it is done: for a program that is about to end (a
    /// Mac app told to quit), where nothing would wait for ``stop(_:)``.
    public func stopAndWait(_ why: Goodbye) {
        guard let engine else { return }
        self.engine = nil
        isRunning = false
        isLinked = false
        engine.stopAndWait(why)
    }

    private func linked(_ up: Bool) {
        guard isLinked != up else { return }
        isLinked = up
        onLink?(up)
    }
}

/// One run of the C node. Everything is done on one queue, because a process holds one node and
/// ending it blocks for a moment.
private final class Engine: @unchecked Sendable {
    /// What the node calls, on a thread of its own.
    final class Relay: @unchecked Sendable {
        // Set before the node starts and never again.
        var identify: @Sendable () -> Void = {}
        var link: @Sendable (Bool) -> Void = { _ in }
        var camera: @Sendable (Int, CameraWish?) -> Void = { _, _ in }
        var microphone: @Sendable (Int, Int) -> Void = { _, _ in }
        let log = Logger(subsystem: "org.fractonica.node", category: "node")

        /// What runs now; `nil` once the node is ending, and then nothing begins any more.
        private let running = OSAllocatedUnfairLock<(cameras: Set<Int>, microphones: Set<Int>)?>(initialState: ([], []))

        func see(_ number: Int, _ wish: CameraWish?) {
            running.withLock { running in
                guard running != nil else { return }
                if wish == nil { running?.cameras.remove(number) } else { running?.cameras.insert(number) }
                camera(number, wish)
            }
        }

        func hear(_ number: Int, _ rate: Int) {
            running.withLock { running in
                guard running != nil else { return }
                if rate == 0 { running?.microphones.remove(number) } else { running?.microphones.insert(number) }
                microphone(number, rate)
            }
        }

        /// The node ends: what still runs may rest.
        func restAll() {
            running.withLock { running in
                for number in running?.cameras ?? [] { camera(number, nil) }
                for number in running?.microphones ?? [] { microphone(number, 0) }
                running = nil
            }
        }
    }

    struct Start: Sendable {
        let folder, board, profile, version: String
        let enrolment: NodeEnrolment
        let streamPort: UInt16
        let battery: NodeBattery?
        let instruments: [(NodeInstrument, NodeAccess)]
    }

    private static let queue = DispatchQueue(label: "org.fractonica.node", qos: .userInitiated)

    let relay = Relay()
    private let feed: NodeFeed
    /// Touched on the queue only.
    private var node: OpaquePointer?

    init(feed: NodeFeed) { self.feed = feed }

    func start(_ start: Start) async -> Bool {
        await withCheckedContinuation { continuation in
            Engine.queue.async { continuation.resume(returning: self.begin(start)) }
        }
    }

    func set(_ battery: NodeBattery) {
        Engine.queue.async {
            if let node = self.node { fr_node_set_battery(node, battery.percent, battery.charger.raw) }
        }
    }

    func stop(_ why: FleetNode.Goodbye) async {
        await withCheckedContinuation { continuation in
            Engine.queue.async {
                self.end(why)
                continuation.resume()
            }
        }
    }

    func stopAndWait(_ why: FleetNode.Goodbye) {
        Engine.queue.sync { end(why) }
    }

    /// On the queue. No callback runs after it returns, so the relay may go with the engine.
    private func end(_ why: FleetNode.Goodbye) {
        if node != nil { rest() }
        if let node { fr_node_stop(node, why == .sleep ? FR_NODE_BYE_SLEEP : FR_NODE_BYE_SHUTDOWN) }
        node = nil
    }

    /// Nothing is handed over any more, and what ran may rest: before the node is freed.
    private func rest() {
        feed.turn(to: nil)
        relay.restAll()
    }

    private func begin(_ start: Start) -> Bool {
        let given = start.enrolment
        var config = fr_node_config()
        config.addr = given.address
        config.net = given.network
        config.alias_rev = given.aliasRevision
        config.epoch_floor = given.epochFloor
        config.http_port = start.streamPort
        if let battery = start.battery {
            config.has_battery = true
            config.battery_percent = battery.percent
            config.battery_charger = battery.charger.raw
        }
        // The relay outlives the node: this engine holds it, and ends the node before it goes.
        config.ctx = Unmanaged.passUnretained(relay).toOpaque()
        config.on_identify = { context in Engine.relay(context)?.identify() }
        config.on_link = { context, up in Engine.relay(context)?.link(up) }
        config.on_log = { context, line in
            // A line may name the hub's address: private in the system's log.
            if let line { Engine.relay(context)?.log.debug("\(String(cString: line), privacy: .private)") }
        }
        config.on_camera = { context, number, wish in
            guard let relay = Engine.relay(context), let wish = wish?.pointee else { return }
            relay.see(number, wish.running ? CameraWish(
                longSide: Int(wish.long_side), shortSide: Int(wish.short_side), quality: Int(wish.quality), mostPerSecond: Int(wish.max_fps)) : nil)
        }
        config.on_microphone = { context, number, rate in Engine.relay(context)?.hear(number, Int(rate)) }
        // The node copies the texts; they need to last only for the call.
        let texts = [start.folder, given.deviceID, start.board, start.profile, start.version, given.alias, "\(given.host):\(given.port)", given.ip].map { strdup($0) }
        defer { texts.forEach { free($0) } }
        config.data_dir = UnsafePointer(texts[0])
        config.device_id = UnsafePointer(texts[1])
        config.board = UnsafePointer(texts[2])
        config.profile = UnsafePointer(texts[3])
        config.version = UnsafePointer(texts[4])
        config.alias = UnsafePointer(texts[5])
        config.hub = UnsafePointer(texts[6])
        config.hub_ip = given.ip.isEmpty ? nil : UnsafePointer(texts[7])
        let names = start.instruments.map { strdup($0.0.name) }
        defer { names.forEach { free($0) } }
        let table = zip(start.instruments, names).map { given, name in Engine.entry(given.0, given.1, name) }
        node = table.withUnsafeBufferPointer { table in
            config.instruments = table.isEmpty ? nil : table.baseAddress
            config.instrument_count = table.count
            return fr_node_start(&config)
        }
        feed.turn(to: node)
        return node != nil
    }

    private static func entry(_ instrument: NodeInstrument, _ access: NodeAccess, _ name: UnsafeMutablePointer<CChar>?) -> fr_node_instrument {
        var entry = fr_node_instrument()
        entry.name = UnsafePointer(name)
        entry.access = access.raw
        switch instrument.kind {
        case .camera(let size, let largest):
            entry.kind = FR_NODE_CAMERA
            entry.size = size.raw
            entry.max_size = largest.raw
        case .microphone(let rate, let highest):
            entry.kind = FR_NODE_MICROPHONE
            entry.sample_hz = rate
            entry.max_sample_hz = highest
        }
        return entry
    }

    private static func relay(_ context: UnsafeMutableRawPointer?) -> Relay? {
        context.map { Unmanaged<Relay>.fromOpaque($0).takeUnretainedValue() }
    }

    deinit {
        // Let go without a goodbye (a FleetNode dropped while it ran): end it all the same.
        guard let node else { return }
        rest()
        fr_node_stop(node, FR_NODE_BYE_SHUTDOWN)
    }
}
