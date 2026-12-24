import Foundation
import FractonicaClient
import FractonicaRecords

/// The made-up boards of a pinned launch (`--boards demo`): a few of the
/// kinds there are, kept in memory, so that tests and snapshots have
/// something to draw and to press without ever reaching a real board.
///
/// What their instruments can do is a cut of the hub's own catalog
/// (`demo-catalog.json`), and `answer` plays the boards' part.
enum FleetDemo {
    /// The app itself among them.
    static let thisDevice = "pocket", thisDeviceID = "02d0000000ff"
    /// The board and the instrument whose pages a launch opens without naming any.
    static let firstBoard = "turntable", firstBoardID = "02d000000002", firstInstrument = "motor"
    /// The one with a camera.
    static let cameraBoardID = "02d000000006"

    static let catalog: Catalog = {
        let json = Bundle.main.url(forResource: "demo-catalog", withExtension: "json")
            .flatMap { try? Data(contentsOf: $0) }.flatMap { try? JSONValue(parsing: $0) } ?? [:]
        return Catalog(hash: 1, json: json)
    }()

    /// What a client of the LAN may send (spec 13a), of the capabilities above.
    private static let open: [String: Set<String>] = [
        "fr.led": ["set", "toggle", "blink", "stop"], "fr.analog_in": ["read"], "fr.scale": ["tare", "read"],
        "fr.battery": ["read"], "fr.haptic": ["pulse", "stop", "tap"], "fr.buzzer": ["tone", "beep", "stop", "set_volume"],
        "fr.stepper": ["move_to", "move_by", "jog", "stop", "halt", "hold", "release", "zero", "configure"],
        "fr.display": ["clear", "text", "set_brightness", "refresh"], "fr.node": ["identify"], "fr.camera": ["set"], "fr.audio_in": ["level_get"],
    ]

    static func fleet(at now: Double) -> Fleet {
        func light(_ port: Int, colour: Bool) -> Instrument {
            Instrument(name: "status", capability: "fr.led", port: port, traits: ["color": colour ? "rgb" : "mono", "dimmable": .bool(colour)])
        }
        let button = Instrument(name: "boot", capability: "fr.button", port: 1, traits: ["long_press": true])
        return Fleet(boards: [
            Board(
                id: "02d000000001", alias: "desk-pad", profile: "c6-pad", kind: "esp32c6",
                instruments: [button, light(2, colour: true), Instrument(name: "screen", capability: "fr.display", port: 3, traits: [:])],
                values: ["boot": ["pressed": false], "status": ["on": true, "brightness": 96, "color": 0xFFB46B], "screen": ["brightness": 180]]),
            Board(
                id: firstBoardID, alias: firstBoard, profile: "c3s-stepper", kind: "esp32c3",
                instruments: [
                    button, light(2, colour: false),
                    Instrument(name: firstInstrument, capability: "fr.stepper", port: 3, traits: ["microstep": true]),
                    Instrument(name: "buzzer", capability: "fr.buzzer", port: 4, traits: ["pitched": true, "volume": true]),
                    Instrument(name: "cell", capability: "fr.battery", port: 5, traits: ["status_pins": true]),
                ],
                values: [
                    "boot": ["pressed": false], "status": ["on": false],
                    firstInstrument: [
                        "position": 4820, "target": 4820, "speed_hz": 0, "motion": "holding", "position_known": true, "step_mode": "micro8",
                        "max_speed_hz": 1600, "accel": 8000, "start_hz": 80, "coil_ohm": 10, "run_ma": 100, "hold_pct": 30,
                        "release_ms": 1000, "supply_mv": 5000, "invert": false, "limits": false,
                    ],
                    "buzzer": ["playing": false, "volume": 50], "cell": ["mv": 3712, "percent": 64, "charger": "charging", "level": "ok"],
                ]),
            Board(
                id: thisDeviceID, alias: thisDevice, profile: FleetNodeProfile.app, kind: "apple-iphone",
                instruments: [Instrument(name: "battery", capability: "fr.battery", port: 1, traits: [:])],
                values: ["battery": ["percent": 82, "charger": "unplugged"]]),
            Board(
                id: "02d000000003", alias: "kitchen-scale", profile: "c3-scale", kind: "esp32c3",
                instruments: [button, Instrument(name: "plate", capability: "fr.scale", port: 2, traits: [:])],
                values: ["boot": ["pressed": false], "plate": ["weight_mg": 58_500, "stable": true, "calibrated": true, "rate_hz": 10]]),
            Board(
                id: "02d000000004", alias: "attic-pad", presence: .offline, profile: "c6-pad", kind: "esp32c6",
                instruments: [button, light(2, colour: false)], values: ["status": ["on": false]], lastSeen: now - 290_000),
            Board(
                id: cameraBoardID, alias: "garden-cam", profile: "e32a-cam", kind: "esp32",
                instruments: [
                    Instrument(name: "cam", capability: "fr.camera", port: 1, traits: ["max_frame_size": "uxga"]),
                    Instrument(name: "cell", capability: "fr.battery", port: 2, traits: [:]),
                ],
                values: [
                    "cam": ["frames": 1_204, "fps_x10": 98, "last_bytes": 38_400, "streaming": true, "sd": "none", "sd_free_mb": 0, "access": "open", "less": "none"],
                    "cell": ["mv": 3890, "percent": 71, "charger": "unplugged", "level": "ok"],
                ]),
            Board(
                id: "02d000000007", alias: "porch-mic", profile: "s3-mic", kind: "esp32s3",
                instruments: [Instrument(name: "mic", capability: "fr.audio_in", port: 1, traits: ["bits": 24])],
                values: ["mic": ["level": -480, "streaming": false, "monitoring": false, "access": "open"]]),
            Board(id: "02d000000005", alias: "spare-one", presence: .unknown, profile: "c6-pad"),
        ], catalog: catalog, open: open)
    }

    /// The board's part: it takes on what a command sets, and answers.
    @MainActor
    static func answer(_ command: String, _ arguments: JSONObject, of instrument: Instrument, on board: Board, in fleet: inout Fleet) -> CommandAnswer {
        guard board.isHere else { return CommandAnswer(ok: false, status: "offline", message: "\(board.alias) is offline") }
        func told(_ values: JSONObject) {
            for member in values.members { fleet.tell(board.id, instrument.name, member.key, member.value) }
        }
        switch command {
        case "set", "configure": told(arguments)
        case "set_volume": told(["volume": arguments["volume"] ?? 0])
        case "set_brightness": told(["brightness": arguments["level"] ?? 0])
        case "toggle": told(["on": .bool(board.values[instrument.name]?["on"] != true)])
        case "move_to": told(["position": arguments["position"] ?? 0, "target": arguments["position"] ?? 0])
        case "release": told(["motion": "released"])
        case "hold": told(["motion": "holding"])
        case "tare": return CommandAnswer(ok: false, status: "busy", message: "the plate is not still")
        case "read": return CommandAnswer(ok: true, status: "ok", fields: board.values[instrument.name] ?? [:])
        default: break
        }
        return CommandAnswer(ok: true, status: "ok")
    }
}

/// Which program a device runs, where that is this app.
enum FleetNodeProfile {
    static let app = "fractonica"
}
