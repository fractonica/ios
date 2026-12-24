// A camera's picture made ready for the JPEG encoder: cut to a shape, turned upright and scaled, in one pass over what the
// JPEG will hold. For org.fractonica.instruments (Upright.kt says why it is done here).
#include <jni.h>

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <vector>

namespace {

/** One of a picture's planes where it lies: `step` bytes from a pixel to the next, `stride` from a line to the next. */
struct Plane {
    const uint8_t *bytes;
    int64_t capacity;
    int step, stride, width, height;

    /** Whether every pixel lies within the buffer. */
    bool is_whole() const
    {
        return bytes != nullptr && width > 0 && height > 0 && step > 0 && stride > 0 &&
               int64_t{stride} * (height - 1) + int64_t{step} * (width - 1) < capacity;
    }
};

/** Pixels that one line or column of the result is made of. */
struct Taps {
    std::vector<int32_t> at;      // offsets into the plane, `each` for one pixel of the result
    std::vector<uint16_t> weight;  // of 256, for two of them
    int each = 1;
    bool is_exact = true;  // one pixel is one pixel
};

/**
 * Where the pixels of a line of the result (or of a column) come from: `count` of them, `scale` pixels of the source each, from
 * `begin` on. The source has `length` pixels in that direction, `jump` bytes apart; backwards when that is how it is turned.
 */
Taps taps_of(int count, double begin, double scale, int length, int jump, bool backwards)
{
    const auto offset = [&](int64_t at) {
        const int64_t inside = std::clamp<int64_t>(at, 0, length - 1);
        return static_cast<int32_t>((backwards ? length - 1 - inside : inside) * jump);
    };
    Taps taps;
    if (scale >= 2) {
        // The mean of all that become one, or thin lines flicker. The same number for each, so that all weigh the same.
        taps.each = static_cast<int>(std::lround(scale));
        taps.is_exact = false;
        taps.at.reserve(static_cast<size_t>(count) * taps.each);
        for (int i = 0; i < count; ++i) {
            const auto first = static_cast<int64_t>(std::floor(begin + (i + 0.5) * scale - taps.each / 2.0 + 0.5));
            for (int k = 0; k < taps.each; ++k) {
                taps.at.push_back(offset(first + k));
            }
        }
        return taps;
    }
    taps.each = 2;
    taps.at.reserve(static_cast<size_t>(count) * 2);
    taps.weight.reserve(static_cast<size_t>(count));
    for (int i = 0; i < count; ++i) {
        const double middle = begin + (i + 0.5) * scale - 0.5, before = std::floor(middle);
        const auto part = static_cast<uint16_t>(std::lround((middle - before) * 256));
        taps.is_exact = taps.is_exact && part == 0;
        taps.at.push_back(offset(static_cast<int64_t>(before)));
        taps.at.push_back(offset(static_cast<int64_t>(before) + 1));
        taps.weight.push_back(part);
    }
    return taps;
}

/** A square of the result at a time: turned by a quarter, a line of it runs through as many lines of the source. */
constexpr int kTile = 64;

void copy(const uint8_t *from, const Taps &x, const Taps &y, uint8_t *to, int to_step, int width, int height)
{
    for (int top = 0; top < height; top += kTile) {
        for (int left = 0; left < width; left += kTile) {
            const int bottom = std::min(height, top + kTile), right = std::min(width, left + kTile);
            for (int row = top; row < bottom; ++row) {
                const uint8_t *line = from + y.at[row * 2];
                uint8_t *out = to + static_cast<ptrdiff_t>(row) * width * to_step;
                for (int column = left; column < right; ++column) {
                    out[column * to_step] = line[x.at[column * 2]];
                }
            }
        }
    }
}

void blend(const uint8_t *from, const Taps &x, const Taps &y, uint8_t *to, int to_step, int width, int height)
{
    for (int top = 0; top < height; top += kTile) {
        for (int left = 0; left < width; left += kTile) {
            const int bottom = std::min(height, top + kTile), right = std::min(width, left + kTile);
            for (int row = top; row < bottom; ++row) {
                const uint8_t *one = from + y.at[row * 2], *other = from + y.at[row * 2 + 1];
                const uint32_t down = y.weight[row], up = 256 - down;
                uint8_t *out = to + static_cast<ptrdiff_t>(row) * width * to_step;
                for (int column = left; column < right; ++column) {
                    const int32_t a = x.at[column * 2], b = x.at[column * 2 + 1];
                    const uint32_t over = x.weight[column], here = 256 - over;
                    const uint32_t sum = (one[a] * here + one[b] * over) * up + (other[a] * here + other[b] * over) * down;
                    out[column * to_step] = static_cast<uint8_t>((sum + 0x8000) >> 16);
                }
            }
        }
    }
}

void mean(const uint8_t *from, const Taps &x, const Taps &y, uint8_t *to, int to_step, int width, int height)
{
    const uint32_t all = static_cast<uint32_t>(x.each * y.each);
    for (int top = 0; top < height; top += kTile) {
        for (int left = 0; left < width; left += kTile) {
            const int bottom = std::min(height, top + kTile), right = std::min(width, left + kTile);
            for (int row = top; row < bottom; ++row) {
                const int32_t *lines = &y.at[static_cast<size_t>(row) * y.each];
                uint8_t *out = to + static_cast<ptrdiff_t>(row) * width * to_step;
                for (int column = left; column < right; ++column) {
                    const int32_t *columns = &x.at[static_cast<size_t>(column) * x.each];
                    uint32_t sum = all / 2;
                    for (int j = 0; j < y.each; ++j) {
                        const uint8_t *line = from + lines[j];
                        for (int i = 0; i < x.each; ++i) {
                            sum += line[columns[i]];
                        }
                    }
                    out[column * to_step] = static_cast<uint8_t>(sum / all);
                }
            }
        }
    }
}

/**
 * Fills `width` by `height` pixels, `to_step` bytes apart, with the middle of a plane that is turned by `turn` degrees
 * clockwise. `scale` pixels of the plane are one of the result, in both directions.
 */
void fill(const Plane &plane, int turn, double scale, uint8_t *to, int to_step, int width, int height)
{
    const bool lies = turn == 90 || turn == 270;
    // What a line of the result, and a column, runs along in the plane as it lies.
    const int along = lies ? plane.height : plane.width, down = lies ? plane.width : plane.height;
    const int along_jump = lies ? plane.stride : plane.step, down_jump = lies ? plane.step : plane.stride;
    const Taps x = taps_of(width, (along - width * scale) / 2, scale, along, along_jump, turn == 90 || turn == 180);
    const Taps y = taps_of(height, (down - height * scale) / 2, scale, down, down_jump, turn == 180 || turn == 270);
    if (x.is_exact && y.is_exact) {
        copy(plane.bytes, x, y, to, to_step, width, height);
    } else if (x.each == 2 && !x.weight.empty()) {
        blend(plane.bytes, x, y, to, to_step, width, height);
    } else {
        mean(plane.bytes, x, y, to, to_step, width, height);
    }
}

Plane plane_of(JNIEnv *env, jobject buffer, int step, int stride, int width, int height)
{
    return {static_cast<const uint8_t *>(env->GetDirectBufferAddress(buffer)), env->GetDirectBufferCapacity(buffer), step, stride, width, height};
}

}  // namespace

/**
 * `width` and `height` are the picture's as it lies in the buffers, `turn` how it is turned clockwise to stand upright (0, 90,
 * 180, 270), `to_width` and `to_height` the result's: even ones, no larger than the upright picture. It is written as NV21:
 * all of the light, then red and blue by turns. False when something does not fit, and then nothing is written.
 */
extern "C" JNIEXPORT jboolean JNICALL Java_org_fractonica_instruments_Upright_fill(
    JNIEnv *env, jobject, jobject y, jint y_step, jint y_stride, jobject u, jobject v, jint uv_step, jint uv_stride, jint width, jint height,
    jint turn, jbyteArray into, jint to_width, jint to_height)
{
    if (width < 2 || height < 2 || to_width < 2 || to_height < 2 || to_width % 2 != 0 || to_height % 2 != 0 || turn % 90 != 0 || turn < 0 ||
        turn > 270) {
        return JNI_FALSE;
    }
    const Plane light = plane_of(env, y, y_step, y_stride, width, height);
    const Plane blue = plane_of(env, u, uv_step, uv_stride, width / 2, height / 2), red = plane_of(env, v, uv_step, uv_stride, width / 2, height / 2);
    const int64_t pixels = int64_t{to_width} * to_height;
    if (!light.is_whole() || !blue.is_whole() || !red.is_whole() || env->GetArrayLength(into) < pixels * 3 / 2) {
        return JNI_FALSE;
    }
    const bool lies = turn == 90 || turn == 270;
    const double scale = std::min((lies ? height : width) / double(to_width), (lies ? width : height) / double(to_height));
    auto *out = static_cast<uint8_t *>(env->GetPrimitiveArrayCritical(into, nullptr));
    if (out == nullptr) {
        return JNI_FALSE;
    }
    fill(light, turn, scale, out, 1, to_width, to_height);
    fill(red, turn, scale, out + pixels, 2, to_width / 2, to_height / 2);
    fill(blue, turn, scale, out + pixels + 1, 2, to_width / 2, to_height / 2);
    env->ReleasePrimitiveArrayCritical(into, out, 0);
    return JNI_TRUE;
}
