package org.fractonica.link.client

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.trySendBlocking
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.fractonica.link.records.JSONValue

/**
 * One WebSocket of the hub's client port, read message by message as a coroutine wants it. Whoever does not read holds the hub's
 * sending up, which is how the hub learns to leave pictures out.
 */
internal class HubSocket private constructor(private val largest: Int) : WebSocketListener() {
    sealed interface Message {
        class Text(val text: String) : Message

        class Data(val bytes: ByteArray) : Message
    }

    /** Why nothing more comes. */
    class Ended(
        /** What the hub closed it with; 0 when it just broke. */
        val code: Int,
        /** The hub's own reason, or the system's words for a way that broke. */
        val why: String,
        /** The HTTP status of an upgrade that was answered without a socket. */
        val status: Int? = null,
    ) : Exception(why)

    private val messages = Channel<Message>(capacity = 4)
    private lateinit var socket: WebSocket

    @Volatile
    private var isOpen = false

    /** The next message. Throws [Ended] when there is none any more. */
    suspend fun receive(): Message = messages.receive()

    /** Hands a frame over to be sent, after those before it; `false` when the way is closed. One that is still being opened takes it too. */
    fun send(frame: JSONValue): Boolean = socket.send(frame.text)

    /** Says goodbye and hears nothing more. */
    fun close() {
        messages.cancel()
        if (isOpen) socket.close(GOING_AWAY, null) else socket.cancel()
    }

    /** Ends a way that fell silent, without a goodbye that nobody would hear. */
    fun giveUp() = breakOff("The request timed out.")

    private fun breakOff(why: String) {
        messages.close(Ended(0, why))
        socket.cancel()
    }

    private fun take(message: Message, size: Int) {
        if (size <= largest) messages.trySendBlocking(message) else breakOff("Message too long")
    }

    override fun onOpen(webSocket: WebSocket, response: Response) {
        isOpen = true
    }

    override fun onMessage(webSocket: WebSocket, text: String) = take(Message.Text(text), text.length)
    override fun onMessage(webSocket: WebSocket, bytes: ByteString) = take(Message.Data(bytes.toByteArray()), bytes.size)

    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
        messages.close(Ended(code, reason.ifEmpty { "The network connection was lost." }))
        webSocket.close(NORMAL, null)
    }

    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
        messages.close(Ended(0, HubError.words(t), response?.code))
    }

    companion object {
        private const val NORMAL = 1000
        private const val GOING_AWAY = 1001

        /** Begins to open the way at [path]. A message longer than [largest] ends it. */
        fun open(api: HubAPI, path: String, largest: Int): HubSocket {
            val made = HubSocket(largest)
            made.socket = api.connection.newWebSocket(Request.Builder().url(api.address.endpoint(path)).build(), made)
            return made
        }
    }
}
