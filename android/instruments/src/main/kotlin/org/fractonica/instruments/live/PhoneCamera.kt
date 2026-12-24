package org.fractonica.instruments

import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.util.Range
import android.util.Size
import kotlin.math.abs
import kotlin.math.atan
import org.fractonica.link.attempt

/** What the story camera, the code scanner and the live cameras ask of the phone in the same way. */
object PhoneCamera {
    enum class Position { Back, Front }

    /**
     * A camera to open, and how wide it is to look: a phone with several lenses on one side may give them as one camera, and
     * [zoom] below 1 takes the widest of them (`CONTROL_ZOOM_RATIO`, Android 11).
     */
    data class Lens(val id: String, val zoom: Float = 1f)

    fun manager(): CameraManager? = ThisDevice.context?.getSystemService(CameraManager::class.java)

    /** What is known of a camera; it does not change. `null` for one that has gone (an external one that was pulled out). */
    fun characteristics(id: String): CameraCharacteristics? = attempt { manager()?.getCameraCharacteristics(id) }

    /** The side's usual camera; the system lists it before the others. */
    fun device(position: Position): String? = all(position).firstOrNull()

    private fun all(position: Position): List<String> {
        val facing = when (position) {
            Position.Back -> CameraCharacteristics.LENS_FACING_BACK
            Position.Front -> CameraCharacteristics.LENS_FACING_FRONT
        }
        return attempt { manager()?.cameraIdList }.orEmpty().filter { id ->
            val camera = characteristics(id) ?: return@filter false
            camera[CameraCharacteristics.LENS_FACING] == facing &&
                // Not one that measures depth only.
                camera[CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES]
                    ?.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE) == true
        }
    }

    /**
     * The cameras of one side a story is filmed with, the best first: at the back the widest lens the device has (0.5×; the
     * owner, 2026-12-23), and the usual one where it has no other. Each square of a story is cut from the picture's middle,
     * which the usual lens leaves narrow.
     */
    fun forStories(position: Position): List<Lens> {
        val usual = device(position) ?: return emptyList()
        if (position == Position.Front) return listOf(Lens(usual))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val least = characteristics(usual)?.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.lower ?: 1f
            if (least < 0.9f) return listOf(Lens(usual, zoom = least), Lens(usual))
        }
        val angle = characteristics(usual)?.let(::angle) ?: 0.0
        val wide = all(position).drop(1).map { it to (characteristics(it)?.let(::angle) ?: 0.0) }
            .filter { it.second > angle * 1.15 }.maxByOrNull { it.second }
        return listOfNotNull(wide?.let { Lens(it.first) }, Lens(usual))
    }

    /** How wide a camera looks along the sensor's long side, in radians. */
    private fun angle(of: CameraCharacteristics): Double {
        val sensor = of[CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE] ?: return 0.0
        val focal = of[CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS]?.minOrNull() ?: return 0.0
        return 2 * atan(sensor.width / (2.0 * focal))
    }

    /** Whether these two can run at once. No phone before Android 11 says so. */
    fun runTogether(one: String, other: String): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            attempt { manager()?.concurrentCameraIds }.orEmpty().any { one in it && other in it }

    /** Whether the back and the front camera can run at once. */
    val runsBoth: Boolean by lazy {
        val back = device(Position.Back)
        val front = device(Position.Front)
        back != null && front != null && runTogether(back, front)
    }

    /** Whether the person was asked for it, whatever they said. */
    fun wasAsked(permission: Permission): Boolean = Permissions.shared?.wasAsked(permission) ?: false

    /** Whether the app may use it. The person is asked where they were not yet. */
    suspend fun allowed(permission: Permission): Boolean = Permissions.shared?.ask(permission) ?: false

    /** The sizes a camera gives the app's own code pictures in. */
    fun sizes(of: CameraCharacteristics): List<Size> =
        of[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP]?.getOutputSizes(ImageFormat.YUV_420_888).orEmpty().asList()

    /**
     * Of these, 16 : 9 with so many lines, as every phone has; else the next one that is enough; else the largest. Sides as the
     * sensor lies: `width` is the long one.
     */
    fun pick(sizes: List<Pair<Int, Int>>, lines: Int): Pair<Int, Int>? {
        fun isWide(size: Pair<Int, Int>) = abs(size.first * 9 - size.second * 16) < 16 * 9
        return sizes.filter { isWide(it) && it.second >= lines }.minByOrNull { it.second }
            ?: sizes.filter { it.second >= lines }.minByOrNull { it.first * it.second }
            ?: sizes.maxByOrNull { it.first * it.second }
    }

    /** Thirty pictures a second, always, where the camera can: else the pace that comes nearest and is steadiest. */
    internal fun pace(ranges: List<Pair<Int, Int>>): Pair<Int, Int>? =
        ranges.minWithOrNull(compareBy({ abs(it.second - 30) }, { -it.first }))

    fun pace(of: CameraCharacteristics): Range<Int>? =
        of[CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES]
            ?.map { it.lower to it.upper }?.let(::pace)?.let { Range(it.first, it.second) }
}
