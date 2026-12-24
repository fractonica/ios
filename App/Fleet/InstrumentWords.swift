import Foundation
import FractonicaClient

/// The words for what boards have and do. The hub's catalog names things as
/// code (`fps_x10`, `sd_free_mb`, `move_by`); these are the dashboard's words
/// for them (devices, `packages/dashboard/src/state/cap-words.ts` and
/// `instruments.ts`): keep the two alike. What is not named here is its own
/// name with spaces, so a new capability reads well enough before anyone
/// writes a word for it.
///
/// No word here is an Earth unit: they stand in pure mode.
enum InstrumentWords {
    /// `light`, `stepper`.
    static func capability(_ name: String) -> String {
        capabilities[name] ?? spaced(name.hasPrefix("fr.") ? String(name.dropFirst(3)) : name)
    }

    private static let capabilities: [String: String] = [
        "fr.led": "light", "fr.analog_in": "analog input", "fr.audio_out": "speaker", "fr.audio_in": "microphone", "fr.csi": "wi-fi sensing",
        "fr.radio_tx": "radio sender", "fr.storage": "card", "fr.rtc": "clock", "fr.fixture": "test fixture", "fr.node": "the board",
        "fr.ota": "updates", "fr.diag": "diagnostics",
    ]

    /// What a member is called, its unit, and how its raw number becomes a
    /// number of that unit.
    struct Member: Equatable, Sendable {
        var words: String
        var unit: String?
        var scale = 1.0
        /// What Earth mode writes after the number instead of the unit's symbol.
        var earthUnit: String?
    }

    static func member(_ capability: String, _ name: String, unit: String?) -> Member {
        let known = members["\(capability).\(name)"]
        let suffix = suffixes.first { name.hasSuffix($0.text) && name.count > $0.text.count }
        let implied = suffix?.unit ?? (name == "percent" || name.hasSuffix("_percent") || name.hasSuffix("_pct") ? "%" : nil)
        return Member(
            words: known?.words ?? names[name] ?? spaced(suffix.map { String(name.dropLast($0.text.count)) } ?? name),
            unit: known?.unit ?? unit ?? implied, scale: known?.scale ?? suffix?.scale ?? 1, earthUnit: known?.earthUnit)
    }

    /// Endings that say a unit or a scale; the longest first.
    private static let suffixes: [(text: String, unit: String?, scale: Double)] = [
        ("_x100", nil, 0.01), ("_x10", nil, 0.1), ("_pct", "%", 1), ("_ms", "ms", 1), ("_us", "us", 1), ("_hz", "Hz", 1), ("_mb", "MB", 1),
        ("_mv", "mV", 1), ("_mg", "mg", 1), ("_s", "s", 1),
    ]

    private static let names: [String: String] = [
        "color": "colour", "on": "state", "ms": "duration", "seconds": "duration", "percent": "charge", "freq_hz": "pitch", "unix": "time",
        "mv": "voltage", "meter_mv": "meter voltage", "supply_mv": "supply voltage",
    ]

    private static let members: [String: Member] = [
        "fr.camera.fps_x10": Member(words: "frame rate", unit: "Hz", scale: 0.1, earthUnit: "frames a second"),
        "fr.camera.last_bytes": Member(words: "last frame", unit: "B"),
        "fr.camera.frames": Member(words: "frames taken"),
        "fr.camera.sd": Member(words: "card"),
        "fr.camera.sd_free_mb": Member(words: "free on the card", unit: "MB"),
        "fr.camera.frame_size": Member(words: "frame"),
        "fr.camera.quality": Member(words: "detail"),
        "fr.camera.vflip": Member(words: "flip"),
        "fr.camera.hmirror": Member(words: "mirror"),
        "fr.camera.access": Member(words: "for the hub"),
        "fr.camera.less": Member(words: "shows less than asked"),
        "fr.audio_in.access": Member(words: "for the hub"),
        "fr.led.access": Member(words: "for the hub"),
        "fr.haptic.access": Member(words: "for the hub"),
        "fr.display.access": Member(words: "for the hub"),
        "fr.led.on_ms": Member(words: "lit for"),
        "fr.led.off_ms": Member(words: "dark for"),
        "fr.led.count": Member(words: "times"),
        "fr.audio_out.ms": Member(words: "for"),
        "fr.audio_in.to_port": Member(words: "to port"),
        "fr.audio_in.seconds": Member(words: "for"),
        "fr.csi.rate": Member(words: "records"),
        "fr.scale.weight_mg": Member(words: "weight"),
        "fr.scale.rate_hz": Member(words: "readings"),
        "fr.scale.report_hz": Member(words: "reports"),
        "fr.scale.known_mg": Member(words: "known weight"),
        "fr.scale.seconds": Member(words: "for"),
        "fr.haptic.ms": Member(words: "for"),
        "fr.haptic.supply_mv": Member(words: "supply"),
        "fr.haptic.level": Member(words: "strength"),
        "fr.haptic.period_ms": Member(words: "every"),
        "fr.haptic.count": Member(words: "taps"),
        "fr.haptic.accent": Member(words: "accent every"),
        "fr.haptic.accent_level": Member(words: "accent strength"),
        "fr.haptic.active": Member(words: "running"),
        "fr.storage.total_mb": Member(words: "size"),
        "fr.storage.free_mb": Member(words: "free"),
        "fr.rtc.temp_c10": Member(words: "temperature", unit: "degC/10"),
        "fr.rtc.offset_ms": Member(words: "offset"),
        "fr.face.focus": Member(words: "focused level"),
        "fr.face.step": Member(words: "moves every"),
        "fr.face.utc_offset_min": Member(words: "Earth offset", unit: "min"),
        "fr.face.shown": Member(words: "on the screen"),
        "fr.face.time_valid": Member(words: "knows the time"),
        "fr.face.time_source": Member(words: "time from"),
        "fr.face.chime": Member(words: "chimes"),
        "fr.face.clicks": Member(words: "keys click"),
        "fr.face.event": Member(words: "press"),
        "fr.display.partials": Member(words: "partial refreshes since the last clean"),
        "fr.display.shown_crc": Member(words: "picture shown (checksum)"),
        "fr.display.refresh_ms": Member(words: "last refresh took"),
        "fr.display.ms": Member(words: "for"),
        "fr.display.for_ms": Member(words: "for"),
        "fr.display.mode": Member(words: "refresh"),
        "fr.display.bg": Member(words: "background"),
        "fr.display.level": Member(words: "brightness"),
        "fr.stepper.target": Member(words: "going to"),
        "fr.stepper.speed_hz": Member(words: "speed", earthUnit: "steps a second"),
        "fr.stepper.max_speed_hz": Member(words: "top speed", earthUnit: "steps a second"),
        "fr.stepper.start_hz": Member(words: "stop-at-once speed", earthUnit: "steps a second"),
        "fr.stepper.accel": Member(words: "acceleration", earthUnit: "steps a second, each second"),
        "fr.stepper.coil_ohm": Member(words: "coil resistance"),
        "fr.stepper.run_ma": Member(words: "run current"),
        "fr.stepper.supply_mv": Member(words: "motor supply"),
        "fr.stepper.hold_pct": Member(words: "hold power"),
        "fr.stepper.run_duty_pct": Member(words: "drive"),
        "fr.stepper.release_ms": Member(words: "lets go after"),
        "fr.stepper.limit_min": Member(words: "lowest position"),
        "fr.stepper.limit_max": Member(words: "highest position"),
        "fr.stepper.steps_per_rev": Member(words: "full steps a turn"),
        "fr.stepper.seconds": Member(words: "for", unit: "s"),
        "fr.buzzer.ms": Member(words: "for"),
        "fr.buzzer.on_ms": Member(words: "sounds for"),
        "fr.buzzer.off_ms": Member(words: "quiet for"),
        "fr.buzzer.count": Member(words: "times"),
        "fr.pixels.count": Member(words: "LEDs"),
        "fr.pixels.order": Member(words: "colour order"),
        "fr.pixels.color2": Member(words: "second colour"),
        "fr.pixels.period_ms": Member(words: "one cycle"),
        "fr.pixels.size": Member(words: "tail"),
        "fr.pixels.density": Member(words: "how many twinkle"),
        "fr.pixels.reverse": Member(words: "backwards"),
        "fr.pixels.start": Member(words: "from LED"),
        "fr.pixels.len": Member(words: "LEDs"),
        "fr.pixels.bg": Member(words: "background"),
    ]

    /// What one of a list of words is called: `micro8` is `eighth steps`.
    /// A word that two lists of a capability share is told apart by the member it is a value of.
    static func choice(_ capability: String, _ member: String, _ name: String) -> String {
        choices["\(capability).\(member).\(name)"] ?? choices["\(capability).\(name)"] ?? spaced(name)
    }

    private static let choices: [String: String] = [
        "fr.stepper.full": "full steps", "fr.stepper.half": "half steps", "fr.stepper.micro4": "quarter steps", "fr.stepper.micro8": "eighth steps",
        "fr.stepper.micro16": "sixteenth steps", "fr.stepper.micro32": "thirty-second steps", "fr.stepper.released": "let go",
        "fr.camera.none": "no card", "fr.camera.mounted": "in", "fr.camera.error": "failed",
        "fr.camera.less.none": "no", "fr.camera.less.network": "the network is slow", "fr.camera.less.heat": "it is too warm",
        "fr.camera.fhd": "full hd", "fr.camera.taken": "in use there", "fr.audio_in.taken": "in use there",
        "fr.led.taken": "in use there", "fr.haptic.taken": "in use there",
        "fr.storage.none": "no card", "fr.storage.mounted": "in", "fr.storage.error": "failed",
        "fr.battery.none": "no charger", "fr.battery.no_cell": "no cell",
        "fr.face.earth": "with Earth", "fr.face.prev": "back", "fr.face.long": "long press", "fr.face.helion": "Helion", "fr.face.theta": "θ",
        "fr.face.preon": "Preon", "fr.face.kappa": "κ", "fr.face.flavon": "Flavon", "fr.face.none": "nowhere yet",
        "fr.face.carried": "before the restart", "fr.face.rtc": "its clock module", "fr.face.hub": "the hub", "fr.face.off": "never",
        "fr.pixels.grb": "GRB", "fr.pixels.rgb": "RGB", "fr.pixels.test": "test pattern",
    ]

    /// What a command does, as its button says it.
    static func command(_ capability: String, _ name: String) -> String {
        commands["\(capability).\(name)"] ?? spaced(name)
    }

    private static let commands: [String: String] = [
        "fr.camera.set": "change the sensor", "fr.display.text": "write text", "fr.display.fill_rect": "fill a box",
        "fr.audio_out.tone": "play a tone", "fr.audio_in.level_get": "read the level", "fr.audio_in.monitor_start": "listen through",
        "fr.audio_in.monitor_stop": "stop listening", "fr.csi.baseline_reset": "learn the room again", "fr.scale.watch_start": "watch",
        "fr.scale.watch_stop": "stop watching", "fr.storage.info": "read the card", "fr.face.show": "show the face", "fr.face.input": "press",
        "fr.stepper.move_to": "go to", "fr.stepper.move_by": "turn by", "fr.stepper.jog": "spin", "fr.stepper.release": "let go",
        "fr.stepper.zero": "set position", "fr.buzzer.tone": "play a tone",
    ]

    /// Commands that get no button on the phone although the hub lets them
    /// through: their answers are lists (a card's files), or what they take is
    /// made by another program.
    static let undrawn: Set<String> = [
        "fr.camera.sd_list", "fr.storage.list", "fr.storage.stat", "fr.storage.read", "fr.display.ui_set", "fr.display.hold", "fr.rtc.set",
    ]

    /// What moves or makes a sound is stopped before anything else: its
    /// `stop` stands first.
    static func stopFirst(_ commands: [CatalogCommand], _ capability: String) -> [CatalogCommand] {
        guard ["fr.stepper", "fr.buzzer", "fr.audio_out", "fr.haptic"].contains(capability) else { return commands }
        let stops = ["stop", "halt"]
        return commands.filter { stops.contains($0.name) } + commands.filter { !stops.contains($0.name) }
    }

    /// The value that says how an instrument is, for its line on a board's page.
    static func leading(_ capability: String) -> String? { leadings[capability] }

    private static let leadings: [String: String] = [
        "fr.led": "on", "fr.pixels": "on", "fr.button": "pressed", "fr.analog_in": "value", "fr.stepper": "motion", "fr.buzzer": "playing",
        "fr.battery": "percent", "fr.scale": "weight_mg", "fr.haptic": "active", "fr.audio_out": "playing", "fr.audio_in": "streaming",
        "fr.csi": "motion", "fr.storage": "state", "fr.rtc": "valid", "fr.face": "screen", "fr.camera": "streaming", "fr.display": "brightness",
    ]

    /// The two words of a yes or no: `on` and `off` for most, a word of its own where that says more.
    static func yes(_ capability: String, _ name: String) -> (yes: String, no: String) {
        switch name {
        case "pressed": return ("pressed", "not pressed")
        case "playing": return ("playing", "silent")
        case "active": return ("running", "still")
        case "streaming", "monitoring": return ("on", "off")
        case "stable": return ("yes", "no")
        case "on": return ("on", "off")
        default: return ("yes", "no")
        }
    }

    /// What has words of its own here: for the test that the catalog really has it.
    static var memberKeys: Set<String> { Set(members.keys) }
    static var commandKeys: Set<String> { Set(commands.keys).union(undrawn) }

    private static func spaced(_ name: String) -> String { name.replacingOccurrences(of: "_", with: " ") }
}
