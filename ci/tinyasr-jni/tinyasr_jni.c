/* JNI bridge for com.sonhoang.pikpakreader.TinyAsr: Telegram's TinyASR (Rust, Apache-2.0) through its C API.
 * The app's own voice detector has already cut the line, so each call hears one whole line.
 * Text crosses JNI as UTF-8 byte arrays so no character is changed on the way. */
#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include "tinyasr.h"

static char *utf8(JNIEnv *env, jbyteArray a) {
    if (!a) return NULL;
    jsize n = (*env)->GetArrayLength(env, a);
    char *s = malloc((size_t) n + 1);
    if (!s) return NULL;
    if (n > 0) (*env)->GetByteArrayRegion(env, a, 0, n, (jbyte *) s);
    s[n] = 0;
    return s;
}

static void fail(JNIEnv *env, const char *why) {
    jclass c = (*env)->FindClass(env, "java/lang/IllegalStateException");
    if (c) (*env)->ThrowNew(env, c, why && *why ? why : "TinyASR");
}

JNIEXPORT jint JNICALL Java_com_sonhoang_pikpakreader_TinyAsr_nVersion(JNIEnv *env, jclass k) {
    (void) env; (void) k;
    return (jint) tinyasr_version();
}

JNIEXPORT jlong JNICALL Java_com_sonhoang_pikpakreader_TinyAsr_nOpen(JNIEnv *env, jclass k, jbyteArray jasr, jbyteArray jvad,
                                                                     jint threads) {
    (void) k;
    char err[256] = {0};
    char *asr = utf8(env, jasr), *vad = utf8(env, jvad);
    tinyasr_models *m = asr && vad ? tinyasr_load_file(asr, vad, err, sizeof err) : NULL;
    free(asr);
    free(vad);
    if (!m) { fail(env, err); return 0; }
    if (threads > 1) tinyasr_set_threads(m, (uint32_t) threads);
    return (jlong) (intptr_t) m;
}

/* The pieces heard, one JSON array per row. */
JNIEXPORT jbyteArray JNICALL Java_com_sonhoang_pikpakreader_TinyAsr_nHear(JNIEnv *env, jclass k, jlong h, jbyteArray jlang,
                                                                          jfloatArray jpcm, jbyteArray jnames) {
    (void) k;
    tinyasr_models *m = (tinyasr_models *) (intptr_t) h;
    if (!m || !jpcm) return NULL;
    char err[256] = {0};
    char *lang = utf8(env, jlang), *names = utf8(env, jnames);
    tinyasr_file *f = tinyasr_file_new(m, lang, 0, err, sizeof err);
    free(lang);
    if (!f) { free(names); fail(env, err); return NULL; }
    if (names && *names) tinyasr_file_set_context(f, names, NULL, NULL, 0);
    free(names);
    jsize n = (*env)->GetArrayLength(env, jpcm);
    jfloat *pcm = (*env)->GetFloatArrayElements(env, jpcm, NULL);
    if (!pcm) { tinyasr_file_free(f); return NULL; }
    tinyasr_file_push(f, pcm, (size_t) n);
    (*env)->ReleaseFloatArrayElements(env, jpcm, pcm, JNI_ABORT);
    tinyasr_file_finish(f);
    char *out = NULL;
    size_t len = 0;
    const char *p;
    while ((p = tinyasr_file_next(f)) != NULL) {
        size_t l = strlen(p);
        char *q = realloc(out, len + l + 1);
        if (!q) break;
        out = q;
        memcpy(out + len, p, l);
        len += l;
        out[len++] = '\n';
    }
    tinyasr_file_free(f);
    jbyteArray r = (*env)->NewByteArray(env, (jsize) len);
    if (r && len) (*env)->SetByteArrayRegion(env, r, 0, (jsize) len, (const jbyte *) out);
    free(out);
    return r;
}

JNIEXPORT void JNICALL Java_com_sonhoang_pikpakreader_TinyAsr_nFree(JNIEnv *env, jclass k, jlong h) {
    (void) env; (void) k;
    tinyasr_free((tinyasr_models *) (intptr_t) h);
}
