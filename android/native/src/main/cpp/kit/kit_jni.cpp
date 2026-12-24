// The JNI side of :kit: one function here is one `external fun` of Native.kt, and one function of the C core. What the
// Kotlin holds of the C header as plain numbers (the order of an enum, a constant) is asserted at the end.
#include <bit>

#include "fractonica.h"
#include "jni_support.h"

using namespace kit;

namespace {

/** A catalogue as the Kotlin holds it: its address. */
const frc_catalogue_t *catalogueAt(jlong address) { return reinterpret_cast<const frc_catalogue_t *>(address); }

uint8_t level8(jint level) { return static_cast<uint8_t>(level); }
uint64_t bits(jlong value) { return static_cast<uint64_t>(value); }

jlongArray pack(JNIEnv *env, frc_status_t status, const frc_cycle_t &c) {
    if (status != FRC_OK) return refuse(env, status);
    return longs(env, c.level, c.cycle, c.local, c.siblings, c.quarter, c.phase, c.start, c.end, c.clipped);
}

jintArray pack(JNIEnv *env, frc_status_t status, const frc_glyph_t &g) {
    if (status != FRC_OK) return refuse(env, status);
    std::vector<jint> raw{g.index, g.value, g.derivative, g.dotted, g.strokes};
    raw.insert(raw.end(), g.trit, g.trit + g.strokes);
    return array(env, raw);
}

jlongArray pack(JNIEnv *env, frc_status_t status, const frc_odometer_t &o) {
    if (status != FRC_OK) return refuse(env, status);
    std::vector<jlong> raw{o.strokes, o.states, o.next_change};
    raw.insert(raw.end(), o.digit, o.digit + o.count);
    return array(env, raw);
}

jlongArray pack(JNIEnv *env, frc_status_t status, const frc_sync_t &s) {
    if (status != FRC_OK) return refuse(env, status);
    return longs(env, s.sync, s.quarter, s.helion, s.phase, s.start, s.end, s.nominal, s.drift_us, s.next.name, s.next.time);
}

jlongArray pack(JNIEnv *env, frc_status_t status, const frc_pentad_t &p) {
    if (status != FRC_OK) return refuse(env, status);
    return longs(env, p.sync, p.index, p.helion, p.helions, p.first, p.start, p.end);
}

jlongArray pack(JNIEnv *env, frc_status_t status, const frc_octant_t &o) {
    if (status != FRC_OK) return refuse(env, status);
    return longs(env, o.index, o.value, o.slip, o.start, o.end);
}

jlongArray pack(JNIEnv *env, frc_status_t status, const frc_span_t &s) {
    if (status != FRC_OK) return refuse(env, status);
    return longs(env, s.negative, s.blinks, s.frac);
}

jlongArray pack(JNIEnv *env, frc_status_t status, const frc_sci_t &s) {
    if (status != FRC_OK) return refuse(env, status);
    return longs(env, s.mantissa, s.exp10);
}

frc_interval_t interval(jlong num, jlong den) { return {bits(num), bits(den)}; }
frc_speed_t speed(jlong num, jlong den) { return {bits(num), bits(den)}; }
frc_span_t span(jboolean negative, jlong blinks, jint frac) { return {negative, bits(blinks), static_cast<frc_frac_t>(frac)}; }

// A field that does not fit its C type is clamped, and the core then refuses it.
frc_date_t date(JNIEnv *env, jintArray fields) {
    jint raw[13] = {};
    env->GetIntArrayRegion(fields, 0, std::size(raw), raw);
    frc_date_t d = {};
    d.alpha = clamped<uint16_t>(raw[0]);
    uint8_t *const rest[] = {&d.beta, &d.gamma, &d.delta, &d.epsilon, &d.eta, &d.iota, &d.lambda, &d.nu};
    for (size_t i = 0; i < std::size(rest); ++i) *rest[i] = clamped<uint8_t>(raw[1 + i]);
    for (size_t i = 0; i < std::size(d.quarter); ++i) d.quarter[i] = clamped<uint8_t>(raw[9 + i]);
    return d;
}

/** The civil fields, or nothing when one does not fit the core's struct: none silently becomes another value. */
std::optional<frc_civil_t> civil(JNIEnv *env, jintArray fields) {
    jint raw[8] = {};
    env->GetIntArrayRegion(fields, 0, std::size(raw), raw);
    for (const int i : {1, 2, 3, 4, 5}) {
        if (!exact<uint8_t>(raw[i])) return std::nullopt;
    }
    if (raw[7] < 0) return std::nullopt;
    frc_civil_t c = {};
    c.year = raw[0];
    c.month = static_cast<uint8_t>(raw[1]);
    c.day = static_cast<uint8_t>(raw[2]);
    c.hour = static_cast<uint8_t>(raw[3]);
    c.minute = static_cast<uint8_t>(raw[4]);
    c.second = static_cast<uint8_t>(raw[5]);
    c.weekday = clamped<uint8_t>(raw[6]);
    c.microsecond = static_cast<uint32_t>(raw[7]);
    return c;
}

}  // namespace

KIT(jstring, coreVersion) { return string(env, FRC_VERSION); }
KIT(jstring, specVersion) { return string(env, FRC_SPEC_VERSION); }

// Time and catalogue

KIT(jlong, timeFromMs, jlong ms) { return frc_time_from_ms(ms); }
KIT(jlong, timeFromS, jlong s) { return frc_time_from_s(s); }
KIT(jdouble, fracToDouble, jint fraction) { return frc_frac_to_double(static_cast<frc_frac_t>(fraction)); }
KIT(jlong, catalogueSaros141) { return reinterpret_cast<jlong>(&FRC_SAROS_141); }

KIT(jlong, catalogueInit, jlongArray milliseconds, jint series) {
    struct Owned {
        frc_catalogue_t catalogue;
        std::vector<int64_t> instants;
    };
    const jsize length = env->GetArrayLength(milliseconds);
    const auto count = exact<uint16_t>(length);
    const auto number = exact<uint16_t>(series);
    if (!count || !number) return refuse(env, FRC_ERR_ARG);
    static_assert(sizeof(jlong) == sizeof(int64_t));
    auto *const owned = new Owned{{}, std::vector<int64_t>(*count)};
    env->GetLongArrayRegion(milliseconds, 0, length, reinterpret_cast<jlong *>(owned->instants.data()));
    const frc_status_t status = frc_catalogue_init(&owned->catalogue, owned->instants.data(), *count, *number);
    if (status == FRC_OK) return reinterpret_cast<jlong>(&owned->catalogue);
    delete owned;
    return refuse(env, status);
}

KIT(jlongArray, catalogueFacts, jlong catalogue) {
    const frc_catalogue_t *const c = catalogueAt(catalogue);
    return longs(env, c->series, c->count, c->anchor, frc_catalogue_first(c), frc_catalogue_last(c));
}

KIT(jboolean, catalogueContains, jlong catalogue, jlong time) { return frc_catalogue_contains(catalogueAt(catalogue), time) != 0; }

KIT(jlong, catalogueInstant, jlong catalogue, jint ordinal) {
    const auto n = exact<uint16_t>(ordinal);
    return n ? frc_catalogue_instant(catalogueAt(catalogue), *n) : FRC_TIME_NONE;
}

KIT(jlong, julianFieldsToUnixMs, jlong ms) { return frc_julian_fields_to_unix_ms(ms); }

KIT(jlongArray, positionAt, jlong catalogue, jlong time) {
    frc_position_t p;
    const frc_status_t status = frc_position_at(catalogueAt(catalogue), time, &p);
    if (status != FRC_OK) return refuse(env, status);
    return longs(env, p.ordinal, p.num, p.den);
}

KIT(jdouble, positionToDouble, jint ordinal, jlong num, jlong den) {
    const frc_position_t p = {static_cast<uint16_t>(ordinal), bits(num), bits(den)};
    return frc_position_to_double(&p);
}

KIT(jlong, timeAtPosition, jlong catalogue, jlong num, jlong den) {
    return frc_time_at_position(catalogueAt(catalogue), bits(num), bits(den));
}

// Hierarchy

KIT(jint, factor, jint level) { return frc_factor(level8(level)); }
KIT(jint, siblings, jint level) { return frc_siblings(level8(level)); }
KIT(jlong, prefix, jint level) { return static_cast<jlong>(frc_prefix(level8(level))); }
KIT(jint, levelKind, jint level) { return frc_level_kind(level8(level)); }
KIT(jint, unitOfLevel, jint level) { return frc_unit_of_level(level8(level)); }
KIT(jint, unitLevel, jint unit) { return frc_unit_level(static_cast<frc_unit_t>(unit)); }
KIT(jlong, unitBlinks, jint unit) { return static_cast<jlong>(frc_unit_blinks(static_cast<frc_unit_t>(unit))); }
KIT(jint, unitParts, jint unit) { return frc_unit_parts(static_cast<frc_unit_t>(unit)); }

KIT(jstring, formatPrefix, jint level) {
    return text(env, [=](char *buf, size_t size) { return frc_format_prefix(level8(level), buf, size); });
}
KIT(jstring, formatPrefixFactors, jint level) {
    return text(env, [=](char *buf, size_t size) { return frc_format_prefix_factors(level8(level), buf, size); });
}
KIT(jstring, formatLevelName, jint level) {
    return text(env, [=](char *buf, size_t size) { return frc_format_level_name(level8(level), buf, size); });
}
KIT(jstring, formatLevelWord, jint level) {
    return text(env, [=](char *buf, size_t size) { return frc_format_level_word(level8(level), buf, size); });
}
KIT(jstring, formatLevelKind, jint kind) {
    return text(env, [=](char *buf, size_t size) { return frc_format_level_kind(static_cast<frc_level_kind_t>(kind), buf, size); });
}
KIT(jstring, formatLevelInUnit, jint level, jint unit) {
    return text(env, [=](char *buf, size_t size) {
        return frc_format_level_in_unit(level8(level), static_cast<frc_unit_t>(unit), buf, size);
    });
}
KIT(jstring, formatLevelChildren, jint level) {
    return text(env, [=](char *buf, size_t size) { return frc_format_level_children(level8(level), buf, size); });
}
KIT(jstring, formatLevelInParent, jint level) {
    return text(env, [=](char *buf, size_t size) { return frc_format_level_in_parent(level8(level), buf, size); });
}
KIT(jstring, formatLevelRate, jint level, jint digits) {
    return text(env, [=](char *buf, size_t size) {
        return frc_format_level_rate(level8(level), clamped<uint8_t>(digits), buf, size);
    });
}
KIT(jstring, formatLightSpan, jint level, jlong num, jlong den, jboolean withWord) {
    return text(env, [=](char *buf, size_t size) {
        return frc_format_light_span(level8(level), speed(num, den), withWord, buf, size);
    });
}
KIT(jstring, formatUnitSymbol, jint unit) {
    return text(env, [=](char *buf, size_t size) { return frc_format_unit_symbol(static_cast<frc_unit_t>(unit), buf, size); });
}
KIT(jstring, formatUnitName, jint unit, jboolean plural) {
    return text(env, [=](char *buf, size_t size) {
        return frc_format_unit_name(static_cast<frc_unit_t>(unit), plural, buf, size);
    });
}
KIT(jstring, formatUnitInParent, jint unit) {
    return text(env, [=](char *buf, size_t size) { return frc_format_unit_in_parent(static_cast<frc_unit_t>(unit), buf, size); });
}
KIT(jstring, formatQuarter, jint quarter, jboolean lowercase) {
    return text(env, [=](char *buf, size_t size) {
        return frc_format_quarter(static_cast<frc_quarter_t>(quarter), lowercase, buf, size);
    });
}

// Cycles

KIT(jlongArray, cycleAt, jlong catalogue, jlong time, jint level) {
    frc_cycle_t c;
    return pack(env, frc_cycle_at(catalogueAt(catalogue), time, level8(level), &c), c);
}
KIT(jlongArray, cycleByIndex, jlong catalogue, jint level, jlong index) {
    frc_cycle_t c;
    return pack(env, frc_cycle_by_index(catalogueAt(catalogue), level8(level), bits(index), &c), c);
}
KIT(jlong, cycleCount, jlong catalogue, jint level) {
    return static_cast<jlong>(frc_cycle_count(catalogueAt(catalogue), level8(level)));
}
KIT(jlongArray, cyclePoints, jlong catalogue, jint level, jlong index) {
    frc_time_t at[5];
    const frc_status_t status = frc_cycle_points(catalogueAt(catalogue), level8(level), bits(index), at);
    if (status != FRC_OK) return refuse(env, status);
    return longs(env, at[0], at[1], at[2], at[3], at[4]);
}
KIT(jlongArray, nextThreshold, jlong catalogue, jlong time, jint level) {
    frc_threshold_t next;
    const frc_status_t status = frc_next_threshold(catalogueAt(catalogue), time, level8(level), &next);
    if (status != FRC_OK) return refuse(env, status);
    return longs(env, next.name, next.time);
}
KIT(jlong, timeAtPhase, jlong catalogue, jint level, jlong index, jint phase) {
    return frc_time_at_phase(catalogueAt(catalogue), level8(level), bits(index), static_cast<frc_frac_t>(phase));
}
KIT(jstring, formatCycleName, jint level, jlong index, jboolean brief) {
    return text(env, [=](char *buf, size_t size) { return frc_format_cycle_name(level8(level), bits(index), brief, buf, size); });
}
KIT(jstring, formatCyclePlace, jint level, jlong index, jint local, jint siblings) {
    frc_cycle_t c = {};
    c.level = level8(level);
    c.cycle = bits(index);
    c.local = clamped<uint16_t>(local);
    c.siblings = clamped<uint16_t>(siblings);
    return text(env, [&](char *buf, size_t size) { return frc_format_cycle_place(&c, buf, size); });
}

// Glyphs and odometers

KIT(jintArray, glyphFromIndex, jint index, jint strokes) {
    const auto state = exact<uint16_t>(index);
    const auto count = exact<uint8_t>(strokes);
    if (!state || !count) return refuse(env, FRC_ERR_ARG);
    frc_glyph_t g;
    return pack(env, frc_glyph_from_index(*state, *count, &g), g);
}
KIT(jintArray, glyphAtQuarter, jint quarter, jint strokes) {
    const auto count = exact<uint8_t>(strokes);
    if (!count) return refuse(env, FRC_ERR_ARG);
    frc_glyph_t g;
    return pack(env, frc_glyph_at_quarter(static_cast<frc_quarter_t>(quarter), *count, &g), g);
}
KIT(jintArray, glyphAt, jlong catalogue, jlong time, jint level, jint strokes) {
    const auto count = exact<uint8_t>(strokes);
    if (!count) return refuse(env, FRC_ERR_ARG);
    frc_glyph_t g;
    return pack(env, frc_glyph_at(catalogueAt(catalogue), time, level8(level), *count, &g), g);
}
KIT(jint, glyphIndexOfPhase, jint phase, jint strokes) {
    return frc_glyph_index_of_phase(static_cast<frc_frac_t>(phase), clamped<uint8_t>(strokes));
}
KIT(jint, glyphIndexDescending, jint index, jint strokes) {
    return frc_glyph_index_descending(clamped<uint16_t>(index), clamped<uint8_t>(strokes));
}
KIT(jint, glyphExtreme, jint strokes) { return frc_glyph_extreme(clamped<uint8_t>(strokes)); }
KIT(jint, glyphStates, jint strokes) { return frc_glyph_states(clamped<uint8_t>(strokes)); }

KIT(jintArray, glyphPath, jint index, jint strokes) {
    frc_glyph_t g;
    const frc_status_t status = frc_glyph_from_index(clamped<uint16_t>(index), clamped<uint8_t>(strokes), &g);
    if (status != FRC_OK) return refuse(env, status);
    std::vector<jint> commands;
    frc_glyph_path(&g, [](void *context, frc_path_op_t op, const int16_t *pts) {
        static constexpr int numbers[] = {2, 2, 6, 3};
        auto &all = *static_cast<std::vector<jint> *>(context);
        all.push_back(op);
        all.insert(all.end(), pts, pts + numbers[op]);
    }, &commands);
    return array(env, commands);
}

KIT(jintArray, glyphSegments, jint index, jint strokes, jint curveSteps) {
    frc_glyph_t g;
    const frc_status_t status = frc_glyph_from_index(clamped<uint16_t>(index), clamped<uint8_t>(strokes), &g);
    if (status != FRC_OK) return refuse(env, status);
    std::vector<jint> segments;
    frc_glyph_segments(&g, clamped<uint8_t>(curveSteps), [](void *context, int16_t x0, int16_t y0, int16_t x1, int16_t y1) {
        static_cast<std::vector<jint> *>(context)->insert(static_cast<std::vector<jint> *>(context)->end(), {x0, y0, x1, y1});
    }, &segments);
    return array(env, segments);
}

KIT(jintArray, glyphBounds, jint strokes) {
    int16_t minX = 0, minY = 0, maxX = 0, maxY = 0;
    frc_glyph_bounds(clamped<uint8_t>(strokes), &minX, &minY, &maxX, &maxY);
    return ints(env, minX, minY, maxX, maxY);
}

KIT(jlongArray, odometerAt, jlong catalogue, jlong time, jint level, jint strokes, jint digits) {
    const auto s = exact<uint8_t>(strokes), d = exact<uint8_t>(digits);
    if (!s || !d) return refuse(env, FRC_ERR_ARG);
    frc_odometer_t o;
    return pack(env, frc_odometer_at(catalogueAt(catalogue), time, level8(level), *s, *d, &o), o);
}
KIT(jlongArray, odometerOfPhase, jint phase, jint strokes, jint digits) {
    const auto s = exact<uint8_t>(strokes), d = exact<uint8_t>(digits);
    if (!s || !d) return refuse(env, FRC_ERR_ARG);
    frc_odometer_t o;
    return pack(env, frc_odometer_of_phase(static_cast<frc_frac_t>(phase), *s, *d, &o), o);
}

// Sync, Pentad, Octant

KIT(jlongArray, syncAt, jlong catalogue, jlong time) {
    frc_sync_t s;
    return pack(env, frc_sync_at(catalogueAt(catalogue), time, &s), s);
}
KIT(jlongArray, syncByNumber, jlong catalogue, jint number) {
    frc_sync_t s;
    return pack(env, frc_sync_by_number(catalogueAt(catalogue), number, &s), s);
}
KIT(jlongArray, syncOdometer, jlong catalogue, jlong time, jint strokes, jint digits) {
    const auto s = exact<uint8_t>(strokes), d = exact<uint8_t>(digits);
    if (!s || !d) return refuse(env, FRC_ERR_ARG);
    frc_odometer_t o;
    return pack(env, frc_sync_odometer(catalogueAt(catalogue), time, *s, *d, &o), o);
}
KIT(jlong, timeAtSyncPhase, jlong catalogue, jint number, jint phase) {
    return frc_time_at_sync_phase(catalogueAt(catalogue), number, static_cast<frc_frac_t>(phase));
}
KIT(jlongArray, pentadAt, jlong catalogue, jlong time) {
    frc_pentad_t p;
    return pack(env, frc_pentad_at(catalogueAt(catalogue), time, &p), p);
}
KIT(jlongArray, pentadByNumber, jlong catalogue, jint sync, jint index) {
    const auto place = exact<uint8_t>(index);
    if (!place) return refuse(env, FRC_ERR_ARG);
    frc_pentad_t p;
    return pack(env, frc_pentad_by_number(catalogueAt(catalogue), sync, *place, &p), p);
}
KIT(jstring, formatPentad, jint sync, jint index, jint helion, jint helions, jint first, jint form, jboolean withHelion) {
    frc_pentad_t p = {};
    p.sync = sync;
    p.index = clamped<uint8_t>(index);
    p.helion = clamped<uint8_t>(helion);
    p.helions = clamped<uint8_t>(helions);
    p.first = clamped<uint8_t>(first);
    return text(env, [&](char *buf, size_t size) {
        return frc_format_pentad(&p, static_cast<frc_pentad_form_t>(form), withHelion, buf, size);
    });
}
KIT(jlongArray, octantAt, jlong catalogue, jlong time) {
    frc_octant_t o;
    return pack(env, frc_octant_at(catalogueAt(catalogue), time, &o), o);
}
KIT(jlongArray, octantByIndex, jlong catalogue, jint index) {
    if (index < 0) return refuse(env, FRC_ERR_RANGE);
    frc_octant_t o;
    return pack(env, frc_octant_by_index(catalogueAt(catalogue), static_cast<uint32_t>(index), &o), o);
}
KIT(jint, octantDigit, jlong value, jint digit) {
    const auto k = exact<uint8_t>(digit);
    return k ? frc_octant_digit(bits(value), *k) : 0;
}
KIT(jstring, formatOctal, jlong value, jint digits, jboolean grouped) {
    const auto count = exact<uint8_t>(digits);
    if (!count) return refuse(env, FRC_ERR_ARG);
    return text(env, [=](char *buf, size_t size) { return frc_format_octal(value, *count, grouped, buf, size); });
}

// The Earth from the Moon

static frc_moon_view_t moonViewOf(JNIEnv *env, jbyteArray bytes) {
    frc_moon_view_t view;
    env->GetByteArrayRegion(bytes, 0, sizeof view, reinterpret_cast<jbyte *>(&view));
    return view;
}

KIT(jbyteArray, moonView, jlong time, jfloat latitude, jfloat longitude) {
    frc_moon_view_t view = {};
    const frc_status_t status = frc_moon_view(time, latitude, longitude, &view);
    if (status != FRC_OK) return refuse(env, status);
    const jbyteArray raw = env->NewByteArray(sizeof view);
    if (raw) env->SetByteArrayRegion(raw, 0, sizeof view, reinterpret_cast<const jbyte *>(&view));
    return raw;
}

KIT(jfloatArray, moonViewFacts, jbyteArray raw) {
    const frc_moon_view_t v = moonViewOf(env, raw);
    return array(env, std::vector<jfloat>{
        v.l, v.b, static_cast<float>(v.col), static_cast<float>(v.row), static_cast<float>(v.cell), static_cast<float>(v.shadow),
        static_cast<float>(v.waxing), v.lit, v.radius,
    });
}

KIT(jintArray, moonCell, jfloat l, jfloat b) {
    uint8_t column = 0, row = 0;
    const uint8_t cell = frc_moon_cell(l, b, &column, &row);
    return ints(env, column, row, cell);
}

KIT(jfloatArray, moonPath, jlong from, jlong to, jint steps) {
    const auto n = exact<uint16_t>(steps);
    if (!n || *n == 0) return refuse(env, FRC_ERR_ARG);
    std::vector<jfloat> lb(2 * (static_cast<size_t>(*n) + 1));
    const frc_status_t status = frc_moon_path(from, to, *n, lb.data());
    if (status != FRC_OK) return refuse(env, status);
    return array(env, lb);
}

KIT(jbyteArray, raster, jbyteArray raw, jboolean mirrored, jint width, jint height, jint y0, jint rows, jint draw, jint mirror,
    jfloat radius, jint line, jfloat anchorLatitude, jfloat anchorLongitude) {
    const auto w = exact<uint16_t>(width), h = exact<uint16_t>(height), first = exact<uint16_t>(y0), count = exact<uint16_t>(rows);
    if (!w || !h || !first || !count || *w == 0 || *count == 0) return refuse(env, FRC_ERR_ARG);
    const int64_t size = int64_t{*w} * *count;
    if (size > INT32_MAX) return refuse(env, FRC_ERR_ARG);
    const jbyteArray pixels = env->NewByteArray(static_cast<jsize>(size));
    if (!pixels) return nullptr;
    // A picture takes milliseconds, too long to keep the collector waiting (`GetPrimitiveArrayCritical`).
    jbyte *const bytes = env->GetByteArrayElements(pixels, nullptr);
    if (!bytes) return nullptr;
    const frc_moon_view_t view = moonViewOf(env, raw);
    frc_earth_style_t style = {};
    style.anchor_lat = anchorLatitude;
    style.anchor_lon = anchorLongitude;
    style.radius = radius;
    style.draw = static_cast<uint16_t>(draw);
    style.mirror = static_cast<uint8_t>(mirror);
    style.line = std::max<uint8_t>(clamped<uint8_t>(line), 1);
    const frc_raster_t raster = {reinterpret_cast<uint8_t *>(bytes), *w, *h, *first, *count, *w};
    const frc_status_t status = mirrored ? frc_raster_mirror(&view, &style, &raster) : frc_raster_earth(&view, &style, &raster);
    env->ReleaseByteArrayElements(pixels, bytes, 0);
    if (status != FRC_OK) return refuse(env, status);
    return pixels;
}

// Notation

KIT(jintArray, dateAt, jlong catalogue, jlong time) {
    frc_date_t d;
    const frc_status_t status = frc_date_at(catalogueAt(catalogue), time, &d);
    if (status != FRC_OK) return refuse(env, status);
    return ints(env, d.alpha, d.beta, d.gamma, d.delta, d.epsilon, d.eta, d.iota, d.lambda, d.nu, d.quarter[0], d.quarter[1],
                d.quarter[2], d.quarter[3]);
}
KIT(jlong, dateToTime, jlong catalogue, jintArray fields) {
    const frc_date_t d = date(env, fields);
    frc_time_t time = FRC_TIME_NONE;
    const frc_status_t status = frc_date_to_time(catalogueAt(catalogue), &d, &time);
    if (status != FRC_OK) return refuse(env, status);
    return time;
}
KIT(jstring, formatDate, jintArray fields, jint form, jint finest) {
    const frc_date_t d = date(env, fields);
    return text(env, [&](char *buf, size_t size) {
        return frc_format_date(&d, static_cast<frc_date_form_t>(form), static_cast<frc_unit_t>(finest), buf, size);
    });
}
KIT(jstring, formatDateTerm, jintArray fields, jint unit) {
    const frc_date_t d = date(env, fields);
    return text(env, [&](char *buf, size_t size) { return frc_format_date_term(&d, static_cast<frc_unit_t>(unit), buf, size); });
}
KIT(jintArray, parseDate, jbyteArray written, jintArray context) {
    const std::string source = bytes(env, written);
    frc_date_t known = {}, d = {};
    if (context) known = date(env, context);
    frc_unit_t finest = FRC_UNIT_BLINK;
    const frc_status_t status = frc_parse_date(source.c_str(), context ? &known : nullptr, &d, &finest);
    if (status != FRC_OK) return refuse(env, status);
    return ints(env, d.alpha, d.beta, d.gamma, d.delta, d.epsilon, d.eta, d.iota, d.lambda, d.nu, d.quarter[0], d.quarter[1],
                d.quarter[2], d.quarter[3], finest);
}
KIT(jstring, formatHelionName, jint number) {
    return text(env, [=](char *buf, size_t size) { return frc_format_helion_name(clamped<uint8_t>(number), buf, size); });
}
KIT(jstring, formatOrdinal, jint number) {
    return text(env, [=](char *buf, size_t size) { return frc_format_ordinal(clamped<uint16_t>(number), buf, size); });
}
KIT(jstring, formatCount, jlong count) {
    return text(env, [=](char *buf, size_t size) { return frc_format_count(bits(count), buf, size); });
}
KIT(jstring, formatCountSigned, jlong count) {
    return text(env, [=](char *buf, size_t size) { return frc_format_count_signed(count, buf, size); });
}
KIT(jstring, formatLightWord) {
    return text(env, [](char *buf, size_t size) { return frc_format_light_word(buf, size); });
}
KIT(jstring, toAscii, jbyteArray written) {
    const std::string source = bytes(env, written);
    // No replacement is longer than the bytes it replaces.
    std::vector<char> buffer(source.size() + 16);
    const int length = frc_to_ascii(source.c_str(), buffer.data(), buffer.size());
    if (length < 0) return refuse(env, length);
    return string(env, {buffer.data(), static_cast<size_t>(length)});
}
KIT(jlongArray, spanBetween, jlong catalogue, jlong from, jlong to) {
    frc_span_t s;
    return pack(env, frc_span_between(catalogueAt(catalogue), from, to, &s), s);
}
KIT(jlongArray, spanOfLevel, jint level) {
    frc_span_t s;
    return pack(env, frc_span_of_level(level8(level), &s), s);
}
KIT(jlongArray, spanParts, jboolean negative, jlong blinks, jint fraction, jint maxParts, jboolean keepZeros) {
    const frc_span_t s = span(negative, blinks, fraction);
    frc_span_part_t parts[FRC_UNIT_COUNT];
    const auto limit = static_cast<uint8_t>(std::clamp<jint>(maxParts, 0, FRC_UNIT_COUNT));
    const uint8_t count = frc_span_parts(&s, limit, keepZeros, parts);
    std::vector<jlong> raw;
    for (uint8_t i = 0; i < count; ++i) raw.insert(raw.end(), {parts[i].unit, static_cast<jlong>(parts[i].count)});
    return array(env, raw);
}
KIT(jstring, formatSpan, jboolean negative, jlong blinks, jint fraction, jint maxParts, jboolean withSign) {
    const frc_span_t s = span(negative, blinks, fraction);
    return text(env, [&](char *buf, size_t size) {
        return (withSign ? frc_format_span_signed : frc_format_span)(&s, clamped<uint8_t>(maxParts), buf, size);
    });
}
KIT(jstring, formatSpanInUnit, jboolean negative, jlong blinks, jint fraction, jint unit) {
    const frc_span_t s = span(negative, blinks, fraction);
    return text(env, [&](char *buf, size_t size) { return frc_format_span_in_unit(&s, static_cast<frc_unit_t>(unit), buf, size); });
}
KIT(jlong, spanNextChange, jlong catalogue, jlong time, jlong boundary, jint maxParts) {
    return frc_span_next_change(catalogueAt(catalogue), time, boundary, clamped<uint8_t>(maxParts));
}
KIT(jlong, spanNextChangeSince, jlong catalogue, jlong origin, jlong time, jint maxParts) {
    return frc_span_next_change_since(catalogueAt(catalogue), origin, time, clamped<uint8_t>(maxParts));
}
KIT(jlongArray, ratePreset, jint index) {
    frc_rate_t rate;
    const frc_status_t status = frc_rate_preset(clamped<uint8_t>(index), &rate);
    if (status != FRC_OK) return refuse(env, status);
    return longs(env, rate.unit, rate.count, rate.factor);
}
KIT(jstring, formatRate, jint unit, jint count, jlong factor) {
    const frc_rate_t rate = {static_cast<uint8_t>(unit), clamped<uint8_t>(count), bits(factor)};
    return text(env, [&](char *buf, size_t size) { return frc_format_rate(&rate, buf, size); });
}
KIT(jlongArray, levelPerBlink, jint level) {
    uint64_t num = 0, den = 0;
    const frc_status_t status = frc_level_per_blink(level8(level), &num, &den);
    if (status != FRC_OK) return refuse(env, status);
    return longs(env, num, den);
}
KIT(jstring, formatPerBlink, jlong num, jlong den) {
    return text(env, [=](char *buf, size_t size) { return frc_format_per_blink(bits(num), bits(den), buf, size); });
}

// The ladder

KIT(jlongArray, intervalAt, jlong catalogue, jlong time) {
    frc_interval_t i;
    const frc_status_t status = frc_interval_at(catalogueAt(catalogue), time, &i);
    if (status != FRC_OK) return refuse(env, status);
    return longs(env, i.num, i.den);
}
KIT(jlongArray, intervalMean, jlong catalogue) {
    const frc_interval_t i = frc_interval_mean(catalogueAt(catalogue));
    return longs(env, i.num, i.den);
}
KIT(jlongArray, intervalOfAlphaMs, jlong ms) {
    const frc_interval_t i = frc_interval_of_alpha_ms(bits(ms));
    return longs(env, i.num, i.den);
}
KIT(jlongArray, period, jint level, jlong num, jlong den) {
    frc_sci_t s;
    return pack(env, frc_period(level8(level), interval(num, den), &s), s);
}
KIT(jlongArray, frequency, jint level, jlong num, jlong den) {
    frc_sci_t s;
    return pack(env, frc_frequency(level8(level), interval(num, den), &s), s);
}
KIT(jlongArray, length, jint level, jlong num, jlong den, jlong speedNum, jlong speedDen) {
    frc_sci_t s;
    return pack(env, frc_length(level8(level), interval(num, den), speed(speedNum, speedDen), &s), s);
}
KIT(jdouble, periodSeconds, jint level, jlong num, jlong den) { return frc_period_seconds(level8(level), interval(num, den)); }
KIT(jdouble, frequencyHz, jint level, jlong num, jlong den) { return frc_frequency_hz(level8(level), interval(num, den)); }
KIT(jdouble, lengthMetres, jint level, jlong num, jlong den, jlong speedNum, jlong speedDen) {
    return frc_length_metres(level8(level), interval(num, den), speed(speedNum, speedDen));
}
KIT(jstring, formatPeriod, jint level, jlong num, jlong den, jint digits) {
    return text(env, [=](char *buf, size_t size) {
        return frc_format_period(level8(level), interval(num, den), clamped<uint8_t>(digits), buf, size);
    });
}
KIT(jstring, formatFrequency, jint level, jlong num, jlong den, jint digits) {
    return text(env, [=](char *buf, size_t size) {
        return frc_format_frequency(level8(level), interval(num, den), clamped<uint8_t>(digits), buf, size);
    });
}
KIT(jstring, formatLength, jint level, jlong num, jlong den, jlong speedNum, jlong speedDen, jint digits) {
    return text(env, [=](char *buf, size_t size) {
        return frc_format_length(level8(level), interval(num, den), speed(speedNum, speedDen), clamped<uint8_t>(digits), buf, size);
    });
}
KIT(jint, band, jint level, jlong num, jlong den) { return frc_band(level8(level), interval(num, den)); }
KIT(jstring, formatBand, jint band) {
    return text(env, [=](char *buf, size_t size) { return frc_format_band(static_cast<frc_band_t>(band), buf, size); });
}
KIT(jlongArray, bandEdges, jint band) {
    frc_sci_t low, high;
    const frc_status_t status = frc_band_edges(static_cast<frc_band_t>(band), &low, &high);
    if (status != FRC_OK) return refuse(env, status);
    return longs(env, low.mantissa, low.exp10, high.mantissa, high.exp10);
}
KIT(jlong, deviceTicks, jint level, jlong num, jlong den, jlong rate) {
    uint64_t ticks = 0;
    const frc_status_t status = frc_device_ticks(level8(level), interval(num, den), bits(rate), &ticks);
    if (status != FRC_OK) return refuse(env, status);
    return static_cast<jlong>(ticks);
}
KIT(jlong, deviceStep, jint level, jlong num, jlong den, jlong rate, jint phaseBits) {
    const auto width = exact<uint8_t>(phaseBits);
    if (!width) return refuse(env, FRC_ERR_ARG);
    uint64_t step = 0;
    const frc_status_t status = frc_device_step(level8(level), interval(num, den), bits(rate), *width, &step);
    if (status != FRC_OK) return refuse(env, status);
    return static_cast<jlong>(step);
}
KIT(jlongArray, mediumSpeed, jint medium) {
    const frc_speed_t s = frc_medium_speed(static_cast<frc_medium_t>(medium));
    return longs(env, s.num, s.den);
}
KIT(jstring, formatMediumId, jint medium) {
    return text(env, [=](char *buf, size_t size) { return frc_format_medium_id(static_cast<frc_medium_t>(medium), buf, size); });
}
KIT(jstring, formatMediumName, jint medium) {
    return text(env, [=](char *buf, size_t size) { return frc_format_medium_name(static_cast<frc_medium_t>(medium), buf, size); });
}
KIT(jstring, formatMediumPhase, jint medium) {
    return text(env, [=](char *buf, size_t size) { return frc_format_medium_phase(static_cast<frc_medium_t>(medium), buf, size); });
}
KIT(jdouble, sciToDouble, jlong mantissa, jint exponent) {
    const frc_sci_t s = {bits(mantissa), clamped<int16_t>(exponent)};
    return frc_sci_to_double(&s);
}
KIT(jstring, formatQuantity, jlong mantissa, jint exponent, jint kind, jint digits) {
    const frc_sci_t s = {bits(mantissa), clamped<int16_t>(exponent)};
    return text(env, [&](char *buf, size_t size) {
        return frc_format_quantity(&s, static_cast<frc_quantity_t>(kind), clamped<uint8_t>(digits), buf, size);
    });
}

// Arcs

static void give(JNIEnv *env, const frc_arc_t &arc, jfloatArray out) {
    const jfloat raw[] = {arc.cx, arc.cy, arc.radius, arc.start, arc.sweep};
    env->SetFloatArrayRegion(out, 0, std::size(raw), raw);
}

KIT(void, arcChild, jfloat cx, jfloat cy, jfloat radius, jfloat start, jfloat sweep, jint slots, jint local, jboolean odd,
    jfloatArray out) {
    const auto m = exact<uint8_t>(slots), slot = exact<uint8_t>(local);
    const frc_arc_t parent = {cx, cy, radius, start, sweep};
    give(env, m && slot ? frc_arc_child(&parent, *m, *slot, odd) : frc_arc_t{}, out);
}
KIT(void, arcWaveRoot, jint half, jfloatArray out) { give(env, frc_arc_wave_root(static_cast<uint32_t>(half)), out); }

KIT(jlong, arcPoint, jfloat cx, jfloat cy, jfloat radius, jfloat start, jfloat sweep, jfloat t) {
    const frc_arc_t arc = {cx, cy, radius, start, sweep};
    float x = 0, y = 0;
    frc_arc_point(&arc, t, &x, &y);
    return static_cast<jlong>(uint64_t{std::bit_cast<uint32_t>(x)} << 32 | std::bit_cast<uint32_t>(y));
}

// Civil time

KIT(jintArray, civilFromTime, jlong time, jint offset) {
    frc_civil_t c;
    frc_civil_from_time(time, offset, &c);
    return ints(env, c.year, c.month, c.day, c.hour, c.minute, c.second, c.weekday, c.microsecond);
}
KIT(jlong, timeFromCivil, jintArray fields, jint offset) {
    const auto c = civil(env, fields);
    return c ? frc_time_from_civil(&*c, offset) : FRC_TIME_NONE;
}
KIT(jboolean, civilValid, jintArray fields) {
    const auto c = civil(env, fields);
    return c && frc_civil_validate(&*c) == FRC_OK;
}
KIT(jstring, formatCivil, jintArray fields, jint offset) {
    const auto c = civil(env, fields);
    if (!c) return refuse(env, FRC_ERR_ARG);
    return text(env, [&](char *buf, size_t size) { return frc_format_civil(&*c, offset, buf, size); });
}
KIT(jstring, formatCivilText, jintArray fields, jint offset, jint form) {
    std::optional<frc_civil_t> c;
    if (fields) {
        c = civil(env, fields);
        if (!c) return refuse(env, FRC_ERR_ARG);
    }
    return text(env, [&](char *buf, size_t size) {
        return frc_format_civil_text(c ? &*c : nullptr, offset, static_cast<frc_civil_form_t>(form), buf, size);
    });
}
KIT(jintArray, parseCivil, jbyteArray written) {
    const std::string source = bytes(env, written);
    frc_civil_t c = {};
    int32_t offset = 0;
    int named = 0;
    const frc_status_t status = frc_parse_civil(source.c_str(), &c, &offset, &named);
    if (status != FRC_OK) return refuse(env, status);
    return ints(env, c.year, c.month, c.day, c.hour, c.minute, c.second, c.weekday, c.microsecond, offset, named);
}
KIT(jstring, formatDuration, jlong microseconds, jint maxParts) {
    return text(env, [=](char *buf, size_t size) {
        return frc_format_duration(microseconds, clamped<uint8_t>(maxParts), buf, size);
    });
}

// What the Kotlin writes down of the header. A core that changes one of these stops the build here.

static_assert(FRC_ERR_RANGE == -1 && FRC_ERR_ARG == -2 && FRC_ERR_OVERFLOW == -3 && FRC_ERR_BUFFER == -4 &&
              FRC_ERR_PARSE == -5 && FRC_ERR_REFUSED == -6);
static_assert(FRC_TIME_NONE == INT64_MIN);
static_assert(FRC_FRAC_HALF == 0x80000000u && FRC_FRAC_QUARTER == 0x40000000u);
static_assert(FRC_LEVEL_COUNT == 63 && FRC_CLOCK_MAX_LEVEL == 21);
static_assert(FRC_MAX_STROKES == 5 && FRC_MAX_DIGITS == 4);
static_assert(FRC_GLYPH_UNIT == 100 && FRC_GLYPH_INK == 30 && FRC_GLYPH_DOT_RADIUS == 30);
static_assert(FRC_SYNC_LEVEL == 6 && FRC_SYNC_CYCLES == 19 && FRC_SYNC_DAYS == 4);
static_assert(FRC_OCTANT_LEVEL == 19 && FRC_OCTANT_DIGITS == 15 && FRC_OCTANT_BITS == 45 && FRC_OCTANT_YEAR_US == 31556925216000);
static_assert(FRC_FRAME_CELLS == 8 && FRC_FRAME_HALF == 8.25f && FRC_FRAME_CELL == 2.0625f);
static_assert(FRC_RATE_COUNT == 11);
static_assert(FRC_INTERVAL_REFERENCE_MS == 568972877000 && FRC_GREGORIAN_REFORM_MS == -12219292800000);
static_assert(FRC_PI == 3.14159265358979323846f);

static_assert(FRC_PEAK == 0 && FRC_NODE == 1 && FRC_VALLEY == 2 && FRC_END == 3);
static_assert(FRC_KIND_MAJOR == 0 && FRC_KIND_UNIT == 1 && FRC_KIND_BETWEEN == 2 && FRC_KIND_SUB == 3);
static_assert(FRC_UNIT_ALPHA == 0 && FRC_UNIT_BETA == 1 && FRC_UNIT_GAMMA == 2 && FRC_UNIT_DELTA == 3 && FRC_UNIT_NUCLIDE == 4 &&
              FRC_UNIT_HELION == 5 && FRC_UNIT_PREON == 6 && FRC_UNIT_FLAVON == 7 && FRC_UNIT_BLINK == 8 && FRC_UNIT_COUNT == 9);
static_assert(FRC_PENTAD_FULL == 0 && FRC_PENTAD_SHORT == 1 && FRC_PENTAD_ASCII == 2 && FRC_PENTAD_NUMERAL == 3);
static_assert(FRC_DATE_FULL == 0 && FRC_DATE_SHORT == 1 && FRC_DATE_LETTERS == 2 && FRC_DATE_SHORT_LETTERS == 3);
static_assert(FRC_PATH_MOVE == 0 && FRC_PATH_LINE == 1 && FRC_PATH_CUBIC == 2 && FRC_PATH_DOT == 3);
static_assert(FRC_QUANTITY_TIME == 0 && FRC_QUANTITY_FREQUENCY == 1 && FRC_QUANTITY_LENGTH == 2);
static_assert(FRC_MEDIUM_VACUUM == 0 && FRC_MEDIUM_BOUNDED == 1 && FRC_MEDIUM_DIAMOND == 2 && FRC_MEDIUM_WATER == 3 &&
              FRC_MEDIUM_AIR == 4 && FRC_MEDIUM_NERVE == 5 && FRC_MEDIUM_CHEMICAL == 6 && FRC_MEDIUM_COUNT == 7);
static_assert(FRC_BAND_NONE == 0 && FRC_BAND_AUDIBLE == 1 && FRC_BAND_RADIO == 2 && FRC_BAND_MICROWAVE == 3 &&
              FRC_BAND_INFRARED == 4 && FRC_BAND_VISIBLE == 5 && FRC_BAND_ULTRAVIOLET == 6 && FRC_BAND_XRAY == 7 &&
              FRC_BAND_GAMMA == 8);
static_assert(FRC_CIVIL_DATE_TIME == 0 && FRC_CIVIL_DATE == 1 && FRC_CIVIL_TIME == 2 && FRC_CIVIL_MINUTE == 3 &&
              FRC_CIVIL_DAY_MONTH == 4 && FRC_CIVIL_DAY_MONTH_TIME == 5 && FRC_CIVIL_MONTH_YEAR == 6 && FRC_CIVIL_OFFSET == 7 &&
              FRC_CIVIL_DAY_MONTH_YEAR == 8 && FRC_CIVIL_DAY_MONTH_SECONDS == 9 && FRC_CIVIL_ISO_DATE == 10 &&
              FRC_CIVIL_WEEKDAY == 11 && FRC_CIVIL_MONTH == 12 && FRC_CIVIL_YEAR == 13 && FRC_CIVIL_FORM_COUNT == 14);
static_assert(FRC_SHADOW_NONE == 0 && FRC_SHADOW_PARTIAL == 1 && FRC_SHADOW_ANNULAR == 2 && FRC_SHADOW_TOTAL == 3);
static_assert(FRC_MIRROR_VIEW == 0 && FRC_MIRROR_AXIS == 1);
static_assert(FRC_DRAW_LAND == 0x01 && FRC_DRAW_NIGHT == 0x02 && FRC_DRAW_GRID == 0x04 && FRC_DRAW_TERMINATOR == 0x08 &&
              FRC_DRAW_SHADOW == 0x10 && FRC_DRAW_SUBSOLAR == 0x20 && FRC_DRAW_ANCHOR == 0x40 && FRC_DRAW_AXIS == 0x80 &&
              FRC_DRAW_LIMB == 0x100 && FRC_DRAW_ALL == 0x1FF);
static_assert(FRC_INK_SPACE == 0x00 && FRC_INK_EARTH == 0x01 && FRC_INK_LAND == 0x02 && FRC_INK_NIGHT == 0x04 &&
              FRC_INK_PENUMBRA == 0x08 && FRC_INK_UMBRA == 0x10 && FRC_INK_LIMB == 0x20 && FRC_INK_TERMINATOR == 0x21 &&
              FRC_INK_EQUATOR == 0x22 && FRC_INK_TROPIC == 0x23 && FRC_INK_POLAR == 0x24 && FRC_INK_AXIS == 0x25 &&
              FRC_INK_POLE == 0x26 && FRC_INK_SUBSOLAR == 0x27 && FRC_INK_ANCHOR == 0x28 && FRC_INK_ANCHOR_FAR == 0x29 &&
              FRC_INK_MIRROR == 0x2A);
