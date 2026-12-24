package org.fractonica.clock.alarms

import android.content.Intent

/** What a press on a node's notification says, brought to the app by its intent. */
data class NodePress(
    /** Microseconds; 0 for the test. */
    val node: Long,
    val kind: NodeKind,
    val act: Act,
    /** When it rang, in milliseconds since 1970: a test is no node of the clock, and is made up again from it. */
    val rang: Long = 0,
) {
    enum class Act { Open, Answer, Decline }

    /** One name for one node. */
    val id: String get() = "$node.${kind.rawValue}"

    /** The action keeps the intents of one node apart: the system compares them by it, and not by what they carry. */
    fun write(intent: Intent): Intent = intent.setAction("org.fractonica.clock.${act.name}.$id")
        .putExtra(NODE, node).putExtra(KIND, kind.rawValue).putExtra(ACT, act.name).putExtra(RANG, rang)

    companion object {
        private const val NODE = "node"
        private const val KIND = "kind"
        private const val ACT = "act"
        private const val RANG = "rang"

        fun of(intent: Intent): NodePress? {
            val act = Act.entries.find { it.name == intent.getStringExtra(ACT) } ?: return null
            return NodePress(intent.getLongExtra(NODE, 0), NodeKind.of(intent.getStringExtra(KIND)) ?: return null, act, intent.getLongExtra(RANG, 0))
        }
    }
}
