package org.fractonica.kit

/**
 * Where a rung's frequency falls among sound and light (`frc_band_t`, SPEC §16.2). A description, not a rule of the clock. The
 * band of a rung depends on the Saros interval the ladder is laid from: see [Level.band]. (No `enum class`, whose `name` would be
 * Kotlin's and not the core's.)
 */
sealed class Band(private val raw: Int) {
    /** Below 20 Hz, or from 3.4 × 10²⁹ Hz up: `"no band"` (design/README.md, ruling 4). It has no edges of its own. */
    data object NoBand : Band(0)
    data object Audible : Band(1)
    data object Radio : Band(2)
    data object Microwave : Band(3)
    data object Infrared : Band(4)
    data object Visible : Band(5)
    data object Ultraviolet : Band(6)
    data object Xray : Band(7)
    data object Gamma : Band(8)

    /** `"audible"`, `"gamma ray"`; `"no band"` for [NoBand]. */
    val name: String get() = Native.formatBand(raw)

    /**
     * The edges of the band in hertz, exactly as SPEC §16.2 tabulates them: visible light is 400 THz to 790 THz. Write them with
     * `text(QuantityKind.Frequency, digits = 2)`, which gives the SPEC's figures. **Earth mode only** (hertz). `null` for [NoBand],
     * which is two open ranges (below audible's low edge, from gamma's high edge up).
     */
    val edges: BandEdges? get() = attempt { Native.bandEdges(raw) }?.let { BandEdges(Quantity(it, 0), Quantity(it, 2)) }

    companion object {
        val entries: List<Band> by lazy {
            listOf(NoBand, Audible, Radio, Microwave, Infrared, Visible, Ultraviolet, Xray, Gamma)
        }
    }
}

/** The frequency a band starts at (and holds), and the one where the next band starts. */
data class BandEdges(val low: Quantity, val high: Quantity)
