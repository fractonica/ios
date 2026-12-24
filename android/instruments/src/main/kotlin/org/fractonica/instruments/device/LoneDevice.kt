package org.fractonica.instruments

import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import org.fractonica.link.client.HubLink
import org.fractonica.link.client.TokenVault

/**
 * An app that is a device of its hub and nothing else (the small app Fractonica Device, docs/design/device-app.md): its own
 * pairing, what it lends, and the app among the hub's devices.
 */
class LoneDevice private constructor(val pairing: HubPairing, val live: LiveModel, val device: DeviceModel) {
    private var isFront = false

    private constructor(pairing: HubPairing, live: LiveModel, folder: File, vault: TokenVault, scope: CoroutineScope) : this(
        pairing, live, DeviceModel(profile, folder, vault, live, screen = ScreenModel.Place.IsTheApp, scope = scope) { pairing.api() },
    ) {
        pairing.onChange = ::follow
        device.onRefused = pairing::refused
    }

    /**
     * [folder] is where everything about it is kept but the token, which is in [vault]. [looks]: whether it may look for hubs on
     * the network. [table]: what it lends; without one, what this device has. [scope] has to live as long as the process.
     */
    constructor(
        folder: File, vault: TokenVault, source: LiveSource = LiveSource.Device, table: LiveTable? = null, looks: Boolean = true,
        scope: CoroutineScope = MainScope(),
    ) : this(HubPairing(folder, vault, looks, scope), LiveModel(source, folder, table, firstOn, scope), folder, vault, scope)

    /** One that only looks so, and talks to nobody: [shownAs] is what it is called at a made-up hub, and [page] what it has for a screen. */
    constructor(shownAs: String?, source: LiveSource, table: LiveTable? = null, page: String? = null, scope: CoroutineScope = MainScope()) : this(
        HubPairing(shownAs = shownAs?.let { HubLink("demo", "Workshop", "http://hub.test:7424", "demo") }, scope = scope),
        LiveModel(source, null, table, firstOn, scope), shownAs, page, scope,
    )

    private constructor(pairing: HubPairing, live: LiveModel, shownAs: String?, page: String?, scope: CoroutineScope) : this(
        pairing, live,
        DeviceModel(
            shownAs = shownAs?.let { DeviceModel.Standing("demo", "demo", listOf("node"), alias = it) }, profile = profile, live = live,
            screen = ScreenModel.Place.IsTheApp, page = page, scope = scope),
    )

    /** The app came to the front. */
    fun activate() {
        if (isFront) return
        isFront = true
        live.activate()
        device.activate()
        follow()
    }

    /** The app left the screen. */
    fun rest() {
        if (!isFront) return
        isFront = false
        live.rest()
        device.rest()
        stayAwake()
    }

    private fun follow() {
        device.took(pairing.link?.let { DeviceModel.Pairing(it.hub, it.client) })
        stayAwake()
    }

    /**
     * The screen stays on while the app is a device: when it goes dark the app is there no more. Also while the hub is away, which
     * may come back at any time.
     */
    private fun stayAwake() = Awake.shared.set(Awake.Reason.Device, isFront && pairing.link != null)

    companion object {
        /** Which app it is among the devices. */
        const val profile = "device"

        /** What is on from the pairing on: the app is a screen first of all. */
        private val firstOn = LiveInstrument.harmless + LiveInstrument.Screen
    }
}
