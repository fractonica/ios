package org.fractonica.instruments

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.fractonica.link.client.HubAPI
import org.fractonica.link.client.HubBrowser
import org.fractonica.link.client.HubLink
import org.fractonica.link.client.MemoryVault
import org.fractonica.link.client.NearbyHub
import org.fractonica.link.client.PairingLink
import org.fractonica.link.client.TokenVault

/**
 * The pairing of an app that keeps no records: the link to its hub in a file of its own, the token in its vault, and the
 * form a link is made with. (The big app's pairing is its journal's, `SyncEngine`.)
 */
class HubPairing private constructor(
    private val file: File?,
    private val vault: TokenVault,
    /** Whether it may look around on the network: not in a test, and not in a demo. */
    private val looks: Boolean,
    /** What the person begins on a page is done here: it goes on when they leave the page. */
    val scope: CoroutineScope,
    link: HubLink?,
) {
    /**
     * [folder] is where the link is kept. Without its token a link says nothing: a phone set up from another one's backup has
     * the file alone.
     */
    constructor(folder: File, vault: TokenVault, looks: Boolean, scope: CoroutineScope = MainScope()) : this(
        folder.resolve("link.json"), vault, looks, scope,
        link = folder.resolve("link.json").kept()?.let(HubLink::of)?.takeIf { it.api(vault) != null },
    )

    /** One that only looks paired, or not. */
    internal constructor(shownAs: HubLink?, scope: CoroutineScope) : this(null, MemoryVault(), looks = false, scope, shownAs)

    /** The hub the app is paired with. */
    var link by mutableStateOf(link)
        private set

    /** What the form holds. */
    var draft by mutableStateOf(PairingDraft())

    /** The hubs in sight, while someone looks for them. */
    var nearby by mutableStateOf(emptyList<NearbyHub>())
        private set

    /** Why there is no pairing any more, where the person has to know. */
    var ending by mutableStateOf<String?>(null)
        private set

    /** The app was paired, or is paired no more. */
    internal var onChange: (() -> Unit)? = null
    private var looking: Job? = null
    private val browser by lazy { ThisDevice.context?.let { HubBrowser(NsdSource(it)) } }

    /** The hub's API with the app's token. */
    internal fun api(): HubAPI? = link?.api(vault)

    // The form

    /** Fills the form from a code that was read. It pairs nothing. */
    fun take(scanned: PairingLink) {
        draft = PairingDraft(scanned)
    }

    /** What is in the fields now. A pasted text that holds a pairing link fills both of them. */
    fun typed(address: String = draft.address, code: String = draft.code) {
        draft = draft.typed(address, code)
    }

    suspend fun pair() {
        if (draft.isBusy) return
        draft = draft.checked()
        val (address, code) = draft.read() ?: return
        draft = draft.copy(isBusy = true)
        try {
            val (link) = HubLink.pair(address = address, code = code, name = ThisDevice.name, platform = ThisDevice.platform, vault = vault)
            draft = PairingDraft()
            ending = null
            stopLooking()
            keep(link)
        } catch (cancellation: CancellationException) {
            draft = draft.copy(isBusy = false)
            throw cancellation
        } catch (error: Exception) {
            draft = draft.failed(error)
        }
    }

    /** Looks for hubs on the local network. */
    fun lookNearby() {
        val browser = browser
        if (!looks || looking != null || browser == null) return
        looking = scope.launch { browser.hubs().collect { nearby = it } }
    }

    fun stopLooking() {
        looking?.cancel()
        looking = null
        nearby = emptyList()
    }

    /** Puts a hub in sight into the form. */
    suspend fun choose(hub: NearbyHub) {
        val address = browser?.address(hub)
        draft = if (address != null) draft.copy(address = address.description, problem = null) else draft.copy(problem = "That hub did not answer")
    }

    // The end of it

    /** The person ends it: the device forgets the hub, and the hub is told. */
    suspend fun forget() {
        val link = link ?: return
        // The token, while it is still held: the hub is told with this copy of it.
        val api = api()
        link.forget(vault)
        ending = null
        keep(null)
        if (api == null || api.leave() || this.link != null) return
        ending = "${link.name} could not be told. It goes on listing this device until you remove it there."
    }

    /** The hub does not know the token any more: it was revoked there. */
    internal fun refused() {
        val link = link ?: return
        link.forget(vault)
        ending = "${link.name} removed this device. To use it there again, pair it again."
        keep(null)
    }

    private fun keep(link: HubLink?) {
        this.link = link
        file?.keep(link?.json)
        onChange?.invoke()
    }
}
