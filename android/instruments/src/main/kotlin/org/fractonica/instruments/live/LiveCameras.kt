package org.fractonica.instruments

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.SensorManager
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.media.Image
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.Surface
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred
import org.fractonica.node.CameraWish

/**
 * The cameras that stream, each in a session of its own. Another size, quality or pace is the encoder's to follow, not the
 * camera's. One joins or leaves with a short gap for the other: Android wants cameras that run together to be opened together,
 * before either is told what to do.
 */
@SuppressLint("MissingPermission") // The person's switch asked for it; without it a camera refuses, and that is one of its errors.
internal class LiveCameras(context: Context, feed: LiveFeed, private val tell: (LiveEvent) -> Unit) {
    val manager: CameraManager = context.getSystemService(CameraManager::class.java)

    /** The lamp's as well: it belongs to the back camera. */
    val handler = Handler(HandlerThread("fr-cameras").apply { start() }.looper)
    private val frames = Handler(HandlerThread("fr-frames").apply { start() }.looper)
    private val level = Level(context.getSystemService(SensorManager::class.java), handler)
    private val encoders = feed.table.cameras.associateWith { camera ->
        PictureEncoder { bytes, length, age -> feed.give(picture = bytes, length = length, of = camera, age = age) }
    }

    // The rest is touched on `handler` only.
    private var wishes = emptyMap<LiveInstrument, CameraWish>()
    private val parts = LinkedHashMap<LiveInstrument, Part>()

    /** The lines each camera gives: 720, or 1080 once a stream wanted more. */
    private var lines = 0

    /** Another app has them, or the system: until it says that one is free ([freed]). */
    private var areTaken = false

    /**
     * Cameras on their way to being open. One cannot be called back, only closed when it is there, and asked for twice it would
     * be taken from ourselves: what changes meanwhile [isPostponed].
     */
    private var opening = 0
    private var isPostponed = false
    private val waiting = ArrayList<CompletableDeferred<Unit>>()

    /** Calls the lamp when the back camera came or went, which puts it out. */
    var onBack: () -> Unit = {}

    /** How bright the lamp is while the back camera runs: then only its own session may light it. */
    private var light = 0.0

    /** One camera that is open, or about to be. */
    private class Part(val camera: LiveInstrument, val id: String, val about: CameraCharacteristics) {
        var device: CameraDevice? = null
        var session: CameraCaptureSession? = null
        var pictures: Pictures? = null
        var surface: Surface? = null
        val sensor = about[CameraCharacteristics.SENSOR_ORIENTATION] ?: 0

        /** Whether its pictures are timed by the clock that goes on in sleep. */
        val isRealTime = about[CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE] == CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME

        /** Touched on `frames` only. The oldest kind of camera does not say whether it adjusts. */
        val firstLight = FirstLight(
            least = when (about[CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL]) {
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> 0.5
                else -> 0.0
            },
        )

        @Volatile
        var adjusts = true

        fun rest() {
            session?.close()
            session = null
            pictures?.end()
            pictures = null
        }

        fun close() {
            rest()
            device?.close()
            device = null
        }
    }

    /**
     * What a camera hands over. Its memory goes with the reader, and the encoder reads it where it lies: a reader that is done
     * with is closed when the last picture has come back.
     */
    private class Pictures(private val reader: ImageReader) {
        private var held = 0
        private var isEnding = false

        @Synchronized
        fun latest(): Image? {
            if (isEnding) return null
            val image = try {
                reader.acquireLatestImage()
            } catch (_: IllegalStateException) {
                // All of them are out.
                null
            }
            if (image != null) held += 1
            return image
        }

        @Synchronized
        fun back(image: Image) {
            image.close()
            held -= 1
            if (isEnding && held == 0) reader.close()
        }

        @Synchronized
        fun end() {
            isEnding = true
            if (held == 0) reader.close()
        }
    }

    fun film(wishes: Map<LiveInstrument, CameraWish>) {
        handler.post {
            this.wishes = wishes
            encoders.forEach { (camera, encoder) -> encoder.set(wishes[camera]) }
            follow()
        }
    }

    /** Until all that was asked for is done, and no camera is on its way. */
    suspend fun settled() {
        val done = CompletableDeferred<Unit>()
        handler.post {
            waiting += done
            settle()
        }
        done.await()
    }

    private fun settle() {
        if (opening > 0) return
        if (isPostponed) {
            isPostponed = false
            follow()
            if (opening > 0) return
        }
        waiting.forEach { it.complete(Unit) }
        waiting.clear()
    }

    // The cameras

    private fun follow() {
        if (wishes.isEmpty()) return end()
        if (areTaken) return
        // A size that shrinks is left to the encoder: another one of the camera's shows as a gap.
        val wanted = max(if (wishes.values.any { it.shortSide > 720 }) 1080 else 720, lines)
        if (parts.keys == wishes.keys && wanted == lines) return
        if (opening > 0) {
            isPostponed = true
            return
        }
        lines = wanted
        val gone = parts.keys - wishes.keys
        gone.forEach { parts.remove(it)?.close() }
        // Those that stay wait for the new one, or begin anew with the new size.
        parts.values.forEach { it.rest() }
        if (LiveInstrument.Back in gone) onBack()
        LiveTable.phone.cameras.filter { it in wishes && it !in parts }.forEach { if (!areTaken) open(it) }
        begin()
    }

    private fun end() {
        val hadBack = LiveInstrument.Back in parts
        parts.values.forEach { it.close() }
        parts.clear()
        lines = 0
        isPostponed = false
        areTaken = false
        freed.forget()
        level.feel(false)
        if (hadBack) onBack()
    }

    private fun open(camera: LiveInstrument) {
        val id = PhoneCamera.device(if (camera == LiveInstrument.Front) PhoneCamera.Position.Front else PhoneCamera.Position.Back) ?: return
        val part = Part(camera, id, PhoneCamera.characteristics(id) ?: return)
        parts[camera] = part
        opening += 1
        var isOpening = true
        fun arrived() {
            if (isOpening) opening -= 1
            isOpening = false
        }
        try {
            manager.openCamera(
                id,
                object : CameraDevice.StateCallback() {
                    override fun onOpened(device: CameraDevice) {
                        arrived()
                        if (parts[camera] === part) {
                            part.device = device
                            begin()
                        } else {
                            device.close()
                        }
                        settle()
                    }

                    override fun onDisconnected(device: CameraDevice) {
                        arrived()
                        device.close()
                        if (parts[camera] === part) taken()
                        settle()
                    }

                    override fun onError(device: CameraDevice, error: Int) {
                        arrived()
                        device.close()
                        if (parts[camera] === part) {
                            when (error) {
                                ERROR_CAMERA_IN_USE, ERROR_MAX_CAMERAS_IN_USE, ERROR_CAMERA_DISABLED -> taken()
                                else -> again()
                            }
                        }
                        settle()
                    }
                },
                handler,
            )
        } catch (error: CameraAccessException) {
            arrived()
            if (error.reason == CameraAccessException.CAMERA_ERROR) again() else taken()
        } catch (_: SecurityException) {
            // The person took the permission back: the switch follows when the app is on screen again.
            arrived()
            parts.remove(camera)
        } catch (_: IllegalArgumentException) {
            // The camera has gone (one that was plugged in).
            arrived()
            parts.remove(camera)
        }
    }

    /** Tells all of them what to do, once the last one is open. */
    private fun begin() {
        if (parts.isEmpty() || parts.values.any { it.device == null }) return
        level.feel(true)
        parts.values.toList().filter { it.pictures == null }.forEach { begin(it, lines) }
    }

    private fun begin(part: Part, lines: Int) {
        val device = part.device ?: return
        val size = PhoneCamera.pick(PhoneCamera.sizes(part.about).map { it.width to it.height }, lines) ?: return
        // One is being encoded, one waits, and the camera fills the others.
        val reader = ImageReader.newInstance(size.first, size.second, ImageFormat.YUV_420_888, 4)
        val pictures = Pictures(reader)
        part.pictures = pictures
        reader.setOnImageAvailableListener({ took(part, pictures) }, frames)
        val surface = reader.surface
        val told = object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(session: CameraCaptureSession) {
                if (parts[part.camera] !== part || part.pictures !== pictures) return session.close()
                part.session = session
                part.surface = surface
                run(part)
                if (part.camera == LiveInstrument.Back) onBack()
            }

            override fun onConfigureFailed(session: CameraCaptureSession) {
                if (parts[part.camera] !== part || part.pictures !== pictures) return
                part.rest()
                // Fewer lines, where the phone cannot give so many of both. At that it stays: it is not tried again at every wish.
                if (lines > 720) begin(part, 720)
            }
        }
        try {
            // The way that came after it wants another description of the same.
            @Suppress("DEPRECATION")
            device.createCaptureSession(listOf(surface), told, handler)
        } catch (_: CameraAccessException) {
            again()
        } catch (_: IllegalStateException) {
            // Closed on the way here: what closed it says so itself.
        }
    }

    private fun run(part: Part) {
        val device = part.device ?: return
        val surface = part.surface ?: return
        try {
            val request = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD)
            request.addTarget(surface)
            PhoneCamera.pace(part.about)?.let { request[CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE] = it }
            val focuses = part.about[CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES]
            if (focuses?.contains(CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO) == true) {
                request[CaptureRequest.CONTROL_AF_MODE] = CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
            }
            if (part.camera == LiveInstrument.Back && light > 0) {
                request[CaptureRequest.FLASH_MODE] = CaptureRequest.FLASH_MODE_TORCH
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                    val most = part.about[CameraCharacteristics.FLASH_TORCH_STRENGTH_MAX_LEVEL] ?: 1
                    if (most > 1) request[CaptureRequest.FLASH_STRENGTH_LEVEL] = (light * most).roundToInt().coerceIn(1, most)
                }
            }
            part.session?.setRepeatingRequest(request.build(), Watch(part), handler)
        } catch (_: CameraAccessException) {
            again()
        } catch (_: IllegalStateException) {
            // Closed on the way here.
        }
    }

    /** What the camera says of itself with each picture. */
    private class Watch(private val part: Part) : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(session: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult) {
            val exposes = result[CaptureResult.CONTROL_AE_STATE]
            val whitens = result[CaptureResult.CONTROL_AWB_STATE]
            part.adjusts = exposes == CaptureResult.CONTROL_AE_STATE_SEARCHING || exposes == CaptureResult.CONTROL_AE_STATE_INACTIVE ||
                whitens == CaptureResult.CONTROL_AWB_STATE_SEARCHING || whitens == CaptureResult.CONTROL_AWB_STATE_INACTIVE
        }
    }

    /** Built anew, a moment later, if they are still wanted. */
    private fun again() {
        parts.values.forEach { it.close() }
        parts.clear()
        lines = 0
        onBack()
        handler.removeCallbacks(anew)
        handler.postDelayed(anew, 500)
    }

    private val anew = Runnable { follow() }

    // Another app

    private fun taken() {
        parts.values.forEach { it.close() }
        parts.clear()
        lines = 0
        if (areTaken) return
        areTaken = true
        level.feel(false)
        tell(LiveEvent.CamerasTaken(true))
        onBack()
        // It says at once which ones are free now.
        manager.registerAvailabilityCallback(freed, handler)
    }

    private val freed = Freed()

    private inner class Freed : CameraManager.AvailabilityCallback() {
        private val free = HashSet<String>()

        override fun onCameraAvailable(cameraId: String) {
            free += cameraId
            // Not at once: in the moment between two apps it is nobody's, and taken back it would be taken from the other one.
            handler.postDelayed({ look() }, 700)
        }

        override fun onCameraUnavailable(cameraId: String) {
            free -= cameraId
        }

        fun forget() {
            manager.unregisterAvailabilityCallback(this)
            free.clear()
        }

        private fun look() {
            if (!areTaken) return
            val needed = wishes.keys.mapNotNull {
                PhoneCamera.device(if (it == LiveInstrument.Front) PhoneCamera.Position.Front else PhoneCamera.Position.Back)
            }
            if (!free.containsAll(needed)) return
            forget()
            areTaken = false
            tell(LiveEvent.CamerasTaken(false))
            follow()
        }
    }

    // The lamp

    /**
     * Lights the lamp with the back camera's own session. `false` where that does not run: then the lamp is by itself
     * ([CameraManager.setTorchMode]), which the system refuses while the camera is open.
     */
    fun shine(brightness: Double): Boolean {
        light = brightness
        val back = parts[LiveInstrument.Back] ?: return false
        if (back.session != null) run(back)
        return true
    }

    // What comes in (on `frames`)

    private fun took(part: Part, pictures: Pictures) {
        val image = pictures.latest() ?: return
        val time = image.timestamp / 1e9
        if (!part.firstLight.isGood(time) { part.adjusts }) return pictures.back(image)
        val now = (if (part.isRealTime) SystemClock.elapsedRealtimeNanos() else System.nanoTime()) / 1e9
        // A clock that is neither would say days.
        val age = (now - time).takeIf { it in 0.0..5.0 } ?: 0.0
        val turn = level.held.picture(part.sensor, isFront = part.camera == LiveInstrument.Front)
        val planes = image.planes.map { Picture.Plane(it.buffer, it.pixelStride, it.rowStride) }
        val picture = Picture(planes[0], planes[1], planes[2], image.width, image.height, turn) { pictures.back(image) }
        encoders[part.camera]?.offer(picture, at = time, age = age)
    }
}
