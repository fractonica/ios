package org.fractonica.kit

/**
 * The C core, through `libfrkit` (native/src/main/cpp/kit). One function here is one function there, named after it.
 *
 * How values cross, the same for all of them:
 * - a level, a unit, a quarter and every other enum is its number in the C enum (the glue asserts the order at compile time);
 * - unsigned numbers keep their bits;
 * - a struct comes back as an array of its fields, in the order the glue's `pack` of it writes and the Kotlin type reads;
 * - an instant the core does not have is [NO_TIME];
 * - **a refusal of the core is thrown**, as [FractonicaException], by the glue itself.
 */
internal object Native {
    init { System.loadLibrary("frkit") }

    /** `FRC_TIME_NONE`. */
    const val NO_TIME = Long.MIN_VALUE

    /** Called by the glue, for the exception to throw. */
    @JvmStatic
    @Suppress("unused")
    fun refusal(status: Int): Throwable = FractonicaException.of(status)

    external fun coreVersion(): String
    external fun specVersion(): String

    // Time and catalogue
    external fun timeFromMs(milliseconds: Long): Long
    external fun timeFromS(seconds: Long): Long
    external fun fracToDouble(fraction: Int): Double
    external fun catalogueSaros141(): Long
    external fun catalogueInit(milliseconds: LongArray, series: Int): Long
    external fun catalogueFacts(catalogue: Long): LongArray
    external fun catalogueContains(catalogue: Long, time: Long): Boolean
    external fun catalogueInstant(catalogue: Long, ordinal: Int): Long
    external fun julianFieldsToUnixMs(milliseconds: Long): Long
    external fun positionAt(catalogue: Long, time: Long): LongArray
    external fun positionToDouble(ordinal: Int, numerator: Long, denominator: Long): Double
    external fun timeAtPosition(catalogue: Long, numerator: Long, denominator: Long): Long

    // Hierarchy
    external fun factor(level: Int): Int
    external fun siblings(level: Int): Int
    external fun prefix(level: Int): Long
    external fun levelKind(level: Int): Int
    external fun unitOfLevel(level: Int): Int
    external fun unitLevel(unit: Int): Int
    external fun unitBlinks(unit: Int): Long
    external fun unitParts(unit: Int): Int
    external fun formatPrefix(level: Int): String
    external fun formatPrefixFactors(level: Int): String
    external fun formatLevelName(level: Int): String
    external fun formatLevelWord(level: Int): String
    external fun formatLevelKind(kind: Int): String
    external fun formatLevelInUnit(level: Int, unit: Int): String
    external fun formatLevelChildren(level: Int): String
    external fun formatLevelInParent(level: Int): String
    external fun formatLevelRate(level: Int, digits: Int): String
    external fun formatLightSpan(level: Int, numerator: Long, denominator: Long, withWord: Boolean): String
    external fun formatUnitSymbol(unit: Int): String
    external fun formatUnitName(unit: Int, plural: Boolean): String
    external fun formatUnitInParent(unit: Int): String
    external fun formatQuarter(quarter: Int, lowercase: Boolean): String

    // Cycles
    external fun cycleAt(catalogue: Long, time: Long, level: Int): LongArray
    external fun cycleByIndex(catalogue: Long, level: Int, index: Long): LongArray
    external fun cycleCount(catalogue: Long, level: Int): Long
    external fun cyclePoints(catalogue: Long, level: Int, index: Long): LongArray
    external fun nextThreshold(catalogue: Long, time: Long, level: Int): LongArray
    external fun timeAtPhase(catalogue: Long, level: Int, index: Long, phase: Int): Long
    external fun formatCycleName(level: Int, index: Long, short: Boolean): String
    external fun formatCyclePlace(level: Int, index: Long, local: Int, siblings: Int): String

    // Glyphs and odometers
    external fun glyphFromIndex(index: Int, strokes: Int): IntArray
    external fun glyphAtQuarter(quarter: Int, strokes: Int): IntArray
    external fun glyphAt(catalogue: Long, time: Long, level: Int, strokes: Int): IntArray
    external fun glyphIndexOfPhase(phase: Int, strokes: Int): Int
    external fun glyphIndexDescending(index: Int, strokes: Int): Int
    external fun glyphExtreme(strokes: Int): Int
    external fun glyphStates(strokes: Int): Int

    /** One command after another: its `frc_path_op_t`, then its numbers (2, 2, 6, 3). */
    external fun glyphPath(index: Int, strokes: Int): IntArray

    /** Four numbers a segment. */
    external fun glyphSegments(index: Int, strokes: Int, curveSteps: Int): IntArray
    external fun glyphBounds(strokes: Int): IntArray
    external fun odometerAt(catalogue: Long, time: Long, level: Int, strokes: Int, digits: Int): LongArray
    external fun odometerOfPhase(phase: Int, strokes: Int, digits: Int): LongArray

    // Sync, Pentad, Octant
    external fun syncAt(catalogue: Long, time: Long): LongArray
    external fun syncByNumber(catalogue: Long, number: Int): LongArray
    external fun syncOdometer(catalogue: Long, time: Long, strokes: Int, digits: Int): LongArray
    external fun timeAtSyncPhase(catalogue: Long, number: Int, phase: Int): Long
    external fun pentadAt(catalogue: Long, time: Long): LongArray
    external fun pentadByNumber(catalogue: Long, sync: Int, index: Int): LongArray
    external fun formatPentad(sync: Int, index: Int, helion: Int, helions: Int, first: Int, form: Int, withHelion: Boolean): String
    external fun octantAt(catalogue: Long, time: Long): LongArray
    external fun octantByIndex(catalogue: Long, index: Int): LongArray
    external fun octantDigit(value: Long, digit: Int): Int
    external fun formatOctal(value: Long, digits: Int, grouped: Boolean): String

    // The Earth from the Moon. `view` is the C struct itself, as bytes.
    external fun moonView(time: Long, latitude: Float, longitude: Float): ByteArray
    external fun moonViewFacts(view: ByteArray): FloatArray
    external fun moonCell(l: Float, b: Float): IntArray
    external fun moonPath(from: Long, to: Long, steps: Int): FloatArray
    external fun raster(
        view: ByteArray, mirrored: Boolean, width: Int, height: Int, y0: Int, rows: Int,
        draw: Int, mirror: Int, radius: Float, line: Int, anchorLatitude: Float, anchorLongitude: Float,
    ): ByteArray

    // Notation. `date` is the fields in the order of `frc_date_t`, the four quarters last.
    external fun dateAt(catalogue: Long, time: Long): IntArray
    external fun dateToTime(catalogue: Long, date: IntArray): Long
    external fun formatDate(date: IntArray, form: Int, finest: Int): String
    external fun formatDateTerm(date: IntArray, unit: Int): String

    /** The date, then the finest unit that was written. */
    external fun parseDate(text: ByteArray, context: IntArray?): IntArray
    external fun formatHelionName(number: Int): String
    external fun formatOrdinal(number: Int): String
    external fun formatCount(count: Long): String
    external fun formatCountSigned(count: Long): String
    external fun formatLightWord(): String
    external fun toAscii(text: ByteArray): String
    external fun spanBetween(catalogue: Long, from: Long, to: Long): LongArray
    external fun spanOfLevel(level: Int): LongArray

    /** Two numbers a part: the unit, the count. */
    external fun spanParts(negative: Boolean, blinks: Long, fraction: Int, maxParts: Int, keepZeros: Boolean): LongArray
    external fun formatSpan(negative: Boolean, blinks: Long, fraction: Int, maxParts: Int, signed: Boolean): String
    external fun formatSpanInUnit(negative: Boolean, blinks: Long, fraction: Int, unit: Int): String
    external fun spanNextChange(catalogue: Long, time: Long, boundary: Long, maxParts: Int): Long
    external fun spanNextChangeSince(catalogue: Long, origin: Long, time: Long, maxParts: Int): Long
    external fun ratePreset(index: Int): LongArray
    external fun formatRate(unit: Int, count: Int, factor: Long): String
    external fun levelPerBlink(level: Int): LongArray
    external fun formatPerBlink(numerator: Long, denominator: Long): String

    // The ladder. An interval and a speed are two numbers each.
    external fun intervalAt(catalogue: Long, time: Long): LongArray
    external fun intervalMean(catalogue: Long): LongArray
    external fun intervalOfAlphaMs(milliseconds: Long): LongArray
    external fun period(level: Int, numerator: Long, denominator: Long): LongArray
    external fun frequency(level: Int, numerator: Long, denominator: Long): LongArray
    external fun length(level: Int, numerator: Long, denominator: Long, speedNumerator: Long, speedDenominator: Long): LongArray
    external fun periodSeconds(level: Int, numerator: Long, denominator: Long): Double
    external fun frequencyHz(level: Int, numerator: Long, denominator: Long): Double
    external fun lengthMetres(level: Int, numerator: Long, denominator: Long, speedNumerator: Long, speedDenominator: Long): Double
    external fun formatPeriod(level: Int, numerator: Long, denominator: Long, digits: Int): String
    external fun formatFrequency(level: Int, numerator: Long, denominator: Long, digits: Int): String
    external fun formatLength(
        level: Int, numerator: Long, denominator: Long, speedNumerator: Long, speedDenominator: Long, digits: Int,
    ): String
    external fun band(level: Int, numerator: Long, denominator: Long): Int
    external fun formatBand(band: Int): String

    /** The low edge's mantissa and exponent, then the high one's. */
    external fun bandEdges(band: Int): LongArray
    external fun deviceTicks(level: Int, numerator: Long, denominator: Long, rate: Long): Long
    external fun deviceStep(level: Int, numerator: Long, denominator: Long, rate: Long, bits: Int): Long
    external fun mediumSpeed(medium: Int): LongArray
    external fun formatMediumId(medium: Int): String
    external fun formatMediumName(medium: Int): String
    external fun formatMediumPhase(medium: Int): String
    external fun sciToDouble(mantissa: Long, exponent: Int): Double
    external fun formatQuantity(mantissa: Long, exponent: Int, kind: Int, digits: Int): String

    // Arcs: called for every arc of every frame, so nothing is made on the C side.
    external fun arcChild(
        cx: Float, cy: Float, radius: Float, start: Float, sweep: Float, slots: Int, local: Int, odd: Boolean, out: FloatArray,
    )
    external fun arcWaveRoot(half: Int, out: FloatArray)

    /** The bits of x in the upper half, those of y in the lower. */
    external fun arcPoint(cx: Float, cy: Float, radius: Float, start: Float, sweep: Float, t: Float): Long

    // Civil time. `civil` is year, month, day, hour, minute, second, weekday, microsecond.
    external fun civilFromTime(time: Long, offset: Int): IntArray
    external fun timeFromCivil(civil: IntArray, offset: Int): Long
    external fun civilValid(civil: IntArray): Boolean
    external fun formatCivil(civil: IntArray, offset: Int): String
    external fun formatCivilText(civil: IntArray?, offset: Int, form: Int): String

    /** The fields, then the offset, then 1 if the text names one. */
    external fun parseCivil(text: ByteArray): IntArray
    external fun formatDuration(microseconds: Long, maxParts: Int): String
}
