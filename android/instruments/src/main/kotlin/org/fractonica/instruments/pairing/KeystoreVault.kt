package org.fractonica.instruments

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.KeyStore
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.fractonica.link.attempt
import org.fractonica.link.client.FileVault
import org.fractonica.link.client.TokenVault
import org.fractonica.link.client.VaultPlace
import org.fractonica.link.records.JSONObject
import org.fractonica.link.records.JSONValue

/**
 * Secrets in a file sealed (AES-GCM) with a key that the Android Keystore makes and never gives away.
 *
 * The key is this install's alone. When it is gone (another phone's backup, a Keystore the system emptied), the file says
 * nothing any more: the app is not paired, and the next secret begins a new file under a new key.
 */
class KeystoreVault(private val file: File, private val service: String = Vaults.SERVICE) : TokenVault {
    override val place: VaultPlace get() = VaultPlace.Keychain

    override fun read(name: String): String? = synchronized(LOCK) { attempt { all()[name]?.string } }

    override fun write(value: String?, name: String) = synchronized(LOCK) {
        val sealed = seal(all().with(name, value?.let(JSONValue::String)).text.encodeToByteArray())
        file.absoluteFile.parentFile?.mkdirs()
        val written = file.resolveSibling("${file.name}.new")
        written.writeBytes(sealed)
        Files.move(written.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        Unit
    }

    /** Whether this phone's Keystore does what it should: some do not. */
    val works: Boolean
        get() = attempt {
            val probe = "probe".encodeToByteArray()
            open(seal(probe), key()!!).contentEquals(probe)
        } ?: false

    /**
     * What there is, and nothing once the key is lost. A Keystore that only fails now throws: what is written then must not
     * take the place of what it still holds.
     */
    private fun all(): JSONObject {
        if (!file.exists()) return JSONObject()
        val sealed = file.readBytes()
        val key = key()
        if (key == null || sealed.size <= IV_BYTES) return JSONObject()
        val text = try {
            open(sealed, key)
        } catch (_: AEADBadTagException) {
            return JSONObject()
        } catch (_: KeyPermanentlyInvalidatedException) {
            return JSONObject()
        }
        return attempt { JSONValue.parse(text).`object` } ?: JSONObject()
    }

    private fun seal(text: ByteArray): ByteArray = try {
        seal(text, key() ?: newKey())
    } catch (_: KeyPermanentlyInvalidatedException) {
        seal(text, newKey())
    }

    private fun seal(text: ByteArray, key: SecretKey): ByteArray {
        val cipher = Cipher.getInstance(CIPHER).apply { init(Cipher.ENCRYPT_MODE, key) }
        return cipher.iv + cipher.doFinal(text)
    }

    private fun open(sealed: ByteArray, key: SecretKey): ByteArray {
        val cipher = Cipher.getInstance(CIPHER).apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed, 0, IV_BYTES)) }
        return cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
    }

    private fun key(): SecretKey? = KeyStore.getInstance(STORE).run {
        load(null)
        getKey(service, null) as? SecretKey
    }

    private fun newKey(): SecretKey = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).run {
        init(
            KeyGenParameterSpec.Builder(service, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build(),
        )
        generateKey()
    }

    private companion object {
        const val STORE = "AndroidKeyStore"
        const val CIPHER = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128

        /** One for all: two vaults may name the same file. */
        val LOCK = Any()
    }
}

object Vaults {
    const val SERVICE = "org.fractonica.link"

    /**
     * The vault an app should use: sealed by the Keystore where this phone's works, else a plain file of the app's own. Both
     * lie where no backup reaches. Ask [TokenVault.place] to tell the person which it is.
     */
    fun standard(context: Context, service: String = SERVICE): TokenVault {
        val file = context.noBackupFilesDir.resolve("$service.vault")
        val sealed = KeystoreVault(file, service)
        val plain = FileVault(context.noBackupFilesDir.resolve("$service.json"))
        // Where something was once put it stays: a Keystore that fails now and then must not lose it.
        return if (file.exists() || !plain.url.exists() && sealed.works) sealed else plain
    }
}
