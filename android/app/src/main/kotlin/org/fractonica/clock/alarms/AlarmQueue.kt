package org.fractonica.clock.alarms

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import androidx.core.content.edit
import org.fractonica.kit.attempt
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.jsonOf
import kotlin.math.roundToLong

/** An alarm and when it is due, in milliseconds since 1970: a node stands still when the phone's clock is set. */
data class WaitingAlarm(val alarm: QueuedAlarm, val at: Long) {
    /** When it has rung out. */
    val ends: Long get() = at + (alarm.lasts * 1000).roundToLong()

    /** Whether its time has come at `now` and it still means something: it rings, or was to be told of a moment ago. */
    fun isNow(now: Long): Boolean = now >= at && now < if (alarm.lasts > 0) ends else at + MOMENT

    val json: JSONValue
        get() = jsonOf(
            "at" to at, "id" to alarm.id, "title" to alarm.title, "subtitle" to alarm.subtitle, "body" to alarm.body, "node" to alarm.node,
            "kind" to alarm.kind, "tone" to alarm.tone?.rawValue.orEmpty(), "lasts" to alarm.lasts,
        )

    companion object {
        /** How late one that does not ring is still told of: an inexact alarm may come some minutes late. */
        private const val MOMENT = 600_000L

        /** Handed over at `now`. */
        fun of(alarm: QueuedAlarm, now: Long): WaitingAlarm = WaitingAlarm(alarm, now + (alarm.delay * 1000).roundToLong())

        fun parse(json: JSONValue): WaitingAlarm? {
            fun text(key: String) = json[key]?.string.orEmpty()
            val alarm = QueuedAlarm(
                text("id").ifEmpty { return null }, text("title"), text("subtitle"), text("body"), delay = 0.0,
                node = json["node"]?.integer ?: return null, kind = text("kind"), tone = RingTone.of(text("tone")),
                lasts = json["lasts"]?.number ?: 0.0,
            )
            return WaitingAlarm(alarm, json["at"]?.integer ?: return null)
        }
    }
}

/**
 * What waits to ring, or to be told of, kept on the device. The system is given only the soonest of it, and [AlarmReceiver]
 * hands it the next when that one has come: so the queue is as long as one likes, and after a restart of the phone, which
 * forgets every alarm, all of it is still here.
 */
class AlarmQueue private constructor(private val context: Context, private val name: String, private val isCalls: Boolean) {
    private val store: SharedPreferences = context.getSharedPreferences("alarms", Context.MODE_PRIVATE)
    private val system = context.getSystemService(AlarmManager::class.java)

    /** Soonest first. */
    val waiting: List<WaitingAlarm>
        get() = store.getString(name, null)?.let { attempt { JSONValue.parse(it).array } }.orEmpty().mapNotNull(WaitingAlarm::parse)

    /**
     * Makes the queue exactly this, and tells the system of the soonest: also when nothing changed, for it may have forgotten.
     * What is due at `now` stays: its alarm is on the way, and [takeDue] takes it.
     */
    fun set(alarms: Collection<WaitingAlarm>, now: Long) {
        val ids = alarms.mapTo(HashSet()) { it.alarm.id }
        keep(alarms + waiting.filter { it.alarm.id !in ids && it.isNow(now) })
    }

    private fun keep(waiting: List<WaitingAlarm>) {
        val queue = waiting.sortedBy { it.at }
        store.edit { putString(name, JSONValue.of(queue.map { it.json }).text) }
        val fires = PendingIntent.getBroadcast(
            context, 0, Intent(context, AlarmReceiver::class.java).setAction(if (isCalls) AlarmReceiver.CALL else AlarmReceiver.NOTICE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val at = queue.firstOrNull()?.at ?: return system.cancel(fires)
        when {
            // Like the clock's own: to the second, out of the deepest sleep, and shown by the system as the next alarm.
            isCalls && canBeExact(context) -> system.setAlarmClock(AlarmManager.AlarmClockInfo(at, Notices.showAlarms(context)), fires)
            // To the second as well, where it may: what is told of is over in a moment.
            canBeExact(context) -> system.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fires)
            else -> system.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fires)
        }
    }

    /** What is due at `now`, taken out of the queue; the system is told of the next. What a sleeping phone let pass is gone. */
    fun takeDue(now: Long): List<WaitingAlarm> {
        val (due, later) = waiting.partition { it.at <= now }
        keep(later)
        return due.filter { it.isNow(now) }
    }

    companion object {
        /** The nodes that ring as calls. */
        fun calls(context: Context): AlarmQueue = AlarmQueue(context, "calls", isCalls = true)

        /** What is told of by a notification. */
        fun notices(context: Context): AlarmQueue = AlarmQueue(context, "notices", isCalls = false)

        /** Whether the system rings an alarm at its second. On Android 12 the person may forbid it. */
        fun canBeExact(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    }
}
