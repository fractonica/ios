package org.fractonica.clock.watch

import org.fractonica.kit.Instant
import org.fractonica.link.client.StreamEvent
import org.fractonica.link.client.StreamInfo
import kotlin.math.max

/**
 * How a watched camera or microphone stands: what a person must know of its stream. The dashboard's
 * `packages/dashboard/src/state/kept.ts` (devices): keep the two alike.
 *
 * The rule it keeps: the page never lies and never goes blank. It is `Live` only while blocks arrive. The moment they do not, the last
 * picture stands dimmed and the page says why, and since when: the moment of the last block, kept through every wait until the next
 * one.
 */
data class WatchState(
    val phase: Phase = Phase.Off,
    val stream: StreamInfo? = null,
    /** The hub's sentence, where it gave one. */
    val message: String? = null,
    /** When the last block came; `null` before the first. */
    val last: Instant? = null,
    /** When the stream that runs began. */
    private val began: Instant? = null,
) {
    sealed interface Phase {
        /** Not asked for. */
        data object Off : Phase

        /** The way opens, or the stream was asked for and no block came yet. */
        data object Starting : Phase
        data object Live : Phase

        /** A stream runs, but no block came for a while. */
        data object Still : Phase

        /** No stream runs; the hub starts it when it can. The hub's word for what it waits for. */
        data class Waiting(val reason: String) : Phase

        /** The hub does not answer; it is tried again by itself. */
        data object Lost : Phase

        /** The hub refuses this app or this instrument, with the code of the close. */
        data class Refused(val code: Int) : Phase
    }

    private fun to(phase: Phase, stream: StreamInfo? = null, message: String? = null, began: Instant? = null): WatchState =
        WatchState(phase, stream, message, last, began)

    fun opened(): WatchState = to(Phase.Starting)

    fun closed(): WatchState = to(Phase.Off)

    fun took(event: StreamEvent, at: Instant): WatchState = when {
        phase == Phase.Off -> this
        // Without a stream the hub says next what it waits for.
        event is StreamEvent.Welcome -> to(Phase.Starting, event.stream, began = event.stream?.let { at })
        event is StreamEvent.Started -> to(Phase.Starting, event.stream, began = at)
        // What follows comes as a wait; a stream that never ran says why.
        event is StreamEvent.Ended -> to(Phase.Starting, message = event.message)
        event is StreamEvent.Waiting -> to(Phase.Waiting(event.reason), message = event.message ?: message)
        event is StreamEvent.Lost -> to(Phase.Lost)
        event is StreamEvent.Refused -> to(Phase.Refused(event.code), message = event.message)
        event is StreamEvent.Unpaired -> to(Phase.Refused(4401))
        event is StreamEvent.Picture || event is StreamEvent.Sound -> copy(phase = Phase.Live, message = null, last = at)
        else -> this
    }

    /** Nothing tells that blocks stopped coming: it is looked at now and then. */
    fun looked(at: Instant): WatchState {
        fun isQuiet(since: Instant?, seconds: Double) = since != null && at.microseconds(since = since) / 1e6 > seconds
        val patience = max(still, (stream?.interval ?: 0) * 2.5 / 1000)
        val isStill = when (phase) {
            Phase.Live -> isQuiet(last, patience)
            Phase.Starting -> stream != null && isQuiet(began, first + patience)
            else -> false
        }
        return if (isStill) copy(phase = Phase.Still) else this
    }

    companion object {
        /** A stream is still after so long without a block, one paced slower than that after two and a half of its intervals. In seconds. */
        const val still = 1.5

        /** How long a stream that began may take to its first block: a camera wakes up. */
        const val first = 5.0
    }
}

/** What holds the camera or the microphone that is watched. */
enum class WatchedOn(
    val word: String,
    /** A picture's shape before the first one came: a phone is held upright. */
    val usualShape: Float,
) {
    Board("board", 4f / 3),

    /** This app on someone's phone or tablet, or on their Mac. */
    Phone("phone", 9f / 16),
    Mac("Mac", 16f / 9),
}

/** What is said of it. */
data class WatchWords(
    /** `Live`, `Off on the board`. */
    val word: String,
    /** A sentence under it, where the word does not say enough. */
    val line: String? = null,
    val isLive: Boolean = false,
    /** "Since when" makes sense after the word. */
    val hasSince: Boolean = true,
    /** START may help: it was stopped, or refused. */
    val canStart: Boolean = false,
) {
    companion object {
        /** [on]: a board, or an app on someone's phone or Mac. [isAway]: the hub does not see the device now. */
        fun read(state: WatchState, of: WatchTarget.Medium?, on: WatchedOn, isAway: Boolean): WatchWords {
            val isApp = on != WatchedOn.Board
            return when (val phase = state.phase) {
                WatchState.Phase.Off -> WatchWords("Not started", canStart = true)
                WatchState.Phase.Live -> WatchWords("Live", isLive = true, hasSince = false)
                WatchState.Phase.Starting -> WatchWords("Starting")
                WatchState.Phase.Still ->
                    WatchWords(if (isAway) "No network" else if (of == WatchTarget.Medium.Sound) "No sound comes" else "No picture comes")
                WatchState.Phase.Lost -> WatchWords("The hub does not answer")
                is WatchState.Phase.Refused -> refused(phase.code, state.message)
                is WatchState.Phase.Waiting -> when (phase.reason) {
                    "sleep" -> WatchWords(if (isApp) "Left the app" else "Asleep")
                    "offline" -> WatchWords(if (isApp) "No network" else "Offline")
                    "off" -> WatchWords("Off on the ${on.word}", line = if (isApp) "Its switch in the app is off." else null)
                    "busy" -> WatchWords(if (isApp) "In use on the ${on.word}" else "Busy", line = if (isApp) null else state.message)
                    "stopped" -> WatchWords("Stopped", canStart = true)
                    "refused" -> WatchWords("Not possible", line = state.message, canStart = true)
                    else -> WatchWords("Starting again", line = state.message)
                }
            }
        }

        private fun refused(code: Int, message: String?): WatchWords = when (code) {
            404 -> WatchWords("Not possible", line = "This hub is older than the app: it shows no live picture and no sound to apps.")
            4401 -> WatchWords("Not allowed", line = "The hub no longer takes this app. Pair with it again, under Hub.")
            4409 -> WatchWords("Not possible", line = "The hub and the app are of different versions.")
            else -> WatchWords("Not possible", line = message, canStart = true)
        }
    }
}

/** An instrument whose page is shown, and what it gives live. */
data class WatchTarget(
    /** The board's id. */
    val board: String,
    val instrument: String,
    /** `null` for one that gives nothing live: it may have named captures all the same. */
    val medium: Medium?,
) {
    constructor(board: String, instrument: String, capability: String) : this(
        board, instrument,
        medium = when (capability) {
            "fr.camera" -> Medium.Picture
            "fr.audio_in" -> Medium.Sound
            else -> null
        },
    )

    enum class Medium(val rawValue: String) { Picture("picture"), Sound("sound") }
}

/** Why a camera shows less than it was asked for (`less` of `fr.camera`). */
object WatchLess {
    fun words(less: String?, on: WatchedOn): String? = when (less) {
        "network" -> "Less detail: slow network"
        "heat" -> "Less detail: the ${on.word} is hot"
        else -> null
    }
}
