package org.fractonica.link.client

import org.fractonica.link.attempt
import org.fractonica.link.records.JSONObject
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.StoredRecord
import org.fractonica.link.records.get
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** A refusal, in the API's own words (spec 13 §13.1), or the fact that no hub answered. */
class HubError(
    /** The HTTP status; 0 when no answer came. */
    val status: Int,
    /** The API's code (`unauthorized`, `conflict`, …), or `unreachable`, or `bad_answer` for an answer that is not the API's. */
    val code: String,
    override val message: String,
    val details: JSONObject = JSONObject(),
) : Exception(message) {
    val description: String get() = message.ifEmpty { code }

    /** No hub answered at the address: off, away, or another network. */
    val isUnreachable: Boolean get() = status == 0

    /** The token is not one the hub takes: the client was revoked, or the hub is another. */
    val isUnauthorized: Boolean get() = status == 401

    /**
     * `410`: the cursor is not from this store's history (the hub's store was put back from a copy, or lost its last writes). Forget
     * the cursor and read from 0.
     */
    val isGone: Boolean get() = status == 410

    /** For `409`: the record the hub holds. */
    val current: StoredRecord? get() = details["current"]?.let { attempt { StoredRecord.parse(it) } }

    /** For `422`: the blobs the hub does not have. */
    val missing: List<String> get() = details["missing"]?.array.orEmpty().mapNotNull { it.string }

    override fun toString(): String = description

    companion object {
        internal fun unreachable(error: IOException) = HubError(0, "unreachable", words(error))

        internal fun badAnswer(status: Int, what: String) = HubError(status, "bad_answer", "the hub's answer was not understood: $what")

        internal fun of(status: Int, json: JSONValue?): HubError {
            val error = json["error"]
            return HubError(status, error["code"]?.string ?: "http_$status", error["message"]?.string ?: "HTTP $status", error["details"]?.`object` ?: JSONObject())
        }

        /** What went wrong on the way, as a system says it to a person: the JVM's own texts are for whoever reads its log. */
        internal fun words(error: Throwable): String = when (error) {
            is SocketTimeoutException -> "The request timed out."
            is UnknownHostException -> "A server with the specified hostname could not be found."
            is ConnectException, is NoRouteToHostException -> "Could not connect to the server."
            else -> error.message ?: "The network connection was lost."
        }
    }
}
