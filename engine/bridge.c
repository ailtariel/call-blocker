#include <jni.h>
#include "engine.h"

JNIEXPORT jint JNICALL Java_dev_callguard_Engine_match(
    JNIEnv *env, jobject self, jstring pattern, jstring number) {
    const char *p = (*env)->GetStringUTFChars(env, pattern, NULL);
    if (!p) return -1;
    const char *n = (*env)->GetStringUTFChars(env, number, NULL);
    int result = -1;
    if (n) {
        result = guard_match((const uint8_t *)p, (*env)->GetStringUTFLength(env, pattern),
                             (const uint8_t *)n, (*env)->GetStringUTFLength(env, number));
        if (blood_last_trap_code()) result = -1;
        (*env)->ReleaseStringUTFChars(env, number, n);
    }
    (*env)->ReleaseStringUTFChars(env, pattern, p);
    return result;
}

JNIEXPORT jint JNICALL Java_dev_callguard_Engine_decide(
    JNIEnv *env, jobject self, jboolean allow, jboolean deny, jboolean strict,
    jboolean flagged, jboolean online) {
    return guard_decide(allow, deny, strict, flagged, online);
}
