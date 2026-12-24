package org.fractonica.link.records

import java.text.Normalizer
import java.util.Locale

/**
 * The searchable text of a record and the word search over it, as a hub does both (spec 12 §12.3, §12.6), so a search on the
 * device finds what the same words find on the hub.
 */
object SearchText {
    data class Searchable(val title: String, val body: String)

    /**
     * The searchable text of a record as a title and a body:
     *
     *     journal.entry   title = emoji + title, body = markdown (+ transcript)
     *     any other kind  title = data.emoji + data.title, body = text, else data.text, else data.summary
     */
    fun searchable(kind: String, data: JSONObject, text: String?): Searchable {
        fun written(key: String) = data[key]?.string?.ifBlank { null }
        val title = listOfNotNull(written("emoji"), written("title")).joinToString(" ")
        val body = if (kind == JournalEntry.kind) {
            listOfNotNull(written("markdown"), written("transcript")).joinToString("\n\n")
        } else {
            text?.ifBlank { null } ?: written("text") ?: written("summary") ?: ""
        }
        return Searchable(title, body)
    }

    fun searchable(record: Record): Searchable = searchable(record.kind, record.data, record.text)

    /** What a store keeps to search in: the title and the body, folded. Empty for a tombstone. */
    fun folded(record: Record): String {
        if (record.deleted) return ""
        val (title, body) = searchable(record)
        return fold(title + "\n" + body)
    }

    /** The case- and accent-insensitive form of a text: compatibility-decomposed, combining marks removed, lower case. */
    fun fold(text: String): String = buildString {
        Normalizer.normalize(text, Normalizer.Form.NFKD).codePoints().forEach { if (!isMark(it)) appendCodePoint(it) }
    }.lowercase(Locale.ROOT)

    /** The words of a query, folded, each once, at most 32: runs of letters and digits. */
    fun terms(query: String): List<String> {
        val terms = linkedSetOf<String>()
        val word = StringBuilder()
        fun close() {
            if (word.isNotEmpty()) terms += word.toString()
            word.clear()
        }
        fold(query).codePoints().forEach { if (isLetterOrNumber(it)) word.appendCodePoint(it) else close() }
        close()
        return terms.take(32)
    }

    /** Whether every word of [terms] occurs in a folded text. */
    fun matches(folded: String, terms: List<String>): Boolean = terms.all { it in folded }

    private fun isMark(point: Int): Boolean = when (Character.getType(point).toByte()) {
        Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true
        else -> false
    }

    private fun isLetterOrNumber(point: Int): Boolean = Character.isLetterOrDigit(point) ||
        when (Character.getType(point).toByte()) {
            Character.LETTER_NUMBER, Character.OTHER_NUMBER -> true
            else -> false
        }
}
