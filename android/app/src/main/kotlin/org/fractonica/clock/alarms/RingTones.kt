package org.fractonica.clock.alarms

import android.annotation.SuppressLint
import android.content.Context
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.kit.Unit
import org.fractonica.kit.attempt

/**
 * The sounds nodes ring with. The first eleven are the owner's choice (2026-12-22), in the owner's order: each ζ of a Nuclide,
 * which is eleven Helions, has one. They are other people's sounds, so they are not in this repository: tools/import-rings.sh
 * makes them on the machine that has them. An app built without them rings with its own four.
 */
enum class RingTone {
    Scanner, RazorTrain, Manhack, Bank, CitySiren, Apc, Citizen, Alarm, Siren, Klaxon, TrainHorn,
    Helion, Bell, Marimba, Pulse;

    /** The iPhone's name of it: `razorTrain`. */
    val rawValue: String get() = name.replaceFirstChar(Char::lowercase)

    /** The sound's name among the app's raw resources. It is whole times round, so that it loops. */
    val file: String get() = (if (this in own) "ring_" else "ring_imported_") + name.lowercase()

    companion object {
        /** In the order of the ζ. A Nuclide has seven of them: the last four wait. */
        val chosen: List<RingTone> = entries.take(11)
        val own: List<RingTone> = entries.drop(11)

        /** Those this app was built with; without Android, the app's own. */
        var shipped: Set<RingTone> = own.toSet()
            private set

        /** Looks which are there. Once, before the first node is read (`Application.onCreate`). */
        fun load(context: Context) {
            shipped = entries.filterTo(LinkedHashSet()) { context.raw(it.file) != 0 }
        }

        fun of(rawValue: String?): RingTone? = entries.find { it.rawValue == rawValue }

        /** What the nodes of a ζ ring with, by its place in the Nuclide from 0. */
        fun of(group: Int, among: Set<RingTone> = shipped): RingTone =
            chosen.getOrNull(group)?.takeIf { it in among } ?: own[maxOf(group, 0) % own.size]
    }
}

/**
 * A sound of the app's by its name, 0 where it was built without it. By name, because the owner's sounds are there on some
 * machines only; `res/raw/keep.xml` keeps them where resources are shrunk.
 */
@SuppressLint("DiscouragedApi")
internal fun Context.raw(name: String): Int = resources.getIdentifier(name, "raw", packageName)

/**
 * One ζ of a Nuclide, as ALARMS lists it with its sound. The core says which Helions are in it.
 *
 * @param id its place in the Nuclide, from 0.
 * @param first its first Helion, `12η`.
 * @param last its last, `22η`.
 */
data class RingGroup(val id: Int, val first: String, val last: String) {
    val tone: RingTone get() = RingTone.of(group = id)

    companion object {
        /** The place of the ζ that runs at `at`; the first where the catalogue has none. */
        fun of(clock: Catalogue, at: Instant): Int = Level.nuclide.child?.let { attempt { clock.cycle(it, at).local } } ?: 0

        /** Those of the Nuclide that runs at `at`. */
        fun all(clock: Catalogue, at: Instant): List<RingGroup> = attempt {
            clock.children(clock.cycle(Level.nuclide, clock.clamped(at))).map { zeta ->
                val helions = clock.children(zeta)
                fun term(at: Instant) = clock.date(at).term(Unit.Helion)
                RingGroup(zeta.local, first = term(helions.first().start), last = term(helions.last().start))
            }
        }.orEmpty()
    }
}
