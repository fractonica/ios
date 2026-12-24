package org.fractonica.link.client

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.fractonica.link.Tick
import org.fractonica.testhub.Teardown
import org.fractonica.testhub.eventually
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** What the API does with a server that is no good hub: one that is silent, breaks off, or speaks something else. */
class HubAPITests {
    @get:Rule
    val teardown = Teardown()

    /** A server that reads each request's head and hands the way over to [answer], which writes what it likes. */
    private inner class Server(private val answer: (Socket) -> Unit) {
        private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val requests = CopyOnWriteArrayList<List<String>>()
        val api = HubAPI(HubAddress.of("http://127.0.0.1:${socket.localPort}")!!, token = "fxh_secret")

        init {
            teardown.add { socket.close() }
            thread(isDaemon = true) {
                while (true) {
                    val way = runCatching { socket.accept() }.getOrNull() ?: break
                    teardown.add { way.close() }
                    thread(isDaemon = true) {
                        val lines = way.getInputStream().bufferedReader()
                        requests += generateSequence { lines.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                        answer(way)
                    }
                }
            }
        }
    }

    private fun Socket.say(text: String) = getOutputStream().apply { write(text.encodeToByteArray()) }.flush()

    private suspend fun failure(call: suspend () -> Unit): HubError = try {
        call()
        throw AssertionError("it went well")
    } catch (error: HubError) {
        error
    }

    private fun leftovers() = File(System.getProperty("java.io.tmpdir")).list().orEmpty().filter { it.startsWith("fx-blob-") }.toSet()

    @Test
    fun aSilentServerIsGivenUp() = runBlocking {
        val server = Server { }
        val began = Tick.now
        val error = failure { server.api.info(timeout = 0.4) }
        assertTrue(error.isUnreachable)
        assertEquals("unreachable", error.code)
        assertEquals("The request timed out.", error.message)
        assertTrue("${began.age}", began.age in 0.3..3.0)
        assertFalse("nobody was told", server.api.leave(timeout = 0.4))
    }

    @Test
    fun aCallEndsWhenItsCallerDoes() = runBlocking {
        val server = Server { }
        val call = launch(Dispatchers.Default) { server.api.changes(after = 0, wait = 25) }
        eventually("it is asked") { server.requests.isNotEmpty() }
        val began = Tick.now
        call.cancelAndJoin()
        assertTrue("${began.age}", began.age < 1)
        val head = server.requests.single()
        assertEquals("GET /v1/changes?after=0&limit=500&wait=25 HTTP/1.1", head.first())
        assertTrue("$head", "Authorization: Bearer fxh_secret" in head)
        // From 0 no epoch is handed back: there is nothing the hub could refuse.
        val again = launch(Dispatchers.Default) { server.api.changes(after = 7, epoch = "e_1") }
        eventually("it is asked again") { server.requests.size == 2 }
        again.cancelAndJoin()
        assertEquals("GET /v1/changes?after=7&limit=500&epoch=e_1 HTTP/1.1", server.requests.last().first())
    }

    @Test
    fun anAnswerThatIsNoHubs() = runBlocking {
        val page = Server { it.say("HTTP/1.1 200 OK\r\nContent-Length: 6\r\n\r\n<html>") }
        val error = failure { page.api.info() }
        assertEquals(listOf(200, "bad_answer", "the hub's answer was not understood: not JSON"), listOf(error.status, error.code, error.description))
        val fault = Server { it.say("HTTP/1.1 503 Service Unavailable\r\nContent-Length: 0\r\n\r\n") }
        val said = failure { fault.api.info() }
        assertEquals(listOf(503, "http_503", "HTTP 503"), listOf(said.status, said.code, said.description))
        val other = Server { it.say("HTTP/1.1 200 OK\r\nContent-Length: 13\r\n\r\n{\"hub\":{}}   ") }
        assertEquals("the hub's answer was not understood: no hub id", failure { other.api.info() }.message)
    }

    /** The time limit is for standing still: whoever takes longer altogether is not cut off while something comes. */
    @Test
    fun aSlowAnswerIsHeardOut() = runBlocking {
        val steady = Server {
            it.say("HTTP/1.1 200 OK\r\nContent-Length: 10\r\n\r\n")
            repeat(5) { _ ->
                Thread.sleep(200)
                it.say("  ")
            }
        }
        val began = Tick.now
        assertEquals("bad_answer", failure { steady.api.info(timeout = 0.6) }.code)
        assertTrue("${began.age}", began.age > 0.8)
    }

    @Test
    fun aDownloadThatBreaksOffLeavesNothing() = runBlocking {
        val before = leftovers()
        val cut = Server {
            it.say("HTTP/1.1 200 OK\r\nContent-Length: 1000\r\n\r\nonly this")
            it.close()
        }
        assertTrue(failure { cut.api.downloadBlob("a".repeat(64)) }.isUnreachable)
        val slow = Server { it.say("HTTP/1.1 200 OK\r\nContent-Length: 1000\r\n\r\nand then nothing") }
        val call = launch(Dispatchers.Default) { slow.api.downloadBlob("a".repeat(64), thumb = 512) }
        eventually("the file is begun") { leftovers() != before }
        assertEquals("GET /v1/blobs/${"a".repeat(64)}?thumb=512 HTTP/1.1", slow.requests.single().first())
        call.cancelAndJoin()
        eventually("nothing is left of it", within = 3.0) { leftovers() == before }
    }
}
