package org.fractonica.link.client

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.fractonica.link.records.jsonOf
import org.fractonica.testhub.Teardown
import org.fractonica.testhub.TestHub
import org.fractonica.testhub.eventually
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

/** The way to a camera through a private hub, as far as it goes with no board there. With a device that sends: `:node`. */
class StreamLinkTests {
    @get:Rule
    val teardown = Teardown()

    private val block = NodeBlock(deviceID = "02a0b1c2d3e4", board = "android-phone", profile = "fractonica")
    private val events = CopyOnWriteArrayList<StreamEvent>()

    private fun hub(): TestHub = teardown.closing(TestHub()).also { it.op("network_set", jsonOf("ssid" to "test-net")) }

    private fun link(api: HubAPI?): StreamLink =
        StreamLink(device = block.deviceID, instrument = "cam", api = { api }, events = events::add).also { teardown.add { it.stop() } }

    @Test
    fun aDeviceThatIsAwayIsWaitedForAlsoAcrossAHubsRestart() = runBlocking {
        val hub = hub()
        val api = hub.otherClient(scopes = listOf("devices", "node")).api
        api.enrol(block)
        val link = link(api)
        link.start()
        eventually("the hub waits for the device") { events.any { it is StreamEvent.Waiting } }
        assertEquals(listOf(StreamEvent.Welcome(null), StreamEvent.Waiting("offline", null)), events.map { if (it is StreamEvent.Waiting) it.copy(message = null) else it })
        hub.stop()
        eventually("the way is lost") { events.last() is StreamEvent.Lost }
        events.clear()
        teardown.closing(TestHub(home = hub.home, port = hub.clientPort))
        eventually("it is opened again by itself", within = 20.0) { events.any { it is StreamEvent.Waiting } }
        // Stopped, nothing more is told.
        link.stop()
        events.clear()
        hub.stop()
        delay(500)
        assertEquals(emptyList<StreamEvent>(), events.toList())
    }

    @Test
    fun whoMayNotWatchIsToldOnce() = runBlocking {
        val hub = hub()
        link(hub.otherClient(scopes = listOf("read")).api).start()
        eventually("the hub refuses") { events.isNotEmpty() }
        delay(1000)
        val refused = events.single() as StreamEvent.Refused
        assertTrue("$refused", refused.code in 4400..4409 && !refused.message.isNullOrEmpty())
    }

    @Test
    fun noHubNoStream() = runBlocking {
        link(null).start()
        eventually("it says so") { events.toList() == listOf(StreamEvent.Unpaired) }
    }
}
