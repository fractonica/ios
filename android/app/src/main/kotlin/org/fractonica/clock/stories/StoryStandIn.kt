package org.fractonica.clock.stories

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

/**
 * A movie in the cameras' place, for an emulator (`--story-film`): it runs round and round as the back camera, and its
 * negative, mirrored, as the front one. The rest of the way is the phone's: the same stage, the same film. It has no sound.
 */
class StoryStandIn(private val stage: StoryStage, private val movie: File) {
    private var player: Player? = null

    /** Runs the movie. `false` when it has no picture. */
    suspend fun start(): Boolean = withContext(Dispatchers.IO) {
        if (player != null) return@withContext true
        val source = MovieSource.open(movie, "video/") ?: return@withContext false
        stage.set(hears = false, clock = System::nanoTime)
        val (width, height) = source.format.upright
        val eye = stage.open(StorySide.Back, width, height, isBoth = true, timed = { System.nanoTime() })
        if (eye == null) {
            source.close()
            return@withContext false
        }
        val runs = CompletableDeferred<Boolean>()
        player = Player(source, eye, runs).also(Thread::start)
        runs.await().also { if (!it) quit() }
    }

    suspend fun stop() = withContext(NonCancellable + Dispatchers.IO) {
        stage.stop()
        quit()
        stage.forget()
    }

    private fun quit() {
        player?.quit()
        player = null
    }

    /** Decodes on a thread of its own, thirty pictures a second. */
    private class Player(
        private val source: MovieSource, private val eye: StoryStage.Eye, private val runs: CompletableDeferred<Boolean>,
    ) : Thread("fr-story-movie") {
        @Volatile
        private var isWanted = true

        override fun run() {
            try {
                val codec = MediaCodec.createDecoderByType(source.type)
                try {
                    codec.configure(source.format, eye.surface, null, 0)
                    codec.start()
                    runs.complete(true)
                    play(codec)
                } finally {
                    codec.release()
                }
            } catch (_: IOException) {
                // No program for such a movie.
            } catch (_: IllegalStateException) {
                // It died.
            } catch (_: IllegalArgumentException) {
                // It is no such movie.
            } finally {
                runs.complete(false)
                source.close()
                eye.close()
            }
        }

        private fun play(codec: MediaCodec) {
            val info = MediaCodec.BufferInfo()
            var next = System.nanoTime()
            var isOver = false
            while (isWanted) {
                while (!isOver) {
                    val index = codec.dequeueInputBuffer(0)
                    if (index < 0) break
                    val count = codec.getInputBuffer(index)?.let(source::read) ?: -1
                    isOver = count < 0
                    codec.queueInputBuffer(index, 0, maxOf(count, 0), 0, if (isOver) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                }
                val index = codec.dequeueOutputBuffer(info, 10_000)
                if (index < 0) continue
                val isLast = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                if (info.size > 0) {
                    next = maxOf(next + 1_000_000_000 / 30, System.nanoTime() - 1_000_000_000 / 30)
                    val wait = (next - System.nanoTime()) / 1_000_000
                    if (wait > 0) sleep(wait)
                }
                codec.releaseOutputBuffer(index, info.size > 0)
                if (isLast) {
                    // The movie's beginning, again.
                    codec.flush()
                    source.rewind()
                    isOver = false
                }
            }
        }

        fun quit() {
            isWanted = false
            join(2000)
        }
    }
}

/** One track of a movie file, read sample by sample. */
internal class MovieSource private constructor(val extractor: MediaExtractor, val format: MediaFormat) {
    val type: String get() = format.getString(MediaFormat.KEY_MIME).orEmpty()

    /** How long the track is, in microseconds. */
    val length: Long get() = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0

    /** Room for any of its samples, in bytes. */
    val largest: Int
        get() = maxOf(if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0, 1 shl 20)

    /** The next sample's moment in microseconds, and whether a picture stands by itself. */
    val time: Long get() = extractor.sampleTime
    val isKey: Boolean get() = extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0

    /** Reads a sample and goes on to the next. Answers its size, or −1 at the end. */
    fun read(into: ByteBuffer): Int = extractor.readSampleData(into, 0).also { if (it >= 0) extractor.advance() }

    fun rewind() = extractor.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

    fun close() = extractor.release()

    companion object {
        /** The first track whose type begins with `kind`; `null` where there is none, or the file is no movie. */
        fun open(file: File, kind: String): MovieSource? {
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(file.path)
                for (track in 0 until extractor.trackCount) {
                    val format = extractor.getTrackFormat(track)
                    if (format.getString(MediaFormat.KEY_MIME)?.startsWith(kind) != true) continue
                    extractor.selectTrack(track)
                    return MovieSource(extractor, format)
                }
            } catch (_: IOException) {
                // Not one that can be read.
            }
            extractor.release()
            return null
        }
    }
}

/** A picture's width and height as it is to be seen, whichever way a camera stored it. */
internal val MediaFormat.upright: Pair<Int, Int>
    get() {
        val width = getInteger(MediaFormat.KEY_WIDTH)
        val height = getInteger(MediaFormat.KEY_HEIGHT)
        return if (turned % 180 != 0) height to width else width to height
    }

/** How far a player turns the picture, in degrees. */
internal val MediaFormat.turned: Int get() = if (containsKey(MediaFormat.KEY_ROTATION)) getInteger(MediaFormat.KEY_ROTATION) else 0
