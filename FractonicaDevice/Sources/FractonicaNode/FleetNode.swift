import Foundation
import os
import FractonicaEarlier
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
/// It can lend the fleet its cameras, its microphone, its sensors, a button, a lamp, its
/// vibration and its screen too (``NodeInstrument``): the hub shows them live and starts and stops them, within what
/// ``setAccess(_:of:)`` says.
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
    /// Measure so often from now on (``NodeFeed/give(sample:of:age:)``), or (`nil`) let the sensor rest.
    public var onSensor: (@MainActor (_ instrument: Int, SensorWish?) -> Void)?
    /// Let this lamp shine so brightly from now on, up to 1, or (0) put it out. A blink is a call
    /// each time, as little as 10 ms apart: a lamp slower than that takes the newest.
    public var onLamp: (@MainActor (_ instrument: Int, _ brightness: Double) -> Void)?
    /// Shake so from now on, in the place of the step before, or (`nil`) be still.
    public var onVibration: (@MainActor (_ instrument: Int, VibrationStep?) -> Void)?
    /// Put this on the screen, and answer with ``showed(_:_:of:)`` within ten seconds. It comes
    /// only while the screen's access is ``NodeAccess/open``.
    public var onShow: (@MainActor (_ instrument: Int, NodeShow) -> Void)?
    /// The screen's brightness from now on, above 0 and up to 1. Only what lies on the screen for
    /// the hub is to follow it.
    public var onBrightness: (@MainActor (_ instrument: Int, _ brightness: Double) -> Void)?

    /// Whether the node was started and not stopped.
    public private(set) var isRunning = false
    /// Whether the hub has it now.
    public private(set) var isLinked = false

    private var engine: Engine?
    private var battery: NodeBattery?
    private var access: [NodeAccess]
    private var isHot = false
    /// What a screen shows, for every start from now on: the node begins with the clock.
    private var showing: [Int: (what: NodeShow.What, words: String)] = [:]
    private var run = 0

    /// `folder` is the node's own: its boot counter lives there. It is made if it is missing and
    /// kept out of backups, so that a phone set up from another's backup is not taken for it.
    /// `board` and `profile` are the ones it was enrolled with (``FractonicaClient/NodeBlock``).
    /// `instruments` are switched off until ``setAccess(_:of:)`` says otherwise; fourteen at the most.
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
        engine.relay.sensor = { [weak self] number, wish in
            DispatchQueue.main.async { MainActor.assumeIsolated { self?.onSensor?(number, wish) } }
        }
        engine.relay.lamp = { [weak self] number, brightness in
            DispatchQueue.main.async { MainActor.assumeIsolated { self?.onLamp?(number, brightness) } }
        }
        engine.relay.vibration = { [weak self] number, step in
            DispatchQueue.main.async { MainActor.assumeIsolated { self?.onVibration?(number, step) } }
        }
        run += 1
        let run = run
        engine.relay.show = { [weak self] number, show in
            DispatchQueue.main.async { MainActor.assumeIsolated { self?.onShow?(number, show(run)) } }
        }
        engine.relay.brightness = { [weak self] number, brightness in
            DispatchQueue.main.async { MainActor.assumeIsolated { self?.onBrightness?(number, brightness) } }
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
            showing.keys.forEach(tellShowing)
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
    /// It holds for every start from now on. A stream that may not go on is ended. A button has
    /// none: do not press it.
    public func setAccess(_ access: NodeAccess, of instrument: Int) {
        guard self.access.indices.contains(instrument), self.access[instrument] != access else { return }
        self.access[instrument] = access
        tell(access, of: instrument)
    }

    /// STOP, pressed by the person: ends what streams from it, for everybody who watches; puts a
    /// lamp out, ends a vibration. The hub does not start it again by itself.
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

    /// How a thing to show went. Once for each; one of an earlier run is let go.
    public func showed(_ show: NodeShow, _ how: NodeShowed, of instrument: Int) {
        guard show.ref != 0, show.run == run else { return }
        feed.with { fr_node_showed($0, instrument, show.ref, how.raw) }
    }

    /// What is on the screen now, by a show or by itself, and the words for it. It holds for
    /// every start from now on.
    public func set(showing what: NodeShow.What, words: String, of instrument: Int) {
        if let before = showing[instrument], before == (what, words) { return }
        showing[instrument] = (what, words)
        tellShowing(of: instrument)
    }

    private func tellShowing(of instrument: Int) {
        guard let now = showing[instrument] else { return }
        feed.with { node in
            fr_node_set_showing(node, instrument, fr_node_show_what(now.what.rawValue), now.words.isEmpty ? nil : now.words)
        }
    }

    private func tell(_ access: NodeAccess, of instrument: Int) {
        guard instruments[instrument].kind != .button else { return }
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
        await withCheckedContinuation { done in engine.stop(why) { done.resume() } }
    }

    /// The same, and does not return before it is done: for a program that is about to end (a
    /// Mac app told to quit), where nothing would wait for ``stop(_:)``.
    public func stopAndWait(_ why: Goodbye) {
        // One that is being stopped already is waited for as well.
        guard let engine else { return Engine.wait() }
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
        var sensor: @Sendable (Int, SensorWish?) -> Void = { _, _ in }
        var lamp: @Sendable (Int, Double) -> Void = { _, _ in }
        var vibration: @Sendable (Int, VibrationStep?) -> Void = { _, _ in }
        /// Told how to make a show of one run.
        var show: @Sendable (Int, @escaping @Sendable (Int) -> NodeShow) -> Void = { _, _ in }
        var brightness: @Sendable (Int, Double) -> Void = { _, _ in }
        let log = Logger(subsystem: "org.fractonica.node", category: "node")

        /// How to let each one that runs rest; `nil` once the node is ending, and then nothing
        /// begins any more.
        private let running = Locked<[Int: @Sendable () -> Void]?>([:])

        func see(_ number: Int, _ wish: CameraWish?) {
            say(number, isAtRest: wish == nil, rest: { [camera] in camera(number, nil) }) { camera(number, wish) }
        }

        func hear(_ number: Int, _ rate: Int) {
            say(number, isAtRest: rate == 0, rest: { [microphone] in microphone(number, 0) }) { microphone(number, rate) }
        }

        func measure(_ number: Int, _ wish: SensorWish?) {
            say(number, isAtRest: wish == nil, rest: { [sensor] in sensor(number, nil) }) { sensor(number, wish) }
        }

        func shine(_ number: Int, _ brightness: Double) {
            say(number, isAtRest: brightness == 0, rest: { [lamp] in lamp(number, 0) }) { lamp(number, brightness) }
        }

        func shake(_ number: Int, _ step: VibrationStep?) {
            say(number, isAtRest: step == nil, rest: { [vibration] in vibration(number, nil) }) { vibration(number, step) }
        }

        private func say(_ number: Int, isAtRest: Bool, rest: @escaping @Sendable () -> Void, _ now: () -> Void) {
            running.withLock { running in
                guard running != nil else { return }
                running?[number] = isAtRest ? nil : rest
                now()
            }
        }

        /// The node ends: what still runs may rest.
        func restAll() {
            running.withLock { running in
                running?.values.forEach { $0() }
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

    /// Ends it in its turn, and says when it is done. What is asked after it comes after it.
    func stop(_ why: FleetNode.Goodbye, _ done: @escaping @Sendable () -> Void) {
        Engine.queue.async {
            self.end(why)
            done()
        }
    }

    func stopAndWait(_ why: FleetNode.Goodbye) {
        Engine.queue.sync { end(why) }
    }

    /// Until everything asked for so far is done.
    static func wait() { queue.sync {} }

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
        config.on_sensor = { context, number, wish in
            guard let relay = Engine.relay(context), let wish = wish?.pointee else { return }
            relay.measure(number, wish.rate_hz > 0 ? SensorWish(isStreaming: wish.streaming, rate: Int(wish.rate_hz)) : nil)
        }
        config.on_lamp = { context, number, brightness in Engine.relay(context)?.shine(number, Double(brightness) / 255) }
        config.on_vibration = { context, number, level, ms in
            Engine.relay(context)?.shake(number, level > 0 ? VibrationStep(level: Double(level) / 100, seconds: Double(ms) / 1000) : nil)
        }
        config.on_show = { context, number, show in
            guard let relay = Engine.relay(context), let show = show?.pointee, let what = NodeShow.What(rawValue: show.what.rawValue) else { return }
            let text = String(cString: show.text), emoji = String(cString: show.emoji)
            let (color, milliseconds, id, ref) = (show.color, show.for_ms, show.show_id, show.ref)
            relay.show(number) { run in
                NodeShow(what: what, text: text, color: color, emoji: emoji, milliseconds: milliseconds, id: id, ref: ref, run: run)
            }
        }
        config.on_brightness = { context, number, level in Engine.relay(context)?.brightness(number, Double(level) / 255) }
        // The node copies the texts; they need to last only for the call.
        let texts = [start.folder, given.deviceID, start.board, start.profile, start.version, given.alias, "\(given.host):\(given.port)", given.ip].map { (text: String) in strdup(text) }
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
        let channels = start.instruments.map { Engine.channels($0.0) }
        defer {
            names.forEach { free($0) }
            for list in channels {
                list.forEach { free(UnsafeMutablePointer(mutating: $0.name)) }
                list.deallocate()
            }
        }
        let table = start.instruments.indices.map { Engine.entry(start.instruments[$0].0, start.instruments[$0].1, names[$0], channels[$0]) }
        node = table.withUnsafeBufferPointer { table in
            config.instruments = table.isEmpty ? nil : table.baseAddress
            config.instrument_count = table.count
            return fr_node_start(&config)
        }
        feed.turn(to: node)
        return node != nil
    }

    /// A sensor's channels as the node reads them, for the length of its start.
    private static func channels(_ instrument: NodeInstrument) -> UnsafeMutableBufferPointer<fr_node_channel> {
        guard case .sensor(let channels, _, _, _) = instrument.kind else { return .allocate(capacity: 0) }
        let list = UnsafeMutableBufferPointer<fr_node_channel>.allocate(capacity: channels.count)
        _ = list.initialize(from: channels.map { fr_node_channel(name: strdup($0.name), quantity: $0.quantity.raw) })
        return list
    }

    private static func entry(
        _ instrument: NodeInstrument, _ access: NodeAccess, _ name: UnsafeMutablePointer<CChar>?, _ channels: UnsafeMutableBufferPointer<fr_node_channel>
    ) -> fr_node_instrument {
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
        case .sensor(_, let most, let usual, let isQuiet):
            entry.kind = FR_NODE_SENSOR
            entry.channels = UnsafePointer(channels.baseAddress)
            entry.channel_count = channels.count
            entry.max_rate_hz = most
            entry.rate_hz = usual ?? 0
            entry.quiet = isQuiet
        case .button:
            entry.kind = FR_NODE_BUTTON
            entry.access = FR_NODE_OPEN
        case .lamp:
            entry.kind = FR_NODE_LAMP
        case .vibration:
            entry.kind = FR_NODE_VIBRATION
        case .screen(let width, let height):
            entry.kind = FR_NODE_SCREEN
            entry.width = UInt16(clamping: width)
            entry.height = UInt16(clamping: height)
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
