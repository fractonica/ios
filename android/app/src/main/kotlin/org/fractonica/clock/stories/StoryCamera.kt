package org.fractonica.clock.stories

import android.annotation.SuppressLint
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTimestamp
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.fractonica.instruments.Permission
import org.fractonica.instruments.PhoneCamera
import org.fractonica.instruments.SoundSession
import org.fractonica.instruments.SoundUse
import org.fractonica.instruments.ThisDevice
import org.fractonica.kit.attempt
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max

/**
 * The cameras and the microphone a story is filmed with. They only hand their frames to the [StoryStage], which shows and films
 * them.
 *
 * Where the phone can run both cameras at once ([CameraManager.getConcurrentCameraIds], Android 11), both run all the time, so
 * turning from one to the other, or to both, is only a matter of which frames are taken: the film has no gap. Elsewhere one
 * camera runs, both are not offered, and turning swaps it, with a short still in a story that runs.
 *
 * A call that rings, or another app, takes the microphone: Android gives this one silence meanwhile, and the picture goes on.
 * Whoever takes the cameras ends the film, as leaving the app does, and what was filmed is kept.
 *
 * @param hears whether the microphone may be opened: never on a pinned launch, nor on an emulator, whatever is said here.
 */
class StoryCamera(private val stage: StoryStage, private val hears: Boolean = true) {
    sealed interface State {
        data object Refused : State
        data object None : State

        /** Runs, and can show these. */
        data class Ready(val offers: List<StoryCameras>) : State
    }

    /** One camera that runs. */
    private class Part(val side: StorySide, val lens: PhoneCamera.Lens, val device: CameraDevice) {
        var eye: StoryStage.Eye? = null
        var session: CameraCaptureSession? = null

        fun rest() {
            session?.close()
            session = null
            eye?.close()
            eye = null
        }

        fun close() {
            rest()
            device.close()
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** The cameras come and go one after another. */
    private val turns = Mutex()
    private var parts = emptyList<Part>()
    private var offers = emptyList<StoryCameras>()
    private var cameras = StoryCameras.Back

    /** Between a start and a stop: nothing else starts the cameras. */
    @Volatile
    private var isWanted = false
    private var ear: StoryEar? = null

    /** Asks for what is not allowed yet, and starts the cameras; what they see then reaches the stage. */
    suspend fun start(cameras: StoryCameras): State {
        val manager = PhoneCamera.manager()
        if (manager == null || !hasCamera) return State.None
        if (!PhoneCamera.allowed(Permission.Camera)) return State.Refused
        val mayHear = hears && !ThisDevice.isEmulator && PhoneCamera.allowed(Permission.Microphone)
        // Not left in the middle: a camera that opens for someone who has gone would stay open.
        return withContext(NonCancellable + Dispatchers.Default) {
            turns.withLock {
                isWanted = true
                this@StoryCamera.cameras = cameras
                if (mayHear) SoundSession.shared.begin(SoundUse.Story)
                stage.set(hears = mayHear, clock = System::nanoTime)
                if (parts.isEmpty()) run(manager)
                if (parts.isEmpty()) {
                    end()
                    return@withLock State.None
                }
                if (mayHear && ear == null) ear = StoryEar(stage).also(Thread::start)
                State.Ready(offers)
            }
        }.also { if (it is State.Ready) watch(true) }
    }

    /** Ends the pictures, and returns when the cameras are free for someone else. The stage ends a filming that runs. */
    suspend fun stop() = withContext(NonCancellable + Dispatchers.Default) {
        stage.stop()
        watch(false)
        turns.withLock { end() }
    }

    private fun end() {
        isWanted = false
        parts.forEach { it.close() }
        parts = emptyList()
        ear?.quit()
        ear = null
        SoundSession.shared.end(SoundUse.Story)
        stage.forget()
    }

    /** Shows and films these cameras from here on. */
    fun turn(to: StoryCameras) {
        stage.turn(to)
        scope.launch {
            turns.withLock {
                cameras = to
                val manager = PhoneCamera.manager() ?: return@withLock
                // Where one camera runs at a time: the other in its place.
                if (!isWanted || StoryCameras.Both in offers || to == StoryCameras.Both || parts.singleOrNull()?.side == side(to)) return@withLock
                parts.forEach { it.close() }
                parts = emptyList()
                single(manager)
            }
        }
    }

    // Leaving the app, and coming back

    private val phases = object : DefaultLifecycleObserver {
        /** The system gives no picture to an app that was left, and may end it: what was filmed is kept. */
        override fun onStop(owner: LifecycleOwner) {
            stage.stop()
            scope.launch {
                turns.withLock {
                    parts.forEach { it.close() }
                    parts = emptyList()
                }
            }
        }

        override fun onStart(owner: LifecycleOwner) = again()
    }

    private suspend fun watch(on: Boolean) = withContext(NonCancellable + Dispatchers.Main) {
        ProcessLifecycleOwner.get().lifecycle.run {
            removeObserver(phases)
            // It is told at once where the app stands, which starts nothing that runs.
            if (on) addObserver(phases)
        }
    }

    private fun again() {
        scope.launch {
            turns.withLock {
                if (isWanted && parts.isEmpty()) PhoneCamera.manager()?.let { run(it) }
            }
        }
    }

    /** Another app took a camera, or it died. What was filmed is kept; it is asked for again until it is there. */
    private fun lost(device: CameraDevice) {
        scope.launch {
            val isOurs = turns.withLock {
                if (parts.none { it.device === device }) return@withLock false
                stage.stop()
                parts.forEach { it.close() }
                parts = emptyList()
                true
            }
            while (isOurs && isWanted && parts.isEmpty() && isInFront) {
                delay(1000)
                turns.withLock {
                    if (isWanted && parts.isEmpty() && isInFront) PhoneCamera.manager()?.let { run(it) }
                }
            }
        }
    }

    private val isInFront: Boolean get() = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)

    // Setting up

    private suspend fun run(manager: CameraManager) {
        val front = PhoneCamera.forStories(PhoneCamera.Position.Front).firstOrNull()
        // The pairs of a back and a front camera that can run at once, the best first.
        if (front != null) {
            for (back in PhoneCamera.forStories(PhoneCamera.Position.Back)) {
                if (!PhoneCamera.runTogether(back.id, front.id)) continue
                if (both(manager, back, front)) {
                    offers = StoryCameras.entries
                    return
                }
            }
        }
        single(manager)
    }

    /** Both cameras, opened together, before either is told what to do; `false` where they ask more than the phone affords. */
    private suspend fun both(manager: CameraManager, back: PhoneCamera.Lens, front: PhoneCamera.Lens): Boolean {
        val one = open(manager, StorySide.Back, back) ?: return false
        val other = open(manager, StorySide.Front, front)
        val pair = listOfNotNull(one, other)
        if (other != null) {
            // Whole 1080 for both if the phone affords it, as each square is; else less of the front one, then of both.
            for ((first, second) in listOf(1080 to 1080, 1080 to 720, 720 to 720)) {
                if (begin(one, first) && begin(other, second)) {
                    parts = pair
                    return true
                }
                pair.forEach { it.rest() }
            }
        }
        pair.forEach { it.close() }
        return false
    }

    /** One camera at a time: the one asked for, where the phone has it. */
    private suspend fun single(manager: CameraManager) {
        val sides = StorySide.entries.filter { lenses(it).isNotEmpty() }
        val wanted = side(cameras).takeIf { it in sides } ?: sides.firstOrNull() ?: return
        offers = sides.map { if (it == StorySide.Front) StoryCameras.Front else StoryCameras.Back }
        for (lens in lenses(wanted)) {
            val part = open(manager, wanted, lens) ?: continue
            if (begin(part, 1080) || begin(part, 720)) {
                parts = listOf(part)
                return
            }
            part.close()
        }
    }

    private fun lenses(side: StorySide) =
        PhoneCamera.forStories(if (side == StorySide.Front) PhoneCamera.Position.Front else PhoneCamera.Position.Back)

    private fun side(cameras: StoryCameras) = if (cameras == StoryCameras.Front) StorySide.Front else StorySide.Back

    @SuppressLint("MissingPermission") // It was asked for in `start`; taken back since, the camera refuses, and there is none.
    private suspend fun open(manager: CameraManager, side: StorySide, lens: PhoneCamera.Lens): Part? {
        val device = suspendCancellableCoroutine<CameraDevice?> { answer ->
            val told = object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) = answer.resume(camera) { _, _, _ -> camera.close() }

                override fun onDisconnected(camera: CameraDevice) = gone(camera)

                override fun onError(camera: CameraDevice, error: Int) = gone(camera)

                private fun gone(camera: CameraDevice) {
                    if (answer.isActive) {
                        camera.close()
                        answer.resume(null)
                    } else {
                        lost(camera)
                    }
                }
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) manager.openCamera(lens.id, executor, told)
                else manager.openCamera(lens.id, told, Handler(Looper.getMainLooper()))
            } catch (_: CameraAccessException) {
                answer.resume(null)
            } catch (_: SecurityException) {
                answer.resume(null)
            } catch (_: IllegalArgumentException) {
                // It has gone (one that was plugged in).
                answer.resume(null)
            }
        }
        return device?.let { Part(side, lens, it) }
    }

    /** Lets a camera draw on an eye of the stage's, in pictures of so many lines. */
    private suspend fun begin(part: Part, lines: Int): Boolean {
        part.rest()
        val about = PhoneCamera.characteristics(part.lens.id) ?: return false
        val (long, short) = PhoneCamera.pick(PhoneCamera.sizes(about).map { it.width to it.height }, lines) ?: return false
        // The system turns the pictures upright, as the phone stands on its foot, and the front camera's as in a mirror, which is
        // how a person knows their own face.
        val isTurned = (about[CameraCharacteristics.SENSOR_ORIENTATION] ?: 0) % 180 != 0
        val eye = stage.open(part.side, if (isTurned) short else long, if (isTurned) long else short, timed = EvenClock()::time) ?: return false
        part.eye = eye
        eye.pictures.setDefaultBufferSize(long, short)
        val session = suspendCancellableCoroutine<CameraCaptureSession?> { answer ->
            val told = object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) = answer.resume(session) { _, _, _ -> session.close() }

                override fun onConfigureFailed(session: CameraCaptureSession) {
                    if (answer.isActive) answer.resume(null)
                }
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    part.device.createCaptureSession(
                        SessionConfiguration(SessionConfiguration.SESSION_REGULAR, listOf(OutputConfiguration(eye.surface)), executor, told),
                    )
                } else {
                    @Suppress("DEPRECATION")
                    part.device.createCaptureSession(listOf(eye.surface), told, Handler(Looper.getMainLooper()))
                }
            } catch (_: CameraAccessException) {
                answer.resume(null)
            } catch (_: IllegalStateException) {
                answer.resume(null)
            }
        } ?: return false
        part.session = session
        return attempt { session.setRepeatingRequest(request(part, about), null, null) } != null
    }

    private fun request(part: Part, about: CameraCharacteristics): CaptureRequest =
        part.device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
            part.eye?.let { addTarget(it.surface) }
            PhoneCamera.pace(about)?.let { set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it) }
            if (about[CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES]?.contains(CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO) == true) {
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
            }
            if (part.lens.zoom != 1f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) set(CaptureRequest.CONTROL_ZOOM_RATIO, part.lens.zoom)
        }.build()

    companion object {
        private val executor: Executor = Dispatchers.Default.asExecutor()

        /** Whether this device has a camera of its own to film with. An emulator's may be the computer's: it films a movie only. */
        val exists: Boolean by lazy { !ThisDevice.isEmulator && hasCamera }

        private val hasCamera: Boolean get() = PhoneCamera.Position.entries.any { PhoneCamera.device(it) != null }
    }
}

/**
 * From a camera's clock to [System.nanoTime]: some time their pictures by the clock that goes on in sleep, and a few by one of
 * their own.
 */
private class EvenClock {
    private var offset: Long? = null

    fun time(stamp: Long): Long {
        val offset = offset ?: run {
            val even = System.nanoTime()
            val awake = SystemClock.elapsedRealtimeNanos()
            when {
                abs(even - stamp) < NEAR && abs(even - stamp) <= abs(awake - stamp) -> 0
                abs(awake - stamp) < NEAR -> even - awake
                else -> even - stamp
            }.also { offset = it }
        }
        return stamp + offset
    }

    private companion object {
        const val NEAR = 5_000_000_000
    }
}

/** The microphone, on a thread of its own. */
private class StoryEar(private val stage: StoryStage) : Thread("fr-story-ear") {
    @Volatile
    private var isWanted = true

    override fun run() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        while (isWanted) {
            val record = open()
            if (record != null) {
                hear(record)
                record.release()
            }
            // The system's own service began anew, or another has the microphone: the picture goes on in silence meanwhile.
            if (isWanted) sleep(500)
        }
    }

    @SuppressLint("MissingPermission") // The camera asked for it.
    private fun open(): AudioRecord? {
        val rate = StoryStage.SOUND_RATE
        val least = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (least <= 0) return null
        val record = attempt {
            // As the system's own camera hears; two bytes a sample, room for half a second.
            AudioRecord(MediaRecorder.AudioSource.CAMCORDER, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, max(least, rate))
        } ?: return null
        if (record.state == AudioRecord.STATE_INITIALIZED) {
            attempt { record.startRecording() }
            if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) return record
        }
        record.release()
        return null
    }

    private fun hear(record: AudioRecord) {
        val rate = StoryStage.SOUND_RATE
        val stamp = AudioTimestamp()
        var before = 0L
        while (isWanted) {
            // A fiftieth of a second at a time.
            val block = ShortArray(rate / 50)
            val count = record.read(block, 0, block.size)
            if (count < 0) return
            if (count == 0) continue
            // When its first sample was heard, by the clock the pictures are timed by.
            val at = if (record.getTimestamp(stamp, AudioTimestamp.TIMEBASE_MONOTONIC) == AudioRecord.SUCCESS) {
                stamp.nanoTime + (before - stamp.framePosition) * 1_000_000_000 / rate
            } else {
                System.nanoTime() - count * 1_000_000_000L / rate
            }
            before += count
            val heard = if (count == block.size) block else block.copyOf(count)
            StoryStage.queue.post { stage.sound(heard, at) }
        }
        attempt { record.stop() }
    }

    fun quit() {
        isWanted = false
        interrupt()
        join(1000)
    }
}
