package org.fractonica.clock.alarms

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import org.fractonica.instruments.Permission
import org.fractonica.instruments.Permissions

/** What the system lets the app do about notifications. */
enum class AlarmPermission {
    /** The person can be asked. */
    NotAsked,
    Allowed,
    Refused,
}

/** One alarm, or one event told of, as it is handed to the system. */
data class QueuedAlarm(
    val id: String,
    val title: String,
    val subtitle: String,
    val body: String,
    /** Seconds from the moment it is handed over until it rings. */
    val delay: Double,
    /** The node, in microseconds, and which it is: what a press brings back. 0 for the one rung by hand. */
    val node: Long,
    val kind: String,
    /** The call's sound; `null` rings with the system's own short one. */
    val tone: RingTone? = null,
    /** How many seconds it rings. */
    val lasts: Double = 0.0,
) {
    /** An event that is told of and does not ring ([PeriodEvents]). */
    val isEvent: Boolean get() = id.startsWith(PeriodEvents.ID_PREFIX)

    /**
     * What tells one alarm from another under the same name: its node, its words and its sound (not the delay, which is shorter
     * every time it is asked).
     */
    val mark: String get() = "$node|$title|$subtitle|$body" + tone?.let { "|${it.rawValue}" }.orEmpty()
}

/**
 * The part of the system's notifications the alarms use. The app's own is [SystemAlarmCentre]; a pinned launch and the tests
 * have [MemoryAlarmCentre], which keeps the queue in memory and reaches no system (AGENTS.md, rule 3).
 */
interface AlarmCentre {
    suspend fun permission(): AlarmPermission

    /** Asks the person; `true` when they allow it. */
    suspend fun ask(): Boolean

    /** The alarms waiting, each name with its mark. */
    suspend fun waiting(): Map<String, String>

    suspend fun add(alarms: List<QueuedAlarm>)

    suspend fun remove(ids: Set<String>)
}

/** The system's own: what is told of waits in an [AlarmQueue], and [AlarmReceiver] posts it when its time has come. */
class SystemAlarmCentre(private val context: Context) : AlarmCentre {
    private val queue = AlarmQueue.notices(context)

    override suspend fun permission(): AlarmPermission {
        val manager = NotificationManagerCompat.from(context)
        // The person can also switch off the calls alone, on the app's page in the system's settings.
        val hasCalls = manager.getNotificationChannelCompat(Notices.CALLS)?.importance != NotificationManagerCompat.IMPORTANCE_NONE
        return when {
            manager.areNotificationsEnabled() -> if (hasCalls) AlarmPermission.Allowed else AlarmPermission.Refused
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU -> AlarmPermission.Refused
            Permissions.shared?.isRefusedForGood(Permission.Notifications) == false -> AlarmPermission.NotAsked
            else -> AlarmPermission.Refused
        }
    }

    override suspend fun ask(): Boolean = Permissions.shared?.ask(Permission.Notifications) ?: false

    override suspend fun waiting(): Map<String, String> = queue.waiting.associate { it.alarm.id to it.alarm.mark }

    override suspend fun add(alarms: List<QueuedAlarm>) {
        val ids = alarms.mapTo(HashSet()) { it.id }
        val now = System.currentTimeMillis()
        queue.set(queue.waiting.filter { it.alarm.id !in ids } + alarms.map { WaitingAlarm.of(it, now) }, now)
    }

    override suspend fun remove(ids: Set<String>) = queue.set(queue.waiting.filter { it.alarm.id !in ids }, System.currentTimeMillis())
}

/** A queue kept in memory: nothing reaches the system, and nothing is asked of the person. What a pinned launch and the tests have. */
class MemoryAlarmCentre(permission: AlarmPermission = AlarmPermission.Allowed, private val answer: Boolean = true) : AlarmCentre {
    private val queue = LinkedHashMap<String, QueuedAlarm>()
    private var state = permission
    var asked = 0
        private set

    /** What waits, soonest first. */
    val alarms: List<QueuedAlarm> get() = queue.values.sortedBy { it.delay }

    override suspend fun permission(): AlarmPermission = state

    override suspend fun ask(): Boolean {
        asked += 1
        state = if (answer) AlarmPermission.Allowed else AlarmPermission.Refused
        return answer
    }

    override suspend fun waiting(): Map<String, String> = queue.mapValues { it.value.mark }

    override suspend fun add(alarms: List<QueuedAlarm>) {
        for (alarm in alarms) queue[alarm.id] = alarm
    }

    override suspend fun remove(ids: Set<String>) {
        queue.keys.removeAll(ids)
    }
}

/** The page of the system's settings where a refusal is taken back. */
enum class AlarmsPage(private val action: String) {
    Notifications(Settings.ACTION_APP_NOTIFICATION_SETTINGS),

    /** `Alarms and reminders`, on Android 12. */
    Alarms("android.settings.REQUEST_SCHEDULE_EXACT_ALARM"),

    /** `Full screen notifications`, from Android 14 on. */
    FullScreen("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT");

    fun open(context: Context) {
        val page = Intent(action).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Android 7 has the page too, under names it does not tell of.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) page.putExtra("app_package", context.packageName).putExtra("app_uid", context.applicationInfo.uid)
        if (this != Notifications) page.data = Uri.fromParts("package", context.packageName, null)
        try {
            context.startActivity(page)
        } catch (_: ActivityNotFoundException) {
            // A maker left the page out: the app's own leads there too.
            context.startActivity(Permissions.settings(context))
        }
    }
}
