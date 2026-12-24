package org.fractonica.link.client

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.buffer
import okio.sink
import org.fractonica.link.attempt
import org.fractonica.link.records.JSONObject
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.Record
import org.fractonica.link.records.StoredRecord
import org.fractonica.link.records.get
import org.fractonica.link.records.jsonObjectOf
import org.fractonica.link.records.jsonOf
import java.io.File
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.time.Duration
import java.util.UUID
import kotlin.coroutines.resumeWithException

/** What a hub says it is (`GET /v1`, spec 13 §13.1). */
data class HubInfo(
    /** The record store's identity: the same after a move to another address. */
    val id: String,
    val name: String,
    val version: String,
    /** The API's version: 1. */
    val api: Int,
    /**
     * Where the hub takes the streams of a device's cameras and microphone (`network.node_http_port`, spec 13 §13.2); `null` from a
     * hub that names none.
     */
    val streamPort: Int?,
    /** Whether its page can be an app's screen ([HubAPI.screen]); `false` from an older hub. */
    val screens: Boolean = false,
)

/** This app as a hub knows it (spec 13 §13.2). */
data class HubClient(
    val id: String,
    val name: String,
    val kind: String,
    val scopes: List<String>,
    val kinds: List<String>,
    /** When the hub revoked it, in Unix seconds; `null` while its token is good. */
    val revoked: Double? = null,
    /** The device it is in the fleet, when it is one ([HubAPI.enrol]). */
    val node: ClientNode? = null,
) {
    /**
     * Whether it has the scope, or `admin`, which has every right over records. Over the fleet `admin` alone gives nothing (spec 13
     * §13.9): ask [scopes] for `devices` and `node`.
     */
    fun may(scope: String): Boolean = scope in scopes || "admin" in scopes

    companion object {
        internal fun of(json: JSONValue?): HubClient? = HubClient(
            id = json["id"]?.string ?: return null,
            name = json["name"]?.string.orEmpty(),
            kind = json["kind"]?.string.orEmpty(),
            scopes = json["scopes"]?.array.orEmpty().mapNotNull { it.string },
            kinds = json["kinds"]?.array.orEmpty().mapNotNull { it.string },
            revoked = json["revoked"]?.number,
            node = ClientNode.of(json["node"]),
        )
    }
}

/** What redeeming a pairing code gives (spec 13 §13.3). */
class Pairing(
    val client: HubClient,
    /** Shown this once. */
    val token: String,
    val hub: HubInfo,
    /** The device the client became, when it asked to be one and the hub could make it one. */
    val node: NodeEnrolment?,
    /** Why it did not become one. The pairing stands: ask again with [HubAPI.enrol]. */
    val nodeError: HubError?,
)

/** One page of a hub's change feed (spec 12 §12.6). */
data class ChangesPage(
    val changes: List<StoredRecord>,
    val cursor: Long,
    val more: Boolean,
    /**
     * The epoch of the hub's store this cursor belongs to. A client keeps it with the cursor and hands both back; it never compares
     * epochs itself (a hub begins a new one each time it starts). `null` from a hub that names none.
     */
    val epoch: String?,
)

/** A hub's answer for one record of a batch (spec 12 §12.4). */
data class BatchAnswer(
    val id: String,
    val status: Int,
    /** The stored record, for `200` and `201`. */
    val record: StoredRecord?,
    /** Why not, for anything else. */
    val error: HubError?,
)

/**
 * The API of a hub's client port, version 1: one function a route, nothing kept between calls. Each may be cancelled at any
 * moment, and throws [HubError] for a refusal and for a hub that does not answer.
 *
 * [session] is a client of one's own (a test's); without one every `HubAPI` shares [HubAPI.session].
 */
class HubAPI(val address: HubAddress, val token: String? = null, private val session: OkHttpClient? = null) {
    internal val connection: OkHttpClient get() = session ?: HubAPI.session

    // MARK: Requests

    private class Answer(val status: Int, val json: JSONValue)

    private fun request(method: String, path: String, vararg query: Pair<String, String>, type: String? = null, body: RequestBody? = null): Request {
        val request = Request.Builder().url(address.endpoint(path, *query)).method(method, body).header("Accept", "application/json")
        if (type != null) request.header("Content-Type", type)
        if (token != null) request.header("Authorization", "Bearer $token")
        return request.build()
    }

    /** Sends a request and reads a JSON answer. Anything but 2xx is thrown as the hub's error. */
    private suspend fun send(
        method: String, path: String, vararg query: Pair<String, String>, timeout: Double = HubAPI.timeout, body: JSONValue? = null,
    ): Answer {
        val sent = body?.data?.toRequestBody()
        return transfer(request(method, path, *query, type = sent?.let { "application/json" }, body = sent), timeout, ::answer)
    }

    private fun answer(response: Response): Answer {
        val json = attempt { JSONValue.parse(response.body?.bytes() ?: ByteArray(0)) }
        if (!response.isSuccessful) throw HubError.of(response.code, json)
        return Answer(response.code, json ?: throw HubError.badAnswer(response.code, "not JSON"))
    }

    /**
     * Runs a transfer and reads its answer, on a thread of the connection's own. [timeout] is how many seconds it may stand still, not how long it
     * may take in all: a film on its way is not cut off. A failure to reach the hub becomes [HubError] with status 0. What was read and
     * can no longer be handed over, because the caller was cancelled that moment, goes to [undelivered].
     */
    private suspend fun <T> transfer(request: Request, timeout: Double, read: (Response) -> T, undelivered: (T) -> Unit = {}): T {
        val limit = Duration.ofMillis((timeout * 1000).toLong().coerceAtLeast(1))
        val call = connection.newBuilder().connectTimeout(limit).readTimeout(limit).writeTimeout(limit).build().newCall(request)
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(HubError.unreachable(e))

                override fun onResponse(call: Call, response: Response) {
                    val value = try {
                        response.use(read)
                    } catch (error: IOException) {
                        return onFailure(call, error)
                    } catch (error: Exception) {
                        return continuation.resumeWithException(error)
                    }
                    continuation.resume(value) { _, lost, _ -> undelivered(lost) }
                }
            })
        }
    }

    // MARK: Routes

    /** `GET /v1`: who is at the address. Needs no token. */
    suspend fun info(timeout: Double = HubAPI.timeout): HubInfo {
        val answer = send("GET", "v1", timeout = timeout)
        return info(answer)
    }

    private fun info(answer: Answer): HubInfo {
        val hub = answer.json["hub"]
        return HubInfo(
            id = hub["id"]?.string?.ifEmpty { null } ?: throw HubError.badAnswer(answer.status, "no hub id"),
            name = hub["name"]?.string.orEmpty(), version = hub["version"]?.string.orEmpty(), api = answer.json["api"]?.integer?.toInt() ?: 0,
            streamPort = answer.json["network"]["node_http_port"]?.integer?.takeIf { it in 1..65535 }?.toInt(),
            screens = answer.json["screens"]?.bool ?: hub["screens"]?.bool ?: false,
        )
    }

    /**
     * `POST /v1/pair`: turns a pairing code into a token. Needs no token. With [node] the client becomes a device of the fleet in the
     * same step (spec 13 §13.10); when that part fails the pairing stands and [Pairing.nodeError] says why.
     */
    suspend fun pair(code: String, name: String, kind: String = "device", platform: String, device: String, node: NodeBlock? = null): Pairing {
        val body = jsonObjectOf("code" to code, "name" to name, "kind" to kind, "platform" to platform, "device" to device).with("node", node?.json)
        val answer = send("POST", "v1/pair", body = JSONValue.Object(body))
        val token = answer.json["token"]?.string
        val client = HubClient.of(answer.json["client"])
        if (token.isNullOrEmpty() || client == null) throw HubError.badAnswer(answer.status, "no token")
        return Pairing(
            client, token, info(answer), node = NodeEnrolment.of(answer.json["node"]),
            nodeError = answer.json["node_error"]?.takeIf { it.`object` != null }?.let { HubError.of(answer.status, jsonOf("error" to it)) },
        )
    }

    private fun client(answer: Answer): HubClient =
        HubClient.of(answer.json["client"] ?: answer.json) ?: throw HubError.badAnswer(answer.status, "no client")

    /** `GET /v1/me`: this client, as the hub knows it now. */
    suspend fun me(timeout: Double = HubAPI.timeout): HubClient = client(send("GET", "v1/me", timeout = timeout))

    /**
     * `DELETE /v1/me`: the client revokes itself, which is what unpairing is. Its token stops working at once; the hub keeps it listed
     * as revoked, and keeps its records.
     */
    suspend fun revokeSelf(timeout: Double = HubAPI.timeout): HubClient = client(send("DELETE", "v1/me", timeout = timeout))

    /**
     * Tells the hub that the app is paired no more (`DELETE /v1/me`), so that its list shows the client as revoked.
     *
     * Answers whether the hub knows: `true` when it revoked the client now or had already, `false` when it could not be reached within
     * [timeout] seconds. Then the hub goes on listing the client until someone revokes it there (`fr records clients`).
     */
    suspend fun leave(timeout: Double = SyncEngine.unpairTimeout): Boolean = withTimeoutOrNull((timeout * 1000).toLong()) {
        try {
            revokeSelf(timeout)
            true
        } catch (error: HubError) {
            error.isUnauthorized // revoked there before
        }
    } ?: false

    /**
     * `GET /v1/changes`: the change feed after [after]. With [wait], the hub holds the request up to that many seconds (at most 30)
     * while there is nothing to tell.
     *
     * [epoch] is the one a page answered with the cursor now passed as [after]. With it the hub refuses a cursor that is not from its
     * store's history: `410` ([HubError.isGone]). Without it, and from 0, the hub never refuses.
     */
    suspend fun changes(after: Long, epoch: String? = null, limit: Int = 500, wait: Int = 0): ChangesPage {
        val query = listOfNotNull(
            "after" to "$after", "limit" to "$limit", epoch?.takeIf { after > 0 }?.let { "epoch" to it }, if (wait > 0) "wait" to "$wait" else null,
        )
        val answer = send("GET", "v1/changes", *query.toTypedArray(), timeout = timeout + wait)
        val json = answer.json
        return ChangesPage(
            // A record this version cannot read (a later API's) is left out, not fatal.
            changes = (json["changes"]?.array ?: throw HubError.badAnswer(answer.status, "no changes")).mapNotNull { attempt { StoredRecord.parse(it) } },
            cursor = json["cursor"]?.integer ?: throw HubError.badAnswer(answer.status, "no changes"), more = json["more"]?.bool ?: false,
            epoch = json["epoch"]?.string,
        )
    }

    private fun stored(answer: Answer): StoredRecord =
        attempt { StoredRecord.parse(answer.json) } ?: throw HubError.badAnswer(answer.status, "no record")

    /** `GET /v1/records/{id}`: one record as the hub holds it, a tombstone too. */
    suspend fun record(id: String): StoredRecord = stored(send("GET", "v1/records/$id"))

    /** `PUT /v1/records/{id}`: writes one record; the hub's stored record comes back. */
    suspend fun put(record: Record): StoredRecord = stored(send("PUT", "v1/records/${record.id}", body = JSONValue.Object(record.json)))

    /** `POST /v1/records/batch`: up to 500 records, each decided as its own `PUT`. */
    suspend fun batch(records: List<Record>): List<BatchAnswer> {
        val answer = send("POST", "v1/records/batch", timeout = 120.0, body = jsonOf("records" to records.map { it.json }))
        val results = answer.json["results"]?.array ?: throw HubError.badAnswer(answer.status, "no results")
        return results.mapNotNull { item ->
            val status = item["status"]?.integer?.toInt() ?: return@mapNotNull null
            BatchAnswer(
                id = item["id"]?.string ?: return@mapNotNull null, status = status,
                record = item["record"]?.let { attempt { StoredRecord.parse(it) } }, error = if (status in 200..299) null else HubError.of(status, item),
            )
        }
    }

    /** `POST /v1/blobs/check`: which of these files the hub does not have. */
    suspend fun missingBlobs(hashes: List<String>): List<String> {
        if (hashes.isEmpty()) return emptyList()
        val answer = send("POST", "v1/blobs/check", body = jsonOf("hashes" to hashes))
        return (answer.json["missing"]?.array ?: throw HubError.badAnswer(answer.status, "no list")).mapNotNull { it.string }
    }

    /** `PUT /v1/blobs/{hash}`: uploads a file, read from the disk as it goes. The hub checks the bytes against the hash. */
    suspend fun uploadBlob(hash: String, type: String, file: File) {
        // A header holds plain characters only, and a record's type may be anything.
        val plain = type.filter { it in ' '..'~' }
        transfer(request("PUT", "v1/blobs/$hash", type = plain, body = file.asRequestBody()), BLOB_TIMEOUT, ::answer)
    }

    /**
     * `GET /v1/blobs/{hash}`: downloads a file, or with [thumb] a JPEG whose long side is at most that many pixels (64 to 2048).
     * Answers a temporary file, the caller's to move.
     */
    suspend fun downloadBlob(hash: String, thumb: Int? = null): File {
        val query = listOfNotNull(thumb?.let { "thumb" to "$it" }).toTypedArray()
        return transfer(request("GET", "v1/blobs/$hash", *query), BLOB_TIMEOUT, read = { response ->
            if (!response.isSuccessful) throw HubError.of(response.code, attempt { JSONValue.parse(response.body?.bytes() ?: ByteArray(0)) })
            val file = File(System.getProperty("java.io.tmpdir").orEmpty(), "fx-blob-${UUID.randomUUID()}")
            try {
                file.sink().buffer().use { sink -> response.body?.source()?.let(sink::writeAll) }
                file
            } catch (error: IOException) {
                file.delete()
                throw error
            }
        }, undelivered = { it.delete() })
    }

    // MARK: The fleet (FleetAPI.kt has what these take and give)

    /**
     * `PUT /v1/me/node`: this client is a device of the fleet. The same block answers the same device, with the name and address it has
     * now. Needs the scope `node`; `404` is a hub from before it knew this.
     */
    suspend fun enrol(block: NodeBlock, timeout: Double = HubAPI.timeout): NodeEnrolment {
        val answer = send("PUT", "v1/me/node", timeout = timeout, body = block.json)
        // The answer is the node object, alone or under its name.
        return NodeEnrolment.of(answer.json["node"] ?: answer.json) ?: throw HubError.badAnswer(answer.status, "no node")
    }

    /** `DELETE /v1/me/node`: a device no more, and still paired. */
    suspend fun leaveFleet() {
        send("DELETE", "v1/me/node")
    }

    /**
     * `POST /v1/me/screen`: the address of the hub's page as this device's screen (spec 13 §13.13), with the page's own key in it. The
     * key is the same each time, and opens only what this screen shows: keep the address out of logs. Needs `node`, and the app to be a
     * device.
     */
    suspend fun screen(timeout: Double = HubAPI.timeout): HttpUrl {
        val answer = send("POST", "v1/me/screen", timeout = timeout, body = jsonOf())
        val key = answer.json["key"]?.string
        val page = answer.json["page"]?.string
        if (key.isNullOrEmpty() || page == null || !page.startsWith("/")) throw HubError.badAnswer(answer.status, "no page")
        return address.endpoint(page.drop(1)).newBuilder().fragment("screen=$key").build()
    }

    /** `POST /v1/op/{name}`: one of the operations spec 13a opens to clients. Needs `devices`. */
    suspend fun op(name: String, input: JSONObject = JSONObject()): OpAnswer {
        val answer = send("POST", "v1/op/$name", timeout = 40.0, body = JSONValue.Object(input))
        val error = answer.json["error"]
        return OpAnswer(
            ok = answer.json["ok"]?.bool ?: throw HubError.badAnswer(answer.status, "no result"), data = answer.json["data"] ?: JSONValue.Null,
            code = error["code"]?.string, message = error["message"]?.string,
        )
    }

    // MARK: Watching a board and capturing from it (WATCH-1; CaptureAPI.kt has the types). All need `devices`.

    /**
     * Takes something from a device now, without a capture of its own. A video or a recording runs until [finish] ends it; the hub's own
     * limit is ten minutes.
     */
    suspend fun take(medium: String, of: String, from: String): HubJob = job("capture_take", "device" to of, "take" to medium, "from" to from)

    /** Runs one of a board's named captures. */
    suspend fun run(capture: String, of: String): HubJob = job("capture_run", "device" to of, "name" to capture)

    /** Ends a film or a recording and keeps it. */
    suspend fun finish(job: String): HubJob = job("job_finish", "job_id" to job)

    /** How a job of this app's stands: at once when it is over, else after [seconds] at the latest. */
    suspend fun wait(job: String, seconds: Int = 25): HubJob = job("job_wait", "job_id" to job, "timeout_s" to seconds)

    /** The named captures of a board. */
    suspend fun captures(of: String): List<NamedCapture> = asked("capture_list", "device" to of)["captures"]?.array.orEmpty().mapNotNull(NamedCapture::of)

    private suspend fun job(name: String, vararg input: Pair<String, Any>): HubJob =
        HubJob.of(asked(name, *input)) ?: throw HubError.badAnswer(200, "no job")

    /** An operation's answer; a refusal is thrown in the hub's code and words. */
    private suspend fun asked(name: String, vararg input: Pair<String, Any>): JSONValue {
        val answer = op(name, jsonObjectOf(*input))
        if (!answer.ok) throw HubError(200, answer.code ?: "refused", answer.message ?: "the hub said no")
        return answer.data
    }

    companion object {
        /** How long a plain request may stand still, in seconds. */
        const val timeout: Double = 20.0
        private const val BLOB_TIMEOUT = 600.0

        /**
         * The client every `HubAPI` shares unless given another: no cache, no cookies, and no waiting for a network that is not there. A
         * hub listens on IPv4, so of a name's addresses those are tried first.
         */
        val session: OkHttpClient by lazy {
            val limit = Duration.ofSeconds(timeout.toLong())
            OkHttpClient.Builder().connectTimeout(limit).readTimeout(limit).writeTimeout(limit)
                .dns(object : Dns {
                    override fun lookup(hostname: String): List<InetAddress> = Dns.SYSTEM.lookup(hostname).sortedBy { it !is Inet4Address }
                })
                .build()
        }
    }
}
