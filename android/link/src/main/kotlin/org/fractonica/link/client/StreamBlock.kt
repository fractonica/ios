package org.fractonica.link.client

import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.get
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The stream of a camera or a microphone, as the hub announces it (spec 08 §8.13). */
data class StreamInfo(
    val id: Long,
    /** `jpeg` or `audio`. */
    val kind: String,
    /** The least time between two pictures that was asked for, in milliseconds; 0 for as fast as it goes. */
    val interval: Int = 0,
    /** The size of the pictures by its name (`svga`); `null` for sound. */
    val frameSize: String? = null,
    /** The microphone's rate in Hz; `null` for pictures. */
    val rate: Int? = null,
) {
    companion object {
        internal fun of(json: JSONValue?): StreamInfo? = StreamInfo(
            id = json["stream_id"]?.integer ?: return null, kind = json["kind"]?.string ?: return null, interval = json["interval_ms"]?.integer?.toInt() ?: 0,
            frameSize = json["frame_size"]?.string, rate = json["sample_hz"]?.integer?.toInt(),
        )
    }
}

/** One picture of a camera's stream: a block of `mjpg1` (spec 08 §8.12). */
class PictureBlock(
    /** Counts the pictures of a stream, also those dropped on the way. 32 bits without a sign. */
    val index: Int,
    val width: Int,
    val height: Int,
    /** The whole JPEG. */
    val jpeg: ByteArray,
) {
    override fun equals(other: Any?): Boolean =
        other is PictureBlock && index == other.index && width == other.width && height == other.height && jpeg.contentEquals(other.jpeg)

    override fun hashCode(): Int = 31 * index + jpeg.contentHashCode()

    companion object {
        private const val HEAD = 24

        /** `null` for bytes that are not a whole block, or hold no JPEG. */
        fun of(block: ByteArray): PictureBlock? {
            if (block.size <= HEAD) return null
            val head = block.little()
            // A length past 2^31 is below zero here, and no picture either.
            if (head.getInt(20) <= 2 || block.size - HEAD != head.getInt(20)) return null
            if (block[HEAD] != 0xFF.toByte() || block[HEAD + 1] != 0xD8.toByte()) return null
            return PictureBlock(head.getInt(4), head.short(12), head.short(14), block.copyOfRange(HEAD, block.size))
        }
    }
}

/** About a tenth of a second of a microphone's stream: a block of `pcm1`, one channel of 16 bits. */
class SoundBlock(
    /** The first sample's number since the stream began, dropped ones counted. 32 bits without a sign: it begins anew at 2³². */
    val first: Int,
    val rate: Int,
    val samples: ShortArray,
) {
    override fun equals(other: Any?): Boolean = other is SoundBlock && first == other.first && rate == other.rate && samples.contentEquals(other.samples)
    override fun hashCode(): Int = 31 * first + samples.contentHashCode()

    companion object {
        private const val HEAD = 16

        /** `null` for bytes that are not a block, or name a rate no microphone has. */
        fun of(block: ByteArray): SoundBlock? {
            if (block.size <= HEAD || (block.size - HEAD) % 2 != 0) return null
            val head = block.little()
            val rate = head.getInt(8).takeIf { it in 4_000..192_000 } ?: return null
            return SoundBlock(head.getInt(4), rate, ShortArray((block.size - HEAD) / 2) { head.getShort(HEAD + 2 * it) })
        }
    }
}

private fun ByteArray.little(): ByteBuffer = ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN)
private fun ByteBuffer.short(offset: Int): Int = getShort(offset).toInt() and 0xFFFF
