package org.fractonica.kit

/**
 * The length of a Saros interval, `numerator / denominator` **milliseconds** (`frc_interval_t`). The spectral ladder is laid from
 * one: every period, frequency and length in Earth units depends on which interval the caller chooses (SPEC §16.1). Pure-mode
 * wordings do not need one. The ladder functions refuse an interval with a zero part.
 *
 * - [reference]: the interval SPEC's tables use. The default everywhere.
 * - [Catalogue.meanInterval]: the series' mean; its level 12 is the Blink of §15.5.
 * - [Catalogue.interval]: the interval that holds an instant.
 */
data class SarosInterval(val numerator: Long, val denominator: Long = 1) {
    internal constructor(raw: LongArray) : this(raw[0], raw[1])

    companion object {
        /** The 2010 – 2028 interval of Saros 141 (`FRC_INTERVAL_REFERENCE_MS`): the one SPEC's tables use. */
        val reference = SarosInterval(568_972_877_000)

        /** A nominal scale from any Alpha length in milliseconds: a quarter of it. */
        fun ofAlpha(alphaMilliseconds: Long): SarosInterval = SarosInterval(Native.intervalOfAlphaMs(alphaMilliseconds))
    }
}
