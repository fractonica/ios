package org.fractonica.clock.stories

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import androidx.core.os.HandlerCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.fractonica.kit.Instant
import java.io.File

/**
 * Which cameras a story shows: one, or both at once, the front one's picture over the back one's as the first Fractonica app
 * filmed a moment (the owner, 2026-12-21). It can be changed while a story runs.
 */
enum class StoryCameras(val rawValue: String) {
    Back("back"), Both("both"), Front("front");

    val word: String get() = name

    companion object {
        fun of(rawValue: String?): StoryCameras? = entries.firstOrNull { it.rawValue == rawValue }
    }
}

/** One of the two cameras. */
enum class StorySide { Back, Front }

/**
 * Where the cameras' frames and the microphone's sound come together: it shows the picture as it will be filmed, and films it.
 * The cameras shown can change at any moment, and the film runs on (the owner, 2026-12-21).
 *
 * It knows no camera: [StoryCamera] feeds it on a phone, [StoryStandIn] on an emulator, and a test by hand.
 */
class StoryStage(
    /** What is written into the strip at the film's top, each frame its own moment; `null` leaves the strip black. */
    private val strip: StoryStrip? = null,
    private val width: Int = StoryFrame.PIXELS_WIDTH,
    private val height: Int = StoryFrame.PIXELS_HEIGHT,
    /** The bytes the disk has left, asked for every few seconds of a film. */
    private val free: () -> Long = ::freeSpace,
) {
    /** A film, and the moment of its first frame by the device's clock. */
    data class Film(val url: File, val start: Instant)

    /** A surface for a camera to draw on. What it draws is seen from then on. */
    class Eye internal constructor(
        private val stage: StoryStage, internal val side: StorySide, internal val texture: Int, internal val pictures: SurfaceTexture,
        internal val width: Int, internal val height: Int, internal val isBoth: Boolean, internal val timed: (Long) -> Long,
    ) {
        val surface = Surface(pictures)
        internal val matrix = FloatArray(16)

        /** The camera was closed. The last picture of it goes with this. */
        fun close() = stage.close(this)
    }

    // The rest is touched on `queue` only.
    private var mixer: StoryMixer? = null
    private val eyes = ArrayList<Eye>()
    private var cameras = StoryCameras.Back
    private var back: Seen? = null
    private var front: Seen? = null
    private var finder: Pair<Surface, StoryMixer.Target>? = null
    private var recorder: StoryRecorder? = null

    /** How many seconds the film that runs lasts: for ever, but for a muted call's. */
    private var longest = Double.POSITIVE_INFINITY
    private var lasts: ((Instant) -> Double)? = null
    private var looked = Long.MIN_VALUE
    private var hears = false
    private var clock: (() -> Long)? = null
    private var start: Instant? = null
    private var began: ((Instant) -> Unit)? = null
    private var ended: CompletableDeferred<Film?>? = null

    /** What the sources are: whether they hear, and the clock (in nanoseconds) their frames are timed by. */
    fun set(hears: Boolean, clock: (() -> Long)?) = onQueue {
        this.hears = hears
        this.clock = clock
    }

    /** Shows the pictures on this surface from here on, as large as it is; `null`: nowhere. */
    fun show(surface: Surface?, width: Int = 0, height: Int = 0) = onQueue {
        finder?.let { mixer?.drop(it.second) }
        finder = null
        if (surface != null && surface.isValid) {
            val mixer = mixer() ?: return@onQueue
            val target = mixer.target(surface, width, height) ?: return@onQueue
            finder = surface to target
            mixer.begin(target)
            mixer.hurry()
            // Until the next frame comes: a camera that rests gives none.
            if (mixer.picture(cameras, back, front, width, height)) mixer.give(target)
        }
        relax()
    }

    /** Shows, and films from here on, these cameras. */
    fun turn(to: StoryCameras) = onQueue { cameras = to }

    // What the sources hand over

    /**
     * Opens an eye for the camera of one side.
     *
     * @param width the size of its pictures, upright.
     * @param isBoth its pictures stand for the front camera's too, as in a mirror and in their negative.
     * @param timed from the time a picture bears to the clock of [set].
     */
    suspend fun open(side: StorySide, width: Int, height: Int, isBoth: Boolean = false, timed: (Long) -> Long = { it }): Eye? {
        val made = CompletableDeferred<Eye?>()
        onQueue {
            made.complete(mixer()?.let { mixer ->
                mixer.begin()
                val texture = mixer.texture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES)
                Eye(this, side, texture, SurfaceTexture(texture), width, height, isBoth, timed)
            }?.also { eye ->
                eye.pictures.setOnFrameAvailableListener({ took(eye) }, queue)
                eyes += eye
            })
        }
        return made.await()
    }

    private fun took(eye: Eye) {
        val mixer = mixer ?: return
        if (eye !in eyes) return
        mixer.begin()
        eye.pictures.updateTexImage()
        eye.pictures.getTransformMatrix(eye.matrix)
        val time = eye.timed(eye.pictures.timestamp)
        fun seen(isNegative: Boolean) = Seen(eye.texture, GLES11Ext.GL_TEXTURE_EXTERNAL_OES, eye.matrix, eye.width, eye.height, isNegative)
        if (eye.isBoth) frame(seen(isNegative = true), StorySide.Front, time)
        frame(seen(isNegative = false), eye.side, time)
    }

    private fun close(eye: Eye) = onQueue {
        if (!eyes.remove(eye)) return@onQueue
        if (back?.texture == eye.texture) back = null
        if (front?.texture == eye.texture) front = null
        eye.pictures.release()
        eye.surface.release()
        mixer?.run {
            begin()
            forget(eye.texture)
        }
        relax()
    }

    /** A frame by hand, for a test. On [queue]. */
    internal fun frame(picture: Bitmap, from: StorySide, at: Long) {
        val mixer = mixer() ?: return
        mixer.begin()
        val texture = (if (from == StorySide.Front) front else back)?.texture ?: mixer.texture(GLES20.GL_TEXTURE_2D)
        mixer.load(picture, texture)
        frame(Seen(texture, GLES20.GL_TEXTURE_2D, StoryMixer.upsideDown, picture.width, picture.height), from, at)
    }

    private fun frame(seen: Seen, from: StorySide, at: Long) {
        if (from == StorySide.Front) front = seen else back = seen
        // One camera's frames set the pace: the back one's where both show, each with the front one's latest.
        val leads = if (cameras == StoryCameras.Front) StorySide.Front else StorySide.Back
        val mixer = mixer ?: return
        if (from != leads || !mixer.sees(cameras, back, front)) return
        finder?.let { (_, target) ->
            mixer.begin(target)
            mixer.picture(cameras, back, front, target.width, target.height)
            // Its window has gone, and says so itself.
            if (!mixer.give(target)) show(null)
        }
        record(mixer, at)
    }

    /** What the microphone heard: one channel, sixteen bits. On [queue]; `at` is the first sample's moment. */
    fun sound(samples: ShortArray, at: Long) {
        recorder?.hear(samples, at)
    }

    private fun record(mixer: StoryMixer, at: Long) {
        val recorder = recorder ?: return
        recorder.first?.let { if ((at - it) / 1e9 >= longest) return finish(after = longest) }
        // A disk that fills up would spoil the whole film: what there is of it is kept.
        if (looked == Long.MIN_VALUE || at - looked >= 5_000_000_000) {
            looked = at
            if (!recorder.hasRoom(free())) return finish()
        }
        if (recorder.hasFailed) return finish()
        if (!recorder.takes(at)) return
        if (start == null) {
            // The moment the first frame was seen: a little before it came here.
            val late = clock?.let { (it() - at) / 1e9 } ?: 0.0
            val moment = StoryFrame.moment(Instant.now, after = -late.coerceIn(0.0, 1.0))
            start = moment
            lasts?.let {
                longest = it(moment)
                endLater(than = longest)
            }
            began?.invoke(moment)
        }
        val seconds = (at - (recorder.first ?: at)) / 1e9
        val target = recorder.target(mixer) ?: return finish()
        val moment = start?.let { from -> strip?.run { StoryFrame.moment(onClock(from), seconds) } }
        mixer.begin(target)
        if (strip != null && moment != null && (strip.follow(moment, target.width) || !mixer.hasBand)) strip.picture?.let(mixer::setBand)
        mixer.picture(cameras, back, front, target.width, target.height, strip = mixer.hasBand)
        if (mixer.give(target, at = at - (recorder.first ?: at))) recorder.took(at) else finish()
    }

    // Filming

    /**
     * Films until [stop], or as long as `lasts` says. Only a disk that is nearly full, and the four gigabytes
     * a file of the system's holds, end it before.
     *
     * @param lasts how many seconds it runs if nobody stops it, told the moment of the first frame.
     * @param began told the moment of the first frame, as it is filmed; on the stage's own thread.
     * @return the film; `null` when nothing was filmed. Whoever is cancelled while it runs ends it, and it is not kept.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun film(lasts: ((Instant) -> Double)? = null, began: (Instant) -> Unit = {}): Film? {
        val film = CompletableDeferred<Film?>()
        onQueue {
            val made = if (recorder == null) StoryRecorder.open(width, height, if (hears) SOUND_RATE else null) else null
            if (made == null) {
                film.complete(null)
                return@onQueue
            }
            recorder = made
            ended = film
            this.began = began
            start = null
            longest = Double.POSITIVE_INFINITY
            this.lasts = lasts
            looked = Long.MIN_VALUE
            if (lasts != null) endLater(than = lasts(Instant.now))
        }
        try {
            return film.await()
        } catch (cancellation: CancellationException) {
            stop()
            film.invokeOnCompletion { if (it == null) film.getCompleted()?.url?.delete() }
            throw cancellation
        }
    }

    fun stop() = onQueue { finish() }

    /** What a camera sees now, as a picture of its own; `null` when it has shown nothing. */
    suspend fun still(side: StorySide): Bitmap? {
        val picture = CompletableDeferred<Bitmap?>()
        onQueue { picture.complete((if (side == StorySide.Front) front else back)?.let { seen -> mixer?.still(seen) }) }
        return picture.await()
    }

    /** Forgets what the cameras last saw (they were stopped). */
    fun forget() = onQueue {
        back = null
        front = null
        relax()
    }

    /** Were the cameras to fall silent, a film that nobody stops still ends. */
    private fun endLater(than: Double) {
        queue.removeCallbacksAndMessages(this)
        HandlerCompat.postDelayed(queue, { finish() }, this, ((than + 1) * 1000).toLong())
    }

    private fun finish(after: Double? = null) {
        val recorder = recorder ?: return
        queue.removeCallbacksAndMessages(this)
        val ended = ended
        val start = start
        this.recorder = null
        this.ended = null
        began = null
        lasts = null
        this.start = null
        mixer?.let(recorder::leave)
        recorder.finish(after) { whole ->
            val film = if (whole && start != null) Film(recorder.url, start) else null
            if (film == null) recorder.url.delete()
            ended?.complete(film)
        }
        relax()
    }

    // The graphics: there while something is seen, shown or filmed.

    private fun mixer(): StoryMixer? = mixer ?: try {
        StoryMixer().also { mixer = it }
    } catch (_: StoryWriter.Failure) {
        null
    }

    private fun relax() {
        if (eyes.isNotEmpty() || finder != null || recorder != null || back != null || front != null) return
        mixer?.close()
        mixer = null
    }

    companion object {
        /** Samples a second of a film's sound. */
        const val SOUND_RATE: Int = 48_000

        /** Everything here happens on it, one stage's after another's; the sources hand their frames over on it. */
        val queue: Handler by lazy { Handler(HandlerThread("fr-story", android.os.Process.THREAD_PRIORITY_DISPLAY).apply { start() }.looper) }

        private fun onQueue(body: () -> Unit) {
            queue.post(body)
        }

        /** The bytes left on the disk the films are written to. */
        fun freeSpace(): Long = scratch.usableSpace

        /** Where films are written: the cache, which the system may empty, but never under an app that runs. */
        internal val scratch: File get() = File(System.getProperty("java.io.tmpdir").orEmpty())
    }
}
