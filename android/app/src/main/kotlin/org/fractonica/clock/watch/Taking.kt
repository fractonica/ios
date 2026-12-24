package org.fractonica.clock.watch

import org.fractonica.link.client.HubJob
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.get
import org.fractonica.link.records.jsonOf
import org.fractonica.look.capitalized

/**
 * Something the hub takes from an instrument for this app: a photo, a film, a recording. The hub makes it, so it goes on while the app
 * is away; what is kept of it here is enough to find it again.
 */
data class Taking(
    /** The hub's job. */
    val job: String,
    val target: WatchTarget,
    /** `photo`, `video`, `audio`, or what a named capture takes. */
    val medium: String,
    /** The capture's name, where it has one. */
    val capture: String? = null,
    /** When it was asked for, in Unix seconds of this device's clock. */
    val began: Double,
    /** Whose job it is: nobody else is told of it. */
    val hub: String,
    val client: String,
) {
    val id: String get() = job

    /** It takes its time, and can be ended before its own end. */
    val runs: Boolean get() = medium in setOf("video", "audio", "timelapse")

    internal val json: JSONValue
        get() {
            val on = listOfNotNull("board" to target.board, "instrument" to target.instrument, target.medium?.let { "medium" to it.rawValue })
            val all = listOfNotNull(
                "job" to job, "target" to jsonOf(*on.toTypedArray()), "medium" to medium, capture?.let { "capture" to it }, "began" to began,
                "hub" to hub, "client" to client,
            )
            return jsonOf(*all.toTypedArray())
        }

    companion object {
        /** `Photo`, `Film`, `Recording`. */
        fun word(medium: String): String = when (medium) {
            "video" -> "Film"
            "audio" -> "Recording"
            else -> medium.capitalized
        }

        internal fun of(json: JSONValue): Taking? {
            val on = json["target"]
            return Taking(
                job = json["job"]?.string ?: return null,
                target = WatchTarget(
                    board = on["board"]?.string ?: return null, instrument = on["instrument"]?.string ?: return null,
                    medium = WatchTarget.Medium.entries.find { it.rawValue == on["medium"]?.string }),
                medium = json["medium"]?.string ?: return null, capture = json["capture"]?.string, began = json["began"]?.number ?: return null,
                hub = json["hub"]?.string ?: return null, client = json["client"]?.string ?: return null,
            )
        }
    }
}

/** What came of the last thing taken from an instrument. */
data class TakingOutcome(
    /** `Photo`. */
    val word: String,
    /** The record of its entry; `null` when there is none. */
    val entry: String? = null,
    /** Why there is none, in the hub's words or the app's. */
    val problem: String? = null,
) {
    companion object {
        const val lost = "The hub no longer knows of it: it is lost."

        /** Somebody ended it at the hub, or the hub was stopped. */
        const val thrownAway = "It was ended on the hub, and nothing was kept."

        fun read(job: HubJob, of: String): TakingOutcome {
            val word = Taking.word(of)
            return when (job.state) {
                HubJob.State.Completed -> TakingOutcome(word, job.entry, if (job.entry == null) "The hub kept no entry." else null)
                HubJob.State.Cancelled -> TakingOutcome(word, problem = thrownAway)
                else -> TakingOutcome(word, problem = job.message ?: "It failed on the hub.")
            }
        }
    }
}
