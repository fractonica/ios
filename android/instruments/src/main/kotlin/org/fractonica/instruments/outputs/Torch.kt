package org.fractonica.instruments

import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

/**
 * `torch`: the lamp beside the back camera. The system asks the person nothing about it. While the hub watches that camera, its
 * session lights the lamp ([LiveCameras.shine]); else the system does.
 *
 * @param isOut it cannot be lit now, or somebody else put it out.
 */
internal class Torch(private val cameras: LiveCameras, private val isOut: () -> Unit) {
    private val id = PhoneCamera.device(PhoneCamera.Position.Back)
    private val handler = cameras.handler

    /** The newest wish that the cameras' thread has not seen yet. A blink may be faster than the lamp. */
    private val next = AtomicReference<Double?>(null)

    /** How many strengths the system lights it in: 1, where it is only on or off, and before Android 13. */
    private val most: Int =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || id == null) {
            1
        } else {
            PhoneCamera.characteristics(id)?.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1
        }

    // The rest is touched on `handler` only.
    private var level = 0.0
    private var tries = 0
    private var isWatched = false

    /** What the system says of it. */
    private var isLit = false

    init {
        // Its camera came or went, and the lamp with it.
        cameras.onBack = {
            tries = 0
            if (level > 0) follow()
        }
    }

    /** So bright from now on, up to 1; 0 is out. */
    fun shine(brightness: Double) {
        if (next.getAndSet(brightness.coerceIn(0.0, 1.0)) != null) return
        handler.post {
            level = next.getAndSet(null) ?: return@post
            tries = 0
            follow()
        }
    }

    private fun follow() {
        handler.removeCallbacks(again)
        if (id == null || cameras.shine(level)) return
        if (!isWatched) {
            isWatched = true
            cameras.manager.registerTorchCallback(watch, handler)
        }
        try {
            when {
                level == 0.0 -> cameras.manager.setTorchMode(id, false)
                most > 1 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                    cameras.manager.turnOnTorchWithStrengthLevel(id, (level * most).roundToInt().coerceIn(1, most))
                else -> cameras.manager.setTorchMode(id, true)
            }
        } catch (_: CameraAccessException) {
            // A camera that is just closing still has it; another app may keep it, and a phone that is too hot does not light it.
            if (level == 0.0) return
            if (tries < 10) {
                tries += 1
                handler.postDelayed(again, 200)
            } else {
                out()
            }
        } catch (_: IllegalArgumentException) {
            if (level > 0) out()
        }
    }

    private val again = Runnable { follow() }

    private fun out() {
        level = 0.0
        isOut()
    }

    private val watch = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId != id) return
            isLit = enabled
            // The person did it, with the system's own switch, or the phone is too hot. A blink says so as well, a moment before it is lit again.
            handler.removeCallbacks(look)
            if (!enabled) handler.postDelayed(look, 400)
        }

        override fun onTorchModeUnavailable(cameraId: String) {
            if (cameraId != id) return
            isLit = false
            // Another app opened its camera. Ours said so itself.
            handler.removeCallbacks(look)
            handler.postDelayed(look, 400)
        }
    }

    private val look = Runnable { if (level > 0 && !isLit && !cameras.shine(level)) out() }

    companion object {
        val isThere: Boolean by lazy {
            PhoneCamera.device(PhoneCamera.Position.Back)?.let(PhoneCamera::characteristics)?.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
    }
}
