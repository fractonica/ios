package org.fractonica.link.client

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.fractonica.link.Tick
import org.fractonica.link.attempt
import org.fractonica.link.records.JSONObject
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.get
import org.fractonica.link.records.jsonOf
import org.fractonica.link.records.writeAtomically
import java.io.File
import kotlin.math.min
import kotlin.math.round

/**
 * The live link to a hub's boards: `GET /v1/app`, a WebSocket that speaks `fr-app/1` (spec 13 §13.9, 07 §7.9).
 *
 * [start] opens it and keeps it open; while it is, [updates] hands out a [Status] with the [Fleet] whenever something changes, and
 * [send] commands a board. A link that breaks is opened again, at longer and longer intervals up to 5 seconds; meanwhile the last
 * picture stays, and a command fails at once: it is never kept to be sent later, when nobody expects a light to go on. A hub that
 * says no (`4401`) is not asked again until [start] is called anew.
 *
 * [catalogFile] is where the hub's catalog is kept between runs, so that it is sent once and not each time. [api] makes the hub's
 * API with the token, each time the link is opened ([SyncEngine.api]).
 */
class FleetLink(
    private val catalogFile: File? = null,
    private val now: () -> Double = { System.currentTimeMillis() / 1000.0 },
    private val api: suspend () -> HubAPI?,
) {
    enum class State {
        /** Not started, or stopped. */
        Closed,

        /** Being opened for the first time since [start]. */
        Connecting,

        /** The picture is live. */
        Open,

        /** The hub cannot be reached, or ended the link. It is tried again. */
        Away,

        /** The hub does not let this client see its boards: the scope `devices` is missing, or the client was revoked. */
        Refused,

        /** No hub is paired. */
        Unpaired,
    }

    data class Status(
        val state: State = State.Closed,
        val fleet: Fleet = Fleet(),
        /** Why the link is not open, in the hub's or the system's words. */
        val problem: String? = null,
    )

    /** Everything below is touched on this dispatcher alone. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val one = Dispatchers.Default.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + one)

    private val told = MutableStateFlow(Status())
    private var runner: Job? = null
    private var socket: HubSocket? = null
    private var lastHeard = Tick.now
    private var nextRequest = 1L
    private val waiting = HashMap<Long, CompletableDeferred<CommandAnswer>>()

    // MARK: Status

    val status: Status get() = told.value

    /** The status now, and every status after it. A reader that is slow gets the newest. */
    fun updates(): StateFlow<Status> = told.asStateFlow()

    private fun set(state: State, problem: String? = null) {
        told.value = status.copy(state = state, problem = problem)
    }

    private fun set(fleet: Fleet) {
        told.value = status.copy(fleet = fleet)
    }

    // MARK: Open and closed

    /** Opens the link and keeps it open until [stop]. */
    suspend fun start() = withContext(NonCancellable + one) {
        if (runner?.isActive != true) runner = scope.launch { run() }
    }

    /** Closes the link. The last picture stays in [status]. */
    suspend fun stop() = withContext(NonCancellable + one) { ending() }

    private fun ending() {
        runner?.cancel()
        runner = null
        socket?.close()
        socket = null
        failWaiting()
        set(State.Closed)
    }

    /** Forgets the boards too: the hub was unpaired. */
    suspend fun forgetFleet() = withContext(NonCancellable + one) {
        ending()
        catalogFile?.delete()
        told.value = Status()
    }

    /** Why one opening of the link came to its end. */
    private sealed interface End {
        class Broken(val why: String?) : End

        class Refused(val why: String) : End

        data object Unpaired : End
    }

    private suspend fun run() {
        if (status.fleet.catalog == null) set(status.fleet.knowing(keptCatalog()))
        set(State.Connecting)
        var pause = 0.25
        while (true) {
            val opened = Tick.now
            when (val end = once()) {
                End.Unpaired -> return set(State.Unpaired)
                is End.Refused -> return set(State.Refused, end.why)
                is End.Broken -> set(State.Away, end.why)
            }
            // A link that held for a while ends the wait it had grown to.
            if (opened.age > 10) pause = 0.25
            delay((pause * 1000).toLong())
            pause = min(5.0, pause * 2)
        }
    }

    /** Opens the link once and follows it to its end. */
    private suspend fun once(): End {
        val api = api()
        currentCoroutineContext().ensureActive()
        val token = api?.token ?: return End.Unpaired
        val socket = HubSocket.open(api, "v1/app", LARGEST)
        this.socket = socket
        lastHeard = Tick.now
        return coroutineScope {
            val watch = launch { watch(socket) }
            try {
                // The token goes in the first frame, never into the address.
                socket.send(
                    jsonOf("t" to "hello", "v" to 1, "token" to token, "catalog_hash" to (status.fleet.catalog?.hash ?: 0), "registry_rev" to JSONValue.Null),
                )
                follow(socket, api)
            } catch (ended: HubSocket.Ended) {
                when {
                    ended.code == 4401 || ended.code == 4409 -> End.Refused(ended.why)
                    // An upgrade that was answered with a status instead of a socket.
                    ended.status == 404 -> End.Refused("this hub does not show its boards to apps yet")
                    else -> End.Broken(ended.why)
                }
            } finally {
                watch.cancel()
                socket.close()
                if (this@FleetLink.socket === socket) {
                    this@FleetLink.socket = null
                    failWaiting()
                }
            }
        }
    }

    private suspend fun follow(socket: HubSocket, api: HubAPI): Nothing {
        while (true) {
            val message = socket.receive()
            lastHeard = Tick.now
            val text = (message as? HubSocket.Message.Text)?.text ?: continue
            take(attempt { JSONValue.parse(text) } ?: continue, socket, api)
        }
    }

    /** Asks every 2 s whether the hub is there, and ends a link that has been silent for 6. */
    private suspend fun watch(socket: HubSocket) {
        var id = 0
        while (true) {
            delay(2000)
            if (lastHeard.age > 6) return socket.giveUp()
            id += 1
            socket.send(jsonOf("t" to "ping", "id" to id))
        }
    }

    private fun failWaiting() {
        waiting.values.forEach { it.complete(lost) }
        waiting.clear()
    }

    // MARK: Frames

    private fun take(frame: JSONValue, socket: HubSocket, api: HubAPI) {
        when (frame["t"]?.string) {
            "ping" -> socket.send(jsonOf("t" to "pong", "id" to (frame["id"] ?: 0)))
            "catalog" -> catalog(frame)?.let {
                set(status.fleet.knowing(it))
                if (catalogFile != null) attempt { catalogFile.writeAtomically(frame.data) }
            }
            "result" -> answer(
                frame["req"]?.integer,
                CommandAnswer(
                    ok = frame["ok"]?.bool ?: false, status = frame["status"]?.string ?: "failed", message = frame["error"]?.string,
                    fields = frame["fields"]?.`object` ?: JSONObject(),
                ),
            )
            "error" -> answer(
                frame["req"]?.integer, CommandAnswer(ok = false, status = frame["code"]?.string ?: "error", message = frame["message"]?.string),
            )
            "welcome" -> {
                told.value = Status(State.Open, status.fleet.take(frame, now()) ?: status.fleet)
                // When each board that is away was last there: only the list says. It is asked beside the link, which goes on.
                scope.launch { ask(api) }
            }
            else -> status.fleet.take(frame, now())?.let(::set)
        }
    }

    private suspend fun ask(api: HubAPI) {
        val answer = attempt { api.op("device_list") } ?: return
        if (answer.ok) set(status.fleet.take(list = answer.data))
    }

    // MARK: Commands

    /**
     * Gives a board's instrument a command and waits for what comes of it, [wait] seconds at most (30 is the hub's limit). [of] is a
     * board's id or alias; the board itself, for `identify`, is the instrument `node`.
     *
     * Without a link it answers `away` at once and nothing is sent, now or later.
     */
    suspend fun send(command: String, to: String, of: String, arguments: JSONObject = JSONObject(), wait: Double = 5.0): CommandAnswer = withContext(one) {
        val socket = socket
        if (status.state != State.Open || socket == null) return@withContext CommandAnswer(ok = false, status = "away", message = "the hub is out of reach")
        val request = nextRequest
        nextRequest += 1
        val outcome = CompletableDeferred<CommandAnswer>()
        waiting[request] = outcome
        val answer = try {
            // Handed over at once, so commands go out in the order they were given.
            val sent = socket.send(
                jsonOf(
                    "t" to "cmd", "req" to request, "dev" to of, "inst" to to, "cmd" to command, "args" to arguments, "ack" to "result",
                    "timeout_ms" to round(wait.coerceIn(0.1, 30.0) * 1000),
                ),
            )
            if (!sent) outcome.complete(lost)
            // The hub answers a board that stays silent with `timeout`. Should the hub itself stay silent, this side ends the wait.
            withTimeoutOrNull(((wait + 3) * 1000).toLong()) { outcome.await() }
                ?: CommandAnswer(ok = false, status = "timeout", message = "the hub did not answer")
        } finally {
            waiting.remove(request)
        }
        if (answer.status == "forbidden") {
            val capability = if (to == "node") "fr.node" else status.fleet.boards.values.firstOrNull { it.id == of || it.alias == of }?.instrument(to)?.capability
            if (capability != null) set(status.fleet.close(command, capability))
        }
        answer
    }

    private fun answer(request: Long?, answer: CommandAnswer) {
        waiting.remove(request)?.complete(answer)
    }

    // MARK: The catalog between runs

    private fun keptCatalog(): Catalog? = catalogFile?.let { file -> attempt { catalog(JSONValue.parse(file.readBytes())) } }

    private fun catalog(frame: JSONValue): Catalog? = Catalog(frame["hash"]?.integer ?: return null, frame["json"] ?: return null)

    private companion object {
        /** The catalog is 100 KB and grows. */
        const val LARGEST = 16 shl 20
        val lost = CommandAnswer(ok = false, status = "lost", message = "the link to the hub ended before the board answered")
    }
}
