package org.fractonica.kit

/**
 * A speed, exact by definition: `numerator / denominator` metres per second (`frc_speed_t`). A period becomes a length through
 * something that travels at one (SPEC §16.3). A caller may give its own, a better figure for its medium.
 */
data class Speed(val numerator: Long, val denominator: Long = 1) {
    companion object {
        /** Light in vacuum, 299 792 458 m/s: the default of every length. */
        val light: Speed get() = Medium.Vacuum.speed
    }
}

/**
 * The seven media of SPEC §16.3 (`frc_medium_t`), fastest first. Light in vacuum is exact; the others are nominal benchmarks that
 * make lengths comparable. (No `enum class`, whose `name` would be Kotlin's and not the core's.)
 */
sealed class Medium(private val raw: Int) {
    data object Vacuum : Medium(0)
    data object Bounded : Medium(1)
    data object Diamond : Medium(2)
    data object Water : Medium(3)
    data object Air : Medium(4)
    data object Nerve : Medium(5)
    data object Chemical : Medium(6)

    val speed: Speed by lazy { Native.mediumSpeed(raw).let { Speed(it[0], it[1]) } }

    /** A stable identifier, `"vacuum"`. */
    val id: String get() = Native.formatMediumId(raw)

    /** `"Light in vacuum"`. */
    val name: String get() = Native.formatMediumName(raw)

    /** The phase of matter, `"Vacuum + solid"`. */
    val phase: String get() = Native.formatMediumPhase(raw)

    companion object {
        val entries: List<Medium> by lazy { listOf(Vacuum, Bounded, Diamond, Water, Air, Nerve, Chemical) }
    }
}
