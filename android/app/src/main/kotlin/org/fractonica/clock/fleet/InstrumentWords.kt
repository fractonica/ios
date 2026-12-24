package org.fractonica.clock.fleet

import org.fractonica.link.client.CatalogCommand

/**
 * The words for what boards have and do. The hub's catalog names things as code (`fps_x10`, `sd_free_mb`, `move_by`); these are the
 * dashboard's words for them (devices, `packages/dashboard/src/state/cap-words.ts` and `instruments.ts`): keep the two alike. What is
 * not named here is its own name with spaces, so a new capability reads well enough before anyone writes a word for it.
 *
 * No word here is an Earth unit: they stand in pure mode.
 */
object InstrumentWords {
    /** `light`, `stepper`. */
    fun capability(name: String): String = capabilities[name] ?: spaced(name.removePrefix("fr."))

    private val capabilities = mapOf(
        "fr.led" to "light", "fr.analog_in" to "analog input", "fr.audio_out" to "speaker", "fr.audio_in" to "microphone",
        "fr.csi" to "wi-fi sensing", "fr.radio_tx" to "radio sender", "fr.storage" to "card", "fr.rtc" to "clock",
        "fr.fixture" to "test fixture", "fr.node" to "the board", "fr.ota" to "updates", "fr.diag" to "diagnostics",
    )

    /** What a member is called, its unit, and how its raw number becomes a number of that unit. */
    data class Member(
        val words: String,
        val unit: String? = null,
        val scale: Double = 1.0,
        /** What Earth mode writes after the number instead of the unit's symbol. */
        val earthUnit: String? = null,
    )

    fun member(capability: String, name: String, unit: String?): Member {
        val known = members["$capability.$name"]
        val suffix = suffixes.firstOrNull { name.endsWith(it.text) && name.length > it.text.length }
        val implied = suffix?.unit ?: "%".takeIf { name == "percent" || name.endsWith("_percent") || name.endsWith("_pct") }
        return Member(
            words = known?.words ?: names[name] ?: spaced(name.dropLast(suffix?.text?.length ?: 0)),
            unit = known?.unit ?: unit ?: implied, scale = known?.scale ?: suffix?.scale ?: 1.0, earthUnit = known?.earthUnit)
    }

    private class Suffix(val text: String, val unit: String?, val scale: Double = 1.0)

    /** Endings that say a unit or a scale; the longest first. */
    private val suffixes = listOf(
        Suffix("_x100", null, 0.01), Suffix("_x10", null, 0.1), Suffix("_pct", "%"), Suffix("_ms", "ms"), Suffix("_us", "us"), Suffix("_hz", "Hz"),
        Suffix("_mb", "MB"), Suffix("_mv", "mV"), Suffix("_mg", "mg"), Suffix("_s", "s"),
    )

    private val names = mapOf(
        "color" to "colour", "on" to "state", "ms" to "duration", "seconds" to "duration", "percent" to "charge", "freq_hz" to "pitch",
        "unix" to "time", "mv" to "voltage", "meter_mv" to "meter voltage", "supply_mv" to "supply voltage",
    )

    private val members = mapOf(
        "fr.camera.fps_x10" to Member("frame rate", unit = "Hz", scale = 0.1, earthUnit = "frames a second"),
        "fr.camera.last_bytes" to Member("last frame", unit = "B"),
        "fr.camera.frames" to Member("frames taken"),
        "fr.camera.sd" to Member("card"),
        "fr.camera.sd_free_mb" to Member("free on the card", unit = "MB"),
        "fr.camera.frame_size" to Member("frame"),
        "fr.camera.quality" to Member("detail"),
        "fr.camera.vflip" to Member("flip"),
        "fr.camera.hmirror" to Member("mirror"),
        "fr.camera.access" to Member("for the hub"),
        "fr.camera.less" to Member("shows less than asked"),
        "fr.audio_in.access" to Member("for the hub"),
        "fr.led.access" to Member("for the hub"),
        "fr.haptic.access" to Member("for the hub"),
        "fr.display.access" to Member("for the hub"),
        "fr.led.on_ms" to Member("lit for"),
        "fr.led.off_ms" to Member("dark for"),
        "fr.led.count" to Member("times"),
        "fr.audio_out.ms" to Member("for"),
        "fr.audio_in.to_port" to Member("to port"),
        "fr.audio_in.seconds" to Member("for"),
        "fr.csi.rate" to Member("records"),
        "fr.scale.weight_mg" to Member("weight"),
        "fr.scale.rate_hz" to Member("readings"),
        "fr.scale.report_hz" to Member("reports"),
        "fr.scale.known_mg" to Member("known weight"),
        "fr.scale.seconds" to Member("for"),
        "fr.haptic.ms" to Member("for"),
        "fr.haptic.supply_mv" to Member("supply"),
        "fr.haptic.level" to Member("strength"),
        "fr.haptic.period_ms" to Member("every"),
        "fr.haptic.count" to Member("taps"),
        "fr.haptic.accent" to Member("accent every"),
        "fr.haptic.accent_level" to Member("accent strength"),
        "fr.haptic.active" to Member("running"),
        "fr.storage.total_mb" to Member("size"),
        "fr.storage.free_mb" to Member("free"),
        "fr.rtc.temp_c10" to Member("temperature", unit = "degC/10"),
        "fr.rtc.offset_ms" to Member("offset"),
        "fr.face.focus" to Member("focused level"),
        "fr.face.step" to Member("moves every"),
        "fr.face.utc_offset_min" to Member("Earth offset", unit = "min"),
        "fr.face.shown" to Member("on the screen"),
        "fr.face.time_valid" to Member("knows the time"),
        "fr.face.time_source" to Member("time from"),
        "fr.face.chime" to Member("chimes"),
        "fr.face.clicks" to Member("keys click"),
        "fr.face.event" to Member("press"),
        "fr.display.partials" to Member("partial refreshes since the last clean"),
        "fr.display.shown_crc" to Member("picture shown (checksum)"),
        "fr.display.refresh_ms" to Member("last refresh took"),
        "fr.display.ms" to Member("for"),
        "fr.display.for_ms" to Member("for"),
        "fr.display.mode" to Member("refresh"),
        "fr.display.bg" to Member("background"),
        "fr.display.level" to Member("brightness"),
        "fr.stepper.target" to Member("going to"),
        "fr.stepper.speed_hz" to Member("speed", earthUnit = "steps a second"),
        "fr.stepper.max_speed_hz" to Member("top speed", earthUnit = "steps a second"),
        "fr.stepper.start_hz" to Member("stop-at-once speed", earthUnit = "steps a second"),
        "fr.stepper.accel" to Member("acceleration", earthUnit = "steps a second, each second"),
        "fr.stepper.coil_ohm" to Member("coil resistance"),
        "fr.stepper.run_ma" to Member("run current"),
        "fr.stepper.supply_mv" to Member("motor supply"),
        "fr.stepper.hold_pct" to Member("hold power"),
        "fr.stepper.run_duty_pct" to Member("drive"),
        "fr.stepper.release_ms" to Member("lets go after"),
        "fr.stepper.limit_min" to Member("lowest position"),
        "fr.stepper.limit_max" to Member("highest position"),
        "fr.stepper.steps_per_rev" to Member("full steps a turn"),
        "fr.stepper.seconds" to Member("for", unit = "s"),
        "fr.buzzer.ms" to Member("for"),
        "fr.buzzer.on_ms" to Member("sounds for"),
        "fr.buzzer.off_ms" to Member("quiet for"),
        "fr.buzzer.count" to Member("times"),
        "fr.pixels.count" to Member("LEDs"),
        "fr.pixels.order" to Member("colour order"),
        "fr.pixels.color2" to Member("second colour"),
        "fr.pixels.period_ms" to Member("one cycle"),
        "fr.pixels.size" to Member("tail"),
        "fr.pixels.density" to Member("how many twinkle"),
        "fr.pixels.reverse" to Member("backwards"),
        "fr.pixels.start" to Member("from LED"),
        "fr.pixels.len" to Member("LEDs"),
        "fr.pixels.bg" to Member("background"),
    )

    /**
     * What one of a list of words is called: `micro8` is `eighth steps`. A word that two lists of a capability share is told apart by
     * the member it is a value of.
     */
    fun choice(capability: String, member: String, name: String): String =
        choices["$capability.$member.$name"] ?: choices["$capability.$name"] ?: spaced(name)

    private val choices = mapOf(
        "fr.stepper.full" to "full steps", "fr.stepper.half" to "half steps", "fr.stepper.micro4" to "quarter steps",
        "fr.stepper.micro8" to "eighth steps", "fr.stepper.micro16" to "sixteenth steps", "fr.stepper.micro32" to "thirty-second steps",
        "fr.stepper.released" to "let go", "fr.camera.none" to "no card", "fr.camera.mounted" to "in", "fr.camera.error" to "failed",
        "fr.camera.less.none" to "no", "fr.camera.less.network" to "the network is slow", "fr.camera.less.heat" to "it is too warm",
        "fr.camera.fhd" to "full hd", "fr.camera.taken" to "in use there", "fr.audio_in.taken" to "in use there",
        "fr.led.taken" to "in use there", "fr.haptic.taken" to "in use there", "fr.storage.none" to "no card", "fr.storage.mounted" to "in",
        "fr.storage.error" to "failed", "fr.battery.none" to "no charger", "fr.battery.no_cell" to "no cell",
        "fr.face.earth" to "with Earth", "fr.face.prev" to "back", "fr.face.long" to "long press", "fr.face.helion" to "Helion",
        "fr.face.theta" to "θ", "fr.face.preon" to "Preon", "fr.face.kappa" to "κ", "fr.face.flavon" to "Flavon",
        "fr.face.none" to "nowhere yet", "fr.face.carried" to "before the restart", "fr.face.rtc" to "its clock module",
        "fr.face.hub" to "the hub", "fr.face.off" to "never", "fr.pixels.grb" to "GRB", "fr.pixels.rgb" to "RGB",
        "fr.pixels.test" to "test pattern",
    )

    /** What a command does, as its button says it. */
    fun command(capability: String, name: String): String = commands["$capability.$name"] ?: spaced(name)

    private val commands = mapOf(
        "fr.camera.set" to "change the sensor", "fr.display.text" to "write text", "fr.display.fill_rect" to "fill a box",
        "fr.audio_out.tone" to "play a tone", "fr.audio_in.level_get" to "read the level", "fr.audio_in.monitor_start" to "listen through",
        "fr.audio_in.monitor_stop" to "stop listening", "fr.csi.baseline_reset" to "learn the room again",
        "fr.scale.watch_start" to "watch", "fr.scale.watch_stop" to "stop watching", "fr.storage.info" to "read the card",
        "fr.face.show" to "show the face", "fr.face.input" to "press", "fr.stepper.move_to" to "go to", "fr.stepper.move_by" to "turn by",
        "fr.stepper.jog" to "spin", "fr.stepper.release" to "let go", "fr.stepper.zero" to "set position",
        "fr.buzzer.tone" to "play a tone",
    )

    /**
     * Commands that get no button on the phone although the hub lets them through: their answers are lists (a card's files), or what
     * they take is made by another program.
     */
    val undrawn = setOf(
        "fr.camera.sd_list", "fr.storage.list", "fr.storage.stat", "fr.storage.read", "fr.display.ui_set", "fr.display.hold", "fr.rtc.set",
    )

    /** What moves or makes a sound is stopped before anything else: its `stop` stands first. */
    fun stopFirst(commands: List<CatalogCommand>, capability: String): List<CatalogCommand> =
        if (capability in setOf("fr.stepper", "fr.buzzer", "fr.audio_out", "fr.haptic")) commands.sortedBy { it.name !in setOf("stop", "halt") }
        else commands

    /** The value that says how an instrument is, for its line on a board's page. */
    fun leading(capability: String): String? = leadings[capability]

    private val leadings = mapOf(
        "fr.led" to "on", "fr.pixels" to "on", "fr.button" to "pressed", "fr.analog_in" to "value", "fr.stepper" to "motion",
        "fr.buzzer" to "playing", "fr.battery" to "percent", "fr.scale" to "weight_mg", "fr.haptic" to "active",
        "fr.audio_out" to "playing", "fr.audio_in" to "streaming", "fr.csi" to "motion", "fr.storage" to "state", "fr.rtc" to "valid",
        "fr.face" to "screen", "fr.camera" to "streaming", "fr.display" to "brightness",
    )

    /** The two words of a yes or no. */
    data class YesNo(val yes: String, val no: String)

    /** `on` and `off` for most, a word of its own where that says more. */
    fun yes(name: String): YesNo = when (name) {
        "pressed" -> YesNo("pressed", "not pressed")
        "playing" -> YesNo("playing", "silent")
        "active" -> YesNo("running", "still")
        "streaming", "monitoring", "on" -> YesNo("on", "off")
        else -> YesNo("yes", "no")
    }

    /** What has words of its own here: for the test that the catalog really has it. */
    internal val memberKeys: Set<String> get() = members.keys
    internal val commandKeys: Set<String> get() = commands.keys + undrawn

    private fun spaced(name: String): String = name.replace('_', ' ')
}
