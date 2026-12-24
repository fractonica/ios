package org.fractonica.instruments

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.annotation.RequiresApi
import java.net.InetAddress
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.fractonica.link.attempt
import org.fractonica.link.client.NearbyService
import org.fractonica.link.client.ServiceSource

/** The services Android's own resolver sees on the local network. */
class NsdSource(context: Context) : ServiceSource {
    private val context = context.applicationContext

    override fun services(type: String): Flow<List<NearbyService>> = callbackFlow {
        val manager = context.getSystemService(NsdManager::class.java)
        if (manager == null) {
            close()
            return@callbackFlow
        }
        // Some phones let no answer of the network's through while nobody holds this.
        val wifi = context.getSystemService(WifiManager::class.java)
        val lock = wifi?.createMulticastLock("org.fractonica.nearby")?.apply { setReferenceCounted(false) }
        attempt { lock?.acquire() }

        val sight = if (Build.VERSION.SDK_INT >= 34) Watching(manager, context.mainExecutor, this) else Asking(manager, this)
        val discovery = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(service: NsdServiceInfo) = on { sight.came(service) }
            override fun onServiceLost(service: NsdServiceInfo) = on { sight.went(service.serviceName) }
            override fun onStartDiscoveryFailed(type: String, error: Int) {
                close()
            }

            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onStopDiscoveryFailed(type: String, error: Int) = Unit
            private fun on(told: () -> Unit) {
                launch { told() }
            }
        }
        manager.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, discovery)
        awaitClose {
            // It throws for one that never began.
            attempt { manager.stopServiceDiscovery(discovery) }
            sight.end()
            attempt { lock?.release() }
        }
    }.conflate().flowOn(Dispatchers.Main)

    /** What is in sight. On the main thread. */
    private abstract class Sight(private val out: ProducerScope<List<NearbyService>>) {
        private val known = LinkedHashMap<String, NearbyService>()

        abstract fun came(service: NsdServiceInfo)
        abstract fun end()

        open fun went(name: String) {
            if (known.remove(name) != null) tell()
        }

        /** [name]: as it was found. A resolved one is called so too, but not on every phone. */
        fun took(name: String, info: NsdServiceInfo) {
            val service = NearbyService(name, info.attributes.mapValues { (_, value) -> value?.decodeToString() ?: "" }, addresses(info), info.port)
            if (known.put(name, service) != service) tell()
        }

        private fun tell() {
            out.trySend(known.values.toList())
        }

        private fun addresses(info: NsdServiceInfo): List<InetAddress> =
            @Suppress("DEPRECATION")
            if (Build.VERSION.SDK_INT >= 34) info.hostAddresses else listOfNotNull(info.host)
    }

    /** From Android 14 on the system tells of each service by itself, as long as someone listens. */
    @RequiresApi(34)
    private class Watching(private val manager: NsdManager, private val main: Executor, out: ProducerScope<List<NearbyService>>) : Sight(out) {
        private val listeners = HashMap<String, NsdManager.ServiceInfoCallback>()

        override fun came(service: NsdServiceInfo) {
            val name = service.serviceName
            if (name in listeners) return
            val listener = object : NsdManager.ServiceInfoCallback {
                override fun onServiceUpdated(info: NsdServiceInfo) {
                    if (listeners[name] === this) took(name, info)
                }

                override fun onServiceInfoCallbackRegistrationFailed(error: Int) {
                    listeners.remove(name, this)
                }

                override fun onServiceLost() = Unit
                override fun onServiceInfoCallbackUnregistered() = Unit
            }
            listeners[name] = listener
            manager.registerServiceInfoCallback(service, main, listener)
        }

        override fun went(name: String) {
            listeners.remove(name)?.let(::leave)
            super.went(name)
        }

        override fun end() {
            listeners.values.forEach(::leave)
            listeners.clear()
        }

        private fun leave(listener: NsdManager.ServiceInfoCallback) {
            attempt { manager.unregisterServiceInfoCallback(listener) }
        }
    }

    /** Before that it is asked for each, and answers one question at a time. */
    private class Asking(private val manager: NsdManager, private val out: ProducerScope<List<NearbyService>>) : Sight(out) {
        private val turn = Mutex()
        private val asking = HashMap<String, Job>()

        override fun came(service: NsdServiceInfo) {
            val name = service.serviceName
            asking.remove(name)?.cancel()
            asking[name] = out.launch {
                var wait = 1
                while (true) {
                    val info = turn.withLock { resolve(service) }
                    if (info != null) return@launch took(name, info)
                    delay(wait.seconds)
                    wait = minOf(wait * 2, 15)
                }
            }
        }

        private suspend fun resolve(service: NsdServiceInfo): NsdServiceInfo? = suspendCancellableCoroutine { answer ->
            @Suppress("DEPRECATION")
            manager.resolveService(service, object : NsdManager.ResolveListener {
                override fun onResolveFailed(service: NsdServiceInfo, error: Int) = say(null)
                override fun onServiceResolved(service: NsdServiceInfo) = say(service)
                private fun say(info: NsdServiceInfo?) {
                    if (answer.isActive) answer.resume(info)
                }
            })
        }

        override fun went(name: String) {
            asking.remove(name)?.cancel()
            super.went(name)
        }

        /** The questions end with the scope they are asked in. */
        override fun end() = asking.clear()
    }
}
