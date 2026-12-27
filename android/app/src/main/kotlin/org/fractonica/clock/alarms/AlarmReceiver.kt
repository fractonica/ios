package org.fractonica.clock.alarms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.launch
import org.fractonica.clock.FractonicaApplication
import org.fractonica.clock.calls.keepsQuiet

/**
 * What the system wakes the app for: an alarm of the queue has come, or something changed that the queue hangs on (the phone was
 * started, the app was replaced, the clock or the zone was set, exact alarms were allowed). Each time the queue is filled again,
 * so it never runs dry while the app stays closed.
 */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val calls = AlarmQueue.calls(context)
        val notices = AlarmQueue.notices(context)
        // Nothing is asked for: the app is not woken for it.
        if (calls.waiting.isEmpty() && notices.waiting.isEmpty()) return
        val model = (context.applicationContext as FractonicaApplication).model()
        val now = System.currentTimeMillis()
        when (intent.action) {
            // In front the app rings it itself.
            CALL -> calls.takeDue(now).lastOrNull()?.takeUnless { model.calls.willRing }?.let { RingingService.ring(context, it) }
            // Nothing comes over a call, a film or the screen saver.
            NOTICE -> notices.takeDue(now).let { due -> if (!model.keepsQuiet) due.forEach { Notices.tell(context, it.alarm) } }
        }
        val pending = goAsync()
        model.scope.launch {
            try {
                model.refillAlarms()
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val CALL = "org.fractonica.clock.CALL"
        const val NOTICE = "org.fractonica.clock.NOTICE"
    }
}
