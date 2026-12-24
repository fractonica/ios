package org.fractonica.device

import android.app.Application
import android.content.Context
import org.fractonica.instruments.LiveSource
import org.fractonica.instruments.LoneDevice
import org.fractonica.instruments.PairingDraft
import org.fractonica.instruments.ThisDevice
import org.fractonica.instruments.Vaults
import org.fractonica.link.client.FileVault

/**
 * Fractonica Device: a phone, also an old one (Android 8), as a device of a hub and nothing else (docs/design/device-app.md).
 *
 * It has pages and nothing more. What it lends, how it is paired and how it comes back is `:instruments`, which the big app
 * stands on too, and the look is `:look`, which both show.
 */
class DeviceApp : Application() {
    private var lone: LoneDevice? = null

    override fun onCreate() {
        super.onCreate()
        ThisDevice.load(this)
    }

    /** The one model, for as long as the process runs: activities come and go. The first of them says how the app was started. */
    fun model(launch: DeviceLaunch): LoneDevice = lone ?: launch.model(this).also { lone = it }
}

/**
 * How the app was started. A person gives no arguments; a test and a picture do, as one string (`--es args "--demo paired"`),
 * which a build to give away does not read:
 *
 *     --demo alone | paired | live    pages with nothing behind them
 *     --home <folder>                 a pairing of its own, kept there (a name: among the app's own files), with made
 *                                     pictures and a tone in the place of the camera and the microphone
 *     --form <address> <code>         what the pairing form holds at first
 *     --page <address>                with `--demo paired | live`: the page that is the screen, in the place of a hub's
 */
data class DeviceLaunch(val demo: String? = null, val home: String? = null, val form: PairingDraft? = null, val page: String? = null) {
    fun model(context: Context): LoneDevice {
        if (demo != null) {
            val source = if (demo == "live") LiveSource.Shown else LiveSource.Demo
            return LoneDevice(shownAs = if (demo == "alone") null else "old-phone", source = source, page = page)
        }
        val files = context.noBackupFilesDir
        val model = if (home != null) {
            val folder = files.resolve(home)
            LoneDevice(folder, FileVault(folder.resolve("vault.json")), LiveSource.Made, looks = false)
        } else {
            LoneDevice(files.resolve("Device"), Vaults.standard(context, service = "org.fractonica.device"))
        }
        if (form != null) model.pairing.draft = form
        return model
    }

    companion object {
        fun parse(arguments: List<String>): DeviceLaunch {
            fun value(name: String, after: Int = 1): String? = arguments.indexOf(name).takeIf { it >= 0 }?.let { arguments.getOrNull(it + after) }
            val address = value("--form")
            val code = value("--form", 2)
            return DeviceLaunch(
                demo = value("--demo"), home = value("--home"), page = value("--page"),
                form = if (address != null && code != null) PairingDraft(address, code) else null,
            )
        }

        fun parse(arguments: String?): DeviceLaunch = parse(arguments.orEmpty().split(' ').filter(String::isNotEmpty))
    }
}
