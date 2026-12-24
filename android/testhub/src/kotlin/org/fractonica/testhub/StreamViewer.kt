package org.fractonica.testhub

import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.fractonica.link.attempt
import org.fractonica.link.records.JSONObject
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.jsonOf
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * A viewer of one instrument's live stream, as a window of the hub's dashboard is one (`/app/stream`, devices spec 08 §8.13), on a
 * private hub's own loopback port. It watches [instrument] of [device] and keeps its stream going, as an open window does.
 *
 * With [hears] the blocks are a microphone's, with [measures] a sensor's, else a camera's.
 */
class StreamViewer(
    hub: TestHub, device: String, instrument: String, private val hears: Boolean = false, private val measures: Boolean = false,
    start: JSONObject = JSONObject(),
) : AutoCloseable {
    /** What came so far. */
    data class Seen(
        /** `started`, `ended interrupted`, `waiting off`, in the order they came. */
        val said: List<String> = emptyList(),
        val pictures: Int = 0,
        /** The newest picture: its head's sides and quality, and its bytes. */
        val width: Int = 0,
        val height: Int = 0,
        val quality: Int = 0,
        val jpeg: List<Byte> = emptyList(),
        /** The sound's rate, how many samples came, and the newest block of them. */
        val rate: Int = 0,
        val samples: Int = 0,
        val sound: List<Short> = emptyList(),
        /**
         * A sensor's samples: how many came, the newest one, and the time between the first of its block and the last, in seconds a
         * sample.
         */
        val measured: Int = 0,
        val values: List<Int> = emptyList(),
        val step: Double = 0.0,
    )

    @Volatile
    var seen = Seen()
        private set

    private val socket: WebSocket

    init {
        val token = JSONValue.parse(hub.home.resolve("secrets.json").readBytes())["app_token"] ?: JSONValue.Null
        val origin = "http://127.0.0.1:${hub.apiPort}"
        socket = TestHub.connection.newWebSocket(
            Request.Builder().url("$origin/app/stream").header("Origin", origin).build(),
            object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) = take(text, webSocket)
                override fun onMessage(webSocket: WebSocket, bytes: ByteString) = take(bytes.toByteArray())
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) = say("closed $code $reason")
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = say("broke ${t.message}")
            },
        )
        val hello = jsonOf(
            "t" to "stream.hello", "v" to 1, "token" to token, "device" to device, "instance" to instrument, "start" to start, "keep" to true,
        )
        socket.send(hello.text)
    }

    override fun close() {
        socket.close(1000, null)
    }

    private fun say(what: String) {
        seen = seen.copy(said = seen.said + what)
    }

    private fun take(text: String, socket: WebSocket) {
        val frame = attempt { JSONValue.parse(text) } ?: return
        val kind = frame["t"]?.string ?: return
        if (kind == "ping") {
            // Not answered for some seconds, the hub takes the window for closed.
            socket.send(jsonOf("t" to "pong", "id" to (frame["id"] ?: JSONValue.Null)).text)
        } else {
            val why = frame["reason"]?.string ?: frame["why"]?.string ?: frame["code"]?.string
            say(listOfNotNull(kind.removePrefix("stream."), why).joinToString(" "))
        }
    }

    private fun take(bytes: ByteArray) {
        val block = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        fun short(at: Int) = block.getShort(at).toInt() and 0xFFFF
        when {
            measures -> {
                // A block of `smp1` (devices, packages/sdk/src/wire.ts): 12 bytes, then a time and the values of each sample.
                val channels = bytes[8].toInt() and 0xFF
                val size = 4 + 4 * channels
                val count = (bytes.size - 12) / size
                if (count <= 0) return
                fun at(sample: Int, field: Int) = block.getInt(12 + sample * size + 4 * field)
                val took = Integer.toUnsignedLong(at(count - 1, 0) - at(0, 0)) / 1e6
                seen = seen.copy(
                    measured = seen.measured + count, values = List(channels) { at(count - 1, 1 + it) },
                    step = if (count > 1) took / (count - 1) else seen.step,
                )
            }
            hears -> {
                if (bytes.size <= 16) return
                val sound = List((bytes.size - 16) / 2) { block.getShort(16 + 2 * it) }
                seen = seen.copy(rate = block.getInt(8), samples = seen.samples + sound.size, sound = sound)
            }
            bytes.size > 24 -> seen = seen.copy(
                pictures = seen.pictures + 1, width = short(12), height = short(14), quality = bytes[16].toInt() and 0xFF, jpeg = bytes.drop(24),
            )
        }
    }
}
