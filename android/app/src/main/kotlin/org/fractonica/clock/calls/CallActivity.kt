package org.fractonica.clock.calls

import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager.LayoutParams
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.snapshotFlow
import org.fractonica.clock.FractonicaApplication
import org.fractonica.clock.MainActivity
import org.fractonica.clock.alarms.NodePress
import org.fractonica.clock.alarms.Notices
import org.fractonica.clock.fillDisplay
import org.fractonica.clock.hideBars
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.screens.Display
import org.fractonica.clock.screens.calls.CallScreen
import org.fractonica.clock.screens.chrome.CarriesLiveLine
import org.fractonica.clock.screens.chrome.ShowsIdentity
import org.fractonica.instruments.ActivityPermissions
import org.fractonica.instruments.Awake
import org.fractonica.instruments.LiveModel
import org.fractonica.instruments.Permissions

/**
 * The page of a call that the system rang: it comes up over the lock screen, lights the phone, and is answered and films
 * without unlocking it. It holds the call and nothing else of the app, so nothing else can be seen or reached there; when the
 * call is over the lock screen is back. On a phone that is in use it is the same page, and the journal follows it.
 */
class CallActivity : ComponentActivity() {
    private lateinit var model: AppModel
    private var permissions: Permissions? = null
    private var before: Permissions? = null

    /** The last call shown. */
    private var shown: CallSession? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // From Android 8.1 on the manifest says it.
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT < 27) window.addFlags(LayoutParams.FLAG_SHOW_WHEN_LOCKED or LayoutParams.FLAG_TURN_SCREEN_ON)
        // The app's own window, if it stands behind this one, asks again when this one is gone.
        before = Permissions.shared
        permissions = ActivityPermissions(this)
        Awake.shared.follow(this)
        fillDisplay()
        model = (application as FractonicaApplication).model()
        if (savedInstanceState == null) take(intent)
        setContent {
            LaunchedEffect(Unit) { snapshotFlow { model.calls.session }.collect(::follow) }
            Display(model) {
                // Nothing is left by accident while a node calls.
                BackHandler {}
                model.calls.session?.let { call -> key(call.id) { ShowsIdentity { CarriesLiveLine { CallScreen(call) } } } }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        take(intent)
    }

    private fun take(intent: Intent) {
        NodePress.of(intent)?.let(model.calls::take)
    }

    private fun follow(call: CallSession?) {
        // A call has the sound to itself.
        if (call != null) {
            model.live.hold(LiveModel.Taker.Call)
            shown = call
            return
        }
        model.live.giveBack(LiveModel.Taker.Call)
        // Declined or missed, the person goes on with what they did.
        val outcome = (shown?.phase as? CallSession.Phase.Ended)?.outcome
        val leadsOn = outcome != CallOutcome.Declined && outcome != CallOutcome.Missed
        val isLocked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        if (leadsOn && !isLocked) startActivity(Intent(this, MainActivity::class.java))
        finishAndRemoveTask()
    }

    override fun onDestroy() {
        if (Permissions.shared === permissions) Permissions.shared = before
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    companion object {
        fun pending(context: Context, press: NodePress): PendingIntent =
            Notices.activity(context, press.write(Intent(context, CallActivity::class.java)))
    }
}
