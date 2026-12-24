package org.fractonica.node

import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.fractonica.link.client.NodeEnrolment

/**
 * The app as a device of a hub's fleet: it stands beside the boards with a name and an address, says whether it is there and
 * how full its battery is, and can be asked to show itself ("identify").
 *
 *     val node = FleetNode(folder, board = "android-phone", profile = "my-app", version = "1.0")
 *     node.onIdentify = { /* buzz, show a mark */ }
 *     node.start(with = api.enrol(block), battery = SystemBattery.now)
 *     …
 *     node.stop(FleetNode.Goodbye.Sleep)          // the app leaves the screen
 *
 * Ask the hub anew (`HubAPI.enrol`) before every start: the name and the boot counter's floor may have changed. The node
 * connects by itself and keeps trying; it needs no socket of `FleetLink`, which is how an app sees *other* devices.
 *
 * It can lend the fleet its cameras, its microphone, its sensors, a button, a lamp, its vibration and its screen too
 * ([NodeInstrument]): the hub shows them live and starts and stops them, within what [setAccess] says.
 *
 *     val node = FleetNode(folder, …, instruments = listOf(NodeInstrument("back", NodeInstrument.Kind.Camera())))
 *     node.onCamera = { number, wish -> /* run the camera so, or (null) let it rest */ }
 *     node.setAccess(NodeAccess.Open, of = 0)     // the person's switch; off until then
 *     node.feed.give(picture = jpeg, of = 0)      // each picture as it comes, from any thread
 *
 * It is used on the main thread, and what it tells comes there: on the dispatcher of [scope], also when the scope itself has
 * ended. One node a process: that is a limit of the firmware's code. Starting and stopping happen one after the other, off the
 * main thread. One that runs is not collected: stop it.
 *
 * @param folder the node's own: its boot counter lives there. It is made if it is missing. Put it where backups do not reach
 *   (`noBackupFilesDir`), so that a phone set up from another's backup is not taken for it.
 * @param board with [profile], as it was enrolled (`NodeBlock`).
 * @property instruments what it lends the fleet, in the order that is their number; switched off until [setAccess] says otherwise.
 *   Fourteen at the most.
 */
class FleetNode(
    private val folder: File,
    private val board: String,
    private val profile: String,
    private val version: String,
    val instruments: List<NodeInstrument> = emptyList(),
    scope: CoroutineScope = MainScope(),
) {
    /** Why the node goes; the hub shows it. */
    enum class Goodbye(internal val raw: Int) {
        /** It will be back: an app that leaves the screen. */
        Sleep(3),

        /** The app ends, or is a device no more. */
        Shutdown(0),
    }

    /** Where the app hands over what they see and hear. */
    val feed = NodeFeed()

    /** Someone asked which one this is. Show or buzz something for a while. */
    var onIdentify: (() -> Unit)? = null

    /** The hub took the node in, or the session is over. */
    var onLink: ((isUp: Boolean) -> Unit)? = null

    /**
     * Run this camera so from now on, or (`null`) let it rest. It comes when a stream begins, when it ends, and in between when
     * the stream asks for less or more. Each one that runs is told to rest when the node ends, whatever ended it.
     *
     * The first picture is the one a photograph takes: let the exposure settle first. No picture for five seconds ends the
     * stream.
     */
    var onCamera: ((instrument: Int, CameraWish?) -> Unit)? = null

    /** Run this microphone at this rate and hand over its sound, or (0) let it rest. */
    var onMicrophone: ((instrument: Int, rate: Int) -> Unit)? = null

    /** Measure so often from now on ([NodeFeed.give]), or (`null`) let the sensor rest. */
    var onSensor: ((instrument: Int, SensorWish?) -> Unit)? = null

    /**
     * Let this lamp shine so brightly from now on, up to 1, or (0) put it out. A blink is a call each time, as little as 10 ms
     * apart: a lamp slower than that takes the newest.
     */
    var onLamp: ((instrument: Int, brightness: Double) -> Unit)? = null

    /** Shake so from now on, in the place of the step before, or (`null`) be still. */
    var onVibration: ((instrument: Int, VibrationStep?) -> Unit)? = null

    /**
     * Put this on the screen, and answer with [showed] within ten seconds. It comes only while the screen's access is
     * [NodeAccess.Open].
     */
    var onShow: ((instrument: Int, NodeShow) -> Unit)? = null

    /** The screen's brightness from now on, above 0 and up to 1. Only what lies on the screen for the hub is to follow it. */
    var onBrightness: ((instrument: Int, brightness: Double) -> Unit)? = null

    /** Whether the node was started and not stopped. */
    var isRunning = false
        private set

    /** Whether the hub has it now. */
    var isLinked = false
        private set

    /** The last word, that a camera may rest, has to come when the scope's own work was ended, too. */
    private val main = CoroutineScope(scope.coroutineContext.minusKey(Job) + SupervisorJob())
    private var engine: Engine? = null
    private var battery: NodeBattery? = null
    private val access = Array(instruments.size) { NodeAccess.Off }
    private var isHot = false

    /** What a screen shows, for every start from now on: the node begins with the clock. */
    private val showing = HashMap<Int, Pair<NodeShow.What, String>>()
    private var run = 0

    /**
     * Starts the node, or does nothing when it runs. Answers whether it runs. [battery] is what it says first; without one the hub
     * shows no battery. [streamPort] is where the hub takes what cameras and microphones send (`HubInfo.streamPort`); without it
     * they work only with a hub on the usual ports. Once asked for it is carried out, also when the caller is cancelled meanwhile.
     */
    suspend fun start(with: NodeEnrolment, streamPort: Int? = null, battery: NodeBattery? = null): Boolean = withContext(NonCancellable) {
        if (isRunning) return@withContext true
        isRunning = true
        this@FleetNode.battery = battery
        run += 1
        val run = run
        val given = access.copyOf()
        // In the order they were said, as each was handed to the one queue of the main thread.
        val engine = Engine(feed, Relay(this@FleetNode, run) { main.launch { it() } })
        this@FleetNode.engine = engine
        val runs = engine.start {
            val numbers = intArrayOf(
                with.address, with.network, with.aliasRevision, with.epochFloor, streamPort ?: 0,
                battery?.percent ?: -1, battery?.charger?.ordinal ?: 0,
            )
            val channels = instruments.flatMap { (it.kind as? NodeInstrument.Kind.Sensor)?.channels.orEmpty() }
            Native.start(
                engine.relay, Native.c(folder.path), Native.c(with.deviceID), Native.c(board), Native.c(profile), Native.c(version),
                Native.c(with.alias), Native.c("${with.host}:${with.port}"), with.ip.takeIf { it.isNotEmpty() }?.let(Native::c), numbers,
                Array(instruments.size) { Native.c(instruments[it].name) },
                instruments.flatMapIndexed { number, it -> Native.instrumentFields(it, given[number]).asList() }.toIntArray(),
                Array(channels.size) { Native.c(channels[it].name) }, IntArray(channels.size) { channels[it].quantity.ordinal },
            )
        }
        // Stopped while it was starting: the stop waits its turn behind the start.
        if (this@FleetNode.engine !== engine) return@withContext false
        if (!runs) {
            this@FleetNode.engine = null
            isRunning = false
            return@withContext false
        }
        // What changed while it was starting.
        this@FleetNode.battery?.let { if (it != battery) tell(it) }
        access.forEachIndexed { number, now -> if (now != given[number]) tell(now, number) }
        if (isHot) feed.with { Native.setHot(it, true) }
        showing.keys.forEach(::tellShowing)
        true
    }

    /** The battery now. Only a change is sent. */
    fun set(battery: NodeBattery) {
        if (!isRunning || this.battery == null || battery == this.battery) return
        this.battery = battery
        tell(battery)
    }

    private fun tell(battery: NodeBattery) = feed.with { Native.setBattery(it, battery.percent, battery.charger.ordinal) }

    // What it lends

    /**
     * The person's switch of an instrument, or the app taking it for itself and giving it back. It holds for every start from now
     * on. A stream that may not go on is ended. A button has none: do not press it.
     */
    fun setAccess(access: NodeAccess, of: Int) {
        if (of !in this.access.indices || this.access[of] == access) return
        this.access[of] = access
        tell(access, of)
    }

    private fun tell(access: NodeAccess, of: Int) {
        if (instruments[of].kind == NodeInstrument.Kind.Button) return
        feed.with { Native.setAccess(it, of, access.ordinal) }
    }

    /**
     * STOP, pressed by the person: ends what streams from it, for everybody who watches; puts a lamp out, ends a vibration. The hub
     * does not start it again by itself.
     */
    fun stopStream(of: Int) = feed.with { Native.stopStream(it, of) }

    /** The device is too warm for what it does, or no longer: cameras are asked for less, and the hub says why. */
    fun set(hot: Boolean) {
        if (hot == isHot) return
        isHot = hot
        feed.with { Native.setHot(it, hot) }
    }

    /** How a thing to show went. Once for each; one of an earlier run is let go. */
    fun showed(show: NodeShow, how: NodeShowed, of: Int) {
        if (show.ref == 0 || show.run != run) return
        feed.with { Native.showed(it, of, show.ref, how.ordinal) }
    }

    /** What is on the screen now, by a show or by itself, and the words for it. It holds for every start from now on. */
    fun set(showing: NodeShow.What, words: String, of: Int) {
        val now = showing to words
        if (this.showing.put(of, now) != now) tellShowing(of)
    }

    private fun tellShowing(of: Int) {
        val (what, words) = showing[of] ?: return
        feed.with { Native.setShowing(it, of, what.rawValue, words.takeIf { it.isNotEmpty() }?.let(Native::c)) }
    }

    // Its end

    /**
     * Tells the hub why and ends the node. It takes about a quarter of a second, three when the network hangs in the middle of a
     * stream, off the main thread. It is carried out when the caller is cancelled meanwhile, too.
     */
    suspend fun stop(why: Goodbye) {
        val engine = leave() ?: return
        withContext(NonCancellable) { engine.stop(why) }
    }

    /** The same, and does not return before it is done: for a program that is about to end, where nothing would wait for [stop]. */
    fun stopAndWait(why: Goodbye) {
        val engine = leave(tells = false)
        // One that is being stopped already is waited for as well.
        runBlocking { if (engine != null) engine.stop(why) else Engine.wait() }
    }

    private fun leave(tells: Boolean = true): Engine? {
        val engine = engine ?: return null
        this.engine = null
        isRunning = false
        if (tells) linked(false) else isLinked = false
        return engine
    }

    // What the relay brings to the main thread

    internal fun identified(by: Relay) {
        if (engine?.relay === by) onIdentify?.invoke()
    }

    internal fun linked(isUp: Boolean, by: Relay) {
        if (engine?.relay === by) linked(isUp)
    }

    private fun linked(isUp: Boolean) {
        if (isLinked == isUp) return
        isLinked = isUp
        onLink?.invoke(isUp)
    }
}

/** One run of the C node. Everything is done on one queue, because a process holds one node and ending it blocks for a moment. */
private class Engine(private val feed: NodeFeed, val relay: Relay) {
    /** Touched on the queue only. */
    private var node = 0L

    suspend fun start(begin: () -> Long): Boolean = withContext(queue) {
        node = begin()
        feed.turn(to = node)
        node != 0L
    }

    /** Ends it in its turn. No callback runs after it, so the relay may go. */
    suspend fun stop(why: FleetNode.Goodbye) = withContext(queue) {
        if (node == 0L) return@withContext
        // Nothing is handed over any more, and what ran may rest: before the node is freed.
        feed.turn(to = 0L)
        relay.restAll()
        Native.stop(node, why.raw)
        node = 0L
    }

    companion object {
        private val queue = Dispatchers.IO.limitedParallelism(1)

        /** Until everything asked for so far is done. */
        suspend fun wait() = withContext(queue) {}
    }
}
