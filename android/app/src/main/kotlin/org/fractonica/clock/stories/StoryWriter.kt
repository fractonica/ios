package org.fractonica.clock.stories

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.fractonica.kit.attempt
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * Makes a story of a film: the node's sound laid over what was heard, the file laid out to play while it is still being fetched,
 * and its still (docs/design/tabs-alarms-stories.md, D28, D29).
 *
 * The strip is in the film already: the stage draws it as it films ([StoryStrip]), so the picture is written once and passes
 * through here as it is. The file is MP4 with HEVC or H.264 picture and AAC sound. Nothing but picture and sound is written:
 * where and with what it was filmed is not in it.
 */
object StoryWriter {
    class Story(
        val url: File,
        /** The first frame, with the strip: the story's still. */
        val poster: Bitmap,
        val width: Int, val height: Int,
        /** Seconds. */
        val duration: Double,
        val frames: Int, val hasSound: Boolean,
    )

    /** @property said why, in words for the person. */
    sealed class Failure(val said: String) : Exception(said) {
        /** The movie has no picture. */
        class NoPicture : Failure("the movie has no picture")
        class CannotRead(why: String) : Failure(why)
        class CannotWrite(why: String) : Failure(why)
    }

    /** The sound of a node that passes in a movie, and when it does, in seconds from its beginning. */
    data class Passing(val sound: NodeChime, val at: Double)

    /** Bits a second for a picture of 1080 × 1920; others in proportion. H.264 needs more for the same picture. */
    const val BIT_RATE = 6_000_000
    const val BIT_RATE_H264 = 10_000_000

    /**
     * @param context has the app's own sounds.
     * @param plain the movie as the stage filmed it.
     * @param to where the story is written (an `.mp4`; removed if it fails).
     * @param chime what sounds in it; told the movie's length.
     * @param progress how far the writing is, 0 ... 1.
     * @throws Failure
     */
    suspend fun write(
        context: Context, plain: File, to: File, chime: (Double) -> Passing? = { null }, progress: (Double) -> Unit = {},
    ): Story = withContext(Dispatchers.IO) {
        val made = File(to.path + ".part")
        var isWhole = false
        try {
            val hasSound = put(context, plain, made, chime) {
                ensureActive()
                progress(it)
            }
            ensureActive()
            val frames = MovieFile.layOut(made, to)
            look(to, frames, hasSound).also {
                isWhole = true
                progress(1.0)
            }
        } catch (failure: Failure) {
            throw failure
        } catch (failure: Exception) {
            // A codec says that it died in many ways. A cancellation is no failure.
            ensureActive()
            throw Failure.CannotWrite(failure.message ?: "the story cannot be written")
        } finally {
            made.delete()
            if (!isWhole) to.delete()
        }
    }

    /** Puts picture and sound into one file, in step. Answers whether there is a sound. */
    private fun put(context: Context, plain: File, to: File, chime: (Double) -> Passing?, progress: (Double) -> Unit): Boolean {
        val picture = MovieSource.open(plain, "video/") ?: throw Failure.NoPicture()
        val sound = MovieSource.open(plain, "audio/")
        try {
            val length = max(picture.length, sound?.length ?: 0)
            val passes = chime(length / 1e6)
            val maker = MovieMaker(to, tracks = if (sound == null && passes == null) 1 else 2, turned = picture.format.turned)
            val lanes = ArrayList<StoryLane>()
            var isDone = false
            try {
                lanes += CopiedLane(picture, maker, track = 0)
                if (sound != null && passes == null && sound.type == MediaFormat.MIMETYPE_AUDIO_AAC) lanes += CopiedLane(sound, maker, track = 1)
                else if (sound != null || passes != null) lanes += SoundLane(context, sound, passes, length, maker, track = 1)
                while (true) {
                    val lane = lanes.filter { !it.isOver }.minByOrNull { it.time } ?: break
                    lane.step()
                    if (maker.hasFailed) throw Failure.CannotWrite("the story cannot be written")
                    // As far as the track that is behind.
                    if (length > 0) progress(min(lanes.filter { !it.isOver }.minOfOrNull { it.time.toDouble() / length } ?: 1.0, 1.0))
                }
                // As long as the movie, whose last picture may stand a while.
                maker.end(track = 0, at = length)
                isDone = true
            } finally {
                lanes.forEach { it.close() }
                if (!maker.finish() && isDone) throw Failure.CannotWrite("the story cannot be written")
            }
            return lanes.size > 1
        } finally {
            picture.close()
            sound?.close()
        }
    }

    /** What is written, as it reads back. */
    private fun look(file: File, frames: Int, hasSound: Boolean): Story {
        val reader = MediaMetadataRetriever()
        try {
            reader.setDataSource(file.path)
            val poster = reader.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: throw Failure.CannotWrite("the story has no frame")
            val length = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            return Story(file, poster, poster.width, poster.height, length / 1000.0, frames, hasSound)
        } catch (failure: RuntimeException) {
            throw Failure.CannotWrite(failure.message ?: "the story has no frame")
        } finally {
            reader.release()
        }
    }

    /** How long a movie is, in seconds, and its first picture; `null` for a file that is none. */
    fun look(movie: File): Pair<Double, Bitmap?>? {
        val reader = MediaMetadataRetriever()
        return try {
            reader.setDataSource(movie.path)
            val length = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: return null
            val first = attempt { reader.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) }
            // Android 7 calls any file a movie, of no length.
            if (length == 0L && first == null) null else length / 1000.0 to first
        } catch (_: RuntimeException) {
            null
        } finally {
            reader.release()
        }
    }
}

/** One track on its way into a story. */
private interface StoryLane {
    /** Until when it is written, in microseconds. */
    val time: Long
    val isOver: Boolean

    /** Goes on by a sample, or waits a moment for one. */
    fun step()

    fun close()
}

/** A track that is written as it was read. */
private class CopiedLane(private val source: MovieSource, private val maker: MovieMaker, private val track: Int) : StoryLane {
    private val info = MediaCodec.BufferInfo()
    private val data = ByteBuffer.allocateDirect(source.largest)
    override var time = 0L
        private set
    override var isOver = false
        private set

    init {
        maker.begin(track, source.format)
    }

    override fun step() {
        val at = source.time
        val flags = if (source.isKey) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
        val count = source.read(data)
        if (count < 0) {
            isOver = true
            return
        }
        info.set(0, count, at, flags)
        maker.write(track, data, info)
        time = max(at, time)
    }

    override fun close() = Unit
}

/** The sound of a story with the chime laid over it, or over silence where nothing was heard, encoded anew. */
private class SoundLane(
    context: Context, source: MovieSource?, passes: StoryWriter.Passing?, length: Long, private val maker: MovieMaker, private val track: Int,
) : StoryLane {
    private var rate = StoryStage.SOUND_RATE
    private var channels = 1
    private val decoder = source?.let { MediaCodec.createDecoderByType(it.type) }
    private val heard: PcmReader?

    /** Samples that wait for the encoder, from the frame `next` on. */
    private val waiting = ArrayDeque<ShortArray>()
    private var next = 0L

    /** The silence still to give, in frames, where there is no sound. */
    private var silent = 0L
    private val encoder: MediaCodec
    private val chime: StorySound?
    private val info = MediaCodec.BufferInfo()

    /** How many pieces the encoder has given. */
    private var pieces = 0L
    private var isFed = false
    override var time = 0L
        private set
    override var isOver = false
        private set

    init {
        if (source != null && decoder != null) {
            // By the name it had before Android 12, and by its name since.
            for (key in listOf("aac-max-output-channel_count", "max-output-channel-count")) source.format.setInteger(key, 2)
            decoder.configure(source.format, null, null, 0)
            decoder.start()
            heard = PcmReader(source.extractor, decoder) {
                rate = it.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                channels = it.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            }
            // What it is, it says with its first piece.
            read()
        } else {
            heard = null
            silent = length * rate / 1_000_000
        }
        chime = passes?.let { StorySound(rate, channels, it.sound.samples(context, rate), at = it.at) }
        encoder = SoundCodec.make()
        encoder.configure(SoundCodec.format(rate, channels, if (channels == 1) 96_000 else 128_000), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        encoder.start()
    }

    private fun read(): Boolean {
        if (heard != null) {
            return heard.next { at, bytes ->
                if (waiting.isEmpty()) next = (at / 1e6 * rate).roundToLong()
                waiting += ShortArray(bytes.remaining() / 2).also { bytes.asShortBuffer().get(it) }
            }
        }
        val count = min(silent, 1024L).toInt()
        silent -= count
        if (count > 0) waiting += ShortArray(count)
        return count > 0
    }

    override fun step() {
        val index = encoder.dequeueOutputBuffer(info, 0)
        if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
            maker.begin(track, encoder.outputFormat)
        } else if (index >= 0) {
            val data = encoder.getOutputBuffer(index)
            if (data != null && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) SoundCodec.time(pieces++, rate)?.let { at ->
                info.set(info.offset, info.size, at, info.flags)
                maker.write(track, data, info)
                time = at
            }
            encoder.releaseOutputBuffer(index, false)
            isOver = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
        } else {
            feed()
        }
    }

    private fun feed() {
        if (isFed) return Thread.sleep(1)
        val index = encoder.dequeueInputBuffer(5_000)
        if (index < 0) return
        val at = next * 1_000_000 / rate
        if (waiting.isEmpty() && !read()) {
            isFed = true
            return encoder.queueInputBuffer(index, 0, 0, at, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        }
        val buffer = encoder.getInputBuffer(index)?.order(ByteOrder.nativeOrder()) ?: return
        val piece = waiting.removeFirst()
        val room = buffer.remaining() / 2 / channels * channels
        val now = if (piece.size <= room) piece else piece.copyOf(room)
        if (piece.size > room) waiting.addFirst(piece.copyOfRange(room, piece.size))
        chime?.lay(now, from = next)
        buffer.asShortBuffer().put(now)
        encoder.queueInputBuffer(index, 0, 2 * now.size, next * 1_000_000 / rate, 0)
        next += now.size / channels
    }

    override fun close() {
        encoder.release()
        decoder?.release()
    }
}
