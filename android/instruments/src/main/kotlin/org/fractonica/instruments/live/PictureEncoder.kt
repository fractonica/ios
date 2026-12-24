package org.fractonica.instruments

import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import org.fractonica.link.Tick
import org.fractonica.node.CameraWish
import org.fractonica.node.NodeFeed

/**
 * Turns a camera's pictures into the JPEGs its hub wishes for: cut to the wish's shape, scaled down to its size (never up), at
 * its quality and pace.
 *
 * The camera goes on as it is while the wish changes. One picture is made at a time; what comes meanwhile is let go, so nothing
 * queues and none is old.
 *
 * @param give takes a finished picture, the first so many bytes of an array that is used again when it returns, and how long
 *   ago it was seen.
 */
internal class PictureEncoder(private val jpeg: JpegWriter = systemJpeg, private val give: (bytes: ByteArray, length: Int, age: Double) -> Unit) {
    private val queue: ExecutorService = queue("fr-pictures")

    // Behind the object's lock.
    private var wish: CameraWish? = null
    private var isBusy = false
    private var pace = Pace()

    // Touched on `queue` only.
    private var upright = ByteArray(0)
    private val made = Jpeg()

    /** Under 1 while pictures came out larger than a stream carries. */
    private var fineness = 1.0

    /** What the hub wishes for from now on; `null`: nothing. */
    @Synchronized
    fun set(wish: CameraWish?) {
        if (this.wish?.mostPerSecond != wish?.mostPerSecond) pace = Pace()
        this.wish = wish
        if (wish == null) queue.execute { upright = ByteArray(0) }
    }

    /**
     * A picture as the camera gives it, seen [at] a time (seconds of a clock that runs evenly) and [age] seconds ago. Answers
     * whether it is used; it is closed when that is over, or at once.
     */
    fun offer(picture: Picture, at: Double, age: Double): Boolean {
        val wish = begin(at)
        if (wish == null) {
            picture.close()
            return false
        }
        val began = Tick.now
        queue.execute {
            val isMade = picture.use { encode(it, wish) }
            if (isMade) give(made.bytes, made.size(), age + began.age)
            synchronized(this) { isBusy = false }
        }
        return true
    }

    /** Whether the next picture would find it at rest. */
    internal val isFree: Boolean @Synchronized get() = !isBusy

    @Synchronized
    private fun begin(at: Double): CameraWish? {
        val wish = wish ?: return null
        if (isBusy || wish.mostPerSecond > 0 && !pace.isDue(at, every = 1.0 / wish.mostPerSecond)) return null
        isBusy = true
        return wish
    }

    private fun encode(picture: Picture, wish: CameraWish): Boolean {
        val size = size(of = picture.size, wish)
        val length = size.width * size.height * 3 / 2
        if (upright.size != length) upright = ByteArray(length)
        made.reset()
        val quality = max(5.0, wish.quality * fineness).roundToInt().coerceAtMost(100)
        if (!picture.fill(upright, size) || !jpeg.write(upright, size, quality, made)) return false
        if (made.size() > NodeFeed.largestPicture) {
            fineness = max(0.1, fineness * 0.7)
            return false
        }
        // Fine again, step by step, while there is room.
        if (fineness < 1 && made.size() < NodeFeed.largestPicture / 2) fineness = min(1.0, fineness * 1.02)
        return true
    }

    companion object {
        /**
         * The sides of the JPEG made of a picture so large: the wish's shape, lying or standing as the picture does, and no
         * larger than the picture.
         */
        fun size(of: Picture.Size, wish: CameraWish): Picture.Size {
            val stands = of.height > of.width
            val width = if (stands) wish.shortSide else wish.longSide
            val height = if (stands) wish.longSide else wish.shortSide
            val scale = min(1.0, min(of.width / max(width, 1).toDouble(), of.height / max(height, 1).toDouble()))
            fun even(side: Int) = max(2, (side * scale / 2).roundToInt() * 2)
            return Picture.Size(even(width), even(height))
        }
    }
}

/** A thread that does one thing after the other, and ends with the app. */
internal fun queue(name: String): ExecutorService = Executors.newSingleThreadExecutor { Thread(it, name).apply { isDaemon = true } }

/**
 * Whether a camera's pictures may be shown yet. The first one is the one a photograph takes: it waits for the light, a second
 * at the most.
 *
 * @param least a camera that does not tell that it adjusts is given this long, in seconds.
 */
internal class FirstLight(private val least: Double = 0.0) {
    private var first: Double? = null
    private var count = 0
    var isSettled = false
        private set

    /** Asked with every picture, seen [at] a time (seconds of an even clock). */
    fun isGood(at: Double, adjusts: () -> Boolean): Boolean {
        if (isSettled) return true
        count += 1
        val first = first ?: at.also { first = it }
        isSettled = at - first >= 1 || count > 4 && at - first >= least && !adjusts()
        return isSettled
    }
}
