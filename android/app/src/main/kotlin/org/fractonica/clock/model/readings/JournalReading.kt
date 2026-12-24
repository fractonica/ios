package org.fractonica.clock.model.readings

import org.fractonica.clock.journal.RecordTime
import org.fractonica.clock.model.DisplayMode
import org.fractonica.clock.model.EarthText
import org.fractonica.kit.Catalogue
import org.fractonica.kit.DateForm
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.kit.Unit
import org.fractonica.kit.attempt
import org.fractonica.link.client.SyncEngine
import org.fractonica.link.client.VaultPlace
import org.fractonica.link.records.BlobRef
import org.fractonica.link.records.JournalEntry
import org.fractonica.link.records.StoredRecord
import org.fractonica.look.Ink
import java.time.ZoneId

/**
 * The journal's timeline as it is shown: entries newest first, under the Helion each was written in, with a band where the Pentad
 * or the Nuclide changes. What boards sent to the hub's Feed stands among them, at its moment, so the list is the hub's own Feed.
 *
 * Every Fractonica word here is the core's, made from an entry's `time` ([Catalogue.date], [Catalogue.pentad]); the hub's own
 * reading of a record (`fx`) is not used, so the journal reads the same with no hub. In pure mode no Earth text is built at all.
 */
data class JournalReading(val sections: List<Section>) {
    data class Row(
        val id: String,
        /** Where in its Helion it was written: `29ι 8λ`. */
        val place: String,
        /** Earth mode only: the minute, `12:00`. */
        val earth: String?,
        val words: EntryWords,
        val blobs: List<BlobRef>,
    ) {
        val emoji: String? get() = words.emoji
        val title: String? get() = words.title
        val text: String get() = words.text

        /** Who sent it, or what it is, where it is no plain journal entry: `cam-esp32-2 · photo`, `date`. */
        val source: String? get() = words.feed?.source ?: words.kind
    }

    data class Section(
        /** The Helion's place in the whole catalogue, or `out` outside it. */
        val id: String,
        /** Shown where the Nuclide is another than the section above's: `δ#2 ε#7`. */
        val nuclide: String?,
        /** Shown where the Pentad is another: `Pentad II`. */
        val pentad: String?,
        /** `34η`. */
        val helion: String,
        /** `Jesse`. */
        val name: String,
        /** Earth mode only: the day of its newest entry, `THU 8 OCT 2026`. */
        val earth: String?,
        val rows: List<Row>,
    )

    val isEmpty: Boolean get() = sections.isEmpty()

    /** A Helion's own line, before it is known what stands above it. */
    private data class Head(
        val id: String, val nuclide: String = "", val pentad: String = "", val pentadID: String = "", val helion: String = "", val name: String,
        val earth: String?,
    )

    companion object {
        fun read(entries: List<StoredRecord>, clock: Catalogue, mode: DisplayMode, zone: ZoneId): JournalReading {
            val sections = ArrayList<Section>()
            var rows = ArrayList<Row>()
            var head: Head? = null
            var above: Head? = null

            fun close() {
                val open = head
                if (open == null || rows.isEmpty()) return
                sections += Section(
                    open.id, open.nuclide.takeIf { it != above?.nuclide && it.isNotEmpty() },
                    open.pentad.takeIf { open.pentadID != above?.pentadID && it.isNotEmpty() }, open.helion, open.name, open.earth, rows)
                above = open
                rows = ArrayList()
            }

            for (entry in entries) {
                val instant = RecordTime.instant(entry.time)
                fun day() = if (mode == DisplayMode.Earth) EarthText.day(instant, zone) else null
                val date = attempt { clock.date(instant) }
                val helion = attempt { clock.cycle(Level.helion, instant) }
                val key = if (date != null && helion != null) "helion-${helion.index}" else "out"
                if (key != head?.id) {
                    close()
                    head = if (date != null && helion != null) {
                        val pentad = attempt { clock.pentad(instant) }
                        Head(
                            key, date.text(DateForm.ShortLetters, finest = Unit.Nuclide), pentad?.name.orEmpty(),
                            pentad?.let { "${it.sync}-${it.index}" }.orEmpty(), date.term(Unit.Helion), date.helionName.orEmpty(), day())
                    } else {
                        // Written at a moment the catalogue does not reach: said so, in the core's words.
                        Head(key, name = NowReading.outOfCatalogueText(clock), earth = day())
                    }
                }
                rows += Row(
                    entry.id, place = if (date != null && helion != null) "${date.term(Unit.Preon)} ${date.term(Unit.Flavon)}" else "",
                    earth = if (mode == DisplayMode.Earth) EarthText.minute(instant, zone) else null, words = EntryWords.read(entry, clock, mode),
                    blobs = entry.blobs)
            }
            close()
            return JournalReading(sections)
        }
    }
}

/** One entry opened: the whole of it, with its moment written out. */
data class EntryReading(
    val id: String,
    /** `α#6 β#4 γ#4 δ#2 ε#7 34η 29ι 8λ`: the moment down to the Flavon. */
    val stamp: String,
    /** `Pentad II`. */
    val pentad: String,
    /** `Jesse`. */
    val name: String,
    /** Earth mode only: `THU 8 OCT 2026 · 12:00:00 UTC`. */
    val earth: String?,
    val words: EntryWords,
    val blobs: List<BlobRef>,
    /** This app had it taken: the hub lets it delete it. */
    val isOwn: Boolean = false,
) {
    val emoji: String? get() = words.emoji
    val title: String? get() = words.title
    val text: String get() = words.text

    /** What was said in the entry's voice, when a client wrote it down. */
    val transcript: String? get() = words.transcript

    /** Who sent it and from which part, or what it is: `cam-esp32-2 · cam · photo`, `date`. */
    val source: String? get() = words.feed?.origin ?: words.kind

    /** The composer writes journal entries; a board's is not a person's to correct. */
    val canEdit: Boolean get() = words.isJournalEntry

    /** The hub refuses a device that deletes what it did not write, outside the journal. */
    val canDelete: Boolean get() = words.isJournals || isOwn

    companion object {
        /** @param client this app at the hub its journal is paired with. */
        fun read(entry: StoredRecord, clock: Catalogue, mode: DisplayMode, zone: ZoneId, client: String? = null): EntryReading {
            val instant = RecordTime.instant(entry.time)
            val date = attempt { clock.date(instant) }
            return EntryReading(
                entry.id, stamp = date?.text(DateForm.Letters, finest = Unit.Flavon) ?: NowReading.outOfCatalogueText(clock),
                pentad = attempt { clock.pentad(instant) }?.name.orEmpty(), name = date?.helionName.orEmpty(),
                earth = if (mode == DisplayMode.Earth) EarthText.dateLine(instant, zone) else null, words = EntryWords.read(entry, clock, mode),
                blobs = entry.blobs, isOwn = client != null && entry.source == client)
        }
    }
}

/** The HUB screen's words: the link's state, and what waits or was refused. */
data class HubReading(
    /** `Not paired`, `In sync`, `Syncing`, `Offline`, `Revoked`, `Another hub`. */
    val state: String,
    /** Whether the state is one to notice (not in sync). */
    val isTrouble: Boolean,
    val isPaired: Boolean,
    /** The hub's name and address; empty when there is none. */
    val name: String,
    val address: String,
    /** How long ago the two last agreed: a span in pure mode (`3ι 12λ`), an Earth time in Earth mode. `null` before the first time. */
    val lastSync: String?,
    /** How many entries wait to be sent. */
    val waiting: Int,
    /** What the hub refused: the entry's words and the hub's reason. */
    val refused: List<Refused>,
    /** What stopped the last pass, in the hub's or the system's words. */
    val problem: String?,
    /** Whether the token is kept in a file because this phone's Keystore does not work. */
    val tokenInFile: Boolean,
) {
    data class Refused(val id: String, val what: String, val why: String)

    companion object {
        fun word(state: SyncEngine.State): String = when (state) {
            SyncEngine.State.Unpaired -> "Not paired"
            SyncEngine.State.Idle -> "In sync"
            SyncEngine.State.Syncing -> "Syncing"
            SyncEngine.State.Offline -> "Offline"
            SyncEngine.State.Revoked -> "Revoked"
            SyncEngine.State.OtherHub -> "Another hub"
        }

        fun isTrouble(state: SyncEngine.State): Boolean = state != SyncEngine.State.Idle && state != SyncEngine.State.Syncing

        /** @param entries the journal's entries, to say which ones the hub refused. */
        fun read(
            status: SyncEngine.Status, entries: List<StoredRecord>, clock: Catalogue, now: Instant, mode: DisplayMode, zone: ZoneId,
        ): HubReading {
            val link = status.link.takeIf { status.state != SyncEngine.State.Unpaired }
            val lastSync = link?.synced?.let(RecordTime::instant)?.let { synced ->
                if (mode == DisplayMode.Earth) Ink.earth(EarthText.`when`(synced, from = now, zone, seconds = false))
                else attempt { clock.span(from = minOf(synced, now), to = now).text(maxParts = 2) }
            }
            val refused = status.parked.map { parked ->
                val entry = entries.firstOrNull { it.id == parked.id }?.let { JournalEntry(it.data) }
                val words = listOfNotNull(entry?.emoji, entry?.title ?: entry?.markdown).joinToString(" ")
                Refused(parked.id, what = words.take(60).ifEmpty { parked.id }, why = parked.message)
            }
            return HubReading(
                state = word(status.state), isTrouble = isTrouble(status.state), isPaired = status.state != SyncEngine.State.Unpaired,
                name = link?.name.orEmpty(), address = link?.address.orEmpty(), lastSync = lastSync, waiting = status.pending, refused = refused,
                problem = status.problem.takeIf { status.state == SyncEngine.State.Offline || status.state == SyncEngine.State.Revoked },
                tokenInFile = status.vault == VaultPlace.File)
        }
    }
}
