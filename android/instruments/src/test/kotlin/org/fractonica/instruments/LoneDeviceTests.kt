package org.fractonica.instruments

import kotlinx.coroutines.delay
import org.fractonica.link.client.HubError
import org.fractonica.link.client.HubLink
import org.fractonica.link.client.MemoryVault
import org.fractonica.link.client.NodeBlock
import org.fractonica.link.client.PairingCode
import org.fractonica.testhub.eventually
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * The model of the small app Fractonica Device (docs/design/device-app.md): its own pairing, kept without a record store, and
 * the device it is. The tone and the measurements are made; the pictures need Android's encoder, and are not looked at here.
 */
class LoneDeviceTests : LoneDeviceTest() {
    private val client: String get() = app.pairing.link?.client ?: ""
    private val files: List<String> get() = home.walk().filter { it.isFile }.map { it.name }.toList()
    private val isAwake: Boolean get() = Awake.Reason.Device in Awake.shared.reasons

    /** Nothing of a pairing is left on the device but its id among the devices. */
    private suspend fun isForgotten(of: String) {
        assertNull(app.pairing.link)
        assertNull(vault.token(of))
        eventually("it is no device") { !app.device.isDevice && app.live.live.isEmpty() }
        assertTrue(app.live.switches.isEmpty())
        assertNull(app.device.standing)
        for (name in listOf("link.json", "standing.json", "lent.json")) assertFalse(name, name in files)
        assertFalse(isAwake)
    }

    @Test
    fun pairedItIsADeviceThatLendsOnlyWhatIsHarmless() = atAHub {
        assertNull(app.pairing.link)
        assertFalse("an app that is no device lets the screen go dark", isAwake)
        pair()
        val alias = isDevice()
        assertEquals("the code is used and gone", PairingDraft(), app.pairing.draft)
        assertTrue(isAwake)
        val said = ask("device_get", "device" to alias).text
        assertTrue(said, LoneDevice.profile in said)
        assertEquals(LiveInstrument.harmless + LiveInstrument.Screen, app.live.switches)
        // The link is kept in a file, the token is not in it, nor in any other.
        val token = vault.token(app.pairing.link!!.hub)!!
        assertTrue("link.json" in files)
        for (file in home.walk().filter { it.isFile }) assertFalse("${file.name} holds the token", token in file.readText(Charsets.ISO_8859_1))
    }

    @Test
    fun itComesBackByItself() = atAHub {
        pair()
        val alias = isDevice()
        val id = app.device.deviceID
        val link = app.pairing.link
        app.live.setSwitch(true, of = LiveInstrument.Mic)
        val switches = app.live.switches
        close(app)
        app = launch()
        assertEquals(link, app.pairing.link)
        assertEquals(alias, isDevice())
        assertEquals(id, app.device.deviceID)
        assertEquals("a switch stays as it was left", switches, app.live.switches)
        // A copy of its files alone, as a phone set up from a backup has them, is not the device.
        close(app)
        vault = MemoryVault()
        app = launch()
        assertNull(app.pairing.link)
    }

    @Test
    fun itsMicrophoneIsHeardAndStopped() = atAHub {
        pair()
        isDevice()
        app.live.setSwitch(true, of = LiveInstrument.Mic)
        val viewer = watch("mic", hears = true)
        eventually("a sound comes") { viewer.seen.samples > 8000 }
        assertEquals(listOf(LiveInstrument.Mic), app.live.live)
        app.live.stop()
        eventually("nothing is live") { app.live.live.isEmpty() }
        assertTrue("STOP ends what streams, not the leave to", LiveInstrument.Mic in app.live.switches)
        assertTrue(app.device.isDevice)
    }

    @Test
    fun forgettingTellsTheHub() = atAHub {
        pair()
        isDevice()
        app.live.setSwitch(true, of = LiveInstrument.Mic)
        val link = app.pairing.link!!
        val api = app.pairing.api()!!
        app.pairing.forget()
        isForgotten(of = link.hub)
        assertNull("the hub knows: nothing to say", app.pairing.ending)
        try {
            api.me()
            fail("the hub still knows the token")
        } catch (error: HubError) {
            assertTrue(error.isUnauthorized)
        }
    }

    @Test
    fun forgottenWhileTheHubIsAway() = atAHub {
        pair()
        isDevice()
        val link = app.pairing.link!!
        hub.stop()
        app.pairing.forget()
        isForgotten(of = link.hub)
        assertEquals("${link.name} could not be told. It goes on listing this device until you remove it there.", app.pairing.ending)
    }

    @Test
    fun theHubRemovesIt() = atAHub {
        pair()
        isDevice()
        app.live.setSwitch(true, of = LiveInstrument.Mic)
        val viewer = watch("mic", hears = true)
        eventually("a sound comes") { viewer.seen.samples > 0 }
        val link = app.pairing.link!!
        ask("client_revoke", "id" to client)
        eventually("it notices") { app.pairing.link == null }
        isForgotten(of = link.hub)
        assertEquals("${link.name} removed this device. To use it there again, pair it again.", app.pairing.ending)
        val heard = viewer.seen.samples
        delay(1000)
        assertEquals("the window gets nothing more", heard, viewer.seen.samples)
        // Paired anew it is a device again, lends what it lends at first, and the page has nothing old to say.
        pair()
        isDevice()
        assertNull(app.pairing.ending)
        assertFalse(LiveInstrument.Mic in app.live.switches)
    }

    @Test
    fun aCodeThatDoesNotLetItBeADevice() = atAHub {
        pair(scopes = listOf("read"))
        eventually("the hub says what it may do") { app.device.standing != null }
        assertEquals(false, app.device.standing?.mayBeDevice)
        assertFalse(app.device.isDevice)
        // Nobody to lend to: it says so, and its switches cannot be turned.
        val reading = DeviceReading.read(app.live, isLent = app.device.standing?.mayBeDevice == true)
        assertEquals("NOT PAIRED", reading.state)
        assertFalse(reading.lines.any { it.canSwitch })
        // Given the right, it is a device when the app comes to the front again.
        ask("client_update", "id" to client, "scopes" to listOf("node"))
        app.rest()
        app.activate()
        isDevice()
    }

    /** The right goes while something is live: seen at once, though the app stays in front. */
    @Test
    fun theRightIsTakenWhileItIsLive() = atAHub {
        pair()
        isDevice()
        app.live.setSwitch(true, of = LiveInstrument.Mic)
        val viewer = watch("mic", hears = true)
        eventually("a sound comes") { viewer.seen.samples > 0 }
        ask("client_update", "id" to client, "scopes" to listOf("read"))
        eventually("nothing is lent") { app.live.live.isEmpty() && app.live.switches.isEmpty() }
        assertEquals(false, app.device.standing?.mayBeDevice)
        assertNotNull("it stays paired", app.pairing.link)
        // Given back, it is a device again as soon as the hub is asked.
        ask("client_update", "id" to client, "scopes" to listOf("node"))
        app.device.askAgain()
        isDevice()
        assertFalse(LiveInstrument.Mic in app.live.switches)
    }

    /** Paired anew with another hub, the node leaves the one for the other. */
    @Test
    fun pairedWithAnotherHub() = atAHub {
        pair()
        isDevice()
        app.live.setSwitch(true, of = LiveInstrument.Mic)
        val before = app.pairing.link!!
        hub = teardown.closing(org.fractonica.testhub.TestHub())
        ask("network_set", "ssid" to "test-net")
        pair()
        assertNotEquals(before.hub, app.pairing.link!!.hub)
        eventually("the other hub knows it") {
            app.device.isDevice && app.device.standing?.let { it.client != before.client && it.alias != null } == true
        }
        eventually("it is there") { ask("device_get", "device" to app.device.standing!!.alias!!)["presence"]?.string == "online" }
        assertFalse("the switches were given to the one before", LiveInstrument.Mic in app.live.switches)
    }

    @Test
    fun whatIsWrongWithTheFormIsSaid() = atAHub {
        app.pairing.draft = PairingDraft(hub.address.description, "nothing")
        app.pairing.pair()
        assertEquals("A code is 8 letters and digits", app.pairing.draft.problem)
        app.pairing.typed(code = "ABCD-EFGH")
        app.pairing.pair()
        assertEquals("The hub does not know this code: wrong, used or too old", app.pairing.draft.problem)
        assertFalse(app.pairing.draft.isBusy)
        app.pairing.typed(address = "http://127.0.0.1:9")
        app.pairing.pair()
        assertEquals("No hub answered at this address", app.pairing.draft.problem)
        assertNull(app.pairing.link)
        assertFalse("link.json" in files)
        // A pasted link fills the form and pairs nothing.
        val code = code()
        app.pairing.typed(code = "ABCD")
        assertEquals("ABCD", app.pairing.draft.code)
        app.pairing.typed(code = "fractonica://pair?hub=${hub.address.description}&code=$code")
        assertEquals(PairingCode.normalized(code), PairingCode.normalized(app.pairing.draft.code))
        assertEquals(hub.address.description, app.pairing.draft.address)
        assertNull(app.pairing.link)
    }

    /** Both apps may be on one phone: the hub has two devices then (D5). */
    @Test
    fun theBigAppBesideItIsAnotherDevice() = atAHub {
        pair()
        isDevice()
        val other = MemoryVault()
        val (link) = HubLink.pair(hub.address, code(), name = "Old phone", platform = "test", vault = other)
        val enrolled = link.api(other)!!.enrol(NodeBlock(other.nodeID(), ThisDevice.board, "fractonica"))
        assertNotEquals(enrolled.alias, app.device.standing?.alias)
        assertNotEquals(link.client, app.pairing.link?.client)
        assertTrue("the first goes on being there", app.device.isDevice)
    }
}
