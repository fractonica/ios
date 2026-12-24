import Foundation
import FractonicaNode

/// The cameras and the microphone of a phone or a Mac, a phone's sensors, its
/// button, its lamp and its vibration, lent to its hub (PHONE-1 stage A; the
/// Mac: docs/design/mac-devices.md; the others: docs/design/device-app.md).
///
/// One state says what runs: a camera runs when the hub wants it, the
/// person's switch is on, nobody else has taken it and STOP was not pressed.
/// So a wish of the hub that crosses the story camera's on its way starts
/// nothing (docs/design/phone-p1-stage-a.md, D4). A sensor is the same, and
/// between its streams the hub wants a value of it each second.
@MainActor
public final class LiveModel: Telling {
    /// Who needs a camera or the microphone for itself. The app comes before its hub.
    public enum Taker: Hashable, Sendable {
        /// The story camera: both cameras and the microphone, and with the front camera the
        /// light. The lamp would light the film, and the vibration would be heard in it.
        case story
        /// The code scanner. It needs the back camera; iOS runs one plain
        /// session at a time, so the front one rests as well.
        case scanner
        /// An entry is being written. Nothing may come over it.
        case entry
        /// A node calls, from its first ring on.
        case call

        /// A Mac has neither, so its camera is not among them.
        var takes: Set<LiveInstrument> {
            switch self {
            case .story: return [.back, .front, .mic, .light, .torch, .haptic, .screen]
            case .scanner: return [.back, .front, .light, .torch, .screen]
            case .entry, .call: return [.screen]
            }
        }
    }

    /// Whose switches these are: they were given to one hub.
    struct Owner: Codable, Equatable, Sendable {
        let hub: String
        let client: String
    }

    public let source: LiveSource
    public let table: LiveTable
    /// Those that are on without being switched on.
    public let firstOn: Set<LiveInstrument>
    /// The person's switches: the only consent to anything that is lent. Off
    /// at first, but for ``firstOn``.
    @Told public private(set) var switches: Set<LiveInstrument> = []
    /// Those the system refused when they were switched on.
    @Told public private(set) var refused: Set<LiveInstrument> = []
    /// What streams now, or acts for the hub, in the instruments' order.
    @Told public private(set) var live: [LiveInstrument] = []
    /// Asked just now by somebody at the hub, without a stream: the one that says nothing by itself.
    @Told public private(set) var asked: Set<LiveInstrument> = []
    /// The person holds the button down.
    @Told public private(set) var isPressed = false
    /// Who has something taken.
    @Told public private(set) var takers: Set<Taker> = []
    /// What is connected to the Mac, once someone looked (``look()``); a phone has `nil`.
    @Told public private(set) var equipment: LiveEquipment?
    /// The camera the person's switch was given to. No other takes its place:
    /// what is pulled out waits until it is connected again.
    @Told public private(set) var chosen: LiveCamera?

    // What the hub wants, as the node last said it.
    private var wishes: [LiveInstrument: CameraWish] = [:]
    private var rate = 0
    private var senses: [LiveInstrument: SensorWish] = [:]
    private var brightness = 0.0
    private var step: VibrationStep?
    /// The lamp and the vibration, from their first moment until some time
    /// after the last: what says so does not blink with them.
    private var acting: [LiveInstrument: Task<Void, Never>?] = [:]
    /// Stopped by the person, and not yet told to rest by the node.
    private var halted: Set<LiveInstrument> = []
    /// The system has the cameras, or the microphone.
    private var systemHasCameras = false
    private var systemHasMicrophone = false
    /// The app is not on screen: nothing runs.
    private var isAway = false
    private var cameraIsWarm = false
    /// What the devices were last asked for.
    private var filmed: [LiveInstrument: CameraWish] = [:]
    private var lit = 0
    private var heard = 0
    private var measured: [LiveInstrument: SensorWish] = [:]
    private var shone = 0.0
    private var isVibrating = false
    private var owner: Owner?
    private let file: URL?
    private var devices: (any LiveDevices)?
    private weak var node: FleetNode?
    /// Whether the hub may use the screen now, each time that changes.
    var onScreen: ((NodeAccess) -> Void)?
    private var screenAccess = NodeAccess.off
    private var heat: (any NSObjectProtocol)?

    /// `folder` is where the switches are kept; without one they last as long as the app runs.
    /// `table`: what there is; without one, this device's. `firstOn`: those that are on
    /// without being switched on, where there are such.
    public convenience init(source: LiveSource, folder: URL?, table: LiveTable? = nil, firstOn: Set<LiveInstrument> = LiveInstrument.harmless) {
        self.init(source: source, folder: folder, table: table, firstOn: firstOn, devices: nil)
    }

    /// `devices`: a test's own, in the place of those of `source`.
    init(source: LiveSource, folder: URL?, table: LiveTable? = nil, firstOn: Set<LiveInstrument> = LiveInstrument.harmless, devices: (any LiveDevices)?) {
        let table = table ?? .here(source), atFirst = firstOn.intersection(table.instruments)
        self.firstOn = atFirst
        self.source = source
        self.table = table
        self.devices = devices
        file = folder?.appendingPathComponent("lent.json")
        if let file, let data = try? Data(contentsOf: file), let kept = try? JSONDecoder().decode(Kept.self, from: data) {
            owner = kept.owner
            // One that came with a later version of the app is as it would be at first.
            let known = kept.known ?? Kept.first
            switches = Set(table.instruments.filter { known.contains($0.name) ? kept.instruments.contains($0.name) : atFirst.contains($0) })
            chosen = kept.camera
        }
        if source == .demo || source == .shown, table == .mac { equipment = .demo }
        if source == .demo { switches = atFirst }
        if source == .shown {
            switches = Set(table.instruments)
            live = table.instruments.filter { $0.kind != .button && $0.kind != .screen && !$0.isOutput }
        }
    }

    /// What the app lists among its instruments.
    public var instruments: [LiveInstrument] { table.instruments }

    /// Whether the device has one at all. A Mac's camera that is only pulled
    /// out for now still counts.
    public func has(_ instrument: LiveInstrument) -> Bool {
        if equipment != nil { return instrument.isCamera ? camera != nil : equipment?.microphone != nil }
        return devices?.has(instrument) ?? true
    }

    /// The camera a Mac lends, or would: the one the person chose, else the one to begin with.
    public var camera: LiveCamera? { chosen ?? equipment?.cameras.first }

    /// Whether it is not connected now, or sees nothing.
    public func isGone(_ instrument: LiveInstrument) -> Bool {
        guard let equipment else { return false }
        guard instrument.isCamera else { return equipment.microphone == nil }
        return equipment.cameras.first { $0.id == camera?.id }?.isShut ?? true
    }

    /// Whether the hub may use it now, as the hub is told.
    public func access(of instrument: LiveInstrument) -> NodeAccess {
        guard switches.contains(instrument) else { return .off }
        return isTaken(instrument) ? .taken : .open
    }

    // MARK: The node

    /// The node these are lent through. Before it starts for the first time.
    func lend(through node: FleetNode) {
        self.node = node
        if devices == nil { devices = makeDevices(feed: node.feed) }
        node.onCamera = { [weak self] number, wish in
            if let self, let camera = self.table[number], camera.isCamera { self.wants(camera, wish) }
        }
        node.onMicrophone = { [weak self] _, rate in self?.wantsSound(at: rate) }
        node.onSensor = { [weak self] number, wish in
            if let self, let sensor = self.table[number], sensor.kind == .sensor { self.wants(sensor, measured: wish) }
        }
        node.onLamp = { [weak self] _, brightness in self?.wantsLight(of: brightness) }
        node.onVibration = { [weak self] _, step in self?.wants(vibration: step) }
        heat = NotificationCenter.default.addObserver(forName: ProcessInfo.thermalStateDidChangeNotification, object: nil, queue: .main) { [weak self] _ in
            MainActor.assumeIsolated { self?.tellHeat() }
        }
        tellHeat()
        if let chosen { devices?.use(camera: chosen.id) }
        // Nothing is looked for in a Mac that lends nothing.
        if !switches.isEmpty { look() }
        apply()
    }

    private func makeDevices(feed: NodeFeed) -> (any LiveDevices)? {
        let tell: @Sendable (LiveEvent) -> Void = { [weak self] event in
            DispatchQueue.main.async { MainActor.assumeIsolated { self?.took(event) } }
        }
        let feed = LiveFeed(feed: feed, table: table)
        switch source {
        case .made: return MadeDevices(feed: feed, tell: tell)
        case .device:
            #if os(iOS)
            return PhoneDevices(feed: feed, tell: tell)
            #else
            return MacDevices(feed: feed, tell: tell)
            #endif
        case .demo, .shown: return nil
        }
    }

    /// The hub wants a camera so, or (`nil`) no longer.
    func wants(_ camera: LiveInstrument, _ wish: CameraWish?) {
        wishes[camera] = wish
        if wish == nil { halted.remove(camera) }
        apply()
    }

    /// The hub wants the microphone at this rate, or (0) no longer.
    func wantsSound(at rate: Int) {
        self.rate = rate
        if rate == 0 { halted.remove(.mic) }
        apply()
    }

    /// The hub wants a sensor to measure so, or (`nil`) no longer.
    func wants(_ sensor: LiveInstrument, measured wish: SensorWish?) {
        senses[sensor] = wish
        if wish?.isStreaming != true { halted.remove(sensor) }
        apply()
    }

    /// The hub wants the lamp to shine so brightly, up to 1, or (0) to be out.
    func wantsLight(of brightness: Double) {
        self.brightness = brightness
        if brightness == 0 { halted.remove(.torch) }
        acts(.torch, brightness > 0)
        apply()
    }

    /// The hub wants the phone to shake so, or (`nil`) to be still.
    func wants(vibration step: VibrationStep?) {
        self.step = step
        if step == nil { halted.remove(.haptic) }
        acts(.haptic, step != nil)
        apply()
        // Each step is one of its own, also when it is like the one before.
        if let step, isWanted(.haptic), !isTaken(.haptic) {
            isVibrating = true
            devices?.vibrate(step)
        }
    }

    /// How long the live line goes on naming the lamp or the vibration after it ended, in seconds.
    static let lingers = 3.0

    private func acts(_ output: LiveInstrument, _ now: Bool) {
        guard now || acting[output] != nil else { return }
        acting[output]??.cancel()
        acting[output] = .some(now ? nil : Task { [weak self] in
            try? await Task.pause(seconds: LiveModel.lingers)
            guard !Task.isCancelled else { return }
            self?.acting[output] = nil
            self?.apply()
        })
    }

    // MARK: The person

    /// The switch of an instrument. The system is asked first where it was
    /// not asked yet; what it refuses stays off.
    public func setSwitch(_ on: Bool, of instrument: LiveInstrument) async {
        guard instruments.contains(instrument) else { return }
        if on, let devices {
            var permission = devices.permission(for: instrument)
            if permission == .notAsked { permission = await devices.ask(for: instrument) ? .allowed : .refused }
            guard permission == .allowed else {
                refused.insert(instrument)
                return
            }
        }
        refused.remove(instrument)
        if on { switches.insert(instrument) } else { switches.remove(instrument) }
        if on { look() }
        if instrument == .button, !on { press(false) }
        settleOnACamera()
        keep()
        apply()
    }

    /// The button's field is held down, or let go. The hub makes a click or a
    /// long press of it. Nothing of it goes out while its switch is off.
    public func press(_ isDown: Bool) {
        guard isDown != isPressed, !isDown || switches.contains(.button) && !isAway else { return }
        isPressed = isDown
        if let place = table.place(of: .button) { node?.feed.press(isDown, of: place) }
    }

    /// Tells from now on what is connected to the Mac: DEVICE is shown, or
    /// something is lent.
    public func look() { devices?.look() }

    /// Another of the Mac's cameras, by the person's hand. Whoever watches sees this one from now on.
    public func choose(_ camera: LiveCamera) {
        guard camera.id != chosen?.id, equipment?.cameras.contains(where: { $0.id == camera.id }) == true else { return }
        chosen = camera
        devices?.use(camera: camera.id)
        keep()
        apply()
    }

    /// A switch that is on is given to one camera, the one its line names.
    private func settleOnACamera() {
        guard chosen == nil, switches.contains(.cam), let first = equipment?.cameras.first else { return }
        chosen = first
        devices?.use(camera: first.id)
    }

    /// STOP: ends everything that streams, for everybody who watches, puts the
    /// lamp out and ends the vibration. The cameras rest at once, and nothing
    /// comes back by itself.
    public func stop() {
        live.forEach(end)
        if source == .shown { live = [] }
        apply()
    }

    private func end(_ instrument: LiveInstrument) {
        // A lamp that is dark between two blinks has nothing to be told to rest from.
        if !instrument.isOutput || isAsked(instrument) { halted.insert(instrument) }
        acting[instrument]??.cancel()
        acting[instrument] = nil
        if let place = table.place(of: instrument) { node?.stopStream(of: place) }
    }

    // MARK: The app's own use

    /// Whether someone in the app has the cameras: a story is filmed, a code is scanned.
    public var isFilming: Bool { takers.contains { $0.takes.contains(.back) } }

    /// Someone in the app needs the cameras, or the screen for itself. Returns when they are free.
    public func take(_ taker: Taker) async {
        hold(taker)
        await devices?.settled()
    }

    /// The same, for one that needs only the screen: that is free at once.
    public func hold(_ taker: Taker) {
        takers.insert(taker)
        apply()
    }

    /// They are done, and their own cameras rest.
    public func giveBack(_ taker: Taker) {
        takers.remove(taker)
        apply()
    }

    // MARK: Front, background, pairing

    /// The app is on screen. What the system took while it was away is asked for anew.
    public func activate() {
        isAway = false
        systemHasCameras = false
        systemHasMicrophone = false
        if let devices {
            // A permission that was withdrawn in the system's settings: the
            // switch is off, and stays off when it is given again.
            let gone = switches.filter { devices.permission(for: $0) != .allowed }
            if !gone.isEmpty {
                switches.subtract(gone)
                keep()
            }
            refused = refused.filter { devices.permission(for: $0) == .refused }
        }
        apply()
    }

    /// The app left the screen: the cameras rest, whatever the hub still wants.
    public func rest() {
        press(false)
        isAway = true
        apply()
    }

    /// Whose hub this is now. Another one than the switches were given to
    /// begins as at first, and with none everything is off.
    func belongs(to owner: Owner?) {
        guard owner != self.owner else { return }
        self.owner = owner
        // The hub that shows made-up boards owns nothing.
        guard source != .shown, source != .demo else { return }
        press(false)
        switches = owner == nil ? [] : firstOn
        refused = []
        chosen = nil
        keep()
        apply()
    }

    // MARK: What follows from it

    /// What the devices tell (and a test in their place).
    func took(_ event: LiveEvent) {
        switch event {
        case .camerasTaken(let taken): systemHasCameras = taken
        case .microphoneTaken(let taken): systemHasMicrophone = taken
        case .warm(let warm):
            cameraIsWarm = warm
            tellHeat()
        // For good: a lamp that comes on by itself later, nobody would expect.
        case .lampOut: end(.torch)
        case .equipment(let now):
            equipment = now
            if chosen == nil {
                settleOnACamera()
                keep()
            }
        }
        apply()
    }

    private func tellHeat() {
        node?.set(hot: cameraIsWarm || ProcessInfo.processInfo.thermalState.rawValue >= ProcessInfo.ThermalState.serious.rawValue)
    }

    /// Whether the hub wants it and nothing that the person said is against it.
    private func isWanted(_ instrument: LiveInstrument) -> Bool {
        switches.contains(instrument) && !halted.contains(instrument) && !isAway && isAsked(instrument)
    }

    /// Whether the hub wants something of it now.
    private func isAsked(_ instrument: LiveInstrument) -> Bool {
        switch instrument.kind {
        case .camera: return wishes[instrument] != nil
        case .microphone: return rate > 0
        case .sensor: return senses[instrument] != nil
        case .button, .screen: return false
        case .lamp: return brightness > 0
        case .vibration: return step != nil
        }
    }

    /// Where only one camera runs at a time: the one that has it.
    private var soleCamera: LiveInstrument? {
        guard devices?.runsBoth == false else { return nil }
        let wanted = table.cameras.filter(isWanted)
        return wanted.first { filmed[$0] != nil } ?? wanted.first
    }

    private func isTaken(_ instrument: LiveInstrument) -> Bool {
        if isGone(instrument) || takers.contains(where: { $0.takes.contains(instrument) }) { return true }
        switch instrument {
        case .mic: return systemHasMicrophone
        case .back, .front, .cam, .light:
            // The front camera tells the light: a picture somebody wants comes before it.
            if let sole = soleCamera, sole != (instrument == .light ? .front : instrument) { return true }
            return systemHasCameras
        case .button, .motion, .compass, .air, .near, .place, .haptic, .torch, .screen: return false
        }
    }

    /// While the system has the cameras their session is left as it is: it
    /// alone is told when they are free again. Whatever else lets them rest
    /// ends it, and with it the waiting.
    private var waitsForCameras: Bool {
        systemHasCameras && !isAway && takers.isEmpty
            && (Array(filmed.keys) + (lit > 0 ? [.light] : [])).contains { switches.contains($0) && !halted.contains($0) }
    }

    /// Tells the node, the cameras, the microphone and the sensors what holds now.
    private func apply() {
        if !waitsForCameras { systemHasCameras = false }
        for (place, instrument) in instruments.enumerated() { node?.setAccess(access(of: instrument), of: place) }
        let screen = access(of: .screen)
        if screen != screenAccess {
            screenAccess = screen
            onScreen?(screen)
        }
        guard source != .shown else { return Awake.shared.set(.live, !live.isEmpty) }

        let running = instruments.filter { isWanted($0) && !isTaken($0) }
        let streams = instruments.filter { instrument in
            // A lamp that blinks, a train of taps: said without a break.
            if instrument.isOutput { return acting[instrument] != nil && access(of: instrument) == .open && !halted.contains(instrument) && !isAway }
            // The value a sensor gives each second is no stream.
            return running.contains(instrument) && senses[instrument]?.isStreaming ?? true
        }
        if streams != live { live = streams }
        Awake.shared.set(.live, !streams.isEmpty)
        asked = Set(running.filter { $0.isQuiet && !streams.contains($0) })

        let cameras = wishes.filter { running.contains($0.key) }
        let meter = running.contains(.light) ? senses[.light]?.rate ?? 0 : 0
        if !systemHasCameras, cameras != filmed || meter != lit {
            (filmed, lit) = (cameras, meter)
            devices?.film(cameras, light: meter)
        }
        let sensors = senses.filter { $0.key != .light && running.contains($0.key) }
        if sensors != measured {
            measured = sensors
            devices?.measure(sensors)
        }
        let light = running.contains(.torch) ? brightness : 0
        if light != shone {
            shone = light
            devices?.shine(light)
        }
        // It begins in `wants(vibration:)`.
        if isVibrating, !running.contains(.haptic) {
            isVibrating = false
            devices?.vibrate(nil)
        }
        let sound = running.contains(.mic) ? rate : 0
        if sound != heard {
            heard = sound
            devices?.hear(at: sound)
        }
    }

    // MARK: Kept between starts

    private struct Kept: Codable {
        /// Those there were before a file said which it knew.
        static let first = ["back", "front", "cam", "mic"]

        var owner: Owner
        var instruments: [String]
        /// All there were when it was written, on or off.
        var known: [String]?
        /// The Mac's camera.
        var camera: LiveCamera?
    }

    private func keep() {
        guard let file else { return }
        guard let owner, let data = try? JSONEncoder().encode(Kept(
            owner: owner, instruments: instruments.filter(switches.contains).map(\.name), known: instruments.map(\.name), camera: chosen))
        else {
            try? FileManager.default.removeItem(at: file)
            return
        }
        try? FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        try? data.write(to: file, options: .atomic)
    }
}
