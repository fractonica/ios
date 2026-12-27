package org.fractonica.clock

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.fractonica.clock.alarms.NodePress
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.LaunchArguments
import org.fractonica.clock.model.Screen
import org.fractonica.clock.screens.RootView
import org.fractonica.instruments.ActivityPermissions
import org.fractonica.instruments.Awake

/** The app's window. Nothing a person can reach here names an Earth unit in pure mode. */
class MainActivity : ComponentActivity() {
    private lateinit var model: AppModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ActivityPermissions(this)
        Awake.shared.follow(this)
        fillDisplay()
        model = (application as FractonicaApplication).model(launchArguments(intent))
        if (savedInstanceState == null) take(intent)
        setContent { RootView(model) }
    }

    /** What pins the app's state for tests and pictures: one string, read by a debuggable build only. */
    private fun launchArguments(intent: Intent): LaunchArguments =
        if (BuildConfig.DEBUG) LaunchArguments.parse(intent.getStringExtra("args")) else LaunchArguments.none

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        take(intent)
    }

    /**
     * What the app was opened with: a pairing link (`fractonica://pair?…`, what a hub's QR code holds), which fills the hub's
     * form and pairs nothing by itself, a press on a notification, or the system's own list of the next alarms. One that opened
     * the app before, now opened from the recent ones, says nothing new.
     */
    private fun take(intent: Intent) {
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        if (intent.data?.let(model.journal::take) == true) model.screen = Screen.Hub
        if (intent.action == SHOW_ALARMS) model.screen = Screen.Alarms
        NodePress.of(intent)?.let { model.openAlarm(it.node, it.kind) }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // The system shows them again after a window of its own (a question, the keyboard).
        if (hasFocus) hideBars()
    }

    /** A touch or a key, whatever becomes of it: the screen saver waits from here on. */
    override fun onUserInteraction() = model.saver.touch()

    /** Before the views: an arrow would otherwise move the focus from one hit area to the next. */
    // The restriction is on the library's own class between; the method is the system's Activity's.
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val isDown = event.action == KeyEvent.ACTION_DOWN
        onUserInteraction()
        if (event.keyCode == KeyEvent.KEYCODE_ESCAPE) {
            // A step back, as the system's Back is: a cover, a field, the screen. Where Back would leave the app it does nothing.
            val back = onBackPressedDispatcher
            if (isDown && event.repeatCount == 0 && back.hasEnabledCallbacks()) back.onBackPressed()
            return true
        }
        return isDown && Keys.press(model, event.keyCode, event.isCtrlPressed, event.isAltPressed, event.isSystem) || super.dispatchKeyEvent(event)
    }

    companion object {
        /** Opens ALARMS. */
        const val SHOW_ALARMS = "org.fractonica.clock.SHOW_ALARMS"
    }
}

/** How each window of the app takes the display: the whole of it, upright on a phone; a tablet is held as it is held. */
@SuppressLint("SourceLockedOrientationActivity")
fun ComponentActivity.fillDisplay() {
    val isPhone = resources.configuration.smallestScreenWidthDp < 600
    requestedOrientation = if (isPhone) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    val dark = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
    enableEdgeToEdge(dark, dark)
    hideBars()
}

/**
 * The system's bars are hidden in both modes: in pure mode the upper one would show a clock time, and in Earth mode the
 * device's real time above an instrument that may show another moment. A swipe from the edge shows them for a while.
 */
fun Activity.hideBars() = WindowCompat.getInsetsController(window, window.decorView).run {
    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    hide(WindowInsetsCompat.Type.systemBars())
}
