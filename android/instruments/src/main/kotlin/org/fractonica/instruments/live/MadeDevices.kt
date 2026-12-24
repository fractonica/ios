package org.fractonica.instruments

import android.annotation.SuppressLint
import java.nio.ByteBuffer
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.CompletableDeferred
import org.fractonica.link.Tick
import org.fractonica.node.CameraWish
import org.fractonica.node.SensorWish
import org.fractonica.node.VibrationStep

/**
 * Made pictures, a made tone and made measurements in the place of the cameras, the microphone and the sensors (`--live made`),
 * for an emulator, whose camera shows a made room and whose microphone is the computer's. The rest of the way is the phone's
 * own: the encoder, the node, the hub.
 *
 * The disc goes round once in four seconds; the back camera's is green and the front one's blue. The phone lies on its back and
 * is rocked a little, its top to the east; the air, the light and the place are always the same. The lamp and the vibration do
 * nothing.
 */
internal class MadeDevices(private val feed: LiveFeed, jpeg: JpegWriter = systemJpeg) : LiveDevices {
    private val encoders = feed.table.cameras.associateWith { camera ->
        PictureEncoder(jpeg) { bytes, length, age -> feed.give(picture = bytes, length = length, of = camera, age = age) }
    }
    private val queue = ScheduledThreadPoolExecutor(1) { Thread(it, "fr-made").apply { isDaemon = true } }.apply { removeOnCancelPolicy = true }
    private val began = Tick.now

    // The rest is touched on `queue` only.
    private var wishes = emptyMap<LiveInstrument, CameraWish>()
    private var pictures: ScheduledFuture<*>? = null
    private var tone: ScheduledFuture<*>? = null
    private val measuring = HashMap<LiveInstrument, Pair<SensorWish, ScheduledFuture<*>>>()

    override val runsBoth get() = true
    override fun permission(instrument: LiveInstrument) = LivePermission.Allowed
    override suspend fun ask(instrument: LiveInstrument) = true

    override fun film(wishes: Map<LiveInstrument, CameraWish>) = queue.execute {
        this.wishes = wishes
        encoders.forEach { (camera, encoder) -> encoder.set(wishes[camera]) }
        if (wishes.isEmpty()) {
            pictures?.cancel(false)
            pictures = null
        } else if (pictures == null) {
            pictures = every(1.0 / 30) {
                val time = began.age
                this.wishes.keys.forEach { encoders[it]?.offer(picture(isBlue = it == LiveInstrument.Front, at = time), at = time, age = 0.0) }
            }
        }
    }

    override fun hear(rate: Int) = queue.execute {
        tone?.cancel(false)
        tone = null
        if (rate > 0) {
            val began = Tick.now
            var at = 0
            tone = every(0.1) {
                val due = (began.age * rate).toInt()
                val samples = ShortArray(due - at) { (6000 * sin(2 * PI * 440 * (at + it) / rate)).toInt().toShort() }
                at = due
                feed.give(sound = samples, count = samples.size)
            }
        }
    }

    override fun measure(wishes: Map<LiveInstrument, SensorWish>) = queue.execute {
        measuring.entries.removeAll { (sensor, now) -> (wishes[sensor] != now.first).also { if (it) now.second.cancel(false) } }
        for ((sensor, wish) in wishes) {
            if (sensor !in measuring) {
                measuring[sensor] = wish to every(1.0 / wish.rate) { feed.give(sample = sample(of = sensor, at = began.age), of = sensor, age = 0.0) }
            }
        }
    }

    override fun shine(brightness: Double) = Unit
    override fun vibrate(step: VibrationStep?) = Unit

    override suspend fun settled() {
        val done = CompletableDeferred<Unit>()
        queue.execute { done.complete(Unit) }
        done.await()
    }

    @SuppressLint("DiscouragedApi") // It could catch up on a long sleep all at once; but off the screen nothing runs here (`LiveModel.rest`).
    private fun every(seconds: Double, body: () -> Unit): ScheduledFuture<*> =
        queue.scheduleAtFixedRate(body, 0, (seconds * 1e6).toLong(), TimeUnit.MICROSECONDS)

    companion object {
        /** What a made sensor says, by the way the real ones take ([Samples]). */
        fun sample(of: LiveInstrument, at: Double): IntArray = when (of) {
            LiveInstrument.Motion -> {
                // Rocked to its left and right by ten degrees, once in two seconds.
                val most = PI / 18
                val phase = at * PI
                val roll = most * sin(phase)
                Samples.motion(
                    gravity = Samples.Vector(sin(roll), 0.0, -cos(roll)), push = Samples.Vector(),
                    turn = Samples.Vector(0.0, most * PI * cos(phase), 0.0),
                    roll = roll, pitch = 0.0, yaw = 0.0,
                )
            }
            LiveInstrument.Compass -> Samples.compass(heading = 90.0, field = Samples.Vector(-20.0, 0.0, -44.0))
            LiveInstrument.Air -> Samples.air(pressure = 101.325, climbed = 1.5)
            // A hand over the screen for three seconds of every six.
            LiveInstrument.Near -> Samples.near((at / 3).toInt() % 2 == 1)
            // What the iPhone's made camera makes of it: a lit room.
            LiveInstrument.Light -> Samples.light(726.0)
            LiveInstrument.Place -> Samples.place(latitude = 51.4779, longitude = -0.0015, height = 47.0, speed = null, accuracy = 5.0)
            else -> IntArray(0)
        }

        private const val width = 720
        private const val height = 1280

        /** 720 by 1280, as a phone that is held upright sees it. */
        fun picture(isBlue: Boolean = false, at: Double): Picture {
            val turn = at % 4 / 4 * 2 * PI
            val x = width / 2 + 220 * cos(turn)
            val y = height / 2 + 220 * sin(turn)
            // sRGB (13, 15, 20); then (77, 128, 230) for the blue disc and (51, 204, 128) for the green one.
            val disc = if (isBlue) colour(77, 128, 230) else colour(51, 204, 128)
            val ground = colour(13, 15, 20)
            val planes = List(3) { plane ->
                val part = if (plane == 0) 1 else 2
                val across = width / part
                val down = height / part
                val bytes = ByteArray(across * down) { ground[plane] }
                for (row in 0 until down) {
                    val off = row + 0.5 - y / part
                    val half = 90.0 / part * (90.0 / part) - off * off
                    if (half <= 0) continue
                    val reach = sqrt(half)
                    val left = (x / part - reach).roundToInt()
                    val right = (x / part + reach).roundToInt()
                    bytes.fill(disc[plane], row * across + left, row * across + right)
                }
                Picture.Plane(ByteBuffer.allocateDirect(bytes.size).put(bytes), step = 1, stride = across)
            }
            return Picture(planes[0], planes[1], planes[2], width, height, turn = 0)
        }

        /** A colour's light, blue and red, as a JPEG has them. */
        private fun colour(red: Int, green: Int, blue: Int): ByteArray {
            val light = 0.299 * red + 0.587 * green + 0.114 * blue
            return listOf(light, 128 + 0.564 * (blue - light), 128 + 0.713 * (red - light)).map { it.roundToInt().toByte() }.toByteArray()
        }
    }
}
