package org.fractonica.clock.stories

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import org.fractonica.clock.alarms.NodeRank
import org.fractonica.clock.alarms.RingTone
import org.fractonica.clock.alarms.raw
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * The sound a story bears at the very moment its node passes (the owner, 2026-12-22), as the first Fractonica app's did: one for
 * a Helion's own node, another for a node of a longer period too. It is in the story alone: played aloud while it is filmed, the
 * microphone would hear it.
 *
 * The two are the owner's choice and are not in the repository (`tools/import-rings.sh`); without them the first stroke of one
 * of the app's own sounds rings in their place.
 */
enum class NodeChime {
    Rare, Epic;

    val rawValue: String get() = name.lowercase()

    /** The raw resource it is in, and the app's own sound that stands in. */
    private val file: String get() = "mark_imported_$rawValue"
    private val ownFile: String get() = (if (this == Rare) RingTone.Bell else RingTone.Helion).file

    /** The sound at `rate` samples a second, one channel; empty where neither file can be read. */
    fun samples(context: Context, rate: Int): FloatArray {
        read(context, file, rate)?.let { return it }
        val read = read(context, ownFile, rate) ?: return FloatArray(0)
        return faded(read, count = min((STROKE * rate).toInt(), read.size))
    }

    companion object {
        fun of(rank: NodeRank): NodeChime = if (rank == NodeRank.Helion) Rare else Epic

        /** How much of the app's own sound stands in, in seconds. */
        private const val STROKE = 1.6

        /** How loud it is over what was heard. */
        const val LEVEL = 0.7f

        /** The first `count` samples, the second half of them dying away. */
        internal fun faded(samples: FloatArray, count: Int): FloatArray {
            val fades = max(count / 2, 1).toFloat()
            return FloatArray(count) { samples[it] * min((count - it) / fades, 1f) }
        }

        /** The samples at another rate, on a straight line between the two they fall between. */
        internal fun turned(samples: FloatArray, from: Int, to: Int): FloatArray {
            val step = from.toDouble() / to
            return FloatArray(((samples.size - 1) / step).toInt()) { index ->
                val place = index * step
                val before = place.toInt()
                samples[before] + (samples[before + 1] - samples[before]) * (place - before).toFloat()
            }
        }

        private fun read(context: Context, name: String, rate: Int): FloatArray? {
            val found = context.raw(name)
            if (found == 0) return null
            val extractor = MediaExtractor()
            return try {
                context.resources.openRawResourceFd(found).use { extractor.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                decoded(extractor)?.let { (samples, own) -> turned(samples, own, rate) }
            } catch (_: Exception) {
                // One that cannot be read is none.
                null
            } finally {
                extractor.release()
            }
        }

        private fun decoded(extractor: MediaExtractor): Pair<FloatArray, Int>? {
            if (extractor.trackCount == 0) return null
            val format = extractor.getTrackFormat(0)
            extractor.selectTrack(0)
            val out = ByteArrayOutputStream()
            var shown = format
            val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME).orEmpty())
            try {
                codec.configure(format, null, null, 0)
                codec.start()
                PcmReader(extractor, codec) { shown = it }.forEach { _, bytes -> out.write(ByteArray(bytes.remaining()).also(bytes::get)) }
            } finally {
                codec.release()
            }
            val channels = shown.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val all = ByteBuffer.wrap(out.toByteArray()).order(ByteOrder.nativeOrder()).asShortBuffer()
            val samples = FloatArray(all.remaining() / channels) { frame ->
                (0 until channels).fold(0f) { sum, channel -> sum + all[frame * channels + channel] } / channels / Short.MAX_VALUE
            }
            return if (samples.size < 2) null else samples to shown.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        }
    }
}

/** A sound's samples as they are decoded, piece by piece. The codec runs already. */
internal class PcmReader(private val extractor: MediaExtractor, private val codec: MediaCodec, private val onFormat: (MediaFormat) -> Unit) {
    private val info = MediaCodec.BufferInfo()
    private var isOver = false
    private var isDone = false

    /** The next piece, with its moment in microseconds; `false` when there is no more. */
    fun next(take: (Long, ByteBuffer) -> Unit): Boolean {
        while (!isDone) {
            if (!isOver) {
                val index = codec.dequeueInputBuffer(5_000)
                if (index >= 0) {
                    val count = codec.getInputBuffer(index)?.let { extractor.readSampleData(it, 0) } ?: -1
                    isOver = count < 0
                    codec.queueInputBuffer(index, 0, max(count, 0), max(extractor.sampleTime, 0),
                        if (isOver) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    if (!isOver) extractor.advance()
                }
            }
            val index = codec.dequeueOutputBuffer(info, 5_000)
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) onFormat(codec.outputFormat)
            if (index < 0) continue
            isDone = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
            val bytes = codec.getOutputBuffer(index)
            if (info.size > 0 && bytes != null) {
                take(info.presentationTimeUs, bytes.apply { position(info.offset).limit(info.offset + info.size) }.order(ByteOrder.nativeOrder()))
            }
            codec.releaseOutputBuffer(index, false)
            if (info.size > 0) return true
        }
        return false
    }

    fun forEach(take: (Long, ByteBuffer) -> Unit) {
        while (next(take)) Unit
    }
}

/**
 * The chime, laid over a story's sound at its place: over what was heard, or over silence where nothing was. Sixteen bits a
 * sample, the channels side by side.
 *
 * @param at when it is heard, in seconds from the movie's beginning.
 */
class StorySound(private val rate: Int, private val channels: Int, private val chime: FloatArray, at: Double) {
    /** The chime's first sample, counted from the movie's beginning. */
    private val first = (at * rate).roundToLong()

    /** @param from where the first of these samples stands. */
    fun lay(over: ShortArray, from: Long) {
        val frames = over.size / channels
        val begins = max(first - from, 0)
        val ends = min(first + chime.size - from, frames.toLong())
        for (frame in begins until ends) {
            val added = chime[(from + frame - first).toInt()] * NodeChime.LEVEL * Short.MAX_VALUE
            for (channel in 0 until channels) {
                val at = (frame * channels + channel).toInt()
                over[at] = (over[at] + added).coerceIn(Short.MIN_VALUE.toFloat(), Short.MAX_VALUE.toFloat()).toInt().toShort()
            }
        }
    }
}
