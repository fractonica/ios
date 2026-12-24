package org.fractonica.instruments

import androidx.test.platform.app.InstrumentationRegistry
import java.security.KeyStore
import org.fractonica.link.client.VaultPlace
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The vault sealed by the Keystore, on a phone or an emulator. */
class VaultTests {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val service = "org.fractonica.test-vault"
    private val file = context.noBackupFilesDir.resolve("$service.vault")
    private val vault get() = KeystoreVault(file, service)

    @After
    fun nothingStays() {
        file.delete()
        KeyStore.getInstance("AndroidKeyStore").run {
            load(null)
            deleteEntry(service)
        }
    }

    @Test
    fun whatIsWrittenIsReadAgain() {
        assertNull(vault.read("token.hub"))
        vault.write("secret", "token.hub")
        vault.write("other", "token.two")
        assertEquals("secret", vault.read("token.hub"))
        assertFalse("secret" in file.readText(Charsets.ISO_8859_1))
        vault.write(null, "token.hub")
        assertNull(vault.read("token.hub"))
        assertEquals("other", vault.read("token.two"))
        val node = vault.nodeID()
        assertEquals("it stays the same", node, vault.nodeID())
    }

    /** As on a phone that was set up from another one's backup: not paired, and no crash. */
    @Test
    fun withoutItsKeyItIsEmpty() {
        vault.write("secret", "token.hub")
        KeyStore.getInstance("AndroidKeyStore").run {
            load(null)
            deleteEntry(service)
        }
        assertNull(vault.read("token.hub"))
        vault.write("anew", "token.two")
        assertEquals("anew", vault.read("token.two"))
        assertNull(vault.read("token.hub"))
        file.writeBytes(ByteArray(40))
        assertNull("nor a file that is something else", vault.read("token.two"))
        vault.write("again", "token.two")
        assertEquals("again", vault.read("token.two"))
    }

    @Test
    fun theOneAnAppShouldUse() {
        val standard = Vaults.standard(context, service)
        standard.write("secret", "token.hub")
        assertEquals("secret", Vaults.standard(context, service).read("token.hub"))
        assertTrue(standard.place in setOf(VaultPlace.Keychain, VaultPlace.File))
        context.noBackupFilesDir.resolve("$service.json").delete()
    }
}
