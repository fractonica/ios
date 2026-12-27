package org.fractonica.instruments

import android.app.Activity
import android.view.WindowManager
import java.lang.ref.WeakReference

/**
 * The one place that keeps the screen on: while anyone needs it. The app leaves the hub when the screen goes dark, so a stream
 * needs it as a story or a call does, and the end of one is not the end of the other. On the main thread.
 *
 * Android keeps a window's screen on, not an app's: each activity says [follow] when it is made.
 */
class Awake internal constructor() {
    enum class Reason { Story, Live, Call, Watch, Device, Screen, Saver, Standby }

    var reasons: Set<Reason> = emptySet()
        private set
    private var windows = emptyList<WeakReference<Activity>>()

    fun set(reason: Reason, needed: Boolean) {
        val before = reasons
        reasons = if (needed) before + reason else before - reason
        if (before.isEmpty() != reasons.isEmpty()) windows.forEach { window -> window.get()?.let(::tell) }
    }

    /** Keeps this activity's screen on from now on, while anyone needs it. */
    fun follow(activity: Activity) {
        windows = windows.filter { it.get().let { one -> one != null && !one.isDestroyed && one !== activity } } + WeakReference(activity)
        tell(activity)
    }

    private fun tell(activity: Activity) {
        val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        if (reasons.isEmpty()) activity.window.clearFlags(flag) else activity.window.addFlags(flag)
    }

    companion object {
        val shared = Awake()
    }
}
