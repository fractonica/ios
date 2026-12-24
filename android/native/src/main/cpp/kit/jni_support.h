// What every function of the glue is made of: numbers, texts and arrays across JNI, and the refusal that becomes an
// exception.
#pragma once

#include <jni.h>

#include <algorithm>
#include <cstddef>
#include <cstdint>
#include <limits>
#include <optional>
#include <string>
#include <string_view>
#include <vector>

namespace kit {

/** Keeps what `refuse` needs. Called once, when the library is loaded. */
jint load(JavaVM *vm);

/** What a function returns when it has thrown: nothing of any type (the JVM does not look at it). */
struct Refusal {
    template <class T>
    operator T() const {
        return T{};
    }
};

/** Throws the kit's exception of a negative `frc_status_t`, unless one is already on its way. */
Refusal refuse(JNIEnv *env, int status);

/** `value` brought into what `T` can hold. */
template <class T>
T clamped(jlong value) {
    return static_cast<T>(
        std::clamp<jlong>(value, std::numeric_limits<T>::min(), std::numeric_limits<T>::max()));
}

/** `value`, or nothing when `T` cannot hold it. */
template <class T>
std::optional<T> exact(jlong value) {
    if (clamped<T>(value) != value) return std::nullopt;
    return static_cast<T>(value);
}

/** A string of the JVM from UTF-8. Not `NewStringUTF`, which reads the JVM's own variant of it. */
jstring string(JNIEnv *env, std::string_view utf8);

/** The text a function of the core writes: `(buffer, size) -> length`, or a negative status, which is thrown. */
template <class Write>
jstring text(JNIEnv *env, Write write) {
    char buffer[4096];  // The longest text there is, P with its factors, is 429 bytes.
    const int length = write(buffer, sizeof buffer);
    if (length < 0) return refuse(env, length);
    return string(env, {buffer, static_cast<size_t>(length)});
}

template <class... Values>
jlongArray longs(JNIEnv *env, Values... values) {
    const jlong raw[] = {static_cast<jlong>(values)...};
    const jlongArray array = env->NewLongArray(std::size(raw));
    if (array) env->SetLongArrayRegion(array, 0, std::size(raw), raw);
    return array;
}

template <class... Values>
jintArray ints(JNIEnv *env, Values... values) {
    const jint raw[] = {static_cast<jint>(values)...};
    const jintArray array = env->NewIntArray(std::size(raw));
    if (array) env->SetIntArrayRegion(array, 0, std::size(raw), raw);
    return array;
}

jlongArray array(JNIEnv *env, const std::vector<jlong> &values);
jintArray array(JNIEnv *env, const std::vector<jint> &values);
jfloatArray array(JNIEnv *env, const std::vector<jfloat> &values);

/** The bytes of a JVM array, as a C string. */
std::string bytes(JNIEnv *env, jbyteArray text);

}  // namespace kit

/** A function of `org.fractonica.kit.Native`. */
#define KIT(type, name, ...)                                              \
    extern "C" JNIEXPORT type JNICALL Java_org_fractonica_kit_Native_##name( \
        [[maybe_unused]] JNIEnv *env, jobject __VA_OPT__(, ) __VA_ARGS__)
