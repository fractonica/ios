package org.fractonica.clock.alarms

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.fractonica.clock.calls.CallRinger
import org.fractonica.clock.calls.EmojiCatalog
import org.fractonica.kit.Quarter

/**
 * Rings a node while the app is not in front, and holds the app awake while a call it was left in comes to its end.
 *
 * It is a foreground service of the type `systemExempted`: from Android 14 on that is the one an app may use that sets the
 * system's exact alarms (`USE_EXACT_ALARM`) and goes on with one of them out of the background. The others do not fit:
 * `phoneCall` is for the dialer and for calls managed by Telecom, `mediaPlayback` is not for an alarm, `shortService` ends after
 * three minutes and may not start another, and with `camera` or `microphone` it could not be started from the background at
 * all. It needs neither camera nor microphone: the call's page films, and only while it is seen.
 */
class RingingService : Service() {
    private val scope = MainScope()
    private var ringsOut: Job? = null
    private var start = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        running = this
        start = startId
        // Also where it was called off meanwhile: whoever asks for a foreground service has to see one.
        stand()
        settle()
        return START_NOT_STICKY
    }

    private fun stand() {
        val rings = rung ?: (left as? Left.Rings)?.waiting
        val notice = if (rings != null) Notices.ringing(this, rings, caller(rings.alarm.id), opens = rung != null) else {
            Notices.goesOn(this, (left as? Left.Goes)?.title ?: "Fractonica")
        }
        // The type is new in Android 14: before, this gives none, and none is needed.
        ServiceCompat.startForeground(this, Notices.RINGING, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
    }

    /** Rings what rings now, and ends where there is nothing left to do. */
    private fun settle() {
        follow(rung)
        if (rung != null || left != null) return
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        // By its number: one that was asked for meanwhile still comes.
        stopSelf(start)
        running = null
    }

    private fun follow(rung: WaitingAlarm?) {
        ringsOut?.cancel()
        if (rung == null) return CallRinger.shared(this).stop(CallRinger.Who.Service)
        CallRinger.shared(this).ring(rung.alarm.tone ?: RingTone.Helion, CallRinger.Who.Service)
        ringsOut = scope.launch {
            delay(rung.ends - System.currentTimeMillis())
            // The entry is written when the app is next in front (CallModel.sweepMissed).
            val alarm = rung.alarm
            val kind = NodeKind.of(alarm.kind) ?: NodeKind.Node
            if (alarm.node != 0L) {
                Notices.missed(
                    this@RingingService, alarm.title, if (kind == NodeKind.Start) "Begins" else Quarter.Node.name, alarm.body.lineSequence().first(),
                    NodePress(alarm.node, kind, NodePress.Act.Open),
                )
            }
            hush()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        CallRinger.shared(this).stop(CallRinger.Who.Service)
        if (running === this) running = null
    }

    /** A call that is on screen no more, and not over. */
    sealed interface Left {
        /** It rings on. */
        data class Rings(val waiting: WaitingAlarm) : Left

        /** It was picked up: it is brought to its end. */
        data class Goes(val title: String) : Left
    }

    /** All of it on the main thread, as the service and the app's models are. */
    companion object {
        private const val LOG = "alarms"

        private var running: RingingService? = null

        /** What the system rings now. */
        private var rung: WaitingAlarm? = null
        private var left: Left? = null

        /** The picture of the node that called last, by the node's name: the notification, the call and its entry bear the same one. */
        private var picture: Pair<String, String>? = null
        private var awake: PowerManager.WakeLock? = null

        fun caller(id: String): String = picture?.takeIf { it.first == id }?.second ?: EmojiCatalog.random().also { picture = id to it }

        /** An alarm has come: it rings until it is taken or has rung out. */
        fun ring(context: Context, waiting: WaitingAlarm) {
            picture = null
            rung = waiting
            start(context)
        }

        /** The app rings it itself, or it was taken. */
        fun hush() {
            if (rung == null) return
            rung = null
            changed()
        }

        /** The app was left in the middle of a call ([call]), or is in front again (`null`). */
        fun hold(context: Context, call: Left?) {
            if (left == call) return
            left = call
            if (call != null) start(context) else changed()
        }

        private fun start(context: Context) {
            stayAwake(context)
            try {
                ContextCompat.startForegroundService(context, Intent(context, RingingService::class.java))
            } catch (refused: IllegalStateException) {
                // The system lets no service start now. The call goes on as long as it lets the app live.
                Log.w(LOG, "no service: ${refused.message}")
                rung?.let { Notices.tell(context, it.alarm) }
                rung = null
                changed()
            }
        }

        private fun changed() {
            running?.let {
                if (rung != null || left != null) it.stand()
                it.settle()
            }
            if (rung != null || left != null) return
            awake?.takeIf { it.isHeld }?.release()
            awake = null
        }

        /** The phone sleeps on when the alarm's receiver is done: not before the call is. */
        private fun stayAwake(context: Context) {
            awake?.takeIf { it.isHeld }?.release()
            awake = context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "fractonica:call").apply {
                setReferenceCounted(false)
                acquire(LONGEST)
            }
        }

        /** Longer than any ring, and than any story takes to be written. */
        private const val LONGEST = 600_000L
    }
}
