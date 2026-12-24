package org.fractonica.clock.watch

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fractonica.link.client.PictureBlock

/** A picture that was read. [bitmap] is drawn anew some pictures later: whoever wants to keep it makes a copy. */
class WatchedImage(val bitmap: Bitmap?, val width: Int, val height: Int)

/** Reads the JPEG of a block, away from the main thread and one at a time; `null` for one that cannot be read. */
fun interface PictureReader {
    fun read(picture: PictureBlock): WatchedImage?
}

/**
 * Reads a camera's pictures one at a time. The newest wins: a picture that comes while another is read takes the place of the one that
 * waits, so what is shown never falls behind. The one after it is read when this one was shown, and not before.
 *
 * [show] is called on [scope]'s thread, until [end].
 */
class PictureDecoder(reader: PictureReader, scope: CoroutineScope, show: (WatchedImage) -> Unit) {
    private val next = Channel<PictureBlock>(Channel.CONFLATED)
    private val work = scope.launch {
        for (picture in next) withContext(Dispatchers.Default) { reader.read(picture) }?.let(show)
    }

    fun take(picture: PictureBlock) {
        next.trySend(picture)
    }

    /** Nothing more is shown. */
    fun end() = work.cancel()
}

/**
 * Reads into three bitmaps by turns: a video of large pictures would else leave megabytes to collect at each of them. The one that is
 * read into is the oldest, never the one on screen or the one a frame is being drawn of.
 */
class BitmapReader : PictureReader {
    private val made = arrayOfNulls<Bitmap>(3)
    private var turn = 0

    override fun read(picture: PictureBlock): WatchedImage? {
        val bitmap = decode(picture.jpeg, made[turn]) ?: return null
        made[turn] = bitmap
        turn = (turn + 1) % made.size
        return WatchedImage(bitmap, bitmap.width, bitmap.height)
    }

    private fun decode(jpeg: ByteArray, into: Bitmap?): Bitmap? {
        val options = BitmapFactory.Options().apply {
            inMutable = true
            inBitmap = into
        }
        return try {
            BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, options)
        } catch (_: IllegalArgumentException) {
            // The picture is larger than the one before: it gets a bitmap of its own.
            if (into == null) null else decode(jpeg, null)
        }
    }
}
