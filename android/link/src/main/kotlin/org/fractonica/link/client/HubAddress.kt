package org.fractonica.link.client

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.fractonica.link.attempt
import java.net.URI
import java.net.URLDecoder
import java.util.Locale

/**
 * Where a hub's client port is: a base address, as a person types it or a pairing link carries it (spec 13 §13.1). The API lives
 * under it at `/v1`.
 */
class HubAddress private constructor(
    /** `scheme://host:port`, with a path only for a hub behind another server. What is kept and shown. */
    val description: String,
) {
    /** The same, for a request. */
    val url: HttpUrl = description.toHttpUrl()

    /** The address of one API route: `endpoint("v1/changes", "after" to "0")`. */
    internal fun endpoint(path: String, vararg query: Pair<String, String>): HttpUrl = url.newBuilder().addPathSegments(path).apply {
        for ((name, value) in query) addQueryParameter(name, value)
    }.build()

    override fun equals(other: Any?): Boolean = other is HubAddress && description == other.description
    override fun hashCode(): Int = description.hashCode()
    override fun toString(): String = description

    companion object {
        /** The client port of spec 13, used when an address names none. */
        const val defaultPort: Int = 7424

        /** Scheme, a person's name (dropped), host, port, path; a query and a fragment are dropped. */
        private val shape = Regex("""(https?)://(?:[^/?#]*@)?(\[[^\]/?#]+\]|[^:/?#\[\]]+)(?::(\d*))?(/[^?#]*)?(?:\?[^#]*)?(?:#.*)?""", RegexOption.IGNORE_CASE)

        /**
         * Reads an address as typed: `mac.local`, `192.0.2.10:7424`, `http://host:7424/v1/`. Without a scheme it is `http`; `http`
         * without a port is the client port.
         */
        fun of(text: String): HubAddress? {
            val typed = text.trim()
            if (typed.isEmpty() || typed.any(Char::isWhitespace)) return null
            val (scheme, host, given, path) = shape.matchEntire(if ("://" in typed) typed else "http://$typed")?.destructured ?: return null
            val name = scheme.lowercase(Locale.ROOT)
            val port = given.ifEmpty { if (name == "http") "$defaultPort" else "" }
            val description = "$name://$host" + (if (port.isEmpty()) "" else ":$port") + path.trimEnd('/').removeSuffix("/v1")
            return if (description.toHttpUrlOrNull() == null) null else HubAddress(description)
        }
    }
}

/** A pairing code (spec 13 §13.3): eight characters, shown as `XXXX-XXXX`. */
object PairingCode {
    const val alphabet: String = "23456789ABCDEFGHJKMNPQRSTVWXYZ"

    /** The code as it is sent: capitals, no dash, no spaces. `null` when it is not a code. */
    fun normalized(text: String): String? {
        val code = text.uppercase(Locale.ROOT).filterNot { it == '-' || it.isWhitespace() }
        return code.takeIf { it.length == 8 && it.all(alphabet::contains) }
    }

    /** The code as it is shown: `7VJK-32PX`. */
    fun shown(code: String): String = normalized(code)?.let { it.take(4) + "-" + it.takeLast(4) } ?: code
}

/** A pairing link, `fractonica://pair?hub=<address>&code=<code>`: what `fr records pair` prints and a QR code holds. */
data class PairingLink(
    val address: HubAddress,
    /** Normalised ([PairingCode.normalized]). */
    val code: String,
) {
    companion object {
        const val scheme: String = "fractonica"

        /** A link in a text: up to a space, a quote or a bracket, or the text's end. */
        private val inText = Regex("""$scheme://pair[^\s"'>]*""", RegexOption.IGNORE_CASE)
        private val shape = Regex("""$scheme://pair(?::\d*)?(?:/[^?#]*)?\?([^#]*)(?:#.*)?""", RegexOption.IGNORE_CASE)

        /** Reads a link. Query parameters it does not know are ignored, as the spec asks. */
        fun of(url: URI): PairingLink? = read(url.toString())

        /** Finds a link in a text: the link alone, as the system hands it over or a QR code holds it, or the lines `fr records pair` printed. */
        fun of(text: String): PairingLink? = inText.find(text)?.let { read(it.value) }

        private fun read(link: String): PairingLink? {
            val query = shape.matchEntire(link)?.groupValues?.get(1) ?: return null
            fun value(name: String): String? = query.split('&').firstOrNull { it.substringBefore('=') == name && '=' in it }
                // A plus is a plus here, not a form's space.
                ?.let { attempt { URLDecoder.decode(it.substringAfter('=').replace("+", "%2B"), "UTF-8") } }
            val address = value("hub")?.let(HubAddress::of) ?: return null
            return PairingLink(address, value("code")?.let(PairingCode::normalized) ?: return null)
        }
    }
}
