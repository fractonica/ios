package org.fractonica.clock

import android.app.Instrumentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.Bundle
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.fractonica.clock.stories.MovieSource
import org.fractonica.clock.stories.PcmReader
import org.fractonica.clock.stories.StorySide
import org.fractonica.clock.stories.StoryStage
import org.fractonica.kit.Instant
import java.io.File
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

val appContext: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

/** What is seen at a place of a picture. */
enum class Tint {
    Back, Front, Dark, Other;

    companion object {
        /** The colours of the two made-up cameras. */
        val back: Int = Color.rgb(200, 20, 20)
        val front: Int = Color.rgb(20, 20, 200)

        fun of(colour: Int): Tint {
            val (red, green, blue) = Triple(Color.red(colour), Color.green(colour), Color.blue(colour))
            return when {
                red >= 150 && green < 90 && blue < 90 -> Back
                red < 90 && green < 90 && blue >= 150 -> Front
                red < 30 && green < 30 && blue < 30 -> Dark
                else -> Other
            }
        }
    }
}

fun Bitmap.tint(x: Int, y: Int): Tint = Tint.of(getPixel(x, y))

/** How light a pixel is, 0 ... 255 (the mean of its three colours). */
fun Bitmap.light(x: Int, y: Int): Float = getPixel(x, y).let { (Color.red(it) + Color.green(it) + Color.blue(it)) / 3f }

fun Bitmap.brightest(left: Int, top: Int, width: Int, height: Int): Float {
    var most = 0f
    for (y in max(top, 0) until minOf(top + height, this.height)) {
        for (x in max(left, 0) until minOf(left + width, this.width)) most = max(most, light(x, y))
    }
    return most
}

/** A camera's frame of one colour. `edge` columns at each side are green: seen only where a frame is squeezed instead of cut. */
fun plate(width: Int, height: Int, colour: Int, edge: Int = 0): Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
    eraseColor(if (edge > 0) Color.GREEN else colour)
    if (edge > 0) Canvas(this).drawRect(edge.toFloat(), 0f, (width - edge).toFloat(), height.toFloat(), Paint().apply { color = colour })
}

/** `count` samples of a tone, as a microphone hands them over: the ones from `from` on, so that pieces join. */
fun tone(from: Long, count: Int, rate: Int = StoryStage.SOUND_RATE): ShortArray =
    ShortArray(count) { (6000 * sin((from + it) * 2 * PI * 480 / rate)).toInt().toShort() }

/** What a phone hands over on the stage's own thread. */
fun StoryStage.hand(body: StoryStage.() -> Unit) {
    val done = CompletableFuture<Unit>()
    StoryStage.queue.post {
        runCatching { body() }.fold(done::complete, done::completeExceptionally)
    }
    done.get(20, TimeUnit.SECONDS)
}

/** Said beside the test's result: a measure that is the machine's, not ours. */
fun note(text: String) =
    InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply { putString(Instrumentation.REPORT_KEY_STREAMRESULT, "\n$text\n") })

fun temporary(name: String): File = appContext.cacheDir.resolve("${UUID.randomUUID().toString().take(8)}-$name")

/** A made-up movie: frames of one colour at thirty a second, and a tone. */
object MadeMovie {
    /** The colour of every frame, and how light that is. */
    val colour: Int = Color.rgb(90, 120, 150)
    const val LIGHT = 120f

    suspend fun make(width: Int, height: Int, frames: Int, sound: Boolean): File {
        val stage = StoryStage(width = width, height = height)
        val plate = plate(width / 2, height / 2, colour)
        stage.set(hears = sound, clock = null)
        val film = stage.filmed {
            for (number in 0 until frames) {
                val at = number * 1_000_000_000L / 30
                hand {
                    frame(plate, StorySide.Back, at)
                    if (sound) sound(tone(from = number * 1600L, count = 1600), at)
                }
                Thread.sleep(8)
            }
        }
        return film!!.url
    }
}

/** What a movie holds, read back with the system's own readers. */
class Read(val file: File) {
    val length: Double
    val picture: MediaFormat?
    val sound: MediaFormat?

    init {
        val reader = MediaMetadataRetriever()
        reader.setDataSource(file.path)
        length = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong() / 1000.0
        reader.release()
        picture = MovieSource.open(file, "video/")?.run { format.also { close() } }
        sound = MovieSource.open(file, "audio/")?.run { format.also { close() } }
    }

    fun type(of: MediaFormat?): String? = of?.getString(MediaFormat.KEY_MIME)

    /** The picture seen at that moment. */
    fun frame(at: Double): Bitmap {
        val reader = MediaMetadataRetriever()
        reader.setDataSource(file.path)
        return reader.getFrameAtTime((at * 1e6).toLong(), MediaMetadataRetriever.OPTION_CLOSEST)!!.also { reader.release() }
    }

    /** The moments of its pictures, in microseconds. */
    fun moments(): List<Long> = MovieSource.open(file, "video/")!!.run {
        val found = ArrayList<Long>()
        while (extractor.sampleTime >= 0) {
            found += extractor.sampleTime
            extractor.advance()
        }
        close()
        found.sorted()
    }

    /** The sound's samples, one channel of them, each at its place from the movie's beginning on. */
    fun samples(): Pair<FloatArray, Int> {
        val source = MovieSource.open(file, "audio/")!!
        val codec = MediaCodec.createDecoderByType(source.type)
        codec.configure(source.format, null, null, 0)
        codec.start()
        var rate = source.format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = 1
        val placed = FloatArray(((length + 1) * rate).toInt())
        PcmReader(source.extractor, codec) {
            rate = it.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            channels = it.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        }.forEach { at, bytes ->
            val shorts = bytes.asShortBuffer()
            val first = (at / 1e6 * rate).toInt()
            for (index in 0 until shorts.remaining() / channels) {
                if (first + index in placed.indices) placed[first + index] = shorts[index * channels] / 32768f
            }
        }
        codec.release()
        source.close()
        return placed.copyOf((length * rate).toInt()) to rate
    }

    /** How loud the sound is, twenty times a second. */
    fun loudness(): List<Float> {
        val (samples, rate) = samples()
        val part = rate / 20
        return (0 until samples.size / part)
            .map { at -> sqrt((at * part until (at + 1) * part).sumOf { (samples[it] * samples[it]).toDouble() } / part).toFloat() }
    }
}

/** Films while `body` runs, then stops. */
suspend fun StoryStage.filmed(
    lasts: ((Instant) -> Double)? = null, began: (Instant) -> Unit = {}, body: suspend StoryStage.() -> Unit,
): StoryStage.Film? =
    coroutineScope {
        // It is asked for before the first frame comes.
        val film = async(start = CoroutineStart.UNDISPATCHED) { film(lasts, began) }
        body()
        if (lasts == null) stop()
        film.await()
    }
