package org.fractonica.clock

import kotlinx.coroutines.delay
import org.fractonica.clock.fleet.FleetModel
import org.fractonica.instruments.Awake
import org.fractonica.instruments.DeviceReading
import org.fractonica.instruments.LiveInstrument
import org.fractonica.link.client.SyncEngine
import org.fractonica.link.records.get
import org.fractonica.testhub.StreamViewer
import org.fractonica.testhub.TestHub
import org.fractonica.testhub.eventually
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the app lends ends with what its hub allows (PHONE-1 stage A): the app's own models, a private hub, windows that watch, made
 * pictures and a tone. Nothing here opens a real camera or a real microphone.
 */
class PairingEndsTests : PairedAppTest() {
    private lateinit var phone: Phone
    private var viewers = emptyList<StreamViewer>()
    private val both = setOf(LiveInstrument.Back, LiveInstrument.Mic)
    private val client: String get() = phone.fleet.standing?.client.orEmpty()

    private suspend fun pair(hub: TestHub) {
        phone.give(hub)
        eventually("the app is a device") { phone.fleet.isDevice }
    }

    /** Both switched on, and a window of each that shows and hears something. */
    private suspend fun stream(hub: TestHub) {
        for (instrument in both) phone.live.setSwitch(true, of = instrument)
        val alias = phone.fleet.standing!!.alias!!
        val camera = teardown.closing(StreamViewer(hub, device = alias, instrument = "back"))
        val microphone = teardown.closing(StreamViewer(hub, device = alias, instrument = "mic", hears = true))
        viewers = listOf(camera, microphone)
        eventually("a picture and a sound come") { camera.seen.pictures > 3 && microphone.seen.samples > 9600 }
        assertEquals(both, phone.live.live.toSet())
        assertTrue("the screen stays on", Awake.Reason.Live in Awake.shared.reasons)
    }

    /** Nothing is lent any more: no switch, no live line, nothing kept, nothing sent. */
    private suspend fun nothingIsLent() {
        val live = phone.live
        eventually("the live line goes") { live.live.isEmpty() }
        eventually("the switches are off") { live.switches.isEmpty() }
        assertFalse(Awake.Reason.Live in Awake.shared.reasons)
        eventually("nothing is kept") { !FleetModel.folder(phone.journal)!!.resolve("lent.json").exists() }
        fun seen() = viewers.map { it.seen.pictures + it.seen.samples }
        val before = seen()
        delay(1000)
        assertEquals("the windows get nothing more", before, seen())
        // Nobody to lend to: DEVICE says so, and its switches cannot be turned.
        val reading = DeviceReading.read(live, isLent = phone.fleet.standing?.mayBeDevice == true)
        assertEquals("NOT PAIRED", reading.state)
        assertFalse(reading.lines.any { it.canSwitch })
    }

    @Test
    fun theHubRevokesTheAppWhileItIsLive() = onMain {
        val hub = startHub()
        phone = Phone()
        pair(hub)
        stream(hub)
        hub.ask("client_revoke", "id" to client)
        nothingIsLent()
        assertEquals(SyncEngine.State.Revoked, phone.journal.status.state)
        assertFalse(phone.fleet.isDevice)
        eventually("the windows wait") { viewers.all { it.seen.said.last() == "waiting offline" } }
        // Paired anew it is a device again, and lends nothing by itself.
        pair(hub)
        assertTrue(phone.live.switches.isEmpty())
        stream(hub)
    }

    @Test
    fun theHubTakesTheRightToBeADeviceWhileItIsLive() = onMain {
        val hub = startHub()
        phone = Phone()
        pair(hub)
        stream(hub)
        hub.ask("client_update", "id" to client, "scopes" to listOf("read", "write", "search", "devices"))
        nothingIsLent()
        assertEquals(false, phone.fleet.standing?.mayBeDevice)
        assertTrue("it still sees the boards", phone.fleet.showsTab)
        // Given back, it is a device again as soon as the hub is asked (Sync now).
        hub.ask("client_update", "id" to client, "scopes" to listOf("read", "write", "search", "devices", "node"))
        phone.fleet.askAgain()
        eventually("it is a device again") { phone.fleet.isDevice }
        assertTrue(phone.live.switches.isEmpty())
    }

    @Test
    fun unpairedInTheAppWhileItIsLive() = onMain {
        val hub = startHub()
        phone = Phone()
        pair(hub)
        stream(hub)
        phone.journal.unpair()
        nothingIsLent()
        assertFalse(phone.fleet.isDevice)
    }

    /**
     * PAIR ANEW with the same hub keeps the client: what was lent goes on. Only what the new code allows is another matter.
     */
    @Test
    fun pairedAnewWithTheSameHubWhileItIsLive() = onMain {
        val hub = startHub()
        phone = Phone()
        pair(hub)
        stream(hub)
        val before = client
        pair(hub)
        assertEquals(before, client)
        assertEquals(both, phone.live.switches)
        val seen = viewers[0].seen.pictures
        eventually("pictures go on") { viewers[0].seen.pictures > seen + 10 }
        // A code that allows the journal only.
        phone.give(hub, scopes = listOf("read", "write"))
        nothingIsLent()
        assertFalse(phone.fleet.showsTab)
        assertFalse(phone.fleet.isDevice)
    }

    /** PAIR ANEW with another one: the node leaves the one hub for the other. */
    @Test
    fun pairedWithAnotherHubWhileItIsLive() = onMain {
        val one = startHub()
        val other = startHub()
        phone = Phone()
        pair(one)
        stream(one)
        val before = client
        phone.give(other)
        eventually("nothing is lent") { phone.live.switches.isEmpty() && phone.live.live.isEmpty() }
        eventually("the other hub knows it") { phone.fleet.standing?.let { it.client != before && it.alias != null } ?: false }
        val alias = phone.fleet.standing!!.alias!!
        eventually("it is a device of the other hub") { other.ask("device_get", "device" to alias)["presence"]?.string == "online" }
        stream(other)
    }
}
