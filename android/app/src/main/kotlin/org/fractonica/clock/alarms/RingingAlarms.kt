package org.fractonica.clock.alarms

import android.app.NotificationManager
import android.content.Context
import android.os.Build

/** Whether calls may ring as the system's alarms: at their second, through silence and Do Not Disturb, until they are taken. */
enum class RingingPermission { Refused, Allowed }

/**
 * The part of the system's alarms the calls use. An alarm rings like the clock's own: on a silent phone, on the locked screen,
 * until it is answered or stopped. The app's own is [SystemRingingAlarms]; a pinned launch and the tests have
 * [MemoryRingingAlarms].
 */
interface RingingAlarms {
    suspend fun permission(): RingingPermission

    /** Whether a call may light the locked phone and fill its screen. */
    suspend fun fillsScreen(): Boolean

    /** Makes what is set exactly `alarms`. One that rings now is left alone. */
    suspend fun set(alarms: List<QueuedAlarm>)

    /** Ends the ringing of whatever rings now: the app rings it itself. */
    suspend fun hush()
}

/** A set kept in memory: what the tests have. */
class MemoryRingingAlarms(private val permission: RingingPermission = RingingPermission.Allowed) : RingingAlarms {
    var alarms: List<QueuedAlarm> = emptyList()
        private set
    var hushed = 0
        private set

    override suspend fun permission(): RingingPermission = permission

    override suspend fun fillsScreen(): Boolean = true

    override suspend fun set(alarms: List<QueuedAlarm>) {
        this.alarms = alarms
    }

    override suspend fun hush() {
        hushed += 1
    }
}

/** The system's own: an [AlarmQueue] of its alarm clocks, and [RingingService], which rings. */
class SystemRingingAlarms(private val context: Context) : RingingAlarms {
    private val queue = AlarmQueue.calls(context)

    override suspend fun permission(): RingingPermission =
        if (AlarmQueue.canBeExact(context)) RingingPermission.Allowed else RingingPermission.Refused

    override suspend fun fillsScreen(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
        context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    override suspend fun set(alarms: List<QueuedAlarm>) {
        val now = System.currentTimeMillis()
        queue.set(alarms.map { WaitingAlarm.of(it, now) }, now)
    }

    override suspend fun hush() = RingingService.hush()
}
