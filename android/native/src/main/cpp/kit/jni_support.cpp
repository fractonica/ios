#include "jni_support.h"

namespace kit {

static jclass native = nullptr;
static jmethodID refusal = nullptr;

jint load(JavaVM *vm) {
    JNIEnv *env = nullptr;
    if (vm->GetEnv(reinterpret_cast<void **>(&env), JNI_VERSION_1_6) != JNI_OK) return JNI_ERR;
    const jclass found = env->FindClass("org/fractonica/kit/Native");
    if (!found) return JNI_ERR;
    native = static_cast<jclass>(env->NewGlobalRef(found));
    refusal = env->GetStaticMethodID(native, "refusal", "(I)Ljava/lang/Throwable;");
    return refusal ? JNI_VERSION_1_6 : JNI_ERR;
}

Refusal refuse(JNIEnv *env, int status) {
    if (!env->ExceptionCheck()) {
        const auto thrown = static_cast<jthrowable>(env->CallStaticObjectMethod(native, refusal, static_cast<jint>(status)));
        if (thrown) env->Throw(thrown);
    }
    return {};
}

jstring string(JNIEnv *env, std::string_view utf8) {
    std::u16string units;
    units.reserve(utf8.size());
    for (size_t at = 0; at < utf8.size();) {
        const auto lead = static_cast<uint8_t>(utf8[at]);
        const size_t length = lead < 0x80 ? 1 : lead < 0xE0 ? 2 : lead < 0xF0 ? 3 : 4;
        if (at + length > utf8.size()) break;
        char32_t point = length == 1 ? lead : lead & (0x7F >> length);
        for (size_t next = 1; next < length; ++next) point = point << 6 | (static_cast<uint8_t>(utf8[at + next]) & 0x3F);
        at += length;
        if (point < 0x10000) {
            units.push_back(static_cast<char16_t>(point));
        } else {
            units.push_back(static_cast<char16_t>(0xD7C0 + (point >> 10)));
            units.push_back(static_cast<char16_t>(0xDC00 + (point & 0x3FF)));
        }
    }
    return env->NewString(reinterpret_cast<const jchar *>(units.data()), static_cast<jsize>(units.size()));
}

jlongArray array(JNIEnv *env, const std::vector<jlong> &values) {
    const auto size = static_cast<jsize>(values.size());
    const jlongArray made = env->NewLongArray(size);
    if (made) env->SetLongArrayRegion(made, 0, size, values.data());
    return made;
}

jintArray array(JNIEnv *env, const std::vector<jint> &values) {
    const auto size = static_cast<jsize>(values.size());
    const jintArray made = env->NewIntArray(size);
    if (made) env->SetIntArrayRegion(made, 0, size, values.data());
    return made;
}

jfloatArray array(JNIEnv *env, const std::vector<jfloat> &values) {
    const auto size = static_cast<jsize>(values.size());
    const jfloatArray made = env->NewFloatArray(size);
    if (made) env->SetFloatArrayRegion(made, 0, size, values.data());
    return made;
}

std::string bytes(JNIEnv *env, jbyteArray text) {
    std::string copy(static_cast<size_t>(env->GetArrayLength(text)), '\0');
    env->GetByteArrayRegion(text, 0, static_cast<jsize>(copy.size()), reinterpret_cast<jbyte *>(copy.data()));
    return copy;
}

}  // namespace kit

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *) { return kit::load(vm); }
