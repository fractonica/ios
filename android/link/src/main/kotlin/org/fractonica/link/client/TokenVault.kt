package org.fractonica.link.client

import org.fractonica.link.attempt
import org.fractonica.link.records.JSONObject
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.writeAtomically
import java.io.File
import java.security.SecureRandom
import java.util.UUID

/**
 * Where an app keeps the few secrets of its link to a hub: the token, and the install's own identifier. Small texts under short
 * names. It is called from any thread.
 *
 * The phone's own is `KeystoreVault` of `:instruments`, with `Vaults.standard`, which chooses it or a [FileVault].
 */
interface TokenVault {
    fun read(name: String): String?

    /** Keeps [value] under [name]; `null` removes it. */
    fun write(value: String?, name: String)

    /** Where the secrets are in fact kept. */
    val place: VaultPlace

    /**
     * The install's own identifier, made once: what a hub knows this app by across pairings (`device` of `POST /v1/pair`), so pairing
     * again does not make a second client.
     */
    fun deviceID(): String = read("device")?.ifEmpty { null } ?: UUID.randomUUID().toString().also { id -> attempt { write(id, "device") } }

    /**
     * The id this app has as a device of the fleet, made once and kept: 12 hex digits marked as made up ("locally administered"),
     * which the id of a board never is (spec 13 §13.10).
     */
    fun nodeID(): String = read("node")?.takeIf { it.length == 12 } ?: madeUp().also { id -> attempt { write(id, "node") } }

    fun token(hub: String): String? = read("token.$hub")

    fun setToken(token: String?, hub: String) = write(token, "token.$hub")
}

private fun madeUp(): String {
    val bytes = ByteArray(6).also(SecureRandom()::nextBytes)
    bytes[0] = (bytes[0].toInt() and 0xFC or 0x02).toByte()
    return bytes.joinToString("") { "%02x".format(it) }
}

enum class VaultPlace {
    /** Sealed by the system: the iPhone's Keychain, a key of the Android Keystore. */
    Keychain,

    /** A file in the app's own folder: where the system's own place does not work. */
    File,

    /** Nowhere: gone with the process (tests, demos). */
    Memory,
}

/**
 * A file of secrets in the app's own folder, for the app alone. An Android app names a file under `noBackupFilesDir`: a token in
 * a backup would be a second key to the hub.
 */
class FileVault(val url: File) : TokenVault {
    override val place: VaultPlace get() = VaultPlace.File

    private fun all(): JSONObject = attempt { JSONValue.parse(url.readBytes()).`object` } ?: JSONObject()

    override fun read(name: String): String? = synchronized(lock) { all()[name]?.string }

    override fun write(value: String?, name: String) = synchronized(lock) {
        url.writeAtomically(all().with(name, value?.let(JSONValue::String)).text.encodeToByteArray(), ownerOnly = true)
    }

    private companion object {
        /** One for all: two vaults may name the same file. */
        val lock = Any()
    }
}

/** Secrets kept nowhere: for tests and demos. */
class MemoryVault : TokenVault {
    private val values = HashMap<String, String>()
    override val place: VaultPlace get() = VaultPlace.Memory

    override fun read(name: String): String? = synchronized(values) { values[name] }

    override fun write(value: String?, name: String) = synchronized(values) {
        if (value == null) values.remove(name) else values[name] = value
        Unit
    }
}
