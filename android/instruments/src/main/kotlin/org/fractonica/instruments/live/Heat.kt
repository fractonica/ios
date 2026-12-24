package org.fractonica.instruments

import android.os.Build
import android.os.PowerManager

/** Whether the phone is too warm for what it does. The system tells it from Android 10 on; an older phone says nothing. */
internal object Heat {
    /** Tells it now and whenever it changes, on the main thread. */
    fun follow(told: (isHot: Boolean) -> Unit) {
        val context = ThisDevice.context ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        context.getSystemService(PowerManager::class.java)
            ?.addThermalStatusListener(context.mainExecutor) { told(it >= PowerManager.THERMAL_STATUS_SEVERE) }
    }
}
