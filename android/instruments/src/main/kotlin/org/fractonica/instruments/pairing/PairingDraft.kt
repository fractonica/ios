package org.fractonica.instruments

import org.fractonica.link.client.HubAddress
import org.fractonica.link.client.HubError
import org.fractonica.link.client.PairingCode
import org.fractonica.link.client.PairingLink

/**
 * What a pairing form holds while a link is made, and what it says when that does not work.
 *
 * It does not change: [take], [checked] and [failed] give the form as it is then.
 */
data class PairingDraft(
    val address: String = "",
    val code: String = "",
    val isBusy: Boolean = false,
    /** Why the last try did not work, in plain words. */
    val problem: String? = null,
) {
    /**
     * From a link that was read: a QR code held to the camera, a link the system opened. Like every link, it fills the form and
     * pairs nothing.
     */
    constructor(link: PairingLink) : this(link.address.description, PairingCode.shown(link.code))

    /** The form filled from pasted text: a link, the lines `fr records pair` printed, a code, or an address. */
    fun take(pasted: String): PairingDraft {
        val text = pasted.trim()
        PairingLink.of(text)?.let { return PairingDraft(it) }
        PairingCode.normalized(text)?.let { return copy(code = PairingCode.shown(it), problem = null) }
        HubAddress.of(text)?.let { return copy(address = it.description, problem = null) }
        return copy(problem = "That is not a pairing link, a code or an address")
    }

    /** The form with this in its fields. A pasted text that holds a pairing link fills both of them. */
    fun typed(address: String = this.address, code: String = this.code): PairingDraft {
        val pasted = listOf(address, code).firstOrNull(::holdsLink)
        return if (pasted != null) take(pasted) else copy(address = address, code = code)
    }

    /** What was typed, read. */
    data class Typed(val address: HubAddress, val code: String)

    /** What was typed, or `null`, and [checked] says what is wrong with it. */
    fun read(): Typed? = HubAddress.of(address)?.let { address -> PairingCode.normalized(code)?.let { Typed(address, it) } }

    /** The form with what is wrong with it, if anything is. */
    fun checked(): PairingDraft = when {
        HubAddress.of(address) == null -> copy(problem = "That is not an address")
        PairingCode.normalized(code) == null -> copy(problem = "A code is 8 letters and digits")
        else -> copy(problem = null)
    }

    /** The hub did not pair the app. */
    fun failed(error: Exception): PairingDraft = copy(
        isBusy = false,
        problem = when {
            error !is HubError -> error.message ?: error.toString()
            error.status == 0 -> "No hub answered at this address"
            error.status == 404 -> "The hub does not know this code: wrong, used or too old"
            else -> error.description
        },
    )

    companion object {
        /** Whether a text that was put into a field holds a pairing link. */
        fun holdsLink(text: String): Boolean = "${PairingLink.scheme}://" in text
    }
}
