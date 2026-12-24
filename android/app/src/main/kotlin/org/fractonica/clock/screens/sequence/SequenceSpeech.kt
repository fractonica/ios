package org.fractonica.clock.screens.sequence

import org.fractonica.clock.model.EarthText
import org.fractonica.clock.model.Screen
import org.fractonica.clock.model.readings.SequenceReading
import org.fractonica.look.capitalized
import java.time.ZoneId
import org.fractonica.kit.Unit as ClockUnit

/**
 * What assistive technology says for the SEQUENCE wheel: the entry at its middle, in the words the screen draws. Pure mode (no
 * `zone`) builds no Earth text.
 */
object SequenceSpeech {
    /** `Helion`: the element's label. */
    val label: String get() = ClockUnit.Helion.name

    /**
     * `34η, Jesse, gift, 1 of 11, ζ 4 of 7, Now`, and in Earth mode the day and time the Helion runs next. The closing entry says
     * the name it is shown by: `77η, YHWH, he who is, …`.
     */
    fun value(reading: SequenceReading, at: Int, zone: ZoneId?): String {
        val index = reading.entryIndex(at) ?: return ""
        val entry = reading.entries[index]
        return listOfNotNull(
            entry.term,
            SequenceRenderer.displayName(entry),
            entry.meaning.ifEmpty { null },
            entry.place,
            "${reading.groupLetter} ${entry.groupPlace}",
            if (index == reading.running) Screen.Now.word.capitalized else null,
            zone?.let { "Earth ${EarthText.dayClock(entry.start, zone = it, seconds = false)}" },
        ).joinToString(", ")
    }
}
