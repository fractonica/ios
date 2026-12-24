package org.fractonica.clock.screens.ladder

import org.fractonica.clock.model.readings.RungReading
import org.fractonica.kit.Level

/**
 * What assistive technology says on the LADDER. Pure mode speaks only Fractonica: the Earth translation is appended only when
 * the rung carries one, and it carries one only in Earth mode.
 */
object LadderSpeech {
    /** `Rung 30 of 63`. */
    fun label(rung: RungReading): String = "Rung ${rung.level.depth} of ${Level.count}"

    /** `Zeta1, sub, visible, 7 in ε1, made of 11 η1, 142 033 641 750 000 pB`. */
    fun value(rung: RungReading): String = listOfNotNull(
        rung.level.word,
        rung.unitName,
        rung.kind.text,
        rung.band.name,
        rung.inParent,
        rung.madeOf?.let { "made of $it" },
        rung.length,
        rung.rate,
        rung.earth?.let { "Earth ${it.period}, ${it.frequency}, ${it.length}" },
    ).joinToString(", ")
}
