package org.fractonica.clock.watch

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.fractonica.clock.fleet.FleetDemo
import org.fractonica.link.attempt
import org.fractonica.link.client.HubError
import org.fractonica.link.client.HubJob
import org.fractonica.link.client.NamedCapture
import org.fractonica.link.client.PictureBlock
import org.fractonica.link.client.SoundBlock
import org.fractonica.link.client.StreamEvent
import org.fractonica.link.client.StreamInfo
import org.fractonica.link.records.jsonOf
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The hub of a launch with made-up boards: a drawn picture, a tone, and jobs that end as a hub's do. Nothing is sent anywhere and
 * nothing sounds.
 */
class WatchDemo : WatchHub {
    private val jobs = ConcurrentHashMap<String, HubJob>()

    override fun line(to: WatchTarget, events: (StreamEvent) -> Unit): WatchLine = Line(isSound = to.medium == WatchTarget.Medium.Sound, events)

    override suspend fun captures(of: String): List<NamedCapture> = if (of != FleetDemo.cameraBoardID) emptyList() else listOf(
        NamedCapture(name = "sky", take = "photo", from = "cam"), NamedCapture(name = "charge", take = "value", from = "cell.percent"))

    override suspend fun take(medium: String, of: String, from: String): HubJob {
        val job = HubJob(id = "demo-job-${jobs.size + 1}", state = HubJob.State.Working, stage = medium)
        jobs[job.id] = job
        if (medium != "photo") return job
        delay(300)
        return end(job)
    }

    private fun end(job: HubJob): HubJob {
        val result = jsonOf("entry" to entries[job.stage].orEmpty(), "medium" to job.stage.orEmpty())
        return HubJob(id = job.id, state = HubJob.State.Completed, result = result).also { jobs[job.id] = it }
    }

    override suspend fun run(capture: String, of: String): HubJob = take("photo", of, from = "cam")

    override suspend fun finish(job: String): HubJob = end(jobs[job]?.takeIf { it.stage != null } ?: throw noJob())

    override suspend fun wait(job: String, seconds: Int): HubJob {
        repeat(seconds * 10) {
            val now = jobs[job] ?: throw noJob()
            if (now.state.isOver) return now
            delay(100)
        }
        return jobs[job] ?: throw noJob()
    }

    private fun noJob() = HubError(status = 404, code = "not_found", message = "no job")

    /** A block every tenth of a second. */
    private class Line(private val isSound: Boolean, private val events: (StreamEvent) -> Unit) : WatchLine {
        private var runner: Job? = null

        override suspend fun start() {
            if (runner != null) return
            events(StreamEvent.Welcome(if (isSound) StreamInfo(id = 1, kind = "audio", rate = RATE) else StreamInfo(id = 1, kind = "jpeg")))
            runner = CoroutineScope(Dispatchers.Default).launch {
                var index = 0
                while (true) {
                    if (isSound) events(StreamEvent.Sound(tone(index))) else picture(index)?.let { events(StreamEvent.Picture(it)) }
                    index += 1
                    delay(100)
                }
            }
        }

        override suspend fun stop() {
            runner?.cancel()
            runner = null
        }
    }

    companion object {
        /** The entries of the made-up journal that stand for what was taken. */
        val entries = mapOf("photo" to "demo-photo", "video" to "demo-film", "audio" to "demo-recording")

        private const val RATE = 16_000

        /** A tone that swells and dies away. */
        fun tone(index: Int): SoundBlock {
            val count = 1600
            val first = index * count
            val samples = ShortArray(count) { step ->
                val at = (first.toUInt().toLong() + step) / RATE.toDouble()
                val loudness = max(0.0, sin(at * 1.3)).pow(2) * 9_000 + 60
                (loudness * sin(2 * PI * 330 * at)).toInt().toShort()
            }
            return SoundBlock(first, RATE, samples)
        }

        /** Hills, and a sun that crosses the sky in some ten seconds. `null` where there is no Android to draw it. */
        fun picture(index: Int): PictureBlock? = attempt { drawn(index) }

        private fun drawn(index: Int): PictureBlock {
            val width = 640
            val height = 480
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            canvas.drawColor(Color.rgb(41, 51, 71))
            val part = index % 100 / 100f
            paint.color = Color.rgb(237, 199, 128)
            canvas.drawCircle(part * 720 - 40, height - 250 - 130 * sin(part * PI.toFloat()), 40f, paint)
            for ((hill, shade) in listOf(230f to 0.13f, 150f to 0.08f)) {
                paint.color = Color.rgb((shade * 255).roundToInt(), (shade * 1.35f * 255).roundToInt(), (shade * 1.2f * 255).roundToInt())
                val path = Path()
                path.moveTo(0f, height.toFloat())
                for (x in 0..width step 20) path.lineTo(x.toFloat(), height - hill - 34 * sin(x / 90f + hill))
                path.lineTo(width.toFloat(), height.toFloat())
                canvas.drawPath(path, paint)
            }
            val jpeg = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 70, jpeg)
            bitmap.recycle()
            return PictureBlock(index, width, height, jpeg.toByteArray())
        }
    }
}
