import Foundation
import Observation
import FractonicaNode

/// The phone's cameras and microphone, lent to its hub (PHONE-1 stage A).
///
/// One state says what runs: a camera runs when the hub wants it, the
/// person's switch is on, nobody else has taken it and STOP was not pressed.
/// So a wish of the hub that crosses the story camera's on its way starts
/// nothing (docs/design/phone-p1-stage-a.md, D4).
@MainActor
@Observable
final class LiveModel {
    /// Who needs a camera or the microphone for itself. The app comes before its hub.
    enum Taker: Hashable, Sendable {
        /// The story camera: both cameras and the microphone.
        case story
        /// The code scanner. It needs the back camera; iOS runs one plain
        /// session at a time, so the front one rests as well.
        case scanner

        var takes: Set<LiveInstrument> { self == .story ? [.back, .front, .mic] : [.back, .front] }
    }

    /// Whose switches these are: they were given to one hub.
    struct Owner: Codable, Equatable, Sendable {
        let hub: String
        let client: String
    }

    let source: LiveSource
    /// The person's switches: the only consent to a stream. All off at first.
    private(set) var switches: Set<LiveInstrument> = []
    /// Those the system refused when they were switched on.
    private(set) var refused: Set<LiveInstrument> = []
    /// What streams now, in the instruments' order.
    private(set) var live: [LiveInstrument] = []
    /// Who has something taken.
    private(set) var takers: Set<Taker> = []

    // What the hub wants, as the node last said it.
    @ObservationIgnored private var wishes: [LiveInstrument: CameraWish] = [:]
    @ObservationIgnored private var rate = 0
    /// Stopped by the person, and not yet told to rest by the node.
    @ObservationIgnored private var halted: Set<LiveInstrument> = []
    /// The system has the cameras, or the microphone.
    @ObservationIgnored private var systemHasCameras = false
    @ObservationIgnored private var systemHasMicrophone = false
    /// The app is not on screen: nothing runs.
    @ObservationIgnored private var isAway = false
    @ObservationIgnored private var cameraIsWarm = false
    /// What the devices were last asked for.
    @ObservationIgnored private var filmed: [LiveInstrument: CameraWish] = [:]
    @ObservationIgnored private var heard = 0
    @ObservationIgnored private var owner: Owner?
    @ObservationIgnored private let file: URL?
    @ObservationIgnored private var devices: (any LiveDevices)?
    @ObservationIgnored private weak var node: FleetNode?
    @ObservationIgnored private var heat: (any NSObjectProtocol)?

    /// `folder` is where the switches are kept; without one they last as long as the app runs.
    init(source: LiveSource, folder: URL?, devices: (any LiveDevices)? = nil) {
        self.source = source
        self.devices = devices
        file = folder?.appendingPathComponent("lent.json")
        if let file, let data = try? Data(contentsOf: file), let kept = try? JSONDecoder().decode(Kept.self, from: data) {
            owner = kept.owner
            switches = Set(LiveInstrument.allCases.filter { kept.instruments.contains($0.name) })
        }
        if source == .shown {
            switches = Set(LiveInstrument.allCases)
            live = LiveInstrument.allCases
        }
    }

    /// What the app lists among its instruments.
    var instruments: [LiveInstrument] { source == .none ? [] : LiveInstrument.allCases }

    func has(_ instrument: LiveInstrument) -> Bool { devices?.has(instrument) ?? (source != .none) }

    /// Whether the hub may use it now, as the hub is told.
    func access(of instrument: LiveInstrument) -> NodeAccess {
        guard switches.contains(instrument) else { return .off }
        return isTaken(instrument) ? .taken : .open
    }

    // MARK: The node

    /// The node these are lent through. Before it starts for the first time.
    func lend(through node: FleetNode) {
        self.node = node
        if devices == nil { devices = makeDevices(feed: node.feed) }
        node.onCamera = { [weak self] number, wish in
            if let camera = LiveInstrument(rawValue: number), camera.isCamera { self?.wants(camera, wish) }
        }
        node.onMicrophone = { [weak self] _, rate in self?.wantsSound(at: rate) }
        heat = NotificationCenter.default.addObserver(forName: ProcessInfo.thermalStateDidChangeNotification, object: nil, queue: .main) { [weak self] _ in
            MainActor.assumeIsolated { self?.tellHeat() }
        }
        tellHeat()
        apply()
    }

    private func makeDevices(feed: NodeFeed) -> (any LiveDevices)? {
        let tell: @Sendable (LiveEvent) -> Void = { [weak self] event in
            DispatchQueue.main.async { MainActor.assumeIsolated { self?.took(event) } }
        }
        switch source {
        case .made: return MadeDevices(feed: feed)
        case .device:
            #if os(iOS)
            return PhoneDevices(feed: feed, tell: tell)
            #else
            return nil
            #endif
        case .demo, .shown, .none: return nil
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

    // MARK: The person

    /// The switch of an instrument. The system is asked first where it was
    /// not asked yet; what it refuses stays off.
    func setSwitch(_ on: Bool, of instrument: LiveInstrument) async {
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
        keep()
        apply()
    }

    /// STOP: ends everything that streams, for everybody who watches. The
    /// cameras rest at once, and nothing comes back by itself.
    func stop() {
        for instrument in live {
            halted.insert(instrument)
            node?.stopStream(of: instrument.rawValue)
        }
        if source == .shown { live = [] }
        apply()
    }

    // MARK: The app's own use

    /// Someone in the app needs the cameras. Returns when they are free.
    func take(_ taker: Taker) async {
        takers.insert(taker)
        apply()
        await devices?.settled()
    }

    /// They are done, and their own cameras rest.
    func giveBack(_ taker: Taker) {
        takers.remove(taker)
        apply()
    }

    // MARK: Front, background, pairing

    /// The app is on screen. What the system took while it was away is asked for anew.
    func activate() {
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
    func rest() {
        isAway = true
        apply()
    }

    /// Whose hub this is now. Another one than the switches were given to,
    /// or none, switches everything off.
    func belongs(to owner: Owner?) {
        guard owner != self.owner else { return }
        self.owner = owner
        // The hub that shows made-up boards owns nothing.
        guard source != .shown, source != .demo else { return }
        switches = []
        refused = []
        keep()
        apply()
    }

    // MARK: What follows from it

    private func took(_ event: LiveEvent) {
        switch event {
        case .camerasTaken(let taken): systemHasCameras = taken
        case .microphoneTaken(let taken): systemHasMicrophone = taken
        case .warm(let warm):
            cameraIsWarm = warm
            tellHeat()
        }
        apply()
    }

    private func tellHeat() {
        node?.set(hot: cameraIsWarm || ProcessInfo.processInfo.thermalState.rawValue >= ProcessInfo.ThermalState.serious.rawValue)
    }

    /// Whether the hub wants it and nothing that the person said is against it.
    private func isWanted(_ instrument: LiveInstrument) -> Bool {
        guard switches.contains(instrument), !halted.contains(instrument), !isAway else { return false }
        return instrument.isCamera ? wishes[instrument] != nil : rate > 0
    }

    /// Where only one camera runs at a time: the one that has it.
    private var soleCamera: LiveInstrument? {
        guard devices?.runsBoth == false else { return nil }
        let wanted = LiveInstrument.cameras.filter(isWanted)
        return wanted.first { filmed[$0] != nil } ?? wanted.first
    }

    private func isTaken(_ instrument: LiveInstrument) -> Bool {
        if takers.contains(where: { $0.takes.contains(instrument) }) { return true }
        guard instrument.isCamera else { return systemHasMicrophone }
        if let sole = soleCamera, sole != instrument { return true }
        return systemHasCameras
    }

    /// While the system has the cameras their session is left as it is: it
    /// alone is told when they are free again. Whatever else lets them rest
    /// ends it, and with it the waiting.
    private var waitsForCameras: Bool {
        systemHasCameras && !isAway && takers.isEmpty && filmed.keys.contains { switches.contains($0) && !halted.contains($0) }
    }

    /// Tells the node, the cameras and the microphone what holds now.
    private func apply() {
        if !waitsForCameras { systemHasCameras = false }
        for instrument in instruments { node?.setAccess(access(of: instrument), of: instrument.rawValue) }
        guard source != .shown else { return Awake.shared.set(.live, !live.isEmpty) }

        let running = instruments.filter { isWanted($0) && !isTaken($0) }
        if running != live { live = running }
        Awake.shared.set(.live, !running.isEmpty)

        let cameras = wishes.filter { running.contains($0.key) }
        if !systemHasCameras, cameras != filmed {
            filmed = cameras
            devices?.film(cameras)
        }
        let sound = running.contains(.mic) ? rate : 0
        if sound != heard {
            heard = sound
            devices?.hear(at: sound)
        }
    }

    // MARK: Kept between starts

    private struct Kept: Codable {
        var owner: Owner
        var instruments: [String]
    }

    private func keep() {
        guard let file else { return }
        guard let owner, !switches.isEmpty,
              let data = try? JSONEncoder().encode(Kept(owner: owner, instruments: LiveInstrument.allCases.filter(switches.contains).map(\.name)))
        else {
            try? FileManager.default.removeItem(at: file)
            return
        }
        try? FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        try? data.write(to: file, options: .atomic)
    }
}
