#include <jni.h>
#include <stdlib.h>
#include "rnnoise.h"

/* RNNoise works on 480 samples (10 ms at 48 kHz, mono) at a time, as floats in the range of 16 bit samples. */

JNIEXPORT jlong JNICALL Java_com_metrowin_launcher_photos_video_VoiceSplit_nativeCreate(JNIEnv *env, jclass cls) {
    return (jlong)(intptr_t)rnnoise_create(NULL);
}

JNIEXPORT void JNICALL Java_com_metrowin_launcher_photos_video_VoiceSplit_nativeDestroy(JNIEnv *env, jclass cls, jlong handle) {
    if (handle != 0) rnnoise_destroy((DenoiseState *)(intptr_t)handle);
}

JNIEXPORT jint JNICALL Java_com_metrowin_launcher_photos_video_VoiceSplit_nativeFrameSize(JNIEnv *env, jclass cls) {
    return rnnoise_get_frame_size();
}

/* Denoises [count] whole frames of [in] into [out]; [vad] gets the voice probability (0 to 1) of each frame. */
JNIEXPORT void JNICALL Java_com_metrowin_launcher_photos_video_VoiceSplit_nativeProcess(JNIEnv *env, jclass cls, jlong handle, jfloatArray in, jfloatArray out, jfloatArray vad, jint count) {
    DenoiseState *st = (DenoiseState *)(intptr_t)handle;
    int frame = rnnoise_get_frame_size();
    jfloat *src = (*env)->GetFloatArrayElements(env, in, NULL);
    jfloat *dst = (*env)->GetFloatArrayElements(env, out, NULL);
    jfloat *p = (*env)->GetFloatArrayElements(env, vad, NULL);
    for (int i = 0; i < count; i++) p[i] = rnnoise_process_frame(st, dst + i * frame, src + i * frame);
    (*env)->ReleaseFloatArrayElements(env, in, src, JNI_ABORT);
    (*env)->ReleaseFloatArrayElements(env, out, dst, 0);
    (*env)->ReleaseFloatArrayElements(env, vad, p, 0);
}
