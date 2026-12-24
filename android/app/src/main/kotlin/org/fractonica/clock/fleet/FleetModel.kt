package org.fractonica.clock.fleet

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.fractonica.clock.journal.JournalModel
import org.fractonica.clock.journal.JournalSource
import org.fractonica.clock.journal.RecordTime
import org.fractonica.clock.model.LaunchArguments
import org.fractonica.clock.model.Screen
import org.fractonica.instruments.DeviceModel
import org.fractonica.instruments.LiveModel
import org.fractonica.kit.Instant
import org.fractonica.link.client.Board
import org.fractonica.link.client.CatalogField
import org.fractonica.link.client.CommandAnswer
import org.fractonica.link.client.FleetLink
import org.fractonica.link.client.Instrument
import org.fractonica.link.client.PropertySetter
import org.fractonica.link.client.SyncEngine
import org.fractonica.link.records.JSONObject
import org.fractonica.link.records.JSONValue
import java.io.File

/** Which boards the app shows (`--boards`). */
enum class FleetSource {
    /** The hub's that the journal is paired with. The app is then a device among them. */
    Live,

    /** Made-up ones, kept in memory. Nothing is sent anywhere. */
    Demo,

    /** None, and the app is no device. */
    Off;

    companion object {
        /**
         * A launch that pins anything shows made-up boards when it opens one of their screens and none otherwise, so a test never sees
         * or drives a real board. Only a journal of its own folder (`--journal-home`) or the live one asked for by name brings the
         * hub's.
         */
        fun of(arguments: LaunchArguments, journal: JournalSource): FleetSource = when {
            arguments.boards == "demo" -> Demo
            arguments.boards == "off" -> Off
            journal is JournalSource.Live -> Live
            arguments.screen?.let { it.tab == Screen.Boards || it == Screen.Device } == true -> Demo
            else -> Off
        }
    }
}

/** A place on a board: a value of an instrument, or a command of it. */
data class ControlKey(val board: String, val instrument: String, val member: String)

/**
 * The boards of the paired hub, and this app as one of them (UNIFY-1 stage 3, docs/design/unify-u1-stage3.md).
 *
 * It stands on the journal's pairing: the hub, the token and the address are the journal's ([JournalModel.engine]), and what the hub
 * lets this app do (its scopes) says whether there are boards to show and whether the app may be a device. Two connections come of it,
 * each on its own terms:
 *
 * - the **device** ([DeviceModel] of `:instruments`, which the small app Fractonica Device stands on as well): the app is there for the
 *   hub while it is on screen, with its battery, and answers "identify";
 * - the **link** ([FleetLink]): the boards' values as they change, open only while a screen of BOARDS is shown.
 *
 * Neither is needed for the journal, and nothing here holds it up. [scope] is the main thread's; everything here is touched on it.
 */
class FleetModel(
    val source: FleetSource, journal: JournalModel, live: LiveModel, now: Instant, page: String? = null, private val scope: CoroutineScope,
) {
    /** The boards as the hub last told them, and how the link stands. */
    var link by mutableStateOf(FleetLink.Status(), referentialEqualityPolicy())
        private set

    /** The app as a device of the hub. */
    val device: DeviceModel

    /** The board and the instrument whose pages are shown. */
    var shownBoard: String? by mutableStateOf(null)
    var shownInstrument: String? by mutableStateOf(null)

    /** What was set and not answered yet: shown hollow. */
    var pending: Map<ControlKey, JSONValue> by mutableStateOf(emptyMap())
        private set

    /** What came of the last command given at each place. */
    var answers: Map<ControlKey, CommandAnswer> by mutableStateOf(emptyMap())
        private set

    /** The commands that wait for their answer. */
    var running: Set<ControlKey> by mutableStateOf(emptySet())
        private set

    /** What the hub lets this app do; `null` until it was asked once. */
    val standing: DeviceModel.Standing? get() = device.standing

    /** Why the hub did not make the app a device, in the hub's words. */
    val nodeProblem: String? get() = device.problem

    /** Whether the hub has the app among its devices now. */
    val isDevice: Boolean get() = device.isDevice

    /** The name the app shows itself with while someone looks for it. */
    val identity: String? get() = device.identity

    private val engine: SyncEngine = journal.engine
    private val fleetLink: FleetLink
    private var isFollowing = false
    private var isFront = false
    private var isOpen = false

    /** Whether a screen of BOARDS is shown: the link is open only then. */
    var isWatched = false
        set(value) {
            if (field == value) return
            field = value
            openOrClose()
        }

    /** [page]: what a made-up hub has for the screen (`--screen-page`). */
    init {
        val folder = if (source == FleetSource.Live) folder(journal) else null
        fleetLink = FleetLink(catalogFile = folder?.resolve("catalog.json")) { engine.api() }
        device = if (folder != null) {
            DeviceModel(FleetNodeProfile.app, folder, journal.vault, live, scope = scope) { engine.api() }
        } else {
            val shown = DeviceModel.Standing(hub = "demo", client = "demo", scopes = wanted, alias = FleetDemo.thisDevice)
            DeviceModel(shownAs = shown.takeIf { source == FleetSource.Demo }, FleetNodeProfile.app, live, page = page, scope = scope)
        }
        if (source == FleetSource.Demo) link = FleetLink.Status(FleetLink.State.Open, FleetDemo.fleet(at = RecordTime.seconds(now)))
        device.onStanding = ::openOrClose
        device.onEnd = ::forget
        journal.onPaired = { device.pairedAnew { pairing(engine.status) } }
    }

    /** Whether BOARDS is among the tabs: a paired hub lets the app see its boards. It stays while that hub is out of reach. */
    val showsTab: Boolean get() = source != FleetSource.Off && standing?.mayBoards == true

    /**
     * Whether the hub is known not to let this app see its boards, or be a device: it was paired before the hub knew either.
     */
    val lacksRights: Boolean get() = standing?.let { !it.mayBoards || !it.mayBeDevice } ?: false

    /** The id the app has among the devices. */
    val deviceID: String get() = if (source == FleetSource.Demo) FleetDemo.thisDeviceID else device.deviceID

    fun board(id: String?): Board? = id?.let { link.fleet.boards[it] }

    /** Whether a command can reach the board now. */
    fun canReach(board: Board): Boolean = link.state == FleetLink.State.Open && board.isHere

    // Front and background

    /** The app came to the front (or never left it). */
    fun activate() {
        // Nobody is told of a made-up device, but it has its screen.
        if (source != FleetSource.Live) return device.activate()
        if (isFront) return
        isFront = true
        if (!isFollowing) {
            isFollowing = true
            scope.launch {
                engine.load()
                engine.statusUpdates().collect { device.took(pairing(it)) }
            }
            scope.launch { fleetLink.updates().collect(::took) }
        }
        device.activate()
        openOrClose()
    }

    /** The app left the screen: the boards are not listened to, and the hub is told that the device sleeps. */
    fun rest() {
        if (source != FleetSource.Live) return device.rest()
        if (!isFront) return
        isFront = false
        openOrClose()
        device.rest()
    }

    /**
     * The hub's scopes are asked again, and with them everything else: after the person pressed `Sync now`, or changed something on the
     * hub.
     */
    fun askAgain() = device.askAgain()

    // The pairing

    /** The boards' link changed, or something on a board did. */
    private fun took(status: FleetLink.Status) {
        val wasRefused = link.state == FleetLink.State.Refused
        link = status
        // The hub took back what it allowed: ask what is left.
        if (status.state == FleetLink.State.Refused && !wasRefused) askAgain()
    }

    /** What was between the app and its hub is over: its boards are forgotten. */
    private fun forget() {
        shownBoard = null
        shownInstrument = null
        isOpen = false
        scope.launch { fleetLink.forgetFleet() }
    }

    /** Opens the link while boards are shown and may be seen, and closes it otherwise. */
    private fun openOrClose() {
        if (source != FleetSource.Live) return
        val opens = isWatched && isFront && showsTab
        if (opens == isOpen) return
        isOpen = opens
        scope.launch { if (opens) fleetLink.start() else fleetLink.stop() }
    }

    // Commands

    /**
     * Sets a value of an instrument with the command that sets it. It is shown as asked for, hollow, until the board says what it is.
     */
    suspend fun set(property: CatalogField, to: JSONValue, with: PropertySetter, of: Instrument, on: Board) {
        val key = ControlKey(on.id, of.name, property.name)
        if (key in pending) return
        val arguments = with.arguments(to, values = on.values[of.name] ?: JSONObject())
        if (arguments == null) {
            answers += key to CommandAnswer(ok = false, status = "not_ready", message = "The board has not said its other values yet")
            return
        }
        pending += key to to
        answers -= key
        try {
            val answer = send(with.command, arguments, of, on)
            if (!answer.ok) {
                answers += key to answer
            } else {
                // The board tells its new value beside the answer, a moment before it or after.
                var looks = 0
                while (looks++ < 20 && board(on.id)?.values?.get(of.name)?.get(property.name) != to) delay(50)
            }
        } finally {
            pending -= key
        }
    }

    /** Gives an instrument a command. */
    suspend fun run(command: String, arguments: JSONObject = JSONObject(), of: Instrument, on: Board) {
        val key = ControlKey(on.id, of.name, command)
        if (key in running) return
        running += key
        answers -= key
        try {
            answers += key to send(command, arguments, of, on)
        } finally {
            running -= key
        }
    }

    /** Asks the board itself to show which one it is. */
    suspend fun identify(board: Board) = run("identify", of = itself, on = board)

    fun answer(board: Board, instrument: Instrument, member: String): CommandAnswer? = answers[ControlKey(board.id, instrument.name, member)]

    /** Forgets what was answered: another page is opened. */
    fun forgetAnswers() {
        answers = emptyMap()
    }

    private suspend fun send(command: String, arguments: JSONObject, to: Instrument, on: Board): CommandAnswer {
        if (source != FleetSource.Demo) return fleetLink.send(command, to = to.name, of = on.id, arguments = arguments)
        val told = FleetDemo.answer(command, arguments, of = to, on = on, fleet = link.fleet)
        link = link.copy(fleet = told.fleet)
        return told.answer
    }

    companion object {
        /** Where a live fleet keeps what it knows between runs. */
        fun folder(of: JournalModel): File? = of.home?.resolve("fleet")

        /** The board as an instrument of itself (`fr.node`). */
        val itself = Instrument(name = "node", capability = "fr.node", port = 0)

        /** What this app wants to be allowed (what a new pairing gives). */
        val wanted = listOf("read", "write", "search", "devices", "node")

        /**
         * The journal's link to the hub. A hub that revoked the app has ended what was between them, as if it had been unpaired here.
         */
        internal fun pairing(status: SyncEngine.Status): DeviceModel.Pairing? {
            if (status.state == SyncEngine.State.Unpaired || status.state == SyncEngine.State.Revoked) return null
            val link = status.link ?: return null
            return DeviceModel.Pairing(hub = link.hub, client = link.client, isReached = status.state == SyncEngine.State.Idle)
        }
    }
}
