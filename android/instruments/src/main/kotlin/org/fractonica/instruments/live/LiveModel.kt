package org.fractonica.instruments

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.fractonica.link.attempt
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.jsonOf
import org.fractonica.node.CameraWish
import org.fractonica.node.FleetNode
import org.fractonica.node.NodeAccess
import org.fractonica.node.NodeFeed
import org.fractonica.node.SensorWish
import org.fractonica.node.VibrationStep

/**
 * A phone's cameras, its microphone, its sensors, its button, its lamp and its vibration, lent to its hub (PHONE-1 stage A;
 * docs/design/device-app.md).
 *
 * One state says what runs: a camera runs when the hub wants it, the person's switch is on, nobody else has taken it and STOP
 * was not pressed. So a wish of the hub that crosses the story camera's on its way starts nothing
 * (docs/design/phone-p1-stage-a.md, D4). A sensor is the same, and between its streams the hub wants a value of it each second.
 */
class LiveModel private constructor(
    val source: LiveSource,
    folder: File?,
    val table: LiveTable,
    firstOn: Set<LiveInstrument>,
    private val scope: CoroutineScope,
    private var devices: LiveDevices?,
) {
    /**
     * [folder] is where the switches are kept; without one they last as long as the app runs. [table]: what there is; without
     * one, this device's. [firstOn]: those that are on without being switched on, where there are such.
     */
    constructor(
        source: LiveSource, folder: File?, table: LiveTable? = null, firstOn: Set<LiveInstrument> = LiveInstrument.harmless,
        scope: CoroutineScope = MainScope(),
    ) : this(source, folder, table ?: LiveTable.here(source), firstOn, scope, devices = null)

    /** [devices]: a test's own, in the place of those of [source]. */
    internal constructor(
        source: LiveSource, folder: File?, table: LiveTable, devices: LiveDevices, scope: CoroutineScope,
        firstOn: Set<LiveInstrument> = LiveInstrument.harmless,
    ) : this(source, folder, table, firstOn, scope, devices)

    /** Who needs a camera or the microphone for itself. The app comes before its hub. */
    enum class Taker(internal val takes: Set<LiveInstrument>) {
        /**
         * The story camera: both cameras and the microphone. The lamp would light the film, and the vibration would be heard in
         * it.
         */
        Story(
            setOf(
                LiveInstrument.Back, LiveInstrument.Front, LiveInstrument.Mic, LiveInstrument.Torch, LiveInstrument.Haptic, LiveInstrument.Screen,
            ),
        ),

        /** The code scanner. It needs the back camera; many phones run one at a time, so the front one rests as well. */
        Scanner(setOf(LiveInstrument.Back, LiveInstrument.Front, LiveInstrument.Torch, LiveInstrument.Screen)),

        /** An entry is being written. Nothing may come over it. */
        Entry(setOf(LiveInstrument.Screen)),

        /** A node calls, from its first ring on. */
        Call(setOf(LiveInstrument.Screen)),
    }

    /** Whose switches these are: they were given to one hub. */
    internal data class Owner(val hub: String, val client: String)

    /** Those that are on without being switched on. */
    val firstOn: Set<LiveInstrument> = firstOn.filterTo(LinkedHashSet()) { it in table.instruments && has(it) }

    /** The person's switches: the only consent to anything that is lent. Off at first, but for [firstOn]. */
    var switches by mutableStateOf(emptySet<LiveInstrument>())
        private set

    /** Those the system refused when they were switched on. */
    var refused by mutableStateOf(emptySet<LiveInstrument>())
        private set

    /** What streams now, or acts for the hub, in the instruments' order. */
    var live by mutableStateOf(emptyList<LiveInstrument>())
        private set

    /** Asked just now by somebody at the hub, without a stream: the one that says nothing by itself. */
    var asked by mutableStateOf(emptySet<LiveInstrument>())
        private set

    /** The person holds the button down. */
    var isPressed by mutableStateOf(false)
        private set

    /** Who has something taken. */
    var takers by mutableStateOf(emptySet<Taker>())
        private set

    // What the hub wants, as the node last said it.
    private val wishes = LinkedHashMap<LiveInstrument, CameraWish>()
    private var rate = 0
    private val senses = LinkedHashMap<LiveInstrument, SensorWish>()
    private var brightness = 0.0
    private var step: VibrationStep? = null

    /** The lamp and the vibration, from their first moment until some time after the last: what says so does not blink with them. */
    private val acting = HashMap<LiveInstrument, Job?>()

    /** Stopped by the person, and not yet told to rest by the node. */
    private val halted = HashSet<LiveInstrument>()

    // The system has the cameras, or the microphone.
    private var systemHasCameras = false
    private var systemHasMicrophone = false

    /** The app is not on screen: nothing runs. */
    private var isAway = false

    // What the devices were last asked for.
    private var filmed = emptyMap<LiveInstrument, CameraWish>()
    private var heard = 0
    private var measured = emptyMap<LiveInstrument, SensorWish>()
    private var shone = 0.0
    private var isVibrating = false

    private var owner: Owner? = null
    private val file = folder?.resolve("lent.json")
    private var node: FleetNode? = null

    /** Whether the hub may use the screen now, each time that changes. */
    internal var onScreen: ((NodeAccess) -> Unit)? = null
    private var screenAccess = NodeAccess.Off

    init {
        file?.takeIf { it.exists() }?.let { attempt { read(JSONValue.parse(it.readBytes())) } }
        if (source == LiveSource.Demo) switches = this.firstOn
        if (source == LiveSource.Shown) {
            switches = instruments.toSet()
            live = instruments.filter { it.kind != LiveInstrument.Kind.Button && it.kind != LiveInstrument.Kind.Screen && !it.isOutput }
        }
    }

    /** What the app lists among its instruments. */
    val instruments: List<LiveInstrument> get() = table.instruments

    /** Whether the device has one at all. */
    fun has(instrument: LiveInstrument): Boolean = instrument !in table.missing

    /** Whether the hub may use it now, as the hub is told. */
    fun access(of: LiveInstrument): NodeAccess = when {
        of !in switches -> NodeAccess.Off
        isTaken(of) -> NodeAccess.Taken
        else -> NodeAccess.Open
    }

    // The node

    /** The node these are lent through. Before it starts for the first time. */
    internal fun lend(through: FleetNode) {
        node = through
        if (devices == null) devices = makeDevices(through.feed)
        through.onCamera = { number, wish -> table[number]?.takeIf { it.isCamera }?.let { wants(it, wish) } }
        through.onMicrophone = { _, rate -> wantsSound(rate) }
        through.onSensor = { number, wish -> table[number]?.takeIf { it.kind == LiveInstrument.Kind.Sensor }?.let { wantsMeasured(it, wish) } }
        through.onLamp = { _, brightness -> wantsLight(brightness) }
        through.onVibration = { _, step -> wantsVibration(step) }
        Heat.follow { through.set(hot = it) }
        follow()
    }

    private fun makeDevices(feed: NodeFeed): LiveDevices? {
        val tell: (LiveEvent) -> Unit = { event -> scope.launch { took(event) } }
        return when (source) {
            LiveSource.Made -> MadeDevices(LiveFeed(feed, table))
            LiveSource.Device -> PhoneDevices(requireNotNull(ThisDevice.context) { "ThisDevice.load comes first" }, LiveFeed(feed, table), tell)
            LiveSource.Demo, LiveSource.Shown -> null
        }
    }

    /** The hub wants a camera so, or (`null`) no longer. */
    internal fun wants(camera: LiveInstrument, wish: CameraWish?) {
        if (wish != null) wishes[camera] = wish else wishes.remove(camera)
        if (wish == null) halted.remove(camera)
        follow()
    }

    /** The hub wants the microphone at this rate, or (0) no longer. */
    internal fun wantsSound(at: Int) {
        rate = at
        if (at == 0) halted.remove(LiveInstrument.Mic)
        follow()
    }

    /** The hub wants a sensor to measure so, or (`null`) no longer. */
    internal fun wantsMeasured(sensor: LiveInstrument, wish: SensorWish?) {
        if (wish != null) senses[sensor] = wish else senses.remove(sensor)
        if (wish?.isStreaming != true) halted.remove(sensor)
        follow()
    }

    /** The hub wants the lamp to shine so brightly, up to 1, or (0) to be out. */
    internal fun wantsLight(of: Double) {
        brightness = of
        if (of == 0.0) halted.remove(LiveInstrument.Torch)
        acts(LiveInstrument.Torch, of > 0)
        follow()
    }

    /** The hub wants the phone to shake so, or (`null`) to be still. */
    internal fun wantsVibration(step: VibrationStep?) {
        this.step = step
        if (step == null) halted.remove(LiveInstrument.Haptic)
        acts(LiveInstrument.Haptic, step != null)
        follow()
        // Each step is one of its own, also when it is like the one before.
        if (step != null && isWanted(LiveInstrument.Haptic) && !isTaken(LiveInstrument.Haptic)) {
            isVibrating = true
            devices?.vibrate(step)
        }
    }

    private fun acts(output: LiveInstrument, now: Boolean) {
        if (!now && output !in acting) return
        acting[output]?.cancel()
        acting[output] = if (now) null else scope.launch {
            delay(lingers.seconds)
            acting.remove(output)
            follow()
        }
    }

    // The person

    /** The switch of an instrument. The system is asked first where it can be; what it refuses stays off. */
    suspend fun setSwitch(on: Boolean, of: LiveInstrument) {
        if (of !in instruments || on && !has(of)) return
        val devices = devices
        if (on && devices != null) {
            val isAllowed = when (devices.permission(of)) {
                LivePermission.Allowed -> true
                LivePermission.NotAsked -> devices.ask(of)
                LivePermission.Refused -> false
            }
            if (!isAllowed) {
                refused = refused + of
                return
            }
        }
        refused = refused - of
        switches = if (on) switches + of else switches - of
        if (of == LiveInstrument.Button && !on) press(false)
        keep()
        follow()
    }

    /**
     * The button's field is held down, or let go. The hub makes a click or a long press of it. Nothing of it goes out while its
     * switch is off.
     */
    fun press(isDown: Boolean) {
        if (isDown == isPressed || isDown && (LiveInstrument.Button !in switches || isAway)) return
        isPressed = isDown
        table.place(LiveInstrument.Button)?.let { node?.feed?.press(isDown, of = it) }
    }

    /**
     * STOP: ends everything that streams, for everybody who watches, puts the lamp out and ends the vibration. The cameras rest at
     * once, and nothing comes back by itself.
     */
    fun stop() {
        live.forEach(::end)
        if (source == LiveSource.Shown) live = emptyList()
        follow()
    }

    private fun end(instrument: LiveInstrument) {
        // A lamp that is dark between two blinks has nothing to be told to rest from.
        if (!instrument.isOutput || isAsked(instrument)) halted.add(instrument)
        acting.remove(instrument)?.cancel()
        table.place(instrument)?.let { node?.stopStream(it) }
    }

    // The app's own use

    /** Whether someone in the app has the cameras: a story is filmed, a code is scanned. */
    val isFilming: Boolean get() = takers.any { LiveInstrument.Back in it.takes }

    /** Someone in the app needs the cameras, or the screen for itself. Returns when they are free. */
    suspend fun take(taker: Taker) {
        hold(taker)
        devices?.settled()
    }

    /** The same, for one that needs only the screen: that is free at once. */
    fun hold(taker: Taker) {
        takers = takers + taker
        follow()
    }

    /** They are done, and their own cameras rest. */
    fun giveBack(taker: Taker) {
        takers = takers - taker
        follow()
    }

    // Front, background, pairing

    /** The app is on screen. What the system took while it was away is asked for anew. */
    fun activate() {
        isAway = false
        systemHasCameras = false
        systemHasMicrophone = false
        devices?.let { devices ->
            // A permission that was withdrawn in the system's settings: the switch is off, and stays off when it is given again.
            val kept = switches.filterTo(LinkedHashSet()) { devices.permission(it) == LivePermission.Allowed }
            if (kept != switches) {
                switches = kept
                keep()
            }
            refused = refused.filterTo(LinkedHashSet()) { devices.permission(it) == LivePermission.Refused }
        }
        follow()
    }

    /** The app left the screen: the cameras rest, whatever the hub still wants. */
    fun rest() {
        press(false)
        isAway = true
        follow()
    }

    /** Whose hub this is now. Another one than the switches were given to begins as at first, and with none everything is off. */
    internal fun belongs(to: Owner?) {
        if (to == owner) return
        owner = to
        // The hub that shows made-up boards owns nothing.
        if (source == LiveSource.Shown || source == LiveSource.Demo) return
        press(false)
        switches = if (to == null) emptySet() else firstOn
        refused = emptySet()
        keep()
        follow()
    }

    // What follows from it

    /** What the devices tell (and a test in their place). */
    internal fun took(event: LiveEvent) {
        when (event) {
            is LiveEvent.CamerasTaken -> systemHasCameras = event.areTaken
            is LiveEvent.MicrophoneTaken -> systemHasMicrophone = event.isTaken
            // For good: a lamp that comes on by itself later, nobody would expect.
            LiveEvent.LampOut -> end(LiveInstrument.Torch)
        }
        follow()
    }

    /** Whether the hub wants it and nothing that the person said is against it. */
    private fun isWanted(instrument: LiveInstrument) =
        instrument in switches && instrument !in halted && !isAway && isAsked(instrument)

    /** Whether the hub wants something of it now. */
    private fun isAsked(instrument: LiveInstrument): Boolean = when (instrument.kind) {
        LiveInstrument.Kind.Camera -> instrument in wishes
        LiveInstrument.Kind.Microphone -> rate > 0
        LiveInstrument.Kind.Sensor -> instrument in senses
        LiveInstrument.Kind.Button, LiveInstrument.Kind.Screen -> false
        LiveInstrument.Kind.Lamp -> brightness > 0
        LiveInstrument.Kind.Vibration -> step != null
    }

    /** Where only one camera runs at a time: the one that has it. */
    private val soleCamera: LiveInstrument?
        get() {
            if (devices?.runsBoth != false) return null
            val wanted = table.cameras.filter(::isWanted)
            return wanted.firstOrNull { it in filmed } ?: wanted.firstOrNull()
        }

    private fun isTaken(instrument: LiveInstrument): Boolean = takers.any { instrument in it.takes } || when (instrument.kind) {
        LiveInstrument.Kind.Microphone -> systemHasMicrophone
        LiveInstrument.Kind.Camera -> soleCamera.let { it != null && it != instrument } || systemHasCameras
        else -> false
    }

    /**
     * While the system has the cameras they are asked for as they were: whoever has them ([LiveDevices.film]) opens them again
     * when they are free, and tells it. Whatever else lets them rest ends the waiting.
     */
    private val waitsForCameras: Boolean
        get() = systemHasCameras && !isAway && takers.isEmpty() && filmed.keys.any { it in switches && it !in halted }

    /** Tells the node, the cameras, the microphone and the sensors what holds now. */
    private fun follow() {
        if (!waitsForCameras) systemHasCameras = false
        instruments.forEachIndexed { place, instrument -> node?.setAccess(access(instrument), of = place) }
        val screen = access(LiveInstrument.Screen)
        if (screen != screenAccess) {
            screenAccess = screen
            onScreen?.invoke(screen)
        }
        if (source == LiveSource.Shown) return Awake.shared.set(Awake.Reason.Live, live.isNotEmpty())

        val running = instruments.filterTo(LinkedHashSet()) { isWanted(it) && !isTaken(it) }
        val streams = instruments.filter {
            // A lamp that blinks, a train of taps: said without a break.
            if (it.isOutput) return@filter it in acting && access(it) == NodeAccess.Open && it !in halted && !isAway
            // The value a sensor gives each second is no stream.
            it in running && senses[it]?.isStreaming ?: true
        }
        live = streams
        Awake.shared.set(Awake.Reason.Live, streams.isNotEmpty())
        asked = running.filterTo(LinkedHashSet()) { it.isQuiet && it !in streams }

        val cameras = wishes.filterKeys { it in running }
        if (!systemHasCameras && cameras != filmed) {
            filmed = cameras
            devices?.film(cameras)
        }
        val sensors = senses.filterKeys { it in running }
        if (sensors != measured) {
            measured = sensors
            devices?.measure(sensors)
        }
        val light = if (LiveInstrument.Torch in running) brightness else 0.0
        if (light != shone) {
            shone = light
            devices?.shine(light)
        }
        // It begins in `wantsVibration`.
        if (isVibrating && LiveInstrument.Haptic !in running) {
            isVibrating = false
            devices?.vibrate(null)
        }
        val sound = if (LiveInstrument.Mic in running) rate else 0
        if (sound != heard) {
            heard = sound
            devices?.hear(sound)
        }
    }

    // Kept between starts

    private fun read(kept: JSONValue) {
        fun names(key: String) = kept[key]?.array.orEmpty().mapNotNull { it.string }.toSet()
        val hub = kept["owner"]?.get("hub")?.string ?: return
        val client = kept["owner"]?.get("client")?.string ?: return
        owner = Owner(hub, client)
        val on = names("instruments")
        // All there were when it was written, on or off: one that came with a later version of the app is as it would be at first.
        val known = names("known")
        switches = instruments.filterTo(LinkedHashSet()) { has(it) && if (it.name in known) it.name in on else it in firstOn }
    }

    private fun keep() {
        val file = file ?: return
        val owner = owner
        attempt {
            if (owner == null) return Files.deleteIfExists(file.toPath()).let {}
            file.absoluteFile.parentFile?.mkdirs()
            val written = file.resolveSibling("${file.name}.new")
            written.writeBytes(
                jsonOf(
                    "owner" to jsonOf("hub" to owner.hub, "client" to owner.client),
                    "instruments" to instruments.filter { it in switches }.map { it.name },
                    "known" to instruments.map { it.name },
                ).data,
            )
            Files.move(written.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }
    }

    internal companion object {
        /** How long the live line goes on naming the lamp or the vibration after it ended, in seconds. */
        const val lingers = 3.0
    }
}
