package org.fractonica.link.client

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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fractonica.link.Tick
import org.fractonica.link.attempt
import org.fractonica.link.records.JSONObject
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.jsonObjectOf
import org.fractonica.link.records.jsonOf
import kotlin.math.min

/** What a watched camera or microphone tells, in the order it came. */
sealed interface StreamEvent {
    /** The hub took the subscription. Without a stream it says next what it waits for. */
    data class Welcome(val stream: StreamInfo?) : StreamEvent

    data class Started(val stream: StreamInfo) : StreamEvent

    /**
     * The stream ended: `stopped`, `done`, `net_lost`, `overflow`, `error`, `interrupted` or `timeout`, and why it never ran when its
     * start was refused. What follows comes as [Waiting].
     */
    data class Ended(val reason: String, val code: String?, val message: String?) : StreamEvent

    /** No stream runs: `offline`, `sleep`, `off`, `busy`, `again`, `stopped` or `refused`, and the refusal in words. */
    data class Waiting(val reason: String, val message: String?) : StreamEvent

    data class Picture(val block: PictureBlock) : StreamEvent

    data class Sound(val block: SoundBlock) : StreamEvent

    /** The hub left out so many blocks for this app, whose way was too slow for them. */
    data class Gap(val blocks: Int) : StreamEvent

    /** The way to the hub ended. It is opened again by itself. */
    data class Lost(val message: String?) : StreamEvent

    /** The hub does not let this app watch, or not this instrument. It is not asked again. */
    data class Refused(val code: Int, val message: String?) : StreamEvent

    /** No hub is paired. */
    data object Unpaired : StreamEvent
}

/**
 * One camera or microphone watched through a hub: `GET /v1/stream`, a WebSocket (spec 13 §13.9, 08 §8.13).
 *
 * [start] subscribes and asks the hub to keep the stream going; from then on `events` is called for everything that comes, one at a
 * time and in order, on no thread of the caller's choosing. It must return at once: what is slow (a picture to decode) goes
 * elsewhere, and the hub leaves blocks out for an app that does not keep up.
 *
 * A way that breaks is opened again by itself, at longer and longer intervals up to 5 seconds. A stream that somebody stopped on
 * purpose stays stopped, also after a break; only a new link begins it again.
 *
 * - `device`: a board's id or alias.
 * - `instrument`: the name of its camera or microphone (`cam`).
 * - `start`: how it is to run (`frame_size`, `quality`, `interval_ms`, `sample_hz`); empty for the device's own way.
 * - `api`: the hub's API with the token, asked for each time the way is opened ([SyncEngine.api]).
 */
class StreamLink(
    device: String,
    instrument: String,
    start: JSONObject = JSONObject(),
    private val api: suspend () -> HubAPI?,
    private val events: (StreamEvent) -> Unit,
) {
    private val hello = jsonObjectOf("t" to "stream.hello", "v" to 1, "device" to device, "instance" to instrument, "start" to start, "keep" to true)

    /** Everything below is touched on this dispatcher alone. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val one = Dispatchers.Default.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + one)

    private var runner: Job? = null
    private var lastHeard = Tick.now

    /** The last thing the hub said it waits for was `stopped`. */
    private var isHalted = false
    private var isSound = false

    /** What the hub said last before it closed: the reason of a close is short. */
    private var fault: String? = null

    suspend fun start() = withContext(NonCancellable + one) {
        if (runner == null) runner = scope.launch { run() }
    }

    /** Ends the subscription. Nothing more is told, and the board stops when nobody else watches. */
    suspend fun stop() = withContext(NonCancellable + one) {
        runner?.cancel()
        runner = null
    }

    private suspend fun run() {
        var pause = 0.25
        while (true) {
            val opened = Tick.now
            val ending = once()
            events(ending)
            if (ending !is StreamEvent.Lost) return
            // A way that held for a while ends the wait it had grown to.
            if (opened.age > 10) pause = 0.25
            delay((pause * 1000).toLong())
            pause = min(5.0, pause * 2)
        }
    }

    /** Opens the way once and follows it to its end. */
    private suspend fun once(): StreamEvent {
        val api = api()
        currentCoroutineContext().ensureActive()
        val token = api?.token ?: return StreamEvent.Unpaired
        val socket = HubSocket.open(api, "v1/stream", LARGEST)
        lastHeard = Tick.now
        fault = null
        return coroutineScope {
            val watch = launch { watch(socket) }
            try {
                // The token goes in the first frame, never into the address.
                socket.send(JSONValue.Object(hello.with("token", JSONValue.String(token)).with("held", if (isHalted) JSONValue.Bool(true) else null)))
                follow(socket)
            } catch (ended: HubSocket.Ended) {
                when {
                    ended.code in refusals -> StreamEvent.Refused(ended.code, fault ?: ended.why)
                    // An upgrade that was answered with a status instead of a socket: a hub from before this.
                    ended.status == 404 -> StreamEvent.Refused(404, null)
                    else -> StreamEvent.Lost(fault ?: ended.why)
                }
            } finally {
                watch.cancel()
                socket.close()
            }
        }
    }

    private suspend fun follow(socket: HubSocket): Nothing {
        while (true) {
            val message = socket.receive()
            lastHeard = Tick.now
            when (message) {
                is HubSocket.Message.Data -> take(message.bytes)
                is HubSocket.Message.Text -> attempt { JSONValue.parse(message.text) }?.let { take(it, socket) }
            }
        }
    }

    /** The hub asks every 2 s; one that has been silent for 6 is not there. */
    private suspend fun watch(socket: HubSocket) {
        while (true) {
            delay(1000)
            if (lastHeard.age > 6) return socket.giveUp()
        }
    }

    private fun take(block: ByteArray) {
        if (isSound) {
            SoundBlock.of(block)?.let { events(StreamEvent.Sound(it)) }
        } else {
            PictureBlock.of(block)?.let { events(StreamEvent.Picture(it)) }
        }
    }

    private fun take(frame: JSONValue, socket: HubSocket) {
        fun running(): StreamInfo? = StreamInfo.of(frame["stream"])?.also {
            isSound = it.kind == "audio"
            isHalted = false
        }
        when (frame["t"]?.string) {
            "error" -> fault = frame["message"]?.string
            // Not answered for six seconds, the hub takes the app for gone.
            "ping" -> socket.send(jsonOf("t" to "pong", "id" to (frame["id"] ?: 0)))
            "stream.welcome" -> events(StreamEvent.Welcome(running()))
            "stream.started" -> running()?.let { events(StreamEvent.Started(it)) }
            "stream.ended" -> events(StreamEvent.Ended(frame["reason"]?.string ?: "error", frame["code"]?.string, frame["message"]?.string))
            "stream.waiting" -> {
                val reason = frame["reason"]?.string ?: "again"
                isHalted = reason == "stopped"
                events(StreamEvent.Waiting(reason, frame["message"]?.string))
            }
            "stream.gap" -> events(StreamEvent.Gap(frame["blocks"]?.integer?.toInt() ?: 0))
        }
    }

    private companion object {
        /** A picture is half a megabyte at most. */
        const val LARGEST = 2 shl 20
        val refusals = setOf(4400, 4401, 4403, 4409)
    }
}
