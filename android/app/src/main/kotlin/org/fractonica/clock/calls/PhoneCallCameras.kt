package org.fractonica.clock.calls

import android.graphics.Bitmap
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.fractonica.clock.journal.PhotoEncoder
import org.fractonica.clock.stories.StoryCamera
import org.fractonica.clock.stories.StoryCameras
import org.fractonica.clock.stories.StorySide
import org.fractonica.clock.stories.StoryStage
import org.fractonica.clock.stories.StoryStandIn
import org.fractonica.instruments.LiveModel
import org.fractonica.instruments.Permission
import org.fractonica.instruments.Permissions
import org.fractonica.kit.Instant
import java.io.File
import kotlin.time.Duration.Companion.milliseconds

/**
 * A call's cameras: the story camera's own ([StoryCamera], or the movie that stands in for it), taken from the hub while the
 * call lasts.
 *
 * @param film the movie that stands in for the cameras.
 * @param usesDevice whether the phone's own cameras may run: never on a pinned launch.
 */
class PhoneCallCameras(
    override val stage: StoryStage, private val live: LiveModel, private val film: File?, private val usesDevice: Boolean,
    private var cameras: StoryCameras,
) : CallCameras {
    override var offers: List<StoryCameras> = emptyList()
        private set
    private var camera: StoryCamera? = null
    private var standIn: StoryStandIn? = null
    private var runs = false

    /** When the cameras began to see what they see. */
    private var since = 0L

    override suspend fun start(asks: Boolean): CallPicture {
        if (runs) return CallPicture.Ready
        if (film == null && !(usesDevice && StoryCamera.exists)) return CallPicture.None
        if (film == null && !asks && !wasAsked) return CallPicture.NotAsked
        live.take(LiveModel.Taker.Story)
        if (film != null) {
            val source = StoryStandIn(stage, film)
            standIn = source
            if (!source.start()) return rests(CallPicture.None)
            offers = StoryCameras.entries
        } else {
            val source = StoryCamera(stage)
            camera = source
            offers = when (val state = source.start(cameras)) {
                is StoryCamera.State.Ready -> state.offers
                StoryCamera.State.Refused -> return rests(CallPicture.Refused)
                StoryCamera.State.None -> return rests(CallPicture.None)
            }
        }
        if (cameras !in offers) cameras = offers.firstOrNull() ?: StoryCameras.Back
        stage.turn(cameras)
        runs = true
        since = SystemClock.elapsedRealtime()
        return CallPicture.Ready
    }

    private val wasAsked: Boolean
        get() = Permissions.shared?.run { listOf(Permission.Camera, Permission.Microphone).all { isAllowed(it) || wasAsked(it) } } == true

    private suspend fun rests(answer: CallPicture): CallPicture {
        stop()
        return answer
    }

    override fun turn(to: StoryCameras) {
        if (!runs || to !in offers) return
        cameras = to
        camera?.turn(to) ?: stage.turn(to)
    }

    override suspend fun film(lasts: ((Instant) -> Double)?, began: (Instant) -> Unit): StoryStage.Film? = stage.film(lasts, began)

    override fun stopFilming() = stage.stop()

    override suspend fun photo(side: StorySide): CallPhoto? {
        val still = still(side) ?: return null
        return withContext(Dispatchers.Default) { PhotoEncoder.encode(still) }?.let { CallPhoto(side, it) }
    }

    private suspend fun still(side: StorySide): Bitmap? {
        if (!runs) return null
        // Where one camera runs at a time the other is turned to.
        val wanted = if (side == StorySide.Front) StoryCameras.Front else StoryCameras.Back
        if (StoryCameras.Both !in offers && cameras != wanted) {
            if (wanted !in offers) return null
            stage.forget()
            turn(wanted)
            since = SystemClock.elapsedRealtime()
        }
        delay(since + SETTLES - SystemClock.elapsedRealtime())
        repeat(30) {
            stage.still(side)?.let { return it }
            delay(100.milliseconds)
        }
        return null
    }

    override suspend fun stop() {
        runs = false
        camera?.stop()
        standIn?.stop()
        camera = null
        standIn = null
        live.giveBack(LiveModel.Taker.Story)
    }

    private companion object {
        /** Milliseconds a camera has to find the light, before a photo of a declined call. */
        const val SETTLES = 800L
    }
}

/** Where nothing films. */
class NoCallCameras : CallCameras {
    override val stage = StoryStage()
    override val offers: List<StoryCameras> = emptyList()

    override suspend fun start(asks: Boolean): CallPicture = CallPicture.None

    override fun turn(to: StoryCameras) = Unit

    override suspend fun film(lasts: ((Instant) -> Double)?, began: (Instant) -> Unit): StoryStage.Film? = null

    override fun stopFilming() = Unit

    override suspend fun photo(side: StorySide): CallPhoto? = null

    override suspend fun stop() = Unit
}
