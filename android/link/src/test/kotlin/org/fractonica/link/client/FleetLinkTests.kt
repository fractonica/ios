package org.fractonica.link.client

import kotlinx.coroutines.runBlocking
import org.fractonica.link.records.jsonOf
import org.fractonica.testhub.Teardown
import org.fractonica.testhub.TestHub
import org.fractonica.testhub.eventually
import org.fractonica.testhub.temporaryFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/** The live link against a private hub. */
class FleetLinkTests {
    @get:Rule
    val teardown = Teardown()

    private val block = NodeBlock(deviceID = "02a0b1c2d3e4", board = "android-phone", profile = "fractonica")

    /** A hub that has a network: a client can be a device only of such a one. */
    private fun hub(): TestHub = teardown.closing(TestHub()).also { it.op("network_set", jsonOf("ssid" to "test-net")) }

    private fun link(api: HubAPI?, catalog: File? = null): FleetLink = FleetLink(catalog) { api }.also { teardown.add { it.stop() } }

    private suspend fun FleetLink.becomes(state: FleetLink.State, within: Double = 15.0) = eventually("the link is $state", within) { status.state == state }

    @Test
    fun pairingAsADevice() = runBlocking {
        val hub = hub()
        val pairing = HubAPI(hub.address).pair(PairingCode.normalized(hub.pairingCode())!!, "Test Phone", platform = "test", device = "d1", node = block)
        val node = pairing.node!!
        assertEquals(block.deviceID, node.deviceID)
        assertEquals("test-phone", node.alias)
        assertTrue(node.address > 0)
        assertNull(pairing.nodeError)
        assertTrue("devices" in pairing.client.scopes)
        val api = HubAPI(hub.address, pairing.token)
        assertEquals("the same block answers the same device", node.address, api.enrol(block).address)
        assertEquals(block.deviceID, api.me().node?.deviceID)
        api.leaveFleet()
        assertNull(api.me().node)
    }

    @Test
    fun aHubWithoutANetworkPairsAllTheSame() = runBlocking {
        val hub = teardown.closing(TestHub())
        val pairing = HubAPI(hub.address).pair(PairingCode.normalized(hub.pairingCode())!!, "Test Phone", platform = "test", device = "d1", node = block)
        assertNull(pairing.node)
        assertFalse(pairing.nodeError!!.message.isEmpty())
        assertEquals(0, HubAPI(hub.address, pairing.token).changes(after = 0).changes.size)
    }

    @Test
    fun theLinkShowsTheFleetAndWhatChanges() = runBlocking {
        val hub = hub()
        val folder = temporaryFolder("fx-fleet")
        teardown.add { folder.deleteRecursively() }
        val catalog = folder.resolve("catalog.json")
        val api = hub.otherClient(name = "Watcher", scopes = listOf("read", "devices", "node")).api
        api.enrol(block)
        val link = link(api, catalog)
        link.start()
        link.becomes(FleetLink.State.Open)
        eventually("the catalog comes") { link.status.fleet.catalog != null }
        val fleet = link.status.fleet
        assertEquals(listOf(block.deviceID), fleet.list.map { it.id })
        assertFalse("it is enrolled and was never started", fleet.list.first().isHere)
        assertTrue(fleet.may("identify", "fr.node"))
        assertFalse(fleet.may("reboot", "fr.node"))
        assertNotNull(fleet.catalog?.capabilities?.get("fr.led")?.command("set"))
        // A board that is away: the hub's own word, at once.
        val answer = link.send("identify", to = "node", of = block.deviceID)
        assertFalse(answer.ok)
        assertEquals("offline", answer.status)
        assertEquals("forbidden", link.send("reboot", to = "node", of = block.deviceID).status)
        // A new name arrives by itself.
        hub.op("device_update", jsonOf("device" to block.deviceID, "alias" to "renamed"))
        eventually("the new name") { link.status.fleet.list.firstOrNull()?.alias == "renamed" }
        // The catalog is kept: another link has it before it asks.
        assertTrue(catalog.exists())
        val second = link(api, catalog)
        second.start()
        second.becomes(FleetLink.State.Open)
        assertEquals(fleet.catalog, second.status.fleet.catalog)
        // The page of the hub as this device's screen carries its own key, not the token.
        val screen = api.screen()
        assertEquals(hub.clientPort, screen.port)
        assertTrue("$screen", screen.fragment!!.startsWith("screen=") && api.token!! !in "$screen")
        // Unpaired, nothing is left of the boards.
        second.forgetFleet()
        assertEquals(FleetLink.Status(), second.status)
        assertFalse(catalog.exists())
    }

    @Test
    fun aClientWithoutTheRightIsRefusedAndNotTriedAgain() = runBlocking {
        val hub = hub()
        val (api, id) = hub.otherClient(name = "Reader", scopes = listOf("read"))
        val link = link(api)
        link.start()
        link.becomes(FleetLink.State.Refused)
        assertEquals("an op without the scope", 403, assertThrows(HubError::class.java) { runBlocking { api.op("device_list") } }.status)
        // Given the right on the hub, a new start opens it.
        hub.op("client_update", jsonOf("id" to id, "scopes" to listOf("read", "devices")))
        link.start()
        link.becomes(FleetLink.State.Open)
        // Taken away again: the hub ends the link.
        hub.op("client_revoke", jsonOf("id" to id))
        link.becomes(FleetLink.State.Refused)
        assertEquals("away", link.send("identify", to = "node", of = "x").status)
    }

    @Test
    fun aHubThatGoesAndComesBack() = runBlocking {
        val first = hub()
        val link = link(first.otherClient(name = "Watcher", scopes = listOf("devices")).api)
        link.start()
        link.becomes(FleetLink.State.Open)
        first.stop()
        link.becomes(FleetLink.State.Away)
        assertEquals("nothing is kept to be sent later", "away", link.send("identify", to = "node", of = "x").status)
        teardown.closing(TestHub(home = first.home, port = first.clientPort))
        link.becomes(FleetLink.State.Open, within = 20.0)
        link.stop()
        assertEquals(FleetLink.State.Closed, link.status.state)
    }

    @Test
    fun noHubNoLink() = runBlocking {
        val link = link(null)
        link.start()
        link.becomes(FleetLink.State.Unpaired)
    }
}
