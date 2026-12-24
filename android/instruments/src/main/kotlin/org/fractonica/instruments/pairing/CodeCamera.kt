package org.fractonica.instruments

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Size
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.google.zxing.PlanarYUVLuminanceSource
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.fractonica.link.Tick
import org.fractonica.link.attempt
import org.fractonica.link.client.PairingLink

/**
 * The camera and the reading of its frames, on a thread of their own: nothing of it runs on the main thread but the picture.
 *
 * [isReal]: whether it may open a camera at all: not in a demo, nor in a test.
 */
class CodeCamera(private val isReal: Boolean = true) {
    enum class State(val spoken: String) {
        Asking("Asking"),
        Running("On"),
        Refused("Refused"),
        None("No camera"),
    }

    private val read = Channel<PairingLink>(Channel.CONFLATED)

    /** Each pairing link read, once per start. */
    val links: Flow<PairingLink> = read.receiveAsFlow()

    private val thread = Handler(HandlerThread("org.fractonica.scan").apply { start() }.looper)
    private val queue = thread.asCoroutineDispatcher()

    // The rest is touched on that thread only.
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var reader: ImageReader? = null
    private var glass: SurfaceTexture? = null
    private var isReading = false
    private var lastLook: Tick? = null

    /** How the picture comes from the camera: its size, and by how many degrees it is turned. */
    internal class Picture(val size: Size, val turn: Int)

    /** Told of the picture before the first one comes. On the camera's thread. */
    internal var onPicture: ((Picture) -> Unit)? = null
        set(value) {
            field = value
            picture?.let { value?.invoke(it) }
        }
    @Volatile
    private var picture: Picture? = null

    /** Asks for the camera where it must, and starts it. */
    suspend fun start(): State {
        // An emulator's camera may be this computer's.
        val manager = PhoneCamera.manager()?.takeIf { isReal && !ThisDevice.isEmulator } ?: return State.None
        val id = PhoneCamera.device(PhoneCamera.Position.Back) ?: PhoneCamera.device(PhoneCamera.Position.Front) ?: return State.None
        if (!PhoneCamera.allowed(Permission.Camera)) return State.Refused
        return withContext(queue) {
            if (device != null) return@withContext State.Running
            val device = attempt { open(manager, id) } ?: return@withContext State.None
            this@CodeCamera.device = device
            attempt { setUp(manager.getCameraCharacteristics(id)) } ?: return@withContext State.None
            isReading = true
            show()
            State.Running
        }
    }

    // It was asked for in `start`.
    @SuppressLint("MissingPermission")
    private suspend fun open(manager: CameraManager, id: String): CameraDevice? = suspendCancellableCoroutine { answer ->
        manager.openCamera(id, object : CameraDevice.StateCallback() {
            override fun onOpened(camera: CameraDevice) = answer.resume(camera) { _, late, _ -> late.close() }
            override fun onDisconnected(camera: CameraDevice) = lost(camera)
            override fun onError(camera: CameraDevice, error: Int) = lost(camera)

            /** Another app has it now, or it failed. */
            private fun lost(camera: CameraDevice) {
                camera.close()
                if (camera === device) letGo()
                if (answer.isActive) answer.resume(null)
            }

            override fun onClosed(camera: CameraDevice) {
                closed?.invoke()
                closed = null
            }
        }, thread)
    }

    private var closed: (() -> Unit)? = null

    private fun setUp(camera: CameraCharacteristics) {
        val sizes = PhoneCamera.sizes(camera)
        // Enough to read a code across a table, and quick to look through.
        val size = sizes.filter { it.width <= 1280 && it.height <= 960 }.maxByOrNull { it.width * it.height } ?: sizes.minBy { it.width * it.height }
        val picture = Picture(size, camera[CameraCharacteristics.SENSOR_ORIENTATION] ?: 90)
        this.picture = picture
        onPicture?.invoke(picture)
        reader = ImageReader.newInstance(size.width, size.height, ImageFormat.YUV_420_888, 2).apply {
            setOnImageAvailableListener({ from -> attempt { from.acquireLatestImage() }?.use(::look) }, thread)
        }
    }

    /** Where the picture is drawn, or (`null`) no longer. From any thread. */
    internal fun show(on: SurfaceTexture?) {
        thread.post {
            glass = on
            show()
        }
    }

    private fun show() {
        val device = device ?: return
        val reader = reader ?: return
        val size = picture?.size ?: return
        session?.let { attempt { it.close() } }
        session = null
        val glass = glass?.let {
            it.setDefaultBufferSize(size.width, size.height)
            Surface(it)
        }
        val places = listOfNotNull(reader.surface, glass)
        attempt {
            val request = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                places.forEach(::addTarget)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
            }.build()
            // The newer call is Android 9's.
            @Suppress("DEPRECATION")
            device.createCaptureSession(places, object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(now: CameraCaptureSession) {
                    if (device !== this@CodeCamera.device) return
                    session = now
                    try {
                        now.setRepeatingRequest(request, null, thread)
                    } catch (_: CameraAccessException) {
                        // It was lost in this moment: said in `lost`.
                    } catch (_: IllegalStateException) {
                        // Another session took its place.
                    }
                }

                override fun onConfigureFailed(now: CameraCaptureSession) = Unit
                override fun onClosed(now: CameraCaptureSession) {
                    glass?.release()
                }
            }, thread)
        }
    }

    private fun look(frame: Image) {
        // A few looks a second read a code as soon as it is held still, and leave the phone cool.
        if (!isReading || lastLook?.let { it.age <= LOOKS_EVERY } == true) return
        lastLook = Tick.now
        val light = frame.planes[0]
        val row = light.rowStride
        // The last row may end where the picture does.
        val bytes = ByteArray(row * frame.height).also { light.buffer.get(it, 0, minOf(it.size, light.buffer.remaining())) }
        val picture = PlanarYUVLuminanceSource(bytes, row, frame.height, 0, 0, frame.width, frame.height, false)
        val link = PairingScan.link(PairingScan.payloads(picture)) ?: return
        isReading = false
        read.trySend(link)
    }

    /** Returns when the camera is free for someone else. */
    suspend fun stop() = withContext(NonCancellable + queue) {
        val device = device ?: return@withContext
        letGo()
        withTimeoutOrNull(2.seconds) {
            suspendCancellableCoroutine { done ->
                closed = { if (done.isActive) done.resume(Unit) }
                device.close()
            }
        }
        Unit
    }

    private fun letGo() {
        isReading = false
        session = null
        device = null
        reader?.close()
        reader = null
    }

    /** It is not started again. */
    fun end() {
        thread.looper.quitSafely()
    }

    private companion object {
        const val LOOKS_EVERY = 0.15
    }
}

/** The camera's picture, filling its view. */
@Composable
fun CameraPreview(camera: CodeCamera, modifier: Modifier = Modifier) {
    AndroidView(::CameraPreviewView, modifier, update = { it.camera = camera }, onRelease = { it.camera = null })
}

@SuppressLint("ViewConstructor")
private class CameraPreviewView(context: Context) : TextureView(context), TextureView.SurfaceTextureListener {
    private var picture: CodeCamera.Picture? = null
    var camera: CodeCamera? = null
        set(value) {
            if (value === field) return
            field?.onPicture = null
            field = value
            value?.onPicture = { picture ->
                post {
                    this.picture = picture
                    fill()
                }
            }
            value?.show(surfaceTexture)
        }

    init {
        surfaceTextureListener = this
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        camera?.show(surface)
        fill()
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = fill()
    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        camera?.show(null)
        return true
    }

    /**
     * The view stretches the picture over itself, upright for a phone that is held upright. Here it gets its own shape back,
     * is turned as the display is, and fills the view.
     */
    private fun fill() {
        val size = picture?.size ?: return
        val isAcross = picture?.turn?.rem(180) == 90
        val (wide, high) = if (isAcross) size.height.toFloat() to size.width.toFloat() else size.width.toFloat() to size.height.toFloat()
        val turn = display?.rotation ?: Surface.ROTATION_0
        val (shownWide, shownHigh) = if (turn % 2 == 1) high to wide else wide to high
        val scale = max(width / shownWide, height / shownHigh)
        val (x, y) = width / 2f to height / 2f
        setTransform(Matrix().apply {
            postScale(wide / width, high / height, x, y)
            postRotate(-90f * turn, x, y)
            postScale(scale, scale, x, y)
        })
    }
}
