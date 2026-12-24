package org.fractonica.instruments

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.SensorManager
import android.os.Build
import org.fractonica.node.CameraWish
import org.fractonica.node.SensorWish
import org.fractonica.node.VibrationStep

/** The phone's own cameras, microphone, sensors, lamp and vibration, lent to the hub. */
internal class PhoneDevices(context: Context, feed: LiveFeed, tell: (LiveEvent) -> Unit) : LiveDevices {
    private val cameras = LiveCameras(context, feed, tell)
    private val microphone = LiveMicrophone(context, feed, tell)
    private val sensors = PhoneSensors(context, feed)
    private val torch = Torch(cameras) { tell(LiveEvent.LampOut) }
    private val vibrator = Vibrator(context)

    override val runsBoth: Boolean get() = PhoneCamera.runsBoth

    override fun permission(instrument: LiveInstrument): LivePermission {
        val permission = needs(instrument) ?: return LivePermission.Allowed
        val permissions = Permissions.shared ?: return LivePermission.Refused
        return when {
            // Allowed or not, the system tells nobody where the phone is.
            instrument == LiveInstrument.Place && !sensors.isLocationOn -> LivePermission.Refused
            permissions.isAllowed(permission) -> LivePermission.Allowed
            permissions.isRefusedForGood(permission) -> LivePermission.Refused
            else -> LivePermission.NotAsked
        }
    }

    override suspend fun ask(instrument: LiveInstrument): Boolean = needs(instrument)?.let { PhoneCamera.allowed(it) } ?: true

    override fun film(wishes: Map<LiveInstrument, CameraWish>) = cameras.film(wishes)
    override fun hear(rate: Int) = microphone.hear(rate)
    override fun measure(wishes: Map<LiveInstrument, SensorWish>) = sensors.measure(wishes)
    override fun shine(brightness: Double) = torch.shine(brightness)
    override fun vibrate(step: VibrationStep?) = vibrator.play(step)

    override suspend fun settled() {
        cameras.settled()
        microphone.settled()
    }

    companion object {
        /** Whether this phone has it. It is the same all its life. */
        fun isThere(instrument: LiveInstrument): Boolean {
            val context = ThisDevice.context ?: return false
            return when (instrument) {
                LiveInstrument.Back -> PhoneCamera.device(PhoneCamera.Position.Back) != null
                LiveInstrument.Front -> PhoneCamera.device(PhoneCamera.Position.Front) != null
                // An emulator's microphone is the computer's, which nobody lent.
                LiveInstrument.Mic -> !isEmulator && context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)
                LiveInstrument.Haptic -> Vibrator.isThere(context)
                LiveInstrument.Torch -> Torch.isThere
                LiveInstrument.Button, LiveInstrument.Screen -> true
                else -> PhoneSensors.has(instrument, context.getSystemService(SensorManager::class.java), context.packageManager)
            }
        }

        /** What of the system's own list an instrument needs. */
        private fun needs(instrument: LiveInstrument): Permission? = when (instrument) {
            LiveInstrument.Back, LiveInstrument.Front -> Permission.Camera
            LiveInstrument.Mic -> Permission.Microphone
            LiveInstrument.Place -> Permission.Place
            else -> null
        }

        private val isEmulator get() = Build.HARDWARE in setOf("ranchu", "goldfish", "cutf_cvm") || Build.FINGERPRINT.startsWith("generic")
    }
}
