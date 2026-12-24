package org.fractonica.clock.model

import org.fractonica.kit.Catalogue
import org.fractonica.kit.FractonicaDate
import org.fractonica.kit.Instant
import org.fractonica.kit.attempt
import java.time.ZoneId

/**
 * Reading a typed moment (the WAVE screen's "go to" field).
 *
 * A Fractonica date is read by the core (`frc_parse_date`): everything it writes, and the ASCII shorthand
 * `a#6 b#4 g#9 d#3 e#5 34h 29i`. A short form (`34η 29ι`, `δ#2 ε#7`) takes its coarser parts from the moment shown. In Earth mode
 * only, text the core does not read is tried as an Earth date in the device's zone.
 */
object GoTo {
    sealed interface Outcome {
        /** A moment inside the catalogue. */
        data class Moment(val instant: Instant) : Outcome

        /** A readable moment outside the catalogue: the nearest end of it (time travel clamps, design/README.md ruling 7). */
        data class OutOfCatalogue(val instant: Instant) : Outcome

        data object Unreadable : Outcome
    }

    /**
     * @param at the moment shown, the context of a short form.
     * @param earthZone Earth mode's zone; `null` in pure mode, where an Earth date is not read at all.
     */
    fun resolve(text: String, clock: Catalogue, at: Instant, earthZone: ZoneId?): Outcome {
        val typed = text.trim()
        if (typed.isEmpty()) return Outcome.Unreadable
        val context = attempt { clock.date(at = at) }
        attempt { FractonicaDate.parse(typed, context).date }?.let { date ->
            attempt { clock.instant(of = date) }?.let { return Outcome.Moment(it) }
            // A well-formed date the catalogue does not hold: before its first Alpha, or after its last instant.
            return Outcome.OutOfCatalogue(if (date.alpha < 1) clock.first else clock.last)
        }
        val moment = earthZone?.let { EarthText.instant(parsing = typed, zone = it) } ?: return Outcome.Unreadable
        return if (moment in clock) Outcome.Moment(moment) else Outcome.OutOfCatalogue(clock.clamped(moment))
    }
}
