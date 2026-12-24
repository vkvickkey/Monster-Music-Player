#include <jni.h>
#include "resampler.h"

extern "C"
JNIEXPORT jlong JNICALL
Java_com_madmax_player_engine_audio_NativeResampler_nativeCreate(
        JNIEnv *env, jobject thiz,
        jint srcRate, jint dstRate,
        jint channels, jint quality, jfloat cutoff, jint type) {
    return reinterpret_cast<jlong>(createResampler(type, srcRate, dstRate, channels, quality, cutoff));
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_madmax_player_engine_audio_NativeResampler_00024Companion_nativeTypeAvailable(
        JNIEnv *env, jobject thiz, jint type) {
    return resamplerTypeAvailable(type) ? JNI_TRUE : JNI_FALSE;
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_madmax_player_engine_audio_NativeResampler_nativeProcess(
        JNIEnv *env, jobject thiz,
        jlong handle,
        jfloatArray input,
        jint inFrames,
        jfloatArray output,
        jint outOffsetFloats,
        jint maxOutFrames,
        jfloat gain) {
    if (handle == 0 || input == nullptr || output == nullptr) return 0;
    auto *resampler = reinterpret_cast<Resampler *>(handle);

    const jlong channels = resampler->channelCount();
    if (inFrames <= 0 || maxOutFrames <= 0 || outOffsetFloats < 0) return 0;
    if ((jlong) env->GetArrayLength(input) < inFrames * channels) return 0;
    if ((jlong) env->GetArrayLength(output) < outOffsetFloats + maxOutFrames * channels) return 0;

    // Critical access avoids copying the (potentially large) arrays on the audio thread.
    auto *inPtr = static_cast<jfloat *>(env->GetPrimitiveArrayCritical(input, nullptr));
    if (inPtr == nullptr) return 0;
    auto *outPtr = static_cast<jfloat *>(env->GetPrimitiveArrayCritical(output, nullptr));
    if (outPtr == nullptr) {
        env->ReleasePrimitiveArrayCritical(input, inPtr, JNI_ABORT);
        return 0;
    }

    int framesWritten = resampler->process(
            inPtr, inFrames, outPtr + outOffsetFloats, maxOutFrames, gain);

    env->ReleasePrimitiveArrayCritical(output, outPtr, 0);
    env->ReleasePrimitiveArrayCritical(input, inPtr, JNI_ABORT);

    return framesWritten;
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_madmax_player_engine_audio_NativeResampler_nativeMaxOutputFrames(
        JNIEnv *env, jobject thiz,
        jlong handle,
        jint inFrames) {
    if (handle == 0) return 0;
    return reinterpret_cast<Resampler *>(handle)->maxOutputFrames(inFrames);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_audio_NativeResampler_nativeReset(
        JNIEnv *env, jobject thiz,
        jlong handle) {
    if (handle != 0) {
        reinterpret_cast<Resampler *>(handle)->reset();
    }
}

extern "C"
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_audio_NativeResampler_nativeDestroy(
        JNIEnv *env, jobject thiz,
        jlong handle) {
    if (handle != 0) {
        delete reinterpret_cast<Resampler *>(handle);
    }
}
