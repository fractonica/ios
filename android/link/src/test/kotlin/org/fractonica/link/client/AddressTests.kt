package org.fractonica.link.client

import org.fractonica.testhub.Teardown
import org.fractonica.testhub.temporaryFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.net.URI
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.util.UUID

/** Addresses, codes and links as people type and paste them (spec 13 §13.1, §13.3). */
class AddressTests {
    @get:Rule
    val teardown = Teardown()

    @Test
    fun addressesAsTyped() {
        val typed = mapOf(
            "192.0.2.10" to "http://192.0.2.10:7424",
            " mac.local:7424/ " to "http://mac.local:7424",
            "http://192.0.2.10:9000/v1/" to "http://192.0.2.10:9000",
            "HTTP://Example.org/v1" to "http://Example.org:7424",
            "https://hub.example.org" to "https://hub.example.org",
            "https://example.org/hub/v1" to "https://example.org/hub",
            "http://[::1]:7424" to "http://[::1]:7424",
            "http://user:secret@host:1?x=1#y" to "http://host:1",
        )
        for ((text, address) in typed) assertEquals(text, address, HubAddress.of(text)?.description)
        for (bad in listOf("", "   ", "ftp://host", "http://", "two words", "fractonica://pair?hub=x", "host:0", "host:70000", "host:port", "http://[::1")) {
            assertNull(bad, HubAddress.of(bad))
        }
        val address = HubAddress.of("https://example.org/hub")!!
        assertEquals("https://example.org/hub/v1/changes?after=0&wait=25", address.endpoint("v1/changes", "after" to "0", "wait" to "25").toString())
        assertEquals("http://10.0.0.1:7424/v1", HubAddress.of("10.0.0.1")!!.endpoint("v1").toString())
        assertEquals(HubAddress.of("10.0.0.1"), HubAddress.of("http://10.0.0.1:7424/"))
    }

    @Test
    fun codes() {
        assertEquals("7VJK32PX", PairingCode.normalized("7vjk-32px"))
        assertEquals("7VJK32PX", PairingCode.normalized(" 7VJK 32PX\n"))
        assertEquals("7VJK-32PX", PairingCode.shown("7vjk32px"))
        val bad = listOf("", "7VJK-32P", "7VJK-32PXX", "7VJK-32P0", "7VJK-32PI", "7VJK-32PL", "7VJK-32PO", "7VJK-32PU", "7VJK-32P1", "7VJK_32PX")
        for (code in bad) assertNull(code, PairingCode.normalized(code))
        assertEquals("nonsense", PairingCode.shown("nonsense"))
    }

    @Test
    fun links() {
        // The spec's own example.
        val link = PairingLink.of(URI("fractonica://pair?hub=http%3A%2F%2F192.0.2.10%3A7424&code=7VJK-32PX"))!!
        assertEquals("http://192.0.2.10:7424", link.address.description)
        assertEquals("7VJK32PX", link.code)
        // Parameters it does not know are ignored.
        assertEquals(link, PairingLink.of(URI("FRACTONICA://PAIR?later=1&code=7vjk32px&hub=192.0.2.10")))
        assertEquals(link, PairingLink.of("fractonica://pair?hub=http%3A%2F%2F192.0.2.10%3A7424&code=7VJK-32PX"))
        // What `fr records pair` prints, pasted whole.
        val pasted = "code 7VJK-32PX (good for 10 min)\n  hub  http://192.0.2.10:7424\n" +
            "  link fractonica://pair?hub=http%3A%2F%2F192.0.2.10%3A7424&code=7VJK-32PX\n"
        assertEquals(link, PairingLink.of(pasted))
        val bad = listOf(
            "fractonica://pair?hub=http%3A%2F%2F192.0.2.10", "fractonica://pair?code=7VJK-32PX", "fractonica://other?hub=a&code=7VJK-32PX",
            "https://pair?hub=a&code=7VJK-32PX", "fractonica://pair?hub=a&code=short", "fractonica://pair", "fractonica://pair?hub=%&code=7VJK-32PX",
        )
        for (text in bad) assertNull(text, PairingLink.of(text))
        assertNull(PairingLink.of("no link here"))
    }

    @Test
    fun vaults() {
        val memory = MemoryVault()
        assertNull(memory.read("token.h_1"))
        memory.setToken("fxh_secret", hub = "h_1")
        assertEquals("fxh_secret", memory.token("h_1"))
        val device = memory.deviceID()
        assertEquals(device, memory.deviceID()) // made once
        assertEquals(device, UUID.fromString(device).toString())
        memory.setToken(null, hub = "h_1")
        assertNull(memory.token("h_1"))

        val folder = temporaryFolder("fx-vault")
        teardown.add { folder.deleteRecursively() }
        val file = FileVault(folder.resolve("deep/link.json"))
        assertEquals(VaultPlace.File, file.place)
        assertNull(file.read("a"))
        file.write("1", name = "a")
        file.write("2", name = "b")
        file.write(null, name = "a")
        assertNull(FileVault(file.url).read("a"))
        assertEquals("2", FileVault(file.url).read("b"))
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file.url.toPath())))
        assertEquals(listOf("link.json"), file.url.parentFile.list()?.toList())
    }

    @Test
    fun aNodeIDIsMadeUpAndKept() {
        val vault = MemoryVault()
        val id = vault.nodeID()
        assertEquals(id, vault.nodeID())
        assertTrue("locally administered, not a group: $id", Regex("[0-9a-f][26ae][0-9a-f]{10}").matches(id))
        assertNotEquals(id, MemoryVault().nodeID())
    }
}
