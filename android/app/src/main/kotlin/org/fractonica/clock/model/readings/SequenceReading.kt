package org.fractonica.clock.model.readings

import org.fractonica.clock.model.ShimCoreGaps
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Cycle
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.kit.attempt
import org.fractonica.kit.Unit as ClockUnit

/**
 * What the SEQUENCE screen shows: the Helions of one Nuclide in order, each with its number, its name (SPEC §15.7) and what the name
 * means, gathered in the Nuclide's ζ cycles (eleven Helions each), the last one closing the circle under the name `YHWH`.
 *
 * Nothing is counted here. The entries are the core's own cycles: the Nuclide at the moment shown, its children (the ζ cycles) and
 * theirs (the Helions); each Helion's number, term and name are read from its date, its place (`1 of 11`) from the core's place text.
 * The circle is these entries in order; the screen goes round it.
 */
data class SequenceReading(
    val entries: List<Entry>,
    /** The entry running at the moment shown; `null` outside the catalogue. */
    val running: Int?,
    /** The letter of the groups: `ζ`. */
    val groupLetter: String,
) {
    data class Entry(
        /** The Helion's number in its Nuclide, as the date says it (`eta`). */
        val number: Int,
        /** `34η`: the stamp's term. */
        val term: String,
        /** `Jesse`: the core's name. */
        val name: String,
        /**
         * The name the entry that closes the circle is shown by, in place of the core's (`YHWH` for `Jesus`); `null` on every other
         * entry.
         */
        val closing: String?,
        /** What the name shown means in Hebrew: `gift` (the shim's, until the core writes it). */
        val meaning: String,
        /** `1 of 11`: the Helion's place in its ζ. */
        val place: String,
        /** The Helion's place in its ζ, from 0, and how many the ζ has (the beads of the enlarged entry). */
        val local: Int,
        val siblings: Int,
        /** Which ζ of the Nuclide it is in (an index into the core's list of the Nuclide's children), and that ζ's place: `4 of 7`. */
        val group: Int,
        val groupPlace: String,
        /**
         * When the Helion runs next: the running one now, the later names in its Nuclide, the earlier ones in the next Nuclide (Earth
         * mode translates them; pure mode never reads them).
         */
        val start: Instant,
        val end: Instant,
    ) {
        /** The first entry of its ζ (the ζ's heading stands beside it). */
        val opensGroup: Boolean get() = local == 0

        /** The entry the circle closes on, drawn in the one red. */
        val isClosing: Boolean get() = closing != null
    }

    /** The entry at a place on the circle counted without end: the circle goes on from the last entry to the first. */
    fun entryIndex(at: Int): Int? = if (entries.isEmpty()) null else at.mod(entries.size)

    companion object {
        val empty = SequenceReading(entries = emptyList(), running = null, groupLetter = "")

        fun read(clock: Catalogue, at: Instant): SequenceReading = attempt { readCircle(clock, at) } ?: empty

        private fun readCircle(clock: Catalogue, at: Instant): SequenceReading {
            val running = clock.cycle(Level.nuclide, at = clock.clamped(at))
            // The last Nuclide of the catalogue is cut short at its end: list the one before it, whose Helions bear the same names.
            val nuclide = if (running.isClipped && running.index > 0) clock.cycle(Level.nuclide, index = running.index - 1) else running
            val zetas = clock.children(of = nuclide)
            val helions = zetas.flatMapIndexed { group, zeta -> clock.children(of = zeta).map { Placed(it, zeta, group) } }
            val dates = helions.map { clock.date(at = it.helion.start) }
            if (dates.any { it.helionName == null }) return empty

            // The running Helion, by its number (in the listed Nuclide or, at the catalogue's end, in the one cut short).
            val shown = if (at in clock) attempt { clock.date(at = at) } else null
            val now = shown?.let { date -> dates.indexOfFirst { it.eta == date.eta } }?.takeIf { it >= 0 }
            // When each name runs next: from the running Helion on, in this Nuclide; the names before it, in the next one (when the
            // catalogue has it), so the times go forward round the circle.
            val next = if (now == null) emptyList() else helionsOfNuclide(clock, nuclide.index + 1).take(now)
            return SequenceReading(
                entries = helions.mapIndexed { index, (helion, zeta, group) ->
                    val date = dates[index]
                    val runs = next.getOrNull(index) ?: helion
                    Entry(
                        number = date.eta,
                        term = date.term(ClockUnit.Helion),
                        name = date.helionName.orEmpty(),
                        // The circle closes on the last Helion, shown as YHWH (the shim's, until the core writes it).
                        closing = if (ShimCoreGaps.isClosing(date.eta)) ShimCoreGaps.closingName else null,
                        meaning = ShimCoreGaps.shownMeaning(date.eta).orEmpty(),
                        place = helion.placeText,
                        local = helion.local,
                        siblings = helion.siblings,
                        group = group,
                        groupPlace = zeta.placeText,
                        start = runs.start,
                        end = runs.end,
                    )
                },
                running = now,
                groupLetter = zetas.firstOrNull()?.level?.name.orEmpty(),
            )
        }

        private data class Placed(val helion: Cycle, val zeta: Cycle, val group: Int)

        /** The Helions of the Nuclide [index], as many as the catalogue has. */
        private fun helionsOfNuclide(clock: Catalogue, index: Long): List<Cycle> {
            val zetas = attempt { clock.children(of = clock.cycle(Level.nuclide, index = index)) }.orEmpty()
            return zetas.flatMap { attempt { clock.children(of = it) }.orEmpty() }
        }
    }
}
