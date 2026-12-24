package org.fractonica.clock.calls

import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.kit.attempt

/** What a call's screen says, in words. Every span is the core's. */
object CallReading {
    /** `in 0λ 18ν`, `now`, `1λ 2ν ago`. */
    fun distance(clock: Catalogue, to: Instant, from: Instant): String {
        val text = attempt { clock.span(minOf(from, to), maxOf(from, to)).text(maxParts = 2) } ?: return ""
        return if (from == to || text.isEmpty()) "now" else if (from < to) "in $text" else "$text ago"
    }

    /** What stands in the picture's place, where there is none. */
    fun said(call: CallSession): String? = when (call.phase) {
        CallSession.Phase.Writing -> "The story is being written."
        CallSession.Phase.Filming -> if (!call.isPictureKnown) "The cameras are being started." else when (call.picture) {
            CallPicture.Ready -> null
            CallPicture.Refused -> "The camera is switched off for Fractonica. Hang up, and the entry is written without a film."
            CallPicture.None, CallPicture.NotAsked -> "This device has no camera. Hang up, and the entry is written without a film."
        }
        else -> null
    }

    /** `2 photos kept`; what a press on the picture does, before the first. */
    fun kept(photos: Int): String = when (photos) {
        0 -> "Press the picture for a photo"
        1 -> "1 photo kept"
        else -> "$photos photos kept"
    }
}
