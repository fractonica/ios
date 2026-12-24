package org.fractonica.clock.model.readings

import org.fractonica.clock.model.ShimCoreGaps
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.kit.Pentad
import org.fractonica.kit.Sync
import org.fractonica.kit.attempt

/**
 * The Sun at an instant: the solar sync (19 Helions, about four civil days), its two quinary glyphs, and where the running Helion
 * sits in it (SPEC §7).
 *
 * Exists only inside a whole sync: in the first and last partial sync of the catalogue the core has no sync reading (the Pentad still
 * answers; see [NowReading]).
 */
data class SunReading(
    val sync: Sync,
    /** The sync's phase as two 2-stroke quinary glyphs (the shim's; they replaced the core's three ternary ones). */
    val odometer: ShimCoreGaps.QuinaryOdometer,
    /** Slots of the Sun's ring: the Helions of one sync, 19. */
    val slots: Int,
    /** The slots a Pentad starts at (0, 5, 10, 15): the ring's wider gaps. */
    val pentadStarts: List<Int>,
    /** The slot of the running Helion, 0-based, and how much of it is done. */
    val currentSlot: Int,
    val slotFill: Double,
) {
    companion object {
        fun read(clock: Catalogue, at: Instant): SunReading? = attempt {
            val sync = clock.sync(at = at)
            SunReading(
                sync = sync,
                odometer = ShimCoreGaps.quinarySyncOdometer(clock, at = at),
                slots = Sync.helions,
                // Where each Pentad starts and which Helion runs: the core's places (`frc_pentad_t.first`, `frc_sync_t.helion`).
                pentadStarts = (0 until Pentad.perSync).mapNotNull { attempt { clock.pentad(sync = sync.number, index = it).first } },
                currentSlot = sync.helion,
                slotFill = clock.cycle(Sync.level, at = at).phase.value,
            )
        }
    }
}
