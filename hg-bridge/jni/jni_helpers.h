#ifndef HG_BRIDGE_JNI_HELPERS_H
#define HG_BRIDGE_JNI_HELPERS_H

#include <jni.h>

static inline const char* jni_get_utf_chars(JNIEnv* env, jstring s) {
    if (!env || !s) return NULL;
    return (*env)->GetStringUTFChars(env, s, NULL);
}

static inline void jni_release_utf_chars(JNIEnv* env, jstring s, const char* c) {
    if (env && s && c) {
        (*env)->ReleaseStringUTFChars(env, s, c);
    }
}

static inline jstring jni_new_string_utf(JNIEnv* env, const char* c) {
    if (!env) return NULL;
    return (*env)->NewStringUTF(env, c ? c : "");
}

#endif
