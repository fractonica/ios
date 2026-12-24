package org.fractonica.clock.stories

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.max
import kotlin.math.roundToLong

/**
 * Where a film's sound stands: one line of samples from the film's beginning on, with silence where nothing was heard, so that
 * what is heard later stands at its own moment.
 *
 * @param give takes the next samples; `null` for so many of silence.
 */
internal class SoundLine(private val rate: Int, private val give: (ShortArray?, Int) -> Unit) {
    /** Samples given so far. */
    var length: Long = 0
        private set

    /** Until when, in seconds, the film has its sound. */
    val heard: Double get() = length.toDouble() / rate

    /** @param at the first sample's moment, in seconds from the film's beginning. */
    fun hear(samples: ShortArray, at: Double) {
        // The film begins with its first frame: what was heard before is not in it.
        if (at < 0) return
        val gap = at - heard
        // Silence stands there already.
        if (gap <= -0.01) return
        if (gap > 0.05 || length == 0L) keepSilent(until = at)
        give(samples, samples.size)
        length += samples.size
    }

    /** The microphone is someone else's for a while: the picture goes on in silence. */
    fun follow(picture: Double) {
        if (picture - heard > PATIENCE) keepSilent(until = picture)
    }

    fun keepSilent(until: Double) {
        var left = (until * rate).roundToLong() - length
        while (left > 0) {
            val count = minOf(left, rate.toLong()).toInt()
            give(null, count)
            length += count
            left -= count
        }
    }

    companion object {
        /** How far, in seconds, the sound may be behind the picture before it is silence. */
        const val PATIENCE = 0.5
    }
}

/** What writes a picture: an encoder of the phone's, and the size it takes. */
internal data class PictureCodec(val name: String, val type: String, val width: Int, val height: Int) {
    companion object {
        /**
         * The encoders that take a picture of this shape, the best first: the largest size, then HEVC, as the iPhone films, then
         * H.264, those of the phone's own chip before the system's programs.
         */
        fun choices(width: Int, height: Int): List<PictureCodec> {
            val encoders = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { it.isEncoder }
            val ways = TYPES.flatMap { type -> encoders.filter { type in it.supportedTypes }.map { it to type } }
                .sortedBy { (codec, _) -> !codec.isQuick }
            return sizes(width, height).flatMap { (across, down) ->
                ways.filter { (codec, type) -> codec.takes(type, across, down) }.map { (codec, type) -> PictureCodec(codec.name, type, across, down) }
            }
        }

        private val TYPES = listOf(MediaFormat.MIMETYPE_VIDEO_HEVC, MediaFormat.MIMETYPE_VIDEO_AVC)

        /** This size and the smaller ones of the very same shape, both sides even, down to a third. */
        fun sizes(width: Int, height: Int): List<Pair<Int, Int>> {
            val common = generateSequence(width to height) { (a, b) -> if (b == 0) null else b to a % b }.last().first
            val across = width / common
            val down = height / common
            return (common downTo max(common / 3, 1)).map { across * it to down * it }.filter { it.first % 2 == 0 && it.second % 2 == 0 }
        }

        private val MediaCodecInfo.isQuick: Boolean
            get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) isHardwareAccelerated
            else !name.startsWith("OMX.google.") && !name.startsWith("c2.android.")

        private fun MediaCodecInfo.takes(type: String, width: Int, height: Int): Boolean {
            val can = getCapabilitiesForType(type)
            return MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface in can.colorFormats &&
                can.videoCapabilities?.isSizeSupported(width, height) == true
        }
    }

    /** Its settings for a film: eight bits a colour, a key frame every two seconds. */
    val format: MediaFormat
        get() = MediaFormat.createVideoFormat(type, width, height).apply {
            val pixels = width * height / (1080.0 * 1920)
            val rate = if (type == MediaFormat.MIMETYPE_VIDEO_HEVC) StoryWriter.BIT_RATE else StoryWriter.BIT_RATE_H264
            setInteger(MediaFormat.KEY_BIT_RATE, max((rate * pixels).toInt(), 400_000))
            setInteger(MediaFormat.KEY_FRAME_RATE, 30)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
            setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
            setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
        }
}

/** What writes a sound: AAC, by the system's own program. */
internal object SoundCodec {
    /** The samples of one piece of AAC. */
    private const val PIECE = 1024L

    /**
     * How many pieces of nothing the program begins with. Written as they come they would hold the whole sound back by 43
     * milliseconds, and once more in the story made of the film.
     */
    private const val EMPTY = 2

    /** The program itself, not a chip's in its place, of which nobody says how far it runs behind. */
    fun make(): MediaCodec {
        for (name in listOf("c2.android.aac.encoder", "OMX.google.aac.encoder")) {
            try {
                return MediaCodec.createByCodecName(name)
            } catch (_: IllegalArgumentException) {
                // This phone has it under the other name.
            } catch (_: IOException) {
                // Nor can it be had now.
            }
        }
        return MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
    }

    fun format(rate: Int, channels: Int = 1, bitRate: Int = 96_000): MediaFormat =
        MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        }

    /** When the piece that came out as this one, from 0, is heard, in microseconds; `null` for one of nothing. */
    fun time(number: Long, rate: Int): Long? = if (number < EMPTY) null else (number - EMPTY) * PIECE * 1_000_000 / rate
}

/**
 * Writes a film as its frames come. The frames are drawn by the stage on [target]; what the encoders give goes into the file on
 * a thread of its own.
 */
internal class StoryRecorder private constructor(private val codec: PictureCodec, private val picture: MediaCodec, private val sound: MediaCodec?) {
    val url: File = StoryStage.scratch.resolve("film-${UUID.randomUUID()}.mp4")
    private val surface: Surface = picture.createInputSurface()
    private val maker = MovieMaker(url, tracks = if (sound == null) 1 else 2)
    private var target: StoryMixer.Target? = null

    /** The time of the first frame, and of the last one. */
    var first: Long? = null
        private set
    private var last = Long.MIN_VALUE
    private val line = sound?.let { SoundLine(StoryStage.SOUND_RATE, ::give) }

    /** The times of the frames the encoder was given and has not given back, in microseconds. */
    private val away = ConcurrentLinkedQueue<Long>()

    @Volatile
    var hasFailed: Boolean = false
        private set

    // What waits for the sound's encoder, and what follows is touched on `writing` only.
    private class Piece(val samples: ShortArray?, var count: Int, var from: Int = 0)

    private val pieces = ConcurrentLinkedQueue<Piece>()
    private val free = ArrayDeque<Int>()
    private var fed = 0L
    private var heard = 0L
    private var isEnding = false
    private var lanes = if (sound == null) 1 else 2
    private var over: (() -> Unit)? = null

    /** Where the stage draws the next frame. */
    fun target(mixer: StoryMixer): StoryMixer.Target? = target ?: mixer.target(surface, codec.width, codec.height)?.also { target = it }

    /** The mixer goes, and with it what was made for its frames. */
    fun leave(mixer: StoryMixer) {
        target?.let(mixer::drop)
        target = null
    }

    /** Whether a frame of this time is taken: not one that is late, nor any while the encoder is behind. The camera is not held up for it. */
    fun takes(at: Long): Boolean = at > last && away.size < 12

    fun took(at: Long) {
        val first = first ?: at.also { first = it }
        away += (at - first) / 1000
        last = at
        line?.follow(picture = (at - first) / 1e9)
    }

    fun hear(samples: ShortArray, at: Long) {
        line?.hear(samples, (at - (first ?: return)) / 1e9)
    }

    private fun give(samples: ShortArray?, count: Int) {
        pieces += Piece(samples, count)
        writing.post(::feed)
    }

    /** Whether the disk has room for more of it, and for the story made of it, which is as large and is laid out once more. */
    fun hasRoom(free: Long): Boolean = url.length().let { it < LARGEST && free > RESERVE + 2 * it }

    /**
     * @param after how long the film is, where it ran its whole length: its last picture stands until then, though the ones
     *   after it may have been dropped. Else it ends with its last frame.
     */
    fun finish(after: Double?, done: (Boolean) -> Unit) {
        val first = first
        if (first == null) {
            writing.post {
                release()
                done(false)
            }
            return
        }
        val end = max(after?.let { (it * 1e6).toLong() } ?: 0, (last - first) / 1000 + if (after == null) 1_000_000 / 30 else 0)
        writing.post {
            over = {
                maker.end(PICTURE, at = end)
                release()
                done(maker.finish())
            }
            isEnding = true
            try {
                picture.signalEndOfInputStream()
            } catch (_: IllegalStateException) {
                hasFailed = true
            }
            feed()
            if (hasFailed) close()
        }
        // An encoder that says nothing more does not keep the film from the person.
        writing.postDelayed(::close, 5000)
    }

    private fun close() {
        over?.invoke()
        over = null
    }

    private fun release() {
        listOfNotNull(picture, sound).forEach {
            try {
                it.stop()
            } catch (_: IllegalStateException) {
                // It had died.
            }
            it.release()
        }
        surface.release()
    }

    // On `writing`

    /** What one encoder says. It has to be told whom to before it is told what to do, and so before there is a recorder. */
    private class Lane(private val track: Int) : MediaCodec.Callback() {
        lateinit var recorder: StoryRecorder

        override fun onInputBufferAvailable(codec: MediaCodec, index: Int) {
            if (track != SOUND) return
            recorder.free += index
            recorder.feed()
        }

        override fun onOutputFormatChanged(codec: MediaCodec, format: MediaFormat) = recorder.maker.begin(track, format)

        override fun onOutputBufferAvailable(codec: MediaCodec, index: Int, info: MediaCodec.BufferInfo) = recorder.took(track, codec, index, info)

        override fun onError(codec: MediaCodec, error: MediaCodec.CodecException) {
            recorder.hasFailed = true
            // One that dies while the film is being closed gives nothing more.
            if (recorder.isEnding) recorder.close()
        }
    }

    private fun took(track: Int, codec: MediaCodec, index: Int, info: MediaCodec.BufferInfo) {
        if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
            val time = if (track == PICTURE) info.presentationTimeUs else SoundCodec.time(heard++, StoryStage.SOUND_RATE)
            if (time != null) {
                info.set(info.offset, info.size, time, info.flags)
                codec.getOutputBuffer(index)?.let { maker.write(track, it, info) }
            }
            // The way to the encoder may lose a frame when it is behind, and says nothing: what is older than this one comes no more.
            if (track == PICTURE) while (away.peek()?.let { it <= info.presentationTimeUs } == true) away.poll()
            if (maker.hasFailed) hasFailed = true
        }
        codec.releaseOutputBuffer(index, false)
        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
            lanes -= 1
            if (lanes == 0) close()
        }
    }

    /** Gives the sound's encoder what there is, as far as it takes it. */
    private fun feed() {
        val sound = sound ?: return
        try {
            while (free.isNotEmpty()) {
                val piece = pieces.peek()
                if (piece == null && !isEnding) return
                val index = free.removeFirst()
                val buffer = sound.getInputBuffer(index) ?: return
                val time = fed * 1_000_000 / StoryStage.SOUND_RATE
                if (piece == null) {
                    // Once: it takes nothing after that.
                    free.clear()
                    sound.queueInputBuffer(index, 0, 0, time, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    return
                }
                val count = minOf(piece.count, buffer.remaining() / 2)
                if (piece.samples != null) buffer.asShortBuffer().put(piece.samples, piece.from, count) else repeat(count) { buffer.putShort(0) }
                sound.queueInputBuffer(index, 0, 2 * count, time, 0)
                fed += count
                piece.from += count
                piece.count -= count
                if (piece.count == 0) pieces.poll()
            }
        } catch (_: IllegalStateException) {
            hasFailed = true
        }
    }

    companion object {
        private const val PICTURE = 0
        private const val SOUND = 1

        /** Bytes that are left to the rest of the phone. */
        const val RESERVE = 500_000_000L

        /** The system's MP4 counts its places in four bytes: more than an hour of a story. */
        const val LARGEST = 3_900_000_000L

        private val writing: Handler by lazy { Handler(HandlerThread("fr-story-file").apply { start() }.looper) }

        /** `null` when the phone writes no film. */
        fun open(width: Int, height: Int, rate: Int?): StoryRecorder? {
            // Asked for much, an encoder may refuse only when it is told what to do: then the next one.
            for (choice in PictureCodec.choices(width, height)) {
                val seen = Lane(PICTURE)
                val heard = Lane(SOUND)
                val picture = make(choice.format, seen) { MediaCodec.createByCodecName(choice.name) } ?: continue
                val sound = rate?.let { make(SoundCodec.format(it), heard, SoundCodec::make) }
                try {
                    val made = StoryRecorder(choice, picture, sound)
                    seen.recorder = made
                    heard.recorder = made
                    picture.start()
                    sound?.start()
                    return made
                } catch (_: IllegalStateException) {
                    // The next one.
                } catch (_: IOException) {
                    // There is no place for a file.
                }
                picture.release()
                sound?.release()
            }
            return null
        }

        private fun make(format: MediaFormat, lane: Lane, create: () -> MediaCodec): MediaCodec? {
            var made: MediaCodec? = null
            return try {
                create().also { made = it }.apply {
                    setCallback(lane, writing)
                    configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                }
            } catch (_: Exception) {
                made?.release()
                null
            }
        }
    }
}
