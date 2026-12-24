package org.fractonica.testhub

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.fractonica.link.attempt
import org.fractonica.link.client.HubAPI
import org.fractonica.link.client.HubAddress
import org.fractonica.link.client.HubError
import org.fractonica.link.client.PairingCode
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.get
import org.fractonica.link.records.jsonObjectOf
import org.fractonica.link.records.jsonOf
import org.junit.AssumptionViolatedException
import java.io.File
import java.io.IOException
import java.util.Collections
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.concurrent.thread

/**
 * A private hub for one test: the real hub of the `devices` repository, started with Node on random loopback ports, with its own
 * home folder, no serial ports and no Bonjour advert. It is never the lab hub, and it never reads or writes `~/.fractonica`.
 *
 * The `devices` checkout is the one the build names (`fractonica.devices`), or where `FRACTONICA_DEVICES` says. Without it, or
 * without Node, a test that needs a hub is skipped and says why.
 *
 * [home] set starts it on the data of an earlier one; [port] and [nodePorts] ask for a client port and for the nodes' ports (those an
 * earlier hub had). `use` it, or [close] it in an `@After`: a hub nobody closed is ended with the tests' process.
 */
class TestHub(home: File? = null, port: Int = 0, nodePorts: NodePorts = NodePorts(0, 0)) : AutoCloseable {
    /** Where nodes connect, and where their streams go. */
    data class NodePorts(val link: Int, val streams: Int)

    private val scratch = if (home == null) temporaryFolder("fx-test-hub") else null
    val home: File = home ?: scratch!!.resolve("home")
    val apiPort: Int
    val clientPort: Int
    val nodePorts: NodePorts
    private val process: Process

    init {
        val devices = devicesCheckout()
        val main = devices?.resolve("packages/hub/src/main.ts")
        if (main?.exists() != true) skip("no devices checkout beside ios (set FRACTONICA_DEVICES)")
        val tmp = this.home.resolveSibling("tmp")
        tmp.mkdirs()
        this.home.mkdirs()

        val builder = ProcessBuilder(
            "node", "--conditions=@fractonica/source", main.path, "--port", "0", "--node-host", "127.0.0.1", "--node-port", "${nodePorts.link}",
            "--node-http-port", "${nodePorts.streams}", "--peer-port", "0", "--client-port", "$port", "--client-tls-port", "0",
            "--no-serial", "--no-advert",
        ).directory(devices).redirectError(File("/dev/null"))
        builder.environment().apply {
            keys.removeAll(setOf("FR_HUB", "FR_PORT", "FR_LEASE", "FR_DEVICE", "FR_CLIENT"))
            put("FR_HOME", this@TestHub.home.path)
            put("TMPDIR", tmp.path)
        }
        process = try {
            builder.start()
        } catch (error: IOException) {
            remove()
            skip("Node could not be started (${error.message})")
        }
        running += process

        // The hub says where it listens in one JSON line. Whatever else it prints is read and dropped, so it never waits on a full pipe.
        val said = StringBuffer()
        val listening = CompletableFuture<JSONValue?>()
        thread(isDaemon = true, name = "test hub's output") {
            attempt {
                process.inputStream.bufferedReader().forEachLine { line ->
                    if (!listening.isDone) said.append(line).append('\n')
                    if ("\"listening\"" in line) listening.complete(attempt { JSONValue.parse(line) })
                }
            }
            listening.complete(null)
        }
        val ports = try {
            listening.get(30, TimeUnit.SECONDS)
        } catch (_: TimeoutException) {
            null
        }
        fun port(name: String) = ports[name]?.integer?.toInt()
        val api = port("port")
        val client = port("client_port")
        if (api == null || client == null) {
            close()
            skip("the private hub did not start (is Node 24 installed?). It said: ${said.take(300)}")
        }
        apiPort = api
        clientPort = client
        this.nodePorts = NodePorts(port("node_port") ?: 0, port("node_http_port") ?: 0)
    }

    val address: HubAddress get() = HubAddress.of("http://127.0.0.1:$clientPort")!!

    /** Calls one of the hub's ops on its own API port, as `fr` does. */
    fun op(name: String, input: JSONValue = jsonOf()): JSONValue {
        // The type goes with the bytes: the hub takes `application/json` alone.
        val request = Request.Builder().url("http://127.0.0.1:$apiPort/api/v1/op/$name").header("Content-Type", "application/json")
            .post(input.data.toRequestBody()).build()
        val json = connection.newCall(request).execute().use { JSONValue.parse(it.body!!.bytes()) }
        if (json["ok"]?.bool != true) throw HubError(500, "op_failed", "$name: ${json.text}")
        return json["data"] ?: JSONValue.Null
    }

    /** A pairing code, as `fr records pair` makes one. */
    fun pairingCode(name: String = "Test", scopes: List<String>? = null, kinds: List<String>? = null): String {
        val input = jsonObjectOf("name" to name).with("scopes", scopes?.let(JSONValue::of)).with("kinds", kinds?.let(JSONValue::of))
        return op("pairing_make", JSONValue.Object(input))["code"]?.string ?: throw HubError(500, "op_failed", "no code")
    }

    data class OtherClient(val api: HubAPI, val id: String)

    /** Another client of the hub, speaking the API directly: what another device would do. */
    suspend fun otherClient(name: String = "Other", scopes: List<String>? = null, kinds: List<String>? = null): OtherClient {
        val code = PairingCode.normalized(pairingCode(name, scopes, kinds))!!
        val pairing = HubAPI(address).pair(code, name, kind = "service", platform = "test", device = UUID.randomUUID().toString())
        return OtherClient(HubAPI(address, pairing.token), pairing.client.id)
    }

    /** Ends the hub. Its home stays until [close], so another can start on it. */
    fun stop() {
        process.destroy()
        if (!process.waitFor(10, TimeUnit.SECONDS)) process.destroyForcibly().waitFor()
        running -= process
    }

    /** Ends the hub and removes its home, unless that was another's. */
    override fun close() {
        stop()
        remove()
    }

    private fun remove() {
        scratch?.deleteRecursively()
    }

    companion object {
        /**
         * For the hub's own API port: the clients under test have one of their own. It is patient, as some ops themselves wait for
         * a device, up to twenty seconds.
         */
        internal val connection = OkHttpClient.Builder().readTimeout(60, TimeUnit.SECONDS).build()

        private val running: MutableSet<Process> = Collections.synchronizedSet(HashSet())

        init {
            Runtime.getRuntime().addShutdownHook(Thread { synchronized(running) { running.forEach { it.destroyForcibly() } } })
        }

        fun devicesCheckout(): File? =
            (System.getenv("FRACTONICA_DEVICES")?.ifEmpty { null } ?: System.getProperty("fractonica.devices"))?.let(::File)

        private fun skip(why: String): Nothing = throw AssumptionViolatedException("$why: the tests against a hub were not run")
    }
}
