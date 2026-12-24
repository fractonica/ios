package org.fractonica.clock.model.readings

import org.fractonica.clock.fleet.InstrumentWords
import org.fractonica.clock.fleet.QuantityText
import org.fractonica.clock.journal.RecordTime
import org.fractonica.clock.model.DisplayMode
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Fractonica
import org.fractonica.kit.Instant
import org.fractonica.kit.attempt
import org.fractonica.link.records.FeedEntry
import org.fractonica.link.records.JournalEntry
import org.fractonica.link.records.Record
import org.fractonica.link.records.StoredRecord
import org.fractonica.look.Ink

/**
 * What a board sent to the hub's Feed, as the timeline and an opened entry show it (devices, spec 12 §12.14; the dashboard's
 * `pages/feed/draw.tsx`: keep the two alike).
 *
 * The words around it (emoji, title, text) are its capture's and shown as they were written. What is made here is who sent it, and
 * what was measured: worded and in units as BOARDS says the same value ([InstrumentWords], [QuantityText]), so pure mode has no
 * Earth unit.
 */
data class FeedReading(
    /** Who sent it and what it is: `cam-esp32-2 · photo`. */
    val source: String,
    /** The same with the board's part: `cam-esp32-2 · cam · photo`. */
    val origin: String,
    /** How many pictures a timelapse is made of: `36 pictures`. */
    val pictures: String?,
    /** How long the taking lasted: a span, the core's words. */
    val span: String?,
    val measure: Measure?,
    /** How loud a recording is along its way, each 0...1; empty for anything else. */
    val levels: List<Double> = emptyList(),
) {
    /** A value as it was, or its curve over the entry's time. */
    data class Measure(
        /** `battery voltage`. */
        val name: String,
        /** The one value; for a curve, from its least to its greatest. */
        val text: String?,
        /** Earth mode only: the same in its own unit. */
        val earth: String?,
        /** A share is light on a hairline and no number. */
        val share: Double?,
        /** The curve's parts, each 0...1 of the way from its least to its greatest; `null` where the board was away. */
        val curve: List<FeedEntry.Point?>,
        /** What assistive technology says of the value. */
        val spoken: String,
    )

    companion object {
        fun read(entry: FeedEntry, of: Record, clock: Catalogue, mode: DisplayMode): FeedReading {
            val at = RecordTime.instant(of.time)
            val type = entry.type.replace('_', ' ')
            val span = of.end?.takeIf { it > of.time }?.let { attempt { clock.span(from = at, to = RecordTime.instant(it)).text(maxParts = 2) } }
            return FeedReading(
                source = listOfNotNull(entry.alias, type).joinToString(" · "),
                origin = listOfNotNull(entry.alias, entry.instance, type).joinToString(" · "),
                pictures = entry.frames?.let { "${Fractonica.count(maxOf(it, 0).toLong())} ${if (it == 1) "picture" else "pictures"}" },
                span = span, measure = measure(entry, clock, at, mode),
                levels = if (entry.medium == FeedEntry.Medium.Audio) entry.levels.map { it / 100.0 } else emptyList())
        }

        private fun measure(entry: FeedEntry, clock: Catalogue, at: Instant, mode: DisplayMode): Measure? {
            val member = InstrumentWords.member(entry.capability.orEmpty(), entry.member.orEmpty(), unit = entry.unit)
            val name = entry.measures ?: member.words.ifEmpty { entry.type }
            fun write(number: Double) =
                QuantityText.write(number * member.scale, unit = member.unit, earthUnit = member.earthUnit, clock = clock, now = at, mode = mode)
            return when (entry.medium) {
                FeedEntry.Medium.Value -> entry.value?.takeIf(Double::isFinite)?.let(::write)?.let {
                    Measure(name, it.text, it.earth, it.share, curve = emptyList(), spoken = it.spoken)
                }
                FeedEntry.Medium.Curve -> {
                    val heard = entry.points.filterNotNull()
                    if (heard.isEmpty()) return null
                    val least = heard.minOf { it.least }
                    val greatest = heard.maxOf { it.greatest }
                    val low = write(least)
                    val high = write(greatest)
                    fun range(from: String?, to: String?) = if (from == null || to == null) null else if (from == to) from else "$from … $to"
                    // One Earth sign leads the whole of the translation.
                    val earth = if (low.earth == high.earth) low.earth else range(low.earth, high.earth?.replace(Ink.earth(""), ""))
                    fun place(value: Double) = if (greatest > least) (value - least) / (greatest - least) else 0.5
                    Measure(
                        name, range(low.text, high.text), earth, share = null,
                        curve = entry.points.map { point -> point?.let { FeedEntry.Point(place(it.least), place(it.mean), place(it.greatest)) } },
                        spoken = if (low == high) low.spoken else "from ${low.spoken} to ${high.spoken}")
                }
                else -> null
            }
        }
    }
}

/**
 * The words of any record the timeline shows: a journal entry's, another kind of the journal's (`journal.date`, a date the person
 * keeps), or a board's.
 */
data class EntryWords(
    val emoji: String? = null,
    val title: String? = null,
    val text: String = "",
    val transcript: String? = null,
    /** What it is, where it is not simply an entry: `date`. */
    val kind: String? = null,
    val feed: FeedReading? = null,
    /** The composer writes journal entries and nothing else. */
    val isJournalEntry: Boolean = false,
    /**
     * Whose it is to change: any device may delete what is the journal's; what a board sent is the hub's own (spec 12 §12.4), but
     * for what the app itself had taken ([EntryReading.canDelete]).
     */
    val isJournals: Boolean = false,
) {
    companion object {
        fun read(entry: StoredRecord, clock: Catalogue, mode: DisplayMode): EntryWords {
            FeedEntry.of(entry.record)?.let { sent ->
                return EntryWords(sent.emoji, sent.title, sent.text, feed = FeedReading.read(sent, of = entry.record, clock, mode))
            }
            val written = JournalEntry(entry.data)
            val isEntry = entry.kind == JournalEntry.kind
            return EntryWords(
                written.emoji, written.title,
                text = if (written.markdown.isEmpty() && !isEntry) entry.data["text"]?.string ?: entry.text.orEmpty() else written.markdown,
                transcript = written.transcript?.ifEmpty { null }, kind = if (isEntry) null else entry.kind.substringAfterLast('.').replace('_', ' '),
                isJournalEntry = isEntry, isJournals = entry.kind.startsWith("journal."))
        }
    }
}
