package org.fractonica.clock.alarms

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.IconCompat
import org.fractonica.clock.MainActivity
import org.fractonica.clock.R
import org.fractonica.clock.calls.CallActivity
import org.fractonica.look.Theme

/**
 * What the app writes among the system's notifications. The system would set its own clock beside each: it is switched off
 * (AGENTS.md, rule 3).
 */
object Notices {
    /** A node that rings. The service makes its sound, so the channel has none. */
    const val CALLS = "calls"
    private const val EVENTS = "events"
    private const val MISSED = "missed"

    /** A node where it does not ring as a call: with the system's own short sound. */
    private const val NODES = "nodes"

    private fun channel(context: Context, id: String): String {
        val (name, what, importance) = when (id) {
            CALLS -> Triple("Calls", "A node rings.", NotificationManagerCompat.IMPORTANCE_HIGH)
            EVENTS -> Triple("Events", "What passes without a ring.", NotificationManagerCompat.IMPORTANCE_LOW)
            MISSED -> Triple("Missed calls", "A node rang and nobody took it.", NotificationManagerCompat.IMPORTANCE_LOW)
            else -> Triple("Nodes", "A node told of by a notification.", NotificationManagerCompat.IMPORTANCE_HIGH)
        }
        val channel = NotificationChannelCompat.Builder(id, importance).setName(name).setDescription(what).setShowBadge(id == MISSED)
        if (id == CALLS) channel.setSound(null, null).setVibrationEnabled(false)
        NotificationManagerCompat.from(context).createNotificationChannel(channel.build())
        return id
    }

    private fun builder(context: Context, channel: String, title: String, text: String): NotificationCompat.Builder =
        NotificationCompat.Builder(context, channel(context, channel))
            .setSmallIcon(R.drawable.ic_node).setColor(Theme.astrolabe.palette.lumenMid.toArgb())
            .setContentTitle(title).setContentText(text).setShowWhen(false).setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

    /**
     * A node rings. An alarm, not a call, to the system: so Do Not Disturb lets it through as it does the clock's own, and it
     * may light the locked phone.
     *
     * @param opens whether the call's page is to come up by itself: on a phone that is not in use it fills the screen.
     */
    fun ringing(context: Context, waiting: WaitingAlarm, emoji: String, opens: Boolean): Notification {
        val alarm = waiting.alarm
        val kind = NodeKind.of(alarm.kind) ?: NodeKind.Node
        fun press(act: NodePress.Act) = CallActivity.pending(context, NodePress(alarm.node, kind, act, waiting.at))
        val open = press(NodePress.Act.Open)
        val caller = caller(alarm.title, emoji)
        return builder(context, CALLS, alarm.title, alarm.subtitle)
            .setStyle(NotificationCompat.CallStyle.forIncomingCall(caller, press(NodePress.Act.Decline), press(NodePress.Act.Answer)))
            .setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_MAX).setOngoing(true).setContentIntent(open)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            // A call-style notification needs one; what does not open by itself is silent, and does not come down over the screen.
            .setFullScreenIntent(open, opens).setSilent(!opens).build()
    }

    /** A call that was picked up and left goes on: it films no more, and its story is being written. */
    fun goesOn(context: Context, title: String): Notification =
        builder(context, EVENTS, title, "The story is being written.").setOngoing(true).setSilent(true).setContentIntent(openApp(context))
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE).build()

    /** Nobody took it. */
    fun missed(context: Context, title: String, what: String, stamp: String, press: NodePress) = post(
        context, press.id,
        builder(context, MISSED, title, "$what, missed").apply { stands("$what, missed\n$stamp") }.setContentIntent(openApp(context, press))
            .setCategory(NotificationCompat.CATEGORY_MISSED_CALL),
    )

    /** An event is told of; or a node, where it does not ring as a call. */
    fun tell(context: Context, alarm: QueuedAlarm) {
        val kind = NodeKind.of(alarm.kind)
        val press = if (alarm.isEvent) null else NodePress(alarm.node, kind ?: NodeKind.Node, NodePress.Act.Open)
        post(
            context, alarm.id,
            builder(context, if (alarm.isEvent) EVENTS else NODES, alarm.title, alarm.subtitle).apply { stands("${alarm.subtitle}\n${alarm.body}") }
                .setContentIntent(openApp(context, press))
                .setPriority(if (alarm.isEvent) NotificationCompat.PRIORITY_LOW else NotificationCompat.PRIORITY_HIGH),
        )
    }

    /** What ALARMS leads to from the system's own list of the next alarms. */
    fun showAlarms(context: Context): PendingIntent = activity(context, Intent(context, MainActivity::class.java).setAction(MainActivity.SHOW_ALARMS))

    private fun NotificationCompat.Builder.stands(text: String) = setStyle(NotificationCompat.BigTextStyle().bigText(text))

    private fun openApp(context: Context, press: NodePress? = null): PendingIntent =
        activity(context, Intent(context, MainActivity::class.java).also { press?.write(it) })

    internal fun activity(context: Context, intent: Intent): PendingIntent =
        PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    // Where the person refused notifications the system drops it, and that is what they want.
    @SuppressLint("MissingPermission")
    private fun post(context: Context, tag: String, notice: NotificationCompat.Builder) =
        NotificationManagerCompat.from(context).notify(tag, NOTICE, notice.setAutoCancel(true).build())

    private fun caller(name: String, emoji: String): Person =
        Person.Builder().setName(name).setImportant(true).setIcon(IconCompat.createWithAdaptiveBitmap(picture(emoji))).build()

    /** The caller's picture: the emoji on the plate, with the margin the system cuts its circle out of. */
    private fun picture(emoji: String): Bitmap = createBitmap(SIDE, SIDE).also { bitmap ->
        val canvas = Canvas(bitmap)
        canvas.drawColor(Theme.astrolabe.palette.plate.toArgb())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = SIDE * 0.4f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(emoji, SIDE / 2f, SIDE / 2f - (paint.ascent() + paint.descent()) / 2, paint)
    }

    /** The call's own notification, the service's. The others have a tag beside their number. */
    const val RINGING = 1
    private const val NOTICE = 2
    private const val SIDE = 324
}
