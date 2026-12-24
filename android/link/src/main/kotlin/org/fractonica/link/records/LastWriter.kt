package org.fractonica.link.records

/**
 * The last-writer rule (spec 12 §12.4): what happens when a version of a record meets the one a store already holds. Every hub
 * and client decides it the same way, so two stores that exchange their records in any order end with the same ones.
 */
object LastWriter {
    enum class Decision {
        /** No record has this id: the incoming one is stored. */
        Create,

        /** The incoming one is newer, or wins the tie: it replaces the stored one. */
        Replace,

        /** Same `updated`, same content: nothing changes. A retry is safe. */
        Same,

        /** The stored one is newer, or wins the tie: the incoming one is refused (a hub answers `409 conflict` with the stored record). */
        Keep,
    }

    /** What the rule looks at in a version of a record. */
    data class Version(val updated: Double, val hash: String)

    /**
     * Decides between a stored version and an incoming one by their `updated` and, on a tie, their content hashes: the greater
     * hash wins, compared as lowercase hex text.
     */
    fun decide(stored: Version?, incoming: Version): Decision = when {
        stored == null -> Decision.Create
        stored.updated > incoming.updated -> Decision.Keep
        stored.updated < incoming.updated -> Decision.Replace
        stored.hash == incoming.hash -> Decision.Same
        incoming.hash < stored.hash -> Decision.Keep
        else -> Decision.Replace
    }

    /** The same for two normalised records. */
    fun decide(stored: Record?, incoming: Record): Decision =
        decide(stored?.let { Version(it.updated, it.contentHash) }, Version(incoming.updated, incoming.contentHash))
}
