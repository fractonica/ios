package org.fractonica.instruments

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import kotlin.math.roundToInt
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import org.fractonica.node.NodeBattery

/**
 * The device's own battery, for a [org.fractonica.node.FleetNode]:
 *
 *     node.start(with = block, battery = SystemBattery.now)
 *     SystemBattery.changes().collect { node.set(battery = it) }
 *
 * `null`, and no changes, where there is none: a television, an emulator without one.
 */
object SystemBattery {
    private val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)

    /** The system keeps the last word on it, which anybody may read without waiting for the next. */
    val now: NodeBattery?
        get() = ThisDevice.context?.let { ContextCompat.registerReceiver(it, null, filter, ContextCompat.RECEIVER_NOT_EXPORTED) }?.let(::read)

    /** Its state now and at each change, until the collecting ends. */
    fun changes(): Flow<NodeBattery> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                read(intent)?.let(::trySend)
            }
        }
        val context = ThisDevice.context
        context?.let { ContextCompat.registerReceiver(it, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED) }
        awaitClose { context?.unregisterReceiver(receiver) }
    }.conflate().distinctUntilChanged()

    private fun read(intent: Intent): NodeBattery? {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val whole = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || whole <= 0 || !intent.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true)) return null
        return NodeBattery(
            percent = (level * 100.0 / whole).roundToInt(),
            charger = charger(
                intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1), isPlugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0,
            ),
        )
    }

    /** [status]: `BatteryManager.BATTERY_STATUS_…`. */
    internal fun charger(status: Int, isPlugged: Boolean): NodeBattery.Charger = when (status) {
        BatteryManager.BATTERY_STATUS_CHARGING -> NodeBattery.Charger.Charging
        BatteryManager.BATTERY_STATUS_FULL -> NodeBattery.Charger.Charged
        BatteryManager.BATTERY_STATUS_DISCHARGING -> NodeBattery.Charger.Unplugged
        // On its charger and held where it is, to spare it, or with a charger too weak: what an iPhone calls charging as well.
        BatteryManager.BATTERY_STATUS_NOT_CHARGING -> if (isPlugged) NodeBattery.Charger.Charging else NodeBattery.Charger.Unplugged
        else -> NodeBattery.Charger.Unknown
    }
}
