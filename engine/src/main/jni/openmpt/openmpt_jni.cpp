// MadMax tracker-module player: a thin JNI bridge to libopenmpt's public C API
// (libopenmpt is BSD-3-Clause, by the OpenMPT developers; see NOTICE and README.madmax.md).
//
// The Kotlin side is com.madmax.player.core.openmpt.OpenMptNative. One handle = one loaded
// module. Nothing here runs on the audio output thread: Media3's loading thread renders the
// module into PCM, which then goes through MadMax's normal chain like any decoded file.

#include <jni.h>
#include <android/log.h>
#include <libopenmpt/libopenmpt.h>

#include <cstdint>
#include <cstring>
#include <new>
#include <vector>

#define LOG_TAG "MadMaxOpenMpt"
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)

namespace {

struct Module {
    openmpt_module *mod = nullptr;
    std::vector<float> scratch;   ///< Interleaved stereo; grown on the loading thread only.
};

Module *fromHandle(jlong handle) { return reinterpret_cast<Module *>(handle); }

jstring takeString(JNIEnv *env, const char *s) {
    if (s == nullptr) return nullptr;
    jstring out = (s[0] != '\0') ? env->NewStringUTF(s) : nullptr;
    openmpt_free_string(s);
    return out;
}

} // namespace

extern "C" {

/** Loads a module from its whole file. Returns 0 when libopenmpt can't open it. Static: [thiz] is the class. */
JNIEXPORT jlong JNICALL
Java_com_madmax_player_core_openmpt_OpenMptNative_nativeOpen(
        JNIEnv *env, jobject /*thiz*/, jbyteArray data) {
    if (data == nullptr) return 0;
    const jsize size = env->GetArrayLength(data);
    if (size <= 0) return 0;
    jbyte *bytes = env->GetByteArrayElements(data, nullptr);
    if (bytes == nullptr) return 0;
    int error = 0;
    const char *message = nullptr;
    openmpt_module *mod = openmpt_module_create_from_memory2(
            bytes, static_cast<size_t>(size), openmpt_log_func_silent, nullptr,
            nullptr, nullptr, &error, &message, nullptr);
    env->ReleaseByteArrayElements(data, bytes, JNI_ABORT);
    if (mod == nullptr) {
        LOGW("libopenmpt could not open the module (error %d: %s)", error, message ? message : "");
        if (message) openmpt_free_string(message);
        return 0;
    }
    if (message) openmpt_free_string(message);
    // The main song (subsong 0), played once; hidden subsongs are not appended.
    openmpt_module_select_subsong(mod, 0);
    openmpt_module_set_repeat_count(mod, 0);
    auto *m = new (std::nothrow) Module();
    if (m == nullptr) {
        openmpt_module_destroy(mod);
        return 0;
    }
    m->mod = mod;
    return reinterpret_cast<jlong>(m);
}

JNIEXPORT void JNICALL
Java_com_madmax_player_core_openmpt_OpenMptNative_nativeClose(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {
    Module *m = fromHandle(handle);
    if (m == nullptr) return;
    if (m->mod) openmpt_module_destroy(m->mod);
    delete m;
}

/**
 * Renders up to [frames] stereo frames at [rate] Hz into [out] (interleaved float, full scale
 * ±1). Returns the frames written; 0 means the song has ended.
 */
JNIEXPORT jint JNICALL
Java_com_madmax_player_core_openmpt_OpenMptNative_nativeRead(
        JNIEnv *env, jobject /*thiz*/, jlong handle, jint rate, jfloatArray out, jint frames) {
    Module *m = fromHandle(handle);
    if (m == nullptr || m->mod == nullptr || out == nullptr || frames <= 0) return 0;
    const jsize capacity = env->GetArrayLength(out) / 2;
    const jint n = frames < capacity ? frames : capacity;
    if (n <= 0) return 0;
    if (m->scratch.size() < static_cast<size_t>(n) * 2) m->scratch.resize(static_cast<size_t>(n) * 2);
    const size_t got = openmpt_module_read_interleaved_float_stereo(
            m->mod, rate, static_cast<size_t>(n), m->scratch.data());
    if (got > 0) env->SetFloatArrayRegion(out, 0, static_cast<jsize>(got * 2), m->scratch.data());
    return static_cast<jint>(got);
}

/** Length of the main song in milliseconds, or 0 when unknown. */
JNIEXPORT jlong JNICALL
Java_com_madmax_player_core_openmpt_OpenMptNative_nativeDurationMs(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {
    Module *m = fromHandle(handle);
    if (m == nullptr || m->mod == nullptr) return 0;
    const double s = openmpt_module_get_duration_seconds(m->mod);
    return s > 0.0 ? static_cast<jlong>(s * 1000.0 + 0.5) : 0;
}

/** Moves to [ms]; returns the position libopenmpt really moved to, in milliseconds. */
JNIEXPORT jlong JNICALL
Java_com_madmax_player_core_openmpt_OpenMptNative_nativeSeekMs(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle, jlong ms) {
    Module *m = fromHandle(handle);
    if (m == nullptr || m->mod == nullptr) return 0;
    const double s = openmpt_module_set_position_seconds(m->mod, static_cast<double>(ms) / 1000.0);
    return s > 0.0 ? static_cast<jlong>(s * 1000.0 + 0.5) : 0;
}

/** A metadata field ("type", "type_long", "title", "artist", "tracker", ...), or null. */
JNIEXPORT jstring JNICALL
Java_com_madmax_player_core_openmpt_OpenMptNative_nativeMetadata(
        JNIEnv *env, jobject /*thiz*/, jlong handle, jstring key) {
    Module *m = fromHandle(handle);
    if (m == nullptr || m->mod == nullptr || key == nullptr) return nullptr;
    const char *k = env->GetStringUTFChars(key, nullptr);
    if (k == nullptr) return nullptr;
    const char *value = openmpt_module_get_metadata(m->mod, k);
    env->ReleaseStringUTFChars(key, k);
    return takeString(env, value);
}

/** Channels the module uses (tracker channels, not output channels). */
JNIEXPORT jint JNICALL
Java_com_madmax_player_core_openmpt_OpenMptNative_nativeNumChannels(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {
    Module *m = fromHandle(handle);
    if (m == nullptr || m->mod == nullptr) return 0;
    return openmpt_module_get_num_channels(m->mod);
}

/**
 * Checks the start of a file: 1 = a module libopenmpt can play, 0 = not one, −1 = needs more
 * bytes. [fileSize] is the whole file's size, or −1 when unknown.
 */
JNIEXPORT jint JNICALL
Java_com_madmax_player_core_openmpt_OpenMptNative_nativeProbe(
        JNIEnv *env, jobject /*thiz*/, jbyteArray header, jlong fileSize) {
    if (header == nullptr) return 0;
    const jsize size = env->GetArrayLength(header);
    jbyte *bytes = env->GetByteArrayElements(header, nullptr);
    if (bytes == nullptr) return 0;
    int error = 0;
    const char *message = nullptr;
    // libopenmpt.h: with the size unknown, use the _without_filesize variant (never guess it).
    const int r = fileSize > 0
            ? openmpt_probe_file_header(
                    OPENMPT_PROBE_FILE_HEADER_FLAGS_DEFAULT, bytes, static_cast<size_t>(size),
                    static_cast<uint64_t>(fileSize),
                    openmpt_log_func_silent, nullptr, nullptr, nullptr, &error, &message)
            : openmpt_probe_file_header_without_filesize(
                    OPENMPT_PROBE_FILE_HEADER_FLAGS_DEFAULT, bytes, static_cast<size_t>(size),
                    openmpt_log_func_silent, nullptr, nullptr, nullptr, &error, &message);
    env->ReleaseByteArrayElements(header, bytes, JNI_ABORT);
    if (message) openmpt_free_string(message);
    if (r == OPENMPT_PROBE_FILE_HEADER_RESULT_SUCCESS) return 1;
    if (r == OPENMPT_PROBE_FILE_HEADER_RESULT_WANTMOREDATA) return -1;
    return 0;
}

/** Header bytes libopenmpt recommends for [nativeProbe]. */
JNIEXPORT jint JNICALL
Java_com_madmax_player_core_openmpt_OpenMptNative_nativeProbeSize(
        JNIEnv * /*env*/, jobject /*thiz*/) {
    return static_cast<jint>(openmpt_probe_file_header_get_recommended_size());
}

/** libopenmpt's version string, for Audio Info and the log. */
JNIEXPORT jstring JNICALL
Java_com_madmax_player_core_openmpt_OpenMptNative_nativeVersion(
        JNIEnv *env, jobject /*thiz*/) {
    return takeString(env, openmpt_get_string("library_version"));
}

} // extern "C"
