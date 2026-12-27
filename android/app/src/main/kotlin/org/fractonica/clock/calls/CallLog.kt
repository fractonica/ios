package org.fractonica.clock.calls

import android.content.SharedPreferences
import androidx.core.content.edit
import org.fractonica.clock.alarms.HelionNode
import org.fractonica.kit.Instant
import org.fractonica.kit.attempt
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.jsonOf

/** How a call went. The raw values are what an entry's `capture.outcome` says, as in the old journal (`fractonica/clock`, hub/API.md). */
enum class CallOutcome {
    Answered, Muted, Declined, Missed,

    /** Filmed by itself, with nobody asked (`StandbyModel`). */
    Standby;

    val rawValue: String get() = name.lowercase()

    /** The entry's title; one filmed in standby bears the device's name instead. */
    val title: String get() = name

    companion object {
        fun of(rawValue: String?): CallOutcome? = entries.find { it.rawValue == rawValue }
    }
}

/**
 * What became of the latest calls, so that none rings twice and none is written as missed that was taken.
 *
 * @param store where it is kept; `null` on a pinned launch and in the tests, which keep it in memory.
 */
class CallLog(private val store: SharedPreferences?) {
    /**
     * @param outcome `null`: it did not ring, because a story was being filmed.
     * @param node the node, in Unix microseconds.
     */
    data class Mark(val outcome: CallOutcome?, val node: Long)

    /** The nodes that were taken or written, by their names. */
    private val marks = LinkedHashMap<String, Mark>()

    /** From when on a call that rang out is written as missed; `null` while no call can have rung. */
    var since: Instant? = null
        set(value) {
            if (field == value) return
            field = value
            save()
        }

    init {
        val kept = store?.getString(KEY, null)?.let { attempt { JSONValue.parse(it) } }
        val start = kept?.get("since")?.integer
        for ((id, mark) in kept?.get("marks")?.`object`?.members.orEmpty()) {
            marks[id] = Mark(CallOutcome.of(mark["outcome"]?.string), mark["node"]?.integer ?: continue)
        }
        since = start?.let(::Instant)
    }

    operator fun get(node: HelionNode): Mark? = marks[node.id]

    fun mark(node: HelionNode, outcome: CallOutcome?) {
        if (node.isTest) return
        marks[node.id] = Mark(outcome, node.instant.microseconds)
        marks.entries.sortedBy { it.value.node }.take(maxOf(marks.size - LIMIT, 0)).forEach { marks -= it.key }
        save()
    }

    private fun save() {
        val marks = marks.mapValues { (_, mark) ->
            if (mark.outcome == null) jsonOf("node" to mark.node) else jsonOf("node" to mark.node, "outcome" to mark.outcome.rawValue)
        }
        val since = since
        val kept = if (since == null) jsonOf("marks" to marks) else jsonOf("marks" to marks, "since" to since.microseconds)
        store?.edit { putString(KEY, kept.text) }
    }

    private companion object {
        const val KEY = "calls"

        /** Marks kept: more than the nodes that ring in the days a missed call is looked for in. */
        const val LIMIT = 120
    }
}
