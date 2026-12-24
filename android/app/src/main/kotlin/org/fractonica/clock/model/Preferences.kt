package org.fractonica.clock.model

import android.content.SharedPreferences
import androidx.core.content.edit
import org.fractonica.clock.stories.StoryCameras
import org.fractonica.kit.Level

/**
 * What survives a relaunch: the mode, the focus level and the cameras a story was last filmed with.
 *
 * @param store the app's `SharedPreferences`; `null` in a test that runs without Android: everything is as at first.
 * @param writes a launch that pins state ([LaunchArguments.pinsState]) reads the store and writes nothing.
 */
class Preferences(private val store: SharedPreferences?, private val writes: Boolean) {
    val mode: DisplayMode get() = store?.getString(MODE, null)?.let(DisplayMode::of) ?: DisplayMode.Pure

    /** The Helion until the person turns the limb. */
    val focus: Level get() = store?.getInt(FOCUS, -1)?.let(Level::of)?.let(AppModel::focusable) ?: Level.helion

    /** The cameras a story was last filmed with; both until the person turns. */
    val storyCameras: StoryCameras
        get() = store?.takeIf { writes }?.getString(CAMERAS, null)?.let(StoryCameras::of) ?: StoryCameras.Both

    fun save(mode: DisplayMode) = write { putString(MODE, mode.rawValue) }

    fun save(focus: Level) = write { putInt(FOCUS, focus.index) }

    fun save(cameras: StoryCameras) = write { putString(CAMERAS, cameras.rawValue) }

    private fun write(change: SharedPreferences.Editor.() -> Unit) {
        if (writes) store?.edit { change() }
    }

    companion object {
        /** The store's name. */
        const val NAME = "fractonica"
        private const val MODE = "mode"
        private const val FOCUS = "focus"
        private const val CAMERAS = "storyCameras"
    }
}
