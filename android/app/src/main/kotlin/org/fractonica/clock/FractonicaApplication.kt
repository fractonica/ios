package org.fractonica.clock

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.launch
import org.fractonica.clock.alarms.RingTone
import org.fractonica.clock.calls.EmojiCatalog
import org.fractonica.clock.calls.openPinnedCall
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.LaunchArguments
import org.fractonica.instruments.ThisDevice
import org.fractonica.look.Face

/**
 * The process: one model, for as long as it lives.
 *
 * What wakes it without a window (an alarm's receiver) has the same model, through [model]. The model's clock, its links and
 * its instruments run only while the app is on screen.
 */
class FractonicaApplication : Application() {
    private var made: Phases? = null

    override fun onCreate() {
        super.onCreate()
        Face.load(this)
        ThisDevice.load(this)
        RingTone.load(this)
        EmojiCatalog.load { assets.open("emoji.txt").reader().use { it.readText() } }
    }

    /**
     * The one model, made when it is first asked for: by the activity, with what it was launched with, or by what runs without
     * one, with nothing pinned. Later arguments change nothing: start a pinned launch with `am start -S`, which ends the
     * process first. The system may then wake the alarms' receiver before the activity (Android 15 tells an app that was
     * stopped of a restart): what that one made is given up for the pinned one, which must not have the person's journal.
     */
    fun model(arguments: LaunchArguments = LaunchArguments.none): AppModel {
        val lifecycle = ProcessLifecycleOwner.get().lifecycle
        made?.let {
            if (it.wasSeen || !arguments.pinsState) return it.model
            lifecycle.removeObserver(it)
        }
        return Phases(AppModel(arguments, this)).also {
            made = it
            lifecycle.addObserver(it)
        }.model
    }

    /** The app comes on screen and leaves it: the iPhone's `scenePhase`. */
    private class Phases(val model: AppModel) : DefaultLifecycleObserver {
        var wasSeen = false
            private set

        override fun onStart(owner: LifecycleOwner) {
            wasSeen = true
            activate()
            model.followStandby(isShown = true)
            model.openPinnedCall()
        }

        override fun onResume(owner: LifecycleOwner) {
            // Again: the person may be back from the system's settings, where a camera was allowed.
            activate()
            // In front the app rings a node's call itself.
            model.calls.activate()
            refill()
        }

        override fun onStop(owner: LifecycleOwner) {
            // The clock runs only while it can be seen, and so does the journal's link to its hub. The app is among the hub's
            // devices while it is on screen.
            model.stop()
            model.followStandby(isShown = false)
            model.journal.rest()
            model.live.rest()
            model.watch.rest()
            model.fleet.rest()
            model.calls.rest()
            refill()
        }

        private fun activate() {
            model.start()
            model.journal.activate()
            model.live.activate()
            model.fleet.activate()
            model.watch.activate()
        }

        /** The alarms' queue is filled when the app comes to the front and when it leaves it. */
        private fun refill() {
            model.scope.launch { model.refillAlarms() }
        }
    }
}
