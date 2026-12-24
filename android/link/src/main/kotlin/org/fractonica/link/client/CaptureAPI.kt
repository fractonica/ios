package org.fractonica.link.client

import org.fractonica.link.attempt
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.get
import java.time.OffsetDateTime

// Watching a board and capturing from it ([HubAPI.take], [HubAPI.run], [HubAPI.finish], [HubAPI.wait], [HubAPI.captures]): the types.

/** Something the hub works on for this app (spec 13a): a photo, a film, a recording. */
data class HubJob(
    val id: String,
    val state: State,
    /** What it does now, in the hub's word: `filming`, `recording`, `video`. */
    val stage: String? = null,
    /** When it was asked for and when it began, in Unix seconds. */
    val created: Double? = null,
    val started: Double? = null,
    /** What came of it: a capture's `entry` (a record's id), `type` and `medium`. */
    val result: JSONValue = JSONValue.Null,
    /** Why it failed, in the hub's code and sentence. */
    val code: String? = null,
    val message: String? = null,
) {
    enum class State(val rawValue: String) {
        Queued("queued"), Working("working"), Completed("completed"), Failed("failed"), Cancelled("cancelled");

        /** It ended, one way or another. */
        val isOver: Boolean get() = this != Queued && this != Working
    }

    /** The record of the entry it wrote. */
    val entry: String? get() = result["entry"]?.string

    companion object {
        internal fun of(json: JSONValue): HubJob? {
            val status = json["status"]?.string ?: return null
            return HubJob(
                id = json["job_id"]?.string ?: return null,
                // A word this app does not know is a job that goes on.
                state = State.entries.firstOrNull { it.rawValue == status } ?: State.Working,
                stage = json["stage"]?.string, created = json["created_at"]?.string?.let(::seconds), started = json["started_at"]?.string?.let(::seconds),
                result = json["result"] ?: JSONValue.Null, code = json["error"]["code"]?.string, message = json["error"]["message"]?.string,
            )
        }
    }
}

/** Unix seconds of the hub's way of writing a moment, `2026-12-21T23:18:18.254Z`. */
internal fun seconds(iso: String): Double? = attempt { OffsetDateTime.parse(iso).toInstant() }?.let { it.epochSecond + it.nano / 1e9 }

/** A capture the owner made for a board and gave a name (`fr capture set`): a button on the board's page. */
data class NamedCapture(
    val name: String,
    /** `photo`, `timelapse`, `video`, `audio`, `value` or `curve`. */
    val take: String,
    /** The instrument, or the reading, it is taken from; `null` for the board's only one. */
    val from: String? = null,
    /** Why it cannot run now, in the hub's words. */
    val problem: String? = null,
) {
    val id: String get() = name

    companion object {
        internal fun of(json: JSONValue): NamedCapture? = NamedCapture(
            name = json["name"]?.string ?: return null, take = json["take"]?.string ?: return null, from = json["spec"]["from"]?.string,
            problem = json["problem"]?.string,
        )
    }
}
