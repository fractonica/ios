// The firmware's node (devices, fr_embed/include/fr_node.h) for org.fractonica.node: Native.kt calls down, Relay.kt is
// called back. Built without exceptions, as the node is.
//
// The callbacks come on threads of the node's own. Each such thread is attached to the VM at its first word and detached by
// its own end; what a callback makes for the VM is let go before it returns, because such a thread never returns to Kotlin,
// which would do it. No callback waits: Relay only hands the word on.
#include <jni.h>
#include <pthread.h>

#include <cstdint>
#include <cstring>
#include <memory>
#include <string>
#include <vector>

#include "fr_node.h"

namespace {

JavaVM *g_vm = nullptr;
pthread_key_t g_attached;

/** The VM's word for this thread, which is attached if it is one of the node's; nullptr when the VM is ending. */
JNIEnv *env_here()
{
    JNIEnv *env = nullptr;
    if (g_vm->GetEnv(reinterpret_cast<void **>(&env), JNI_VERSION_1_6) == JNI_OK) {
        return env;
    }
    char name[] = "fr-node";
    JavaVMAttachArgs args{JNI_VERSION_1_6, name, nullptr};
#ifdef __ANDROID__
    const jint done = g_vm->AttachCurrentThreadAsDaemon(&env, &args);
#else
    const jint done = g_vm->AttachCurrentThreadAsDaemon(reinterpret_cast<void **>(&env), &args);
#endif
    if (done != JNI_OK) {
        return nullptr;
    }
    pthread_setspecific(g_attached, env);  // not null: its destructor runs when the thread ends
    return env;
}

/** The Kotlin side of one node: its Relay, and the functions of it. It outlives the node, which is ended before it. */
struct Relay {
    jobject object;
    jmethodID identify, link, log, camera, microphone, sensor, lamp, vibration, show, brightness;

    static Relay &of(void *ctx) { return *static_cast<Relay *>(ctx); }

    template <class... Args>
    void call(JNIEnv *env, jmethodID method, Args... args) const
    {
        env->CallVoidMethod(object, method, args...);
        if (env->ExceptionCheck()) {  // nobody above here could catch it
            env->ExceptionDescribe();
            env->ExceptionClear();
        }
    }
};

template <class... Args>
void tell(void *ctx, jmethodID Relay::*method, Args... args)
{
    if (JNIEnv *env = env_here()) {
        const Relay &relay = Relay::of(ctx);
        relay.call(env, relay.*method, args...);
    }
}

jbyteArray bytes_of(JNIEnv *env, const char *text)
{
    const auto length = static_cast<jsize>(std::strlen(text));
    jbyteArray bytes = env->NewByteArray(length);
    if (bytes != nullptr) {
        env->SetByteArrayRegion(bytes, 0, length, reinterpret_cast<const jbyte *>(text));
    }
    return bytes;
}

// What the node calls. fr_node_start() calls on_log on the caller's own thread, which is attached as it is.

void on_identify(void *ctx) { tell(ctx, &Relay::identify); }
void on_link(void *ctx, bool up) { tell(ctx, &Relay::link, static_cast<jboolean>(up)); }

void on_log(void *ctx, const char *line)
{
    JNIEnv *env = line != nullptr ? env_here() : nullptr;
    if (env == nullptr || env->PushLocalFrame(1) != JNI_OK) {
        return;
    }
    if (jbyteArray text = bytes_of(env, line)) {
        Relay::of(ctx).call(env, Relay::of(ctx).log, text);
    }
    env->PopLocalFrame(nullptr);
}

void on_camera(void *ctx, size_t number, const fr_node_camera_wish *w)
{
    tell(ctx, &Relay::camera, static_cast<jint>(number), static_cast<jboolean>(w->running), static_cast<jint>(w->long_side),
         static_cast<jint>(w->short_side), static_cast<jint>(w->quality), static_cast<jint>(w->max_fps));
}
void on_microphone(void *ctx, size_t number, uint32_t hz)
{
    tell(ctx, &Relay::microphone, static_cast<jint>(number), static_cast<jint>(hz));
}
void on_sensor(void *ctx, size_t number, const fr_node_sensor_wish *w)
{
    tell(ctx, &Relay::sensor, static_cast<jint>(number), static_cast<jboolean>(w->streaming), static_cast<jint>(w->rate_hz));
}
void on_lamp(void *ctx, size_t number, uint8_t brightness)
{
    tell(ctx, &Relay::lamp, static_cast<jint>(number), static_cast<jint>(brightness));
}
void on_vibration(void *ctx, size_t number, uint8_t level, uint32_t ms)
{
    tell(ctx, &Relay::vibration, static_cast<jint>(number), static_cast<jint>(level), static_cast<jint>(ms));
}
void on_brightness(void *ctx, size_t number, uint8_t level)
{
    tell(ctx, &Relay::brightness, static_cast<jint>(number), static_cast<jint>(level));
}

void on_show(void *ctx, size_t number, const fr_node_show *s)
{
    JNIEnv *env = env_here();
    if (env == nullptr || env->PushLocalFrame(2) != JNI_OK) {
        return;
    }
    jbyteArray text = bytes_of(env, s->text);
    jbyteArray emoji = text != nullptr ? bytes_of(env, s->emoji) : nullptr;
    if (emoji != nullptr) {
        Relay::of(ctx).call(env, Relay::of(ctx).show, static_cast<jint>(number), static_cast<jint>(s->ref), static_cast<jint>(s->what), text,
                            static_cast<jint>(s->color), emoji, static_cast<jint>(s->for_ms), static_cast<jint>(s->show_id));
    }
    env->PopLocalFrame(nullptr);
}

/** A node and the relay it calls: what Kotlin has the pointer of. */
struct Held {
    fr_node *node = nullptr;
    Relay relay{};
};

fr_node *node_of(jlong held) { return reinterpret_cast<Held *>(held)->node; }

/** A text of Kotlin's, which ends with a zero (Native.c). The node copies what it keeps. */
std::string text_of(JNIEnv *env, jbyteArray bytes)
{
    if (bytes == nullptr) {
        return {};
    }
    std::string text(static_cast<size_t>(env->GetArrayLength(bytes)), '\0');
    env->GetByteArrayRegion(bytes, 0, static_cast<jsize>(text.size()), reinterpret_cast<jbyte *>(text.data()));
    return text;
}

std::vector<std::string> texts_of(JNIEnv *env, jobjectArray list)
{
    std::vector<std::string> texts(static_cast<size_t>(env->GetArrayLength(list)));
    for (size_t i = 0; i < texts.size(); ++i) {
        auto one = static_cast<jbyteArray>(env->GetObjectArrayElement(list, static_cast<jsize>(i)));
        texts[i] = text_of(env, one);
        env->DeleteLocalRef(one);
    }
    return texts;
}

std::vector<jint> numbers_of(JNIEnv *env, jintArray list)
{
    std::vector<jint> numbers(static_cast<size_t>(env->GetArrayLength(list)));
    env->GetIntArrayRegion(list, 0, static_cast<jsize>(numbers.size()), numbers.data());
    return numbers;
}

void find_functions(JNIEnv *env, jobject object, Relay &relay)
{
    jclass type = env->GetObjectClass(object);
    relay.identify = env->GetMethodID(type, "identify", "()V");
    relay.link = env->GetMethodID(type, "link", "(Z)V");
    relay.log = env->GetMethodID(type, "log", "([B)V");
    relay.camera = env->GetMethodID(type, "camera", "(IZIIII)V");
    relay.microphone = env->GetMethodID(type, "microphone", "(II)V");
    relay.sensor = env->GetMethodID(type, "sensor", "(IZI)V");
    relay.lamp = env->GetMethodID(type, "lamp", "(II)V");
    relay.vibration = env->GetMethodID(type, "vibration", "(III)V");
    relay.show = env->GetMethodID(type, "show", "(III[BI[BII)V");
    relay.brightness = env->GetMethodID(type, "brightness", "(II)V");
    env->DeleteLocalRef(type);
}

constexpr size_t kFields = 6;  // Native.INSTRUMENT_FIELDS

/** The table as fr_node_start() reads it. `f` is what Native.instrumentFields wrote; `channels` the next sensor's, moved on. */
fr_node_instrument instrument_of(const jint *f, const char *name, const fr_node_channel *&channels)
{
    fr_node_instrument in{};
    in.kind = static_cast<fr_node_kind>(f[0]);
    in.access = static_cast<fr_node_access>(f[1]);
    in.name = name;
    switch (in.kind) {
    case FR_NODE_CAMERA:
        in.size = static_cast<fr_node_size>(f[2]);
        in.max_size = static_cast<fr_node_size>(f[3]);
        break;
    case FR_NODE_MICROPHONE:
        in.sample_hz = static_cast<uint32_t>(f[2]);
        in.max_sample_hz = static_cast<uint32_t>(f[3]);
        break;
    case FR_NODE_SENSOR:
        in.max_rate_hz = static_cast<uint16_t>(f[2]);
        in.rate_hz = static_cast<uint16_t>(f[3]);
        in.quiet = f[4] != 0;
        in.channels = channels;
        in.channel_count = static_cast<size_t>(f[5]);
        channels += in.channel_count;
        break;
    case FR_NODE_SCREEN:
        in.width = static_cast<uint16_t>(f[2]);
        in.height = static_cast<uint16_t>(f[3]);
        break;
    case FR_NODE_BUTTON:
    case FR_NODE_LAMP:
    case FR_NODE_VIBRATION:
        break;
    }
    return in;
}

}  // namespace

#define FR_NATIVE(type, name) extern "C" JNIEXPORT type JNICALL Java_org_fractonica_node_Native_##name

FR_NATIVE(jlong, start)(JNIEnv *env, jobject, jobject relay, jbyteArray folder, jbyteArray device_id, jbyteArray board, jbyteArray profile,
                        jbyteArray version, jbyteArray alias, jbyteArray hub, jbyteArray hub_ip, jintArray numbers, jobjectArray names,
                        jintArray instruments, jobjectArray channel_names, jintArray quantities)
{
    // Starts come one after the other (Engine's queue).
    if (g_vm == nullptr) {
        JavaVM *vm = nullptr;
        if (env->GetJavaVM(&vm) != JNI_OK || pthread_key_create(&g_attached, [](void *) { g_vm->DetachCurrentThread(); }) != 0) {
            return 0;
        }
        g_vm = vm;
    }
    auto held = std::make_unique<Held>();
    find_functions(env, relay, held->relay);
    if (env->ExceptionCheck()) {
        return 0;  // thrown when this returns: Relay.kt and this file do not fit
    }
    held->relay.object = env->NewGlobalRef(relay);

    const std::string dir = text_of(env, folder), id = text_of(env, device_id), on = text_of(env, board), app = text_of(env, profile),
                      number = text_of(env, version), name = text_of(env, alias), host = text_of(env, hub), ip = text_of(env, hub_ip);
    const std::vector<jint> n = numbers_of(env, numbers), fields = numbers_of(env, instruments), kinds = numbers_of(env, quantities);
    const std::vector<std::string> its_names = texts_of(env, names), channels_names = texts_of(env, channel_names);

    std::vector<fr_node_channel> channels(kinds.size());
    for (size_t i = 0; i < channels.size(); ++i) {
        channels[i] = {channels_names[i].c_str(), static_cast<fr_node_quantity>(kinds[i])};
    }
    std::vector<fr_node_instrument> table(its_names.size());
    const fr_node_channel *next = channels.data();
    for (size_t i = 0; i < table.size(); ++i) {
        table[i] = instrument_of(&fields[i * kFields], its_names[i].c_str(), next);
    }

    fr_node_config c{};
    c.data_dir = dir.c_str();
    c.device_id = id.c_str();
    c.board = on.c_str();
    c.profile = app.c_str();
    c.version = number.c_str();
    c.addr = static_cast<uint16_t>(n[0]);
    c.net = static_cast<uint16_t>(n[1]);
    c.alias = name.c_str();
    c.alias_rev = static_cast<uint32_t>(n[2]);
    c.epoch_floor = static_cast<uint16_t>(n[3]);
    c.hub = host.c_str();
    c.hub_ip = hub_ip != nullptr ? ip.c_str() : nullptr;
    c.http_port = static_cast<uint16_t>(n[4]);
    c.has_battery = n[5] >= 0;
    c.battery_percent = static_cast<uint8_t>(c.has_battery ? n[5] : 0);
    c.battery_charger = static_cast<fr_node_charger>(n[6]);
    c.ctx = &held->relay;
    c.on_identify = on_identify;
    c.on_link = on_link;
    c.on_log = on_log;
    c.instruments = table.empty() ? nullptr : table.data();
    c.instrument_count = table.size();
    c.on_camera = on_camera;
    c.on_microphone = on_microphone;
    c.on_sensor = on_sensor;
    c.on_lamp = on_lamp;
    c.on_vibration = on_vibration;
    c.on_show = on_show;
    c.on_brightness = on_brightness;
    held->node = fr_node_start(&c);
    if (held->node == nullptr) {
        env->DeleteGlobalRef(held->relay.object);
        return 0;
    }
    return reinterpret_cast<jlong>(held.release());
}

FR_NATIVE(void, stop)(JNIEnv *env, jobject, jlong node, jint why)
{
    const std::unique_ptr<Held> held(reinterpret_cast<Held *>(node));
    fr_node_stop(held->node, static_cast<fr_node_bye>(why));  // its threads have ended, and are detached, when this returns
    env->DeleteGlobalRef(held->relay.object);
}

FR_NATIVE(void, setBattery)(JNIEnv *, jobject, jlong node, jint percent, jint charger)
{
    fr_node_set_battery(node_of(node), static_cast<uint8_t>(percent), static_cast<fr_node_charger>(charger));
}

// A picture and a block of sound are read where they lie: the node copies them, and waits for nothing meanwhile that waits
// for the VM. A sample is a few numbers, and what takes it does more with them, so it is copied here first.

FR_NATIVE(jboolean, givePicture)(JNIEnv *env, jobject, jlong node, jint instrument, jbyteArray jpeg, jint length, jint age_us)
{
    void *bytes = env->GetPrimitiveArrayCritical(jpeg, nullptr);
    if (bytes == nullptr) {
        return JNI_FALSE;
    }
    const bool taken = fr_node_give_picture(node_of(node), static_cast<size_t>(instrument), static_cast<const uint8_t *>(bytes),
                                            static_cast<size_t>(length), static_cast<uint32_t>(age_us));
    env->ReleasePrimitiveArrayCritical(jpeg, bytes, JNI_ABORT);
    return static_cast<jboolean>(taken);
}

FR_NATIVE(jboolean, giveSound)(JNIEnv *env, jobject, jlong node, jint instrument, jshortArray samples, jint count)
{
    void *sound = env->GetPrimitiveArrayCritical(samples, nullptr);
    if (sound == nullptr) {
        return JNI_FALSE;
    }
    const bool taken =
        fr_node_give_sound(node_of(node), static_cast<size_t>(instrument), static_cast<const int16_t *>(sound), static_cast<size_t>(count));
    env->ReleasePrimitiveArrayCritical(samples, sound, JNI_ABORT);
    return static_cast<jboolean>(taken);
}

FR_NATIVE(jboolean, giveSample)(JNIEnv *env, jobject, jlong node, jint instrument, jintArray values, jint age_us)
{
    constexpr jsize kMost = 16;  // a sensor's channels at the most
    const jsize count = env->GetArrayLength(values);
    if (count > kMost) {
        return JNI_FALSE;
    }
    jint sample[kMost];
    env->GetIntArrayRegion(values, 0, count, sample);
    return static_cast<jboolean>(
        fr_node_give_sample(node_of(node), static_cast<size_t>(instrument), sample, static_cast<size_t>(count), static_cast<uint32_t>(age_us)));
}

FR_NATIVE(void, setPressed)(JNIEnv *, jobject, jlong node, jint instrument, jboolean down)
{
    fr_node_set_pressed(node_of(node), static_cast<size_t>(instrument), down == JNI_TRUE);
}

FR_NATIVE(void, setAccess)(JNIEnv *, jobject, jlong node, jint instrument, jint access)
{
    fr_node_set_access(node_of(node), static_cast<size_t>(instrument), static_cast<fr_node_access>(access));
}

FR_NATIVE(void, stopStream)(JNIEnv *, jobject, jlong node, jint instrument)
{
    fr_node_stop_stream(node_of(node), static_cast<size_t>(instrument));
}

FR_NATIVE(void, setHot)(JNIEnv *, jobject, jlong node, jboolean hot) { fr_node_set_hot(node_of(node), hot == JNI_TRUE); }

FR_NATIVE(void, showed)(JNIEnv *, jobject, jlong node, jint instrument, jint ref, jint how)
{
    fr_node_showed(node_of(node), static_cast<size_t>(instrument), static_cast<uint32_t>(ref), static_cast<fr_node_showed_how>(how));
}

FR_NATIVE(void, setShowing)(JNIEnv *env, jobject, jlong node, jint instrument, jint what, jbyteArray words)
{
    const std::string text = text_of(env, words);
    fr_node_set_showing(node_of(node), static_cast<size_t>(instrument), static_cast<fr_node_show_what>(what),
                        words != nullptr ? text.c_str() : nullptr);
}
