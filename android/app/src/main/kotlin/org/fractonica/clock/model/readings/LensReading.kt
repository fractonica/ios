package org.fractonica.clock.model.readings

import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.EarthText
import org.fractonica.clock.model.ShimCoreGaps
import org.fractonica.kit.Band
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Cycle
import org.fractonica.kit.Fractonica
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.kit.Medium
import org.fractonica.kit.Quarter
import org.fractonica.kit.SarosInterval
import org.fractonica.kit.Sync
import org.fractonica.kit.attempt
import java.time.ZoneId
import kotlin.math.ln
import org.fractonica.kit.Unit as ClockUnit

/**
 * Everything the lens shows about one rung (DESIGN.md §9, "Lens"): its static facts for all 63 levels, and, for a level the instrument
 * can show (0...13) inside the catalogue, its running cycle with the four thresholds.
 *
 * No arithmetic of its own. Counts, spans, rates, light-spans, `9 θ`, `+6ι 16λ`, `8 of 9` and the factor chain are the core's; what the
 * core does not have yet goes through [ShimCoreGaps] (whether a period is legible, a device's wording, the quinary glyph state from a
 * threshold on). Earth texts are built only when a zone is given, that is, in Earth mode.
 */
data class LensReading(
    val rung: RungReading,
    /** `rung 7 of 63`. */
    val ordinalLine: String,
    /** `depth 7 · level 6 · unit` (the kind in the core's word, `frc_format_level_kind`). */
    val kindLine: String,
    /** One more line under the name, for the rungs that have something to say for themselves. */
    val epithet: Epithet?,
    /** The levels from the Alpha down to this rung: the lineage strip. */
    val lineage: List<Level>,
    /** `Exact P(6)` and its value, longest wording first: `125 125 = 5 · 5 · 5 · 13 · 7 · 11`, then `125 125`. */
    val prefixLabel: String,
    val prefix: List<String>,
    /** The data rows, top to bottom. */
    val rows: List<Row>,
    /** `One Helion of travel`, and the seven media. */
    val travelTitle: String,
    val media: List<MediumRow>,
    /** The live ring; `null` for a rung the instrument cannot show. */
    val ring: Ring?,
) {
    data class Epithet(val text: String, val tone: Tone) {
        enum class Tone {
            /** The Helion: the Sun's colour. */
            Sun,

            /** ζ1: the one red. */
            VisibleLight,
            Plain,
        }
    }

    /** One labelled row. A value is a list of wordings, the most detailed first: the renderer takes the first that fits its width. */
    data class Row(
        val label: String,
        /** Fractonica wordings; empty for a row that is wholly Earth. */
        val pure: List<String>,
        /** EARTH MODE ONLY: the translation set beside the value. */
        val earth: List<String> = emptyList(),
    )

    /** One medium of SPEC §16.3: how far something travels in one cycle. */
    data class MediumRow(
        val name: String,
        /**
         * Where the length falls between the slowest and the fastest medium, 0...1 on a logarithmic rule (a drawing position, unitless).
         */
        val place: Double,
        /** The length as a span of light, `24ι 26ν`, and the word that follows it, `light` (design/README.md ruling 2). */
        val span: String,
        val word: String,
        /** EARTH MODE ONLY: the length in metres. */
        val earth: String?,
    )

    /** The live ring of a rung the instrument can show. */
    data class Ring(
        /** The rung as the instrument reads it (engraved outside the catalogue). */
        val instrument: InstrumentReading,
        /** Peak, node, valley, end of the running cycle. */
        val thresholds: List<ThresholdRow>,
    )

    data class ThresholdRow(
        val quarter: Quarter,
        /**
         * The quinary glyph state the cycle shows from there on (12, 24, 36, 0 of 48: [ShimCoreGaps.quinaryState] of a quarter), as the
         * centre's glyph counts them.
         */
        val glyph: ShimCoreGaps.QuinaryState,
        /** How far it is from the moment shown, signed: `−20ι 8λ`, `+6ι 16λ`. `null` outside the catalogue. */
        val span: String?,
        /** Whether it is the next one to come. */
        val isNext: Boolean,
        /** EARTH MODE ONLY: when it falls. */
        val earth: String?,
    )

    companion object {
        /**
         * Reads the lens for [level] at [at].
         * @param zone Earth mode's time zone; `null` in pure mode, and then no Earth text is built.
         */
        fun read(clock: Catalogue, at: Instant, level: Level, zone: ZoneId?): LensReading {
            val interval = LadderReading.interval(clock, at)
            val rung = RungReading.read(level, interval, earth = zone != null)
            val ring = if (level.index in AppModel.focusRange) readRing(clock, at, level, zone) else null
            return LensReading(
                rung = rung,
                ordinalLine = "rung ${level.depth} of ${Level.count}",
                kindLine = "depth ${level.depth} · level ${level.index} · ${level.kind.text}",
                epithet = epithet(of = rung),
                lineage = Level.all.take(level.index + 1),
                prefixLabel = "Exact P(${level.index})",
                prefix = prefixWordings(level),
                rows = rows(rung, interval, running = ring?.instrument?.live?.cycle),
                travelTitle = "One ${level.unit?.name ?: level.name} of travel",
                media = media(level, interval, earth = zone != null),
                ring = ring,
            )
        }

        private fun epithet(of: RungReading): Epithet? = when {
            of.level == Sync.level -> Epithet("the unit that locks to the Sun", Epithet.Tone.Sun)
            of.isVisibleLight -> Epithet("${of.band.name} ${Fractonica.lightWord}", Epithet.Tone.VisibleLight)
            of.band == Band.NoBand -> null
            else -> Epithet(of.band.name, Epithet.Tone.Plain)
        }

        /**
         * `P(level)` with the factors that make it (the core writes every level in full), then the value alone in digit groups (the core
         * groups what fits 64 bits; beyond that it writes the exact digits). The Alpha's is `1` alone.
         */
        private fun prefixWordings(level: Level): List<String> =
            listOf(level.prefixFactorsText, level.prefix?.let(Fractonica::count) ?: level.prefixText).distinct()

        // Rows

        private fun rows(rung: RungReading, interval: SarosInterval, running: Cycle?): List<Row> = buildList {
            val level = rung.level
            val earth = rung.earth

            // Made of: its children, and the same counted in the next finer unit.
            level.child?.let { child ->
                val direct = child.unit?.let(level::countText) ?: level.childrenText.orEmpty()
                val inUnit = level.finerUnit?.takeIf { it.level != child }?.let(level::countText)
                add(Row("Made of", wordings(listOfNotNull(inUnit, direct))))
            }

            siblings(rung, running).takeIf { it.isNotEmpty() }?.let { siblings ->
                // The running one is said last and kept longest after the parent.
                val candidates = buildList {
                    add(siblings)
                    if (siblings.size == 3) add(listOf(siblings[0], siblings[2]))
                    if (siblings.size >= 2) add(listOf(siblings[0]))
                }
                add(Row("Siblings", candidates.map { it.joinToString(" · ") }))
            }

            // Period: counted in each finer unit; under the Blink, as a part of one while the core's span still shows it.
            val periods = ClockUnit.entries.filter { it.level > level }.mapNotNull(level::countText)
                .ifEmpty { listOfNotNull(rung.length) }
                .ifEmpty { listOfNotNull(level.span.takeIf(ShimCoreGaps::spanIsLegible)?.text()) }
            if (periods.isNotEmpty()) add(Row("Period", wordings(periods), earth = listOfNotNull(earth?.period)))

            val frequency = when {
                earth == null -> emptyList()
                periods.isEmpty() -> listOf("${earth.period} · ${earth.frequency}", earth.frequency)
                else -> listOf(earth.frequency)
            }
            add(Row("Rate", listOf(rung.rate, rung.rateRounded), frequency))

            val edges = if (earth != null) rung.band.edgeTexts else null
            add(Row("Band", listOf(rung.band.name), earth = listOfNotNull(edges?.let { "${it.low} – ${it.high}" })))

            // A device that makes the rung (SPEC §16.4): Earth mode, under the Blink.
            if (earth != null && level > Level.blink) {
                val device = listOfNotNull(ShimCoreGaps.timerTicks(level, interval), ShimCoreGaps.oscillatorStep(level, interval))
                if (device.isNotEmpty()) add(Row("Device", pure = emptyList(), earth = wordings(device)))
            }
        }

        /** Its place in the parent, in the next coarser unit, and which one is running. */
        private fun siblings(rung: RungReading, running: Cycle?): List<String> {
            val unit = rung.level.unit
            val inUnit = unit?.takeIf { it.coarser != null && it.coarser?.level != rung.level.parent }?.inParentText
            return listOfNotNull(rung.inParent, inUnit, running?.let { "now ${it.placeText}" })
        }

        /**
         * The parts joined, then with fewer and fewer of the trailing ones, down to the first alone: the wordings a row offers when it is
         * short of room.
         */
        private fun wordings(parts: List<String>): List<String> =
            (parts.size downTo 1).map { parts.take(it).joinToString(" · ") }

        // Media

        private fun media(level: Level, interval: SarosInterval, earth: Boolean): List<MediumRow> {
            // The rule is logarithmic in speed: the same for every rung, since a length is a speed times the one period.
            val speeds = Medium.entries.map { it.speed.numerator.toDouble() / it.speed.denominator.coerceAtLeast(1) }
            val slowest = speeds.min()
            val range = ln(speeds.max() / slowest)
            return Medium.entries.zip(speeds) { medium, speed ->
                MediumRow(
                    name = medium.name,
                    place = if (range > 0) (ln(speed / slowest) / range).coerceAtLeast(0.02) else 1.0,
                    span = level.lightSpanText(medium, withWord = false),
                    word = Fractonica.lightWord,
                    earth = if (earth) level.lengthText(interval, speed = medium.speed) else null,
                )
            }
        }

        // The live ring

        private fun readRing(clock: Catalogue, at: Instant, level: Level, zone: ZoneId?): Ring {
            val instrument = InstrumentReading.read(clock, at, focus = level, depth = 2)
            val live = instrument.live
            return Ring(
                instrument = instrument,
                thresholds = Quarter.entries.map { quarter ->
                    val falls = live?.points?.get(quarter)
                    ThresholdRow(
                        quarter = quarter,
                        glyph = ShimCoreGaps.quinaryState(at = quarter),
                        span = falls?.let { attempt { clock.span(from = at, to = it) } }?.signedText(),
                        isNext = quarter == live?.nextThreshold?.quarter,
                        earth = if (zone != null && falls != null) EarthText.`when`(falls, from = at, zone = zone) else null,
                    )
                },
            )
        }
    }
}
