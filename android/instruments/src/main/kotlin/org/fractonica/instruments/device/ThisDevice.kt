package org.fractonica.instruments

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Display
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import org.fractonica.link.Tick
import org.fractonica.link.TickClock

/**
 * What the app runs on, as a hub is told it.
 *
 * [load] is called once, before any model is made (`Application.onCreate`, or the first activity's). Without it, as in a
 * test on another machine, it is a phone with no name of its own.
 */
object ThisDevice {
    /** The application, for whatever here asks the system something; `null` where there is no Android. */
    // It is the application's, never an activity's: nothing leaks.
    @SuppressLint("StaticFieldLeak")
    internal var context: Context? = null
        private set

    fun load(context: Context) {
        this.context = context.applicationContext
        Tick.clock = TickClock { SystemClock.elapsedRealtimeNanos() }
    }

    /** As a board's kind is written: `android-phone`, `android-tablet`. */
    val board: String
        get() = if ((context?.resources?.configuration?.smallestScreenWidthDp ?: 0) >= TABLET_DP) "android-tablet" else "android-phone"

    /** What the hub will call an app that is paired now: the name its owner gave it, else its model's. */
    val name: String
        get() = context?.let { Settings.Global.getString(it.contentResolver, Settings.Global.DEVICE_NAME) }?.takeIf { it.isNotBlank() }
            ?: model.ifBlank { "Android" }

    /** `Android 16`. */
    val platform: String get() = "Android ${Build.VERSION.RELEASE ?: ""}".trim()

    /** The maker's name for the model: `Pixel 9`. */
    val model: String get() = Build.MODEL ?: ""

    /** An emulator's microphone and camera may be those of the computer it runs on. */
    val isEmulator: Boolean get() = Build.HARDWARE.orEmpty().let { it == "ranchu" || it == "goldfish" }

    /** The app's version, which the hub shows as a board's firmware. */
    internal val version: String
        get() = context?.let { it.packageManager.getPackageInfo(it.packageName, 0).versionName } ?: "0"

    /** A screen's size in dp, held upright. */
    data class Glass(val width: Int, val height: Int)

    internal val glass: Glass
        get() {
            val display = context?.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
                // What a test's phone has.
                ?: return Glass(393, 852)
            val metrics = DisplayMetrics()
            // The newer way asks a window, and there is none yet when the node lists its instruments.
            @Suppress("DEPRECATION")
            display.getRealMetrics(metrics)
            fun dp(pixels: Int) = (pixels / metrics.density).roundToInt()
            val (one, other) = dp(metrics.widthPixels) to dp(metrics.heightPixels)
            return Glass(min(one, other), max(one, other))
        }

    /** The width from which the system itself lays a screen out as a tablet's. */
    private const val TABLET_DP = 600
}
