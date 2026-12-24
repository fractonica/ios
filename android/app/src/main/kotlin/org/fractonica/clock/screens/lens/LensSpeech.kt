package org.fractonica.clock.screens.lens

import org.fractonica.clock.model.readings.LensReading

/** What assistive technology says on the LENS. Every Earth text in a [LensReading] exists only in Earth mode, so pure mode speaks none. */
object LensSpeech {
    /** `Eta, Helion, rung 7 of 63, depth 7 · level 6 · unit, …`. */
    fun title(reading: LensReading): String =
        listOfNotNull(reading.rung.level.word, reading.rung.unitName, reading.ordinalLine, reading.kindLine, reading.epithet?.text).joinToString(", ")

    /** `Alpha 5, Beta 13, …`: each ancestor with its factor, then the prefix. */
    fun lineage(reading: LensReading): String =
        (reading.lineage.dropLast(1).map { "${it.word} ${it.factor}" } + reading.prefix.lastOrNull().orEmpty()).joinToString(", ")

    /** The four thresholds: `Peak −20ι 8λ, …, next End +6ι 16λ`. */
    fun ring(ring: LensReading.Ring, outOfCatalogue: String): String =
        if (ring.instrument.live == null) outOfCatalogue
        else ring.thresholds.joinToString(", ") { row ->
            "${if (row.isNext) "next " else ""}${row.quarter.name} ${row.span.orEmpty()}" + row.earth?.let { ", Earth $it" }.orEmpty()
        }

    fun row(row: LensReading.Row): String =
        listOfNotNull(row.pure.firstOrNull(), row.earth.firstOrNull()?.let { "Earth $it" }).joinToString(", ")

    fun media(reading: LensReading): String =
        reading.media.joinToString("; ") { row -> "${row.name} ${row.span} ${row.word}" + row.earth?.let { ", Earth $it" }.orEmpty() }
}
