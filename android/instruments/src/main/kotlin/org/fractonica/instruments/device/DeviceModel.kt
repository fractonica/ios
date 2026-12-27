package org.fractonica.instruments

import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import kotlin.math.min
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import org.fractonica.link.attempt
import org.fractonica.link.client.HubAPI
import org.fractonica.link.client.HubError
import org.fractonica.link.client.MemoryVault
import org.fractonica.link.client.NodeBlock
import org.fractonica.link.client.TokenVault
import org.fractonica.link.records.JSONObject
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.get
import org.fractonica.link.records.jsonObjectOf
import org.fractonica.node.FleetNode

/**
 * The app as a device of the hub it is paired with (UNIFY-1 stage 3, docs/design/unify-u1-stage3.md): it is there for the hub
 * while it is on screen, with its battery and with what it lends ([LiveModel]), and answers "identify".
 *
 * The pairing itself is the app's: it says when there is one ([took], [pairedAnew]) and gives the hub's API with its token.
 * What is kept here is what the hub allowed, so that it is known at once and with the hub away.
 */
class DeviceModel private constructor(
    /** Which app it is among the devices. */
    private val profile: String,
    private val live: LiveModel,
    private val folder: File?,
    private val vault: TokenVault,
    private val scope: CoroutineScope,
    /** What the hub puts on the glass; `null` where no screen is lent. */
    val screen: ScreenModel?,
    private val node: FleetNode?,
    standing: Standing?,
    private val api: suspend () -> HubAPI?,
) {
    /** What the hub lets this app do; `null` until it was asked once. */
    var standing by mutableStateOf(standing)
        private set

    /** Why the hub did not make the app a device, in the hub's words. */
    var problem by mutableStateOf<String?>(null)
        private set

    /** Whether the hub has the app among its devices now. */
    var isDevice by mutableStateOf(false)
        private set

    /** The name the app shows itself with while someone looks for it. */
    var identity by mutableStateOf<String?>(null)
        private set

    /** What is kept between runs. */
    data class Standing(
        val hub: String,
        val client: String,
        val scopes: List<String>,
        /** The app's own name among the devices. */
        val alias: String? = null,
        /** Whether the hub has a page for the app's screen; `null` until it was asked. */
        val screens: Boolean? = null,
    ) {
        val mayBoards: Boolean get() = "devices" in scopes
        val mayBeDevice: Boolean get() = "node" in scopes

        internal val json: JSONObject
            get() = jsonObjectOf("hub" to hub, "client" to client, "scopes" to scopes)
                .with("alias", alias?.let(JSONValue::String)).with("screens", screens?.let(JSONValue::Bool))

        internal companion object {
            fun of(json: JSONValue): Standing? = Standing(
                hub = json["hub"]?.string ?: return null, client = json["client"]?.string ?: return null,
                scopes = (json["scopes"]?.array ?: return null).mapNotNull { it.string },
                alias = json["alias"]?.string, screens = json["screens"]?.bool,
            )
        }
    }

    /** The pairing the app has. */
    data class Pairing(
        val hub: String,
        val client: String,
        /** Whether the hub is known to answer now: it is worth asking. */
        val isReached: Boolean = true,
    )

    /** What the hub allows is known, or changed, or is not known any more. */
    var onStanding: (() -> Unit)? = null

    /** What was between the app and its hub is over. */
    var onEnd: (() -> Unit)? = null

    /** The hub does not know the app's token: it was revoked there. */
    var onRefused: (() -> Unit)? = null

    private var battery: Job? = null
    private var settling: Job? = null

    /** Whether the asking only waits for its next try. */
    private var isWaiting = false
    private var showing: Job? = null
    private var isFront = false
    private var isSettled = false
    private var isPaired = standing != null

    /**
     * [folder] is where the device keeps what it knows between runs (under `noBackupFilesDir`), and [vault] holds the id it has
     * among the devices. [api] is the hub's, with the app's token; `null` when there is no hub. [screen]: what a screen is to the
     * app. [scope] has to live as long as the process: the last word to the hub is said on it.
     */
    constructor(
        profile: String, folder: File, vault: TokenVault, live: LiveModel, screen: ScreenModel.Place = ScreenModel.Place.ComesOver,
        scope: CoroutineScope = MainScope(), api: suspend () -> HubAPI?,
    ) : this(
        profile, live, folder, vault, scope,
        screen = ScreenModel.lent(by = live, place = screen, scope = scope) { api()?.screen()?.toString() },
        node = FleetNode(
            folder = folder.resolve("node"), board = ThisDevice.board, profile = profile, version = ThisDevice.version,
            instruments = live.instruments.map { it.entry }, scope = scope),
        standing = folder.resolve(STANDING).kept()?.let(Standing::of), api = api,
    )

    /**
     * One that only looks like a device ([shownAs]), or like none: it talks to nobody. [page]: what its screen shows, in the place
     * of a hub's.
     */
    constructor(
        shownAs: Standing?, profile: String, live: LiveModel, screen: ScreenModel.Place = ScreenModel.Place.ComesOver, page: String? = null,
        scope: CoroutineScope = MainScope(),
    ) : this(
        profile, live, folder = null, MemoryVault(), scope, screen = ScreenModel.lent(by = live, place = screen, scope = scope) { page },
        node = null, standing = shownAs, api = { null },
    ) {
        isDevice = shownAs != null
        if (shownAs != null && page != null) this.screen?.found(hub = true)
    }

    init {
        if (node != null) {
            node.onLink = ::linked
            node.onIdentify = ::showIdentity
            screen?.lend(through = node)
            live.lend(through = node)
            // Its page may be there before the hub was asked anything else.
            if (standing?.mayBeDevice == true && standing.screens == true) screen?.found(hub = true)
        }
    }

    /** The id the app has among the devices. */
    val deviceID: String get() = vault.nodeID()

    // Front and background

    /** The app came to the front (or never left it). */
    fun activate() {
        screen?.activate()
        if (node == null || isFront) return
        isFront = true
        isSettled = false
        if (battery == null) {
            battery = scope.launch { SystemBattery.changes().collect { node.set(battery = it) } }
            // Another network, or one again: whatever waits for its next try has it now.
            scope.launch { Networks.arrivals().collect { hurry() } }
        } else if (isPaired) {
            settle()
        }
    }

    /** The app left the screen. The node says that it sleeps, in the moment the system leaves for that. */
    fun rest() {
        screen?.rest()
        if (node == null || !isFront) return
        isFront = false
        settling?.cancel()
        if (node.isRunning) BackgroundTime.use(scope) { node.stop(FleetNode.Goodbye.Sleep) }
    }

    /** The program ends: the hub is told, and nothing of the node runs when this returns. */
    internal fun quit() {
        node?.stopAndWait(FleetNode.Goodbye.Shutdown)
    }

    /**
     * The hub's scopes are asked again, and with them everything else: after the person asked for it, or changed something on the
     * hub.
     */
    fun askAgain() {
        if (node == null || !isPaired) return
        isSettled = false
        settle()
    }

    // The pairing

    /** How the app's pairing stands. `null`: there is none, or the hub revoked it, which ends what was between them just the same. */
    fun took(paired: Pairing?) {
        if (node == null) return
        if (paired == null) return unpaired()
        isPaired = true
        val standing = standing
        if (standing != null && (standing.hub != paired.hub || standing.client != paired.client)) {
            // Another hub, or this one paired anew: what was allowed before says nothing now.
            this.standing = null
            screen?.forget()
            isSettled = false
            onStanding?.invoke()
            // The node still speaks to the hub it was started for.
            scope.launch { node.stop(FleetNode.Goodbye.Shutdown) }
        }
        // The switches were given to one hub. One that takes the app for no device gets none, until it says otherwise
        // (`settleOnce`).
        if (this.standing?.mayBeDevice != false) live.belongs(to = LiveModel.Owner(paired.hub, paired.client))
        if (paired.isReached && !isSettled && (settling == null || isWaiting)) settle()
    }

    /**
     * A new code brings its own rights, also at the hub that had the app before. What is being asked now is asked with the old
     * token: a hub that allows less ends the node while the pairing is still on its way here. [pairing] says how it stands now.
     */
    fun pairedAnew(pairing: suspend () -> Pairing?) {
        if (node == null) return
        settling?.cancel()
        settling = null
        isWaiting = false
        isSettled = false
        scope.launch { took(pairing()) }
    }

    /**
     * The hub has the app among its devices, or no longer. Lost while the node runs, it may be the network, or the hub took the
     * right away: then it answers the node no more, and only says so when it is asked.
     */
    private fun linked(up: Boolean) {
        isDevice = up
        if (up) screen?.hurry() else if (node?.isRunning == true && isFront) askAgain()
    }

    private fun unpaired() {
        isPaired = false
        isSettled = false
        settling?.cancel()
        settling = null
        problem = null
        screen?.forget()
        live.belongs(to = null)
        if (standing == null && node?.isRunning != true) return
        standing = null
        keepStanding()
        scope.launch { node?.stop(FleetNode.Goodbye.Shutdown) }
        onEnd?.invoke()
    }

    /**
     * Asks the hub what this app may do and makes it a device. A hub that does not answer is asked again, until the app leaves the
     * front: soon at first, because a window on the hub may be waiting for this app's camera, and at once when the network changes
     * or the app reached the hub ([hurry]).
     */
    private fun settle() {
        settling?.cancel()
        isWaiting = false
        settling = scope.launch {
            var wait = 0.3
            var patience = FIRST_PATIENCE
            while (!settleOnce(patience)) {
                isWaiting = true
                delay(wait.seconds)
                isWaiting = false
                wait = min(10.0, wait * 2)
                // A slow way to the hub is given more time, once it showed itself to be one.
                patience = min(HubAPI.timeout, patience + 1)
            }
            settling = null
        }
    }

    /** The next try, now, if the asking only waits for it. */
    private fun hurry() {
        screen?.hurry()
        if (isWaiting && isPaired && isFront) settle()
    }

    /** Answers whether the hub was heard, whatever it said. */
    private suspend fun settleOnce(patience: Double): Boolean {
        val api = api() ?: return false
        val node = node ?: return false
        val block = NodeBlock(deviceID = vault.nodeID(), board = ThisDevice.board, profile = profile)
        return supervisorScope {
            // A hub that let the app be a device before is asked everything at once: three answers in the time of one.
            val early = if (standing?.mayBeDevice == true) async { api.enrol(block, timeout = patience) } else null
            val asked = async { api.info(timeout = patience) }
            val named = async { api.me(timeout = patience) }
            try {
                val hub = attempt { asked.await() } ?: return@supervisorScope false
                val me = named.await()
                if (!isPaired) return@supervisorScope true
                standing = Standing(hub = hub.id, client = me.id, scopes = me.scopes, alias = me.node?.alias, screens = hub.screens)
                keepStanding()
                onStanding?.invoke()
                if ("node" !in me.scopes) {
                    problem = null
                    isSettled = true
                    screen?.found(hub = false)
                    // Nobody to lend to: given the right again, the app asks the person again.
                    live.belongs(to = null)
                    node.stop(FleetNode.Goodbye.Shutdown)
                    return@supervisorScope true
                }
                live.belongs(to = LiveModel.Owner(hub.id, me.id))
                val enrolment = early?.await() ?: api.enrol(block, timeout = patience)
                if (!isPaired || !isFront) return@supervisorScope true
                standing = standing?.copy(alias = enrolment.alias)
                keepStanding()
                screen?.found(hub = hub.screens, at = api.address.url.toString())
                problem = null
                val runs = node.start(with = enrolment, streamPort = hub.streamPort, battery = SystemBattery.now)
                if (!runs) problem = "The node could not be started"
                // Left the screen while it was starting.
                if (!isFront) node.stop(FleetNode.Goodbye.Sleep)
                isSettled = true
                true
            } catch (error: HubError) {
                if (error.isUnreachable) return@supervisorScope false
                isSettled = true
                if (error.isUnauthorized) {
                    // What becomes of the pairing is the app's to say.
                    onRefused?.invoke()
                } else if (error.status != 404) {
                    // 404: a hub from before apps could be devices.
                    problem = error.message
                }
                true
            } finally {
                coroutineContext.cancelChildren()
            }
        }
    }

    private fun keepStanding() {
        folder?.resolve(STANDING)?.keep(standing?.json)
    }

    // Identify

    /**
     * Someone asks which one this is: the phone taps, and its name stands over whatever is shown for a while. Nothing flashes.
     */
    fun showIdentity() {
        identity = standing?.alias ?: profile
        showing?.cancel()
        showing = scope.launch {
            // It may have been renamed on the hub since: the name that is looked for is that one.
            scope.launch {
                val alias = attempt { api()?.me()?.node?.alias } ?: return@launch
                if (alias == standing?.alias) return@launch
                standing = standing?.copy(alias = alias)
                keepStanding()
                if (identity != null) identity = alias
            }
            repeat(6) {
                tap()
                delay(0.3.seconds)
            }
            delay(identityStays.seconds)
            identity = null
        }
    }

    private fun tap() {
        val vibrator = ThisDevice.context?.getSystemService(Vibrator::class.java) ?: return
        if (Build.VERSION.SDK_INT < 26) {
            @Suppress("DEPRECATION")
            vibrator.vibrate(40)
            return
        }
        vibrator.vibrate(
            if (Build.VERSION.SDK_INT >= 29) VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
            else VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    companion object {
        /** How long the name stands after the taps, in seconds. */
        const val identityStays = 5.0

        /** How long the first questions may take, in seconds. */
        private const val FIRST_PATIENCE = 3.0
        private const val STANDING = "standing.json"
    }
}
