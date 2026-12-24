package org.fractonica.link.client

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import org.fractonica.link.Tick
import java.io.IOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/**
 * A service of the local network as the system's resolver told it: Android's `NsdServiceInfo`, whole.
 */
data class NearbyService(
    /** The advert's own name on the network (`serviceName`). */
    val name: String,
    /** What its TXT record says (`attributes`), read as UTF-8; a key without a value is `""`. */
    val text: Map<String, String> = emptyMap(),
    /** Every address it was resolved to (`hostAddresses`, or the one `host` before Android 14). */
    val addresses: List<InetAddress> = emptyList(),
    val port: Int,
)

/**
 * Where [HubBrowser] sees the network. The app gives it, over `NsdManager`:
 *
 * - [services] discovers services of a type (`_fractonica-hub._tcp`, without a domain) from the moment it is collected until it
 *   is let go (`callbackFlow`, `awaitClose { stopServiceDiscovery }`).
 * - It emits **the whole list** of the services in sight now, and again whenever one comes, goes, or is resolved to something else.
 *   A service is in the list once it is resolved, because its TXT record and addresses are known only then. Before Android 14
 *   `resolveService` does one service at a time: the source queues them, and tries one that failed again while it is in sight.
 * - The flow ends when the system cannot look around. It does not throw.
 *
 * Which services are hubs, their names and their order are not its business.
 */
interface ServiceSource {
    fun services(type: String): Flow<List<NearbyService>>
}

/** A hub seen on the local network (spec 13 §13.1, Discovery). */
data class NearbyHub(
    /** The hub's name, as its advert says it. */
    val name: String,
    /** The hub's record store id, when the advert carries it. */
    val hub: String? = null,
    /** The advert's own name on the network. */
    val service: String,
    /** Where it may answer: [HubBrowser.address] finds out which does. */
    val addresses: List<InetAddress> = emptyList(),
    val port: Int = HubAddress.defaultPort,
) {
    val id: String get() = service

    /** What an advert says of its hub. */
    constructor(service: NearbyService) : this(
        name = service.text["name"]?.ifEmpty { null } ?: service.name, hub = service.text["hub"], service = service.name,
        addresses = service.addresses, port = service.port,
    )
}

/**
 * Looks for hubs that advertise their client port with Bonjour. A hub started with `--no-advert`, and a test hub, is not found
 * this way: it is given by its address.
 */
class HubBrowser(private val source: ServiceSource, private val type: String = serviceType) {
    /** The hubs in sight now, and again whenever that changes. Looking stops when the flow is let go. */
    fun hubs(): Flow<List<NearbyHub>> = source.services(type)
        .map { services -> services.map(::NearbyHub).sortedWith(compareBy(NearbyHub::name, NearbyHub::service)) }
        .distinctUntilChanged()

    /** Finds the address a hub in sight answers at, by connecting to it. `null` when it does not answer within [timeout] seconds. */
    suspend fun address(of: NearbyHub, timeout: Double = 5.0): HubAddress? {
        val began = Tick.now
        // An IPv4 address where there is one: it can be written in a link as it is.
        for (address in of.addresses.sortedBy { it !is Inet4Address }) {
            val left = timeout - began.age
            if (left > 0 && answers(InetSocketAddress(address, of.port), left)) return address(address, of.port)
        }
        return null
    }

    private suspend fun answers(at: InetSocketAddress, seconds: Double): Boolean {
        val limit = (seconds * 1000).toLong().coerceAtLeast(1)
        return withTimeoutOrNull(limit) {
            runInterruptible(Dispatchers.IO) {
                try {
                    Socket().use { it.connect(at, limit.toInt()) }
                    true
                } catch (_: IOException) {
                    false
                }
            }
        } ?: false
    }

    companion object {
        const val serviceType: String = "_fractonica-hub._tcp"

        /** An address of the network as a hub's: it may carry its interface (`fe80::1%en0`), and a URL cannot. */
        internal fun address(host: InetAddress, port: Int): HubAddress? {
            val bare = host.hostAddress.orEmpty().substringBefore('%')
            // The hub's address writes an IPv6 address the short way.
            return HubAddress.of(if (host is Inet6Address) "http://[$bare]:$port" else "http://$bare:$port")?.let { HubAddress.of(it.url.toString()) }
        }
    }
}
