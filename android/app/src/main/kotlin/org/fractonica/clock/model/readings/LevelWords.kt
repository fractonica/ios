package org.fractonica.clock.model.readings

import org.fractonica.kit.Band
import org.fractonica.kit.Level
import org.fractonica.kit.QuantityKind
import org.fractonica.kit.Unit as ClockUnit

// The app's own words for facts the core gives as values, not as text (design/README.md ruling 4), and the order of the bands. They
// are labels of the interface, the same in both modes, and none of them names an Earth unit. Everything that is notation (letters,
// counts, spans, rates) and the words of ruling 4 (a level's kind, `major` `unit` `between` `sub-Blink`: `LevelKind.text`; `no band`:
// `Band.name`) come from the core and are used as it writes them, capitals only where the app engraves capitals.

/** The bands on either side of one, coarser and finer. */
data class BandNeighbours(val below: Band, val above: Band)

/** The two edges of a band, written. EARTH MODE ONLY. */
data class BandEdgeTexts(val low: String, val high: String)

/**
 * The bands on either side of this one, in the order of `frc_band_t` ([Band.NoBand] beyond the first and the last): the names at the
 * two ends of the band rule. `null` for [Band.NoBand].
 */
val Band.neighbours: BandNeighbours?
    get() {
        val bands = Band.entries.filter { it != Band.NoBand }
        val index = bands.indexOf(this)
        if (index < 0) return null
        return BandNeighbours(below = bands.getOrNull(index - 1) ?: Band.NoBand, above = bands.getOrNull(index + 1) ?: Band.NoBand)
    }

/**
 * EARTH MODE ONLY: `400 THz`, `790 THz`, the band's edges (`frc_band_edges`) written by the core's quantity formatter with the two
 * digits SPEC §16.2 prints. `null` for [Band.NoBand].
 */
val Band.edgeTexts: BandEdgeTexts?
    get() = edges?.let {
        BandEdgeTexts(low = it.low.text(QuantityKind.Frequency, digits = 2), high = it.high.text(QuantityKind.Frequency, digits = 2))
    }

/** The first unit finer than this level: what its cycle is counted in ("made of 36ι"). `null` from the Blink down. */
val Level.finerUnit: ClockUnit? get() = ClockUnit.entries.firstOrNull { it.level > this }

/** What the rung is called in a title and aloud: the unit's name where it is one (`Helion`), else the letter's word (`Zeta1`). */
val Level.title: String get() = unit?.name ?: word

/** The last rung of the ladder. */
val Level.Companion.last: Level get() = all[count - 1]
