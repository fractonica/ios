package org.fractonica.link.client

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.fractonica.testhub.Teardown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket

/**
 * What a hub's advert becomes, and the address found for it. The network is a list the test gives: the system's own resolver is the
 * app's to bring ([ServiceSource]).
 */
class BrowserTests {
    @get:Rule
    val teardown = Teardown()

    private class Network(vararg val sights: List<NearbyService>) : ServiceSource {
        var asked: String? = null

        override fun services(type: String): Flow<List<NearbyService>> {
            asked = type
            return flowOf(*sights)
        }
    }

    private val loopback = InetAddress.getByName("127.0.0.1")
    private val text = mapOf("path" to "/v1", "hub" to "h_test", "name" to "lab")

    @Test
    fun hubsAreNamedByTheirAdvertsAndSorted() = runBlocking {
        val lab = NearbyService("fractonica-hub", text, listOf(loopback), 7424)
        val bare = NearbyService("attic", port = 7430)
        val network = Network(emptyList(), listOf(lab), listOf(lab, bare), listOf(bare, lab), listOf(bare))
        val seen = HubBrowser(network).hubs().toList()
        assertEquals("_fractonica-hub._tcp", network.asked)
        val found = NearbyHub(name = "lab", hub = "h_test", service = "fractonica-hub", addresses = listOf(loopback), port = 7424)
        // An advert that says no name of the hub shows its own.
        val other = NearbyHub(name = "attic", hub = null, service = "attic", port = 7430)
        assertEquals("the same two in another order are no news", listOf(emptyList(), listOf(found), listOf(other, found), listOf(other)), seen)
        assertEquals("fractonica-hub", found.id)
    }

    @Test
    fun theAddressThatAnswersIsTaken() = runBlocking {
        val server = teardown.closing(ServerSocket(0, 5, loopback))
        val closed = ServerSocket(0, 5, loopback).use { it.localPort }
        val browser = HubBrowser(Network())
        val hub = NearbyHub(name = "lab", service = "lab", addresses = listOf(InetAddress.getByName("::1"), loopback), port = server.localPort)
        assertEquals("http://127.0.0.1:${server.localPort}", browser.address(hub)?.description)
        assertNull("nobody listens there", browser.address(hub.copy(port = closed)))
        assertNull("it was never resolved", browser.address(hub.copy(addresses = emptyList())))
        assertNull("no time left to ask", browser.address(hub, timeout = 0.0))
    }

    @Test
    fun addressesFromTheNetworkAreWritable() {
        assertEquals("http://192.0.2.10:7424", HubBrowser.address(InetAddress.getByName("192.0.2.10"), port = 7424)?.description)
        assertEquals("http://[fe80::1]:7424", HubBrowser.address(InetAddress.getByName("fe80::1%1"), port = 7424)?.description)
        assertEquals("http://[2001:db8::5]:9000", HubBrowser.address(InetAddress.getByName("2001:db8:0:0:0:0:0:5"), port = 9000)?.description)
    }
}
