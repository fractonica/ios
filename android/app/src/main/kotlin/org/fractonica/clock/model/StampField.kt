package org.fractonica.clock.model

import org.fractonica.kit.Unit as ClockUnit

/**
 * One term of the moment that can be stepped by itself on the WAVE screen: a term of the stamp (`34η`), or, in Earth mode, a field
 * of the Earth date-time under it.
 */
sealed interface StampField {
    data class Unit(val unit: ClockUnit) : StampField

    /** EARTH MODE ONLY. */
    data class Earth(val field: EarthField) : StampField
}

/**
 * The fields of the Earth date-time row, in the order it is written (`8 OCT 2026 12:00:00`). EARTH MODE ONLY: none of these words
 * may reach a label in pure mode.
 */
enum class EarthField {
    Day, Month, Year, Hour, Minute, Second;

    val rawValue: String get() = name.lowercase()

    /** What the field is called aloud. */
    val word: String get() = rawValue
}
