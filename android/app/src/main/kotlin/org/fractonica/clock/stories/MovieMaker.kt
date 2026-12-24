package org.fractonica.clock.stories

import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

/**
 * Puts encoded tracks into an MP4 as they come. The file begins when every track has said its format: what comes before that
 * waits. On one thread only.
 *
 * @param turned how far a player turns the picture, in degrees.
 */
internal class MovieMaker(file: File, tracks: Int, turned: Int = 0) {
    private class Sample(val track: Int, val data: ByteBuffer, val info: MediaCodec.BufferInfo)

    private val muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4).apply { setOrientationHint(turned) }
    private val formats = arrayOfNulls<MediaFormat>(tracks)
    private val places = IntArray(tracks)
    private val waiting = ArrayList<Sample>()
    private var isOpen = false

    /** The file takes no more: the disk is full, or it has reached the size a file of the system's may have. */
    var hasFailed = false
        private set

    fun begin(track: Int, format: MediaFormat) {
        if (isOpen || hasFailed) return
        formats[track] = format
        if (formats.all { it != null }) open()
    }

    private fun open() = guarded {
        formats.forEachIndexed { track, format -> if (format != null) places[track] = muxer.addTrack(format) }
        muxer.start()
        isOpen = true
        waiting.forEach { muxer.writeSampleData(places[it.track], it.data, it.info) }
        waiting.clear()
    }

    fun write(track: Int, data: ByteBuffer, info: MediaCodec.BufferInfo) {
        if (hasFailed) return
        if (isOpen) return guarded { muxer.writeSampleData(places[track], data, info) }
        val kept = ByteBuffer.allocateDirect(info.size)
        kept.put(data.duplicate().apply { position(info.offset).limit(info.offset + info.size) }).flip()
        waiting += Sample(track, kept, MediaCodec.BufferInfo().apply { set(0, info.size, info.presentationTimeUs, info.flags) })
    }

    /** The track's last sample lasts until `at`, in microseconds. */
    fun end(track: Int, at: Long) {
        if (!isOpen || formats[track] == null) return
        guarded {
            val end = MediaCodec.BufferInfo().apply { set(0, 0, at, MediaCodec.BUFFER_FLAG_END_OF_STREAM) }
            muxer.writeSampleData(places[track], ByteBuffer.allocateDirect(0), end)
        }
    }

    /** Closes the file. A track that never came to be is left out. Answers whether it holds what was written. */
    fun finish(): Boolean {
        if (!isOpen && !hasFailed && formats.any { it != null }) {
            waiting.removeAll { formats[it.track] == null }
            open()
        }
        val isWhole = isOpen && !hasFailed
        // A file that failed may still be closed with what it holds.
        val isClosed = isOpen && try {
            muxer.stop()
            true
        } catch (_: IllegalStateException) {
            false
        }
        muxer.release()
        return isWhole && isClosed
    }

    private inline fun guarded(body: () -> Unit) {
        try {
            body()
        } catch (_: IllegalStateException) {
            hasFailed = true
        } catch (_: IllegalArgumentException) {
            hasFailed = true
        } catch (_: IOException) {
            hasFailed = true
        }
    }
}
