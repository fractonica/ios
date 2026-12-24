/// What DEVICE says of the instruments, and SETTINGS in one word.
public struct DeviceReading: Equatable, Sendable {
    public struct Line: Equatable, Sendable {
        public let instrument: LiveInstrument
        public let state: String
        public let isOn: Bool
        public let isLive: Bool
        public let canSwitch: Bool
        /// The camera, or the microphone, of the Mac that it is.
        public var which: String?
        /// The Mac's cameras it could be as well.
        public var others: [LiveCamera] = []
    }

    /// `LIVE`, `ON`, `OFF`, or `NOT PAIRED`: with no hub there is nobody to lend to.
    public let state: String
    public let isLit: Bool
    public let what: String
    public let lines: [Line]
    public let isRefused: Bool

    /// Which app says it.
    public enum Teller: Sendable {
        /// Fractonica, with DEVICE among its screens.
        case fractonica
        /// Fractonica Device: one page, and nothing to say before it is paired.
        case device

        var name: String { self == .fractonica ? "Fractonica" : "Fractonica Device" }
    }

    /// `refused`: what was switched on in vain.
    public static func refusedNote(_ refused: Set<LiveInstrument>, _ teller: Teller = .fractonica) -> String {
        var things: [String] = []
        if refused.contains(where: \.isCamera) || refused.contains(.light) { things.append("the camera") }
        if refused.contains(.mic) { things.append("the microphone") }
        if refused.contains(.air) { things.append("the barometer (“Motion & Fitness”)") }
        if refused.contains(.place) { things.append("the location") }
        let all = things.count < 2 ? things.joined() : things.dropLast().joined(separator: ", ") + " and " + things[things.count - 1]
        return "The system refuses \(teller.name) \(all). Allow it in its settings, then switch it on here."
    }

    /// Who sees it, said where it is switched on (`phone-p1.md`, D15; since
    /// `watch-w1.md`, D2, other apps do too).
    public static func note(_ table: LiveTable, _ teller: Teller = .fractonica) -> String {
        let window = table == .mac ? " It goes on while the window is closed, until you quit." : ""
        let sensors = table.instruments.contains { $0.kind == .sensor }
            ? " The flashlight, the vibration and the screen are theirs to use while they are on. What they put on the screen may ask you something: your answer goes to the hub. A sensor that is on also tells the hub when its value changed, once a second at the most, and the hub may keep that. The place it tells only when someone there asks for it or watches it."
            : ""
        return "Whoever uses the hub's computer sees and hears what is live, and so does any app that the hub lets drive its boards. A line \(teller == .fractonica ? "on every screen " : "")here says what it is, with Stop.\(window)\(sensors) What is sent is not encrypted: on a network you share with others, they could read it."
    }

    /// `hasPage`: whether the hub has a page for the screen; `nil` until it was asked.
    @MainActor
    public static func read(_ live: LiveModel, isLent: Bool, _ teller: Teller = .fractonica, hasPage: Bool? = nil) -> DeviceReading {
        let lines = live.instruments.map { instrument in
            let isOn = live.switches.contains(instrument) && (isLent || live.live.contains(instrument)), isLive = live.live.contains(instrument)
            let has = live.has(instrument), isGone = isOn && live.isGone(instrument)
            let isShut = live.equipment?.cameras.contains { $0.id == live.camera?.id } == true
            let state = !has ? (live.table == .mac ? "None is connected" : "Not on this device")
                : live.refused.contains(instrument) ? "Refused by the system"
                : isLive ? (instrument == .torch ? "Lit by the hub" : instrument == .haptic ? "Vibrates for the hub" : "Live")
                : !isOn ? "Off"
                : isGone ? (isShut ? "Waits, its lid is closed" : "Waits, it is not connected")
                : instrument == .screen && hasPage == false ? "Waits for a newer hub"
                : instrument == .button && live.isPressed ? "Pressed"
                : live.access(of: instrument) == .taken ? (instrument == .light ? "Waits, the camera is in use" : "Waits, it is in use here")
                : live.asked.contains(instrument) ? "Asked just now"
                : "Ready"
            let which = instrument.isCamera ? live.equipment.flatMap { _ in live.camera?.name } : live.equipment?.microphone
            return Line(
                instrument: instrument, state: state, isOn: isOn, isLive: isLive, canSwitch: (has || isOn) && isLent, which: which,
                others: instrument == .cam && isLent ? (live.equipment?.cameras ?? []).filter { $0.id != live.camera?.id } : [])
        }
        let isLive = lines.contains(where: \.isLive), isOn = lines.contains(where: \.isOn)
        let first = live.instruments.filter(live.firstOn.contains).map { $0.word.lowercased() }
        let switches = first.isEmpty ? "Each is off until you switch it on, and stays as you leave it."
            : "At first only \(first.dropLast().joined(separator: ", ")) and \(first[first.count - 1]) are on. Each stays as you leave it."
        // A phone's button, lamp and vibration are not looked at.
        let use = live.table == .mac ? "show live" : "use"
        let when = live.table == .mac ? "while Fractonica runs" : "while \(teller.name) is on screen"
        return DeviceReading(
            state: isLive ? "LIVE" : isOn ? "ON" : isLent ? "OFF" : "NOT PAIRED", isLit: isLive || isOn,
            what: isLent
                ? "What your hub may \(use) \(when). \(switches)"
                : "Your hub can \(live.table == .mac ? "show these live" : "use these") \(when). Pair with a hub that takes this device first, under Hub.",
            lines: lines, isRefused: !live.refused.isEmpty)
    }
}
