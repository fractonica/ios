package org.fractonica.clock.fleet

import org.fractonica.link.attempt
import org.fractonica.link.client.Board
import org.fractonica.link.client.Catalog
import org.fractonica.link.client.CommandAnswer
import org.fractonica.link.client.Fleet
import org.fractonica.link.client.Instrument
import org.fractonica.link.records.JSONObject
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.jsonObjectOf
import org.fractonica.link.records.jsonOf

/**
 * The made-up boards of a pinned launch (`--boards demo`): a few of the kinds there are, kept in memory, so that tests and snapshots
 * have something to draw and to press without ever reaching a real board.
 *
 * What their instruments can do is a cut of the hub's own catalog (`demo-catalog.json`), and [answer] plays the boards' part.
 */
object FleetDemo {
    /** The app itself among them. */
    const val thisDevice = "pocket"
    const val thisDeviceID = "02d0000000ff"

    /** The board and the instrument whose pages a launch opens without naming any. */
    const val firstBoard = "turntable"
    const val firstBoardID = "02d000000002"
    const val firstInstrument = "motor"

    /** The one with a camera. */
    const val cameraBoardID = "02d000000006"

    val catalog: Catalog by lazy {
        val json = attempt { FleetDemo::class.java.getResourceAsStream("/demo-catalog.json")!!.use { JSONValue.parse(it.readBytes()) } }
        Catalog(hash = 1, json = json ?: jsonOf())
    }

    /** What a client of the LAN may send (spec 13a), of the capabilities above. */
    private val open: Map<String, Set<String>> = mapOf(
        "fr.led" to setOf("set", "toggle", "blink", "stop"),
        "fr.analog_in" to setOf("read"),
        "fr.scale" to setOf("tare", "read"),
        "fr.battery" to setOf("read"),
        "fr.haptic" to setOf("pulse", "stop", "tap"),
        "fr.buzzer" to setOf("tone", "beep", "stop", "set_volume"),
        "fr.stepper" to setOf("move_to", "move_by", "jog", "stop", "halt", "hold", "release", "zero", "configure"),
        "fr.display" to setOf("clear", "text", "set_brightness", "refresh"),
        "fr.node" to setOf("identify"),
        "fr.camera" to setOf("set"),
        "fr.audio_in" to setOf("level_get"),
    )

    /** They as they stand at [at], in Unix seconds. */
    fun fleet(at: Double): Fleet {
        fun light(port: Int, colour: Boolean) =
            Instrument("status", "fr.led", port, jsonObjectOf("color" to if (colour) "rgb" else "mono", "dimmable" to colour))
        val button = Instrument("boot", "fr.button", 1, jsonObjectOf("long_press" to true))
        val still = jsonObjectOf("pressed" to false)
        return Fleet(
            boards = listOf(
                Board(
                    id = "02d000000001", alias = "desk-pad", profile = "c6-pad", kind = "esp32c6",
                    instruments = listOf(button, light(2, colour = true), Instrument("screen", "fr.display", 3, jsonObjectOf())),
                    values = mapOf(
                        "boot" to still, "status" to jsonObjectOf("on" to true, "brightness" to 96, "color" to 0xFFB46B),
                        "screen" to jsonObjectOf("brightness" to 180),
                    ),
                ),
                Board(
                    id = firstBoardID, alias = firstBoard, profile = "c3s-stepper", kind = "esp32c3",
                    instruments = listOf(
                        button, light(2, colour = false),
                        Instrument(firstInstrument, "fr.stepper", 3, jsonObjectOf("microstep" to true)),
                        Instrument("buzzer", "fr.buzzer", 4, jsonObjectOf("pitched" to true, "volume" to true)),
                        Instrument("cell", "fr.battery", 5, jsonObjectOf("status_pins" to true)),
                    ),
                    values = mapOf(
                        "boot" to still, "status" to jsonObjectOf("on" to false),
                        firstInstrument to jsonObjectOf(
                            "position" to 4820, "target" to 4820, "speed_hz" to 0, "motion" to "holding", "position_known" to true,
                            "step_mode" to "micro8", "max_speed_hz" to 1600, "accel" to 8000, "start_hz" to 80, "coil_ohm" to 10, "run_ma" to 100,
                            "hold_pct" to 30, "release_ms" to 1000, "supply_mv" to 5000, "invert" to false, "limits" to false,
                        ),
                        "buzzer" to jsonObjectOf("playing" to false, "volume" to 50),
                        "cell" to jsonObjectOf("mv" to 3712, "percent" to 64, "charger" to "charging", "level" to "ok"),
                    ),
                ),
                Board(
                    id = thisDeviceID, alias = thisDevice, profile = FleetNodeProfile.app, kind = "android-phone",
                    instruments = listOf(Instrument("battery", "fr.battery", 1, jsonObjectOf())),
                    values = mapOf("battery" to jsonObjectOf("percent" to 82, "charger" to "unplugged")),
                ),
                Board(
                    id = "02d000000003", alias = "kitchen-scale", profile = "c3-scale", kind = "esp32c3",
                    instruments = listOf(button, Instrument("plate", "fr.scale", 2, jsonObjectOf())),
                    values = mapOf(
                        "boot" to still, "plate" to jsonObjectOf("weight_mg" to 58_500, "stable" to true, "calibrated" to true, "rate_hz" to 10),
                    ),
                ),
                Board(
                    id = "02d000000004", alias = "attic-pad", presence = Board.Presence.Offline, profile = "c6-pad", kind = "esp32c6",
                    instruments = listOf(button, light(2, colour = false)), values = mapOf("status" to jsonObjectOf("on" to false)),
                    lastSeen = at - 290_000,
                ),
                Board(
                    id = cameraBoardID, alias = "garden-cam", profile = "e32a-cam", kind = "esp32",
                    instruments = listOf(
                        Instrument("cam", "fr.camera", 1, jsonObjectOf("max_frame_size" to "uxga")),
                        Instrument("cell", "fr.battery", 2, jsonObjectOf()),
                    ),
                    values = mapOf(
                        "cam" to jsonObjectOf(
                            "frames" to 1_204, "fps_x10" to 98, "last_bytes" to 38_400, "streaming" to true, "sd" to "none", "sd_free_mb" to 0,
                            "access" to "open", "less" to "none",
                        ),
                        "cell" to jsonObjectOf("mv" to 3890, "percent" to 71, "charger" to "unplugged", "level" to "ok"),
                    ),
                ),
                Board(
                    id = "02d000000007", alias = "porch-mic", profile = "s3-mic", kind = "esp32s3",
                    instruments = listOf(Instrument("mic", "fr.audio_in", 1, jsonObjectOf("bits" to 24))),
                    values = mapOf("mic" to jsonObjectOf("level" to -480, "streaming" to false, "monitoring" to false, "access" to "open")),
                ),
                Board(id = "02d000000005", alias = "spare-one", presence = Board.Presence.Unknown, profile = "c6-pad"),
            ),
            catalog = catalog, open = open,
        )
    }

    /** What the board said to a command, and the fleet after it. */
    class Told(val answer: CommandAnswer, val fleet: Fleet)

    /** The board's part: it takes on what a command sets, and answers. */
    fun answer(command: String, arguments: JSONObject, of: Instrument, on: Board, fleet: Fleet): Told {
        if (!on.isHere) return Told(CommandAnswer(ok = false, status = "offline", message = "${on.alias} is offline"), fleet)
        val zero = JSONValue.of(0)
        val told = when (command) {
            "set", "configure" -> arguments
            "set_volume" -> jsonObjectOf("volume" to (arguments["volume"] ?: zero))
            "set_brightness" -> jsonObjectOf("brightness" to (arguments["level"] ?: zero))
            "toggle" -> jsonObjectOf("on" to (on.values[of.name]?.get("on")?.bool != true))
            "move_to" -> (arguments["position"] ?: zero).let { jsonObjectOf("position" to it, "target" to it) }
            "release" -> jsonObjectOf("motion" to "released")
            "hold" -> jsonObjectOf("motion" to "holding")
            "tare" -> return Told(CommandAnswer(ok = false, status = "busy", message = "the plate is not still"), fleet)
            "read" -> return Told(CommandAnswer(ok = true, status = "ok", fields = on.values[of.name] ?: jsonObjectOf()), fleet)
            else -> jsonObjectOf()
        }
        return Told(CommandAnswer(ok = true, status = "ok"), told.members.fold(fleet) { now, (key, value) -> now.tell(on.id, of.name, key, value) })
    }
}

/** Which program a device runs, where that is this app. */
object FleetNodeProfile {
    const val app = "fractonica"
}
