package org.fractonica.link.client

import okhttp3.OkHttpClient
import org.fractonica.link.attempt
import org.fractonica.link.records.JSONObject
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.RemoteLink
import org.fractonica.link.records.jsonObjectOf

/**
 * One app's link to one hub: which hub, where it answers, and who the app is there. The token that goes with it is in the app's
 * [TokenVault] and never here.
 *
 * [SyncEngine] makes its link with it and keeps that in the record store. An app that keeps no records keeps the link itself
 * ([json], [HubLink.of]).
 */
data class HubLink(
    /** The hub's record store id (`hub.id` of `GET /v1`). */
    val hub: String,
    /** The hub's name, as it said it. */
    val name: String,
    /** The base address it was reached at. */
    val address: String,
    /** This app's client id at that hub. */
    val client: String,
) {
    internal constructor(link: RemoteLink) : this(link.hub, link.name, link.address, link.client)

    /** The hub's API with this app's token; `null` when the token is gone. */
    fun api(vault: TokenVault, session: OkHttpClient? = null): HubAPI? {
        val token = vault.token(hub) ?: return null
        return HubAPI(HubAddress.of(address) ?: return null, token, session)
    }

    /** This device forgets the token. The hub is told apart, with a copy taken before ([HubAPI.leave]). */
    fun forget(vault: TokenVault) {
        attempt { vault.setToken(null, hub) }
    }

    /** What to keep of it in a file. */
    val json: JSONObject get() = jsonObjectOf("hub" to hub, "name" to name, "address" to address, "client" to client)

    /** What [pair] gives: the link, and what the hub said of itself. */
    data class Paired(val link: HubLink, val hub: HubInfo)

    companion object {
        /** A link that was kept as [json]. */
        fun of(json: JSONValue): HubLink? = HubLink(
            hub = json["hub"]?.string ?: return null, name = json["name"]?.string ?: return null, address = json["address"]?.string ?: return null,
            client = json["client"]?.string ?: return null,
        )

        /**
         * Redeems a pairing code at a hub (spec 13 §13.3) and puts the token into [vault]. [name] is what the hub will call this app;
         * [platform] says what it runs on (`Android 16`).
         */
        suspend fun pair(
            address: HubAddress, code: String, name: String, platform: String, vault: TokenVault, session: OkHttpClient? = null,
        ): Paired {
            val good = PairingCode.normalized(code) ?: throw HubError(400, "bad_request", "a pairing code is 8 letters and digits")
            val api = HubAPI(address, session = session)
            val info = api.info()
            if (info.api != 1) throw HubError(0, "bad_answer", "the hub speaks API version ${info.api}; this app speaks version 1")
            val pairing = api.pair(code = good, name = name, platform = platform, device = vault.deviceID())
            vault.setToken(pairing.token, pairing.hub.id)
            return Paired(HubLink(pairing.hub.id, pairing.hub.name, address.description, pairing.client.id), pairing.hub)
        }
    }
}
