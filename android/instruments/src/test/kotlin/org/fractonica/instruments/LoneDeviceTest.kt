package org.fractonica.instruments

import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.fractonica.link.client.MemoryVault
import org.fractonica.link.records.JSONObject
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.jsonOf
import org.fractonica.testhub.StreamViewer
import org.fractonica.testhub.TestHub
import org.fractonica.testhub.eventually
import org.fractonica.testhub.temporaryFolder
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull

/** The small app's model at a private hub: with everything a phone may lend, all of it made ([MadeDevices]). */
abstract class LoneDeviceTest : ModelTest() {
    protected lateinit var hub: TestHub
    protected val home: File = temporaryFolder("fx-lone")
    protected var vault = MemoryVault()
    protected lateinit var app: LoneDevice

    protected fun atAHub(body: suspend CoroutineScope.() -> Unit) = test {
        teardown.add { home.deleteRecursively() }
        hub = teardown.closing(TestHub())
        ask("network_set", "ssid" to "test-net")
        app = launch()
        after {
            close(app)
            assertFalse(Awake.Reason.Device in Awake.shared.reasons)
        }
        body()
    }

    /** The app as it is at launch: it looks for no hub on the network. */
    protected fun launch(): LoneDevice = LoneDevice(home, vault, LiveSource.Made, LiveTable.phone, looks = false, scope).also { it.activate() }

    /** The program ends; what it keeps stays. */
    protected fun close(app: LoneDevice) {
        app.rest()
        app.device.quit()
    }

    /** One of the hub's ops. The app goes on meanwhile: the hub may wait for its answer. */
    protected suspend fun ask(op: String, vararg input: Pair<String, Any>): JSONValue = withContext(Dispatchers.IO) { hub.op(op, jsonOf(*input)) }

    protected suspend fun code(scopes: List<String>? = null): String = withContext(Dispatchers.IO) { hub.pairingCode("Old phone", scopes) }

    protected suspend fun pair(scopes: List<String>? = null) {
        app.pairing.draft = PairingDraft(hub.address.description, code(scopes))
        app.pairing.pair()
        assertNull(app.pairing.draft.problem)
    }

    /** Its name there, once it is a device. */
    protected suspend fun isDevice(): String {
        eventually("the app is a device") { app.device.isDevice }
        return app.device.standing!!.alias!!
    }

    protected fun watch(instrument: String, hears: Boolean = false, measures: Boolean = false, start: JSONObject = JSONObject()): StreamViewer =
        teardown.closing(StreamViewer(hub, app.device.standing!!.alias!!, instrument, hears, measures, start))
}
