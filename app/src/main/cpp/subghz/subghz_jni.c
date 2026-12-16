/* JNI for the native Sub-GHz decoder (NativeDecode.kt). libfoxdecode. #264 native parity. */
#include <jni.h>
#include <stdlib.h>
char* foxdecode_raw(const char* txt);
JNIEXPORT jstring JNICALL
Java_com_foxfw_companion_NativeDecode_decodeRaw(JNIEnv* env, jobject thiz, jstring sub) {
    (void)thiz;
    const char* s = (*env)->GetStringUTFChars(env, sub, 0);
    char* j = foxdecode_raw(s ? s : "");
    if(s) (*env)->ReleaseStringUTFChars(env, sub, s);
    jstring out = (*env)->NewStringUTF(env, j ? j : "[]");
    free(j);
    return out;
}

char* foxencode_raw(const char* txt);
JNIEXPORT jstring JNICALL
Java_com_foxfw_companion_NativeDecode_encodeRaw(JNIEnv* env, jobject thiz, jstring sub) {
    (void)thiz;
    const char* s = (*env)->GetStringUTFChars(env, sub, 0);
    char* j = foxencode_raw(s ? s : "");
    if(s) (*env)->ReleaseStringUTFChars(env, sub, s);
    jstring out = (*env)->NewStringUTF(env, j ? j : "");
    free(j);
    return out;
}

char* foxforge_raw_ex(const char* txt, int btn, long cnt);
JNIEXPORT jstring JNICALL
Java_com_foxfw_companion_NativeDecode_forgeRaw(JNIEnv* env, jobject thiz, jstring sub, jint btn, jlong cnt) {
    (void)thiz;
    const char* s = (*env)->GetStringUTFChars(env, sub, 0);
    char* j = foxforge_raw_ex(s ? s : "", (int)btn, (long)cnt);
    if(s) (*env)->ReleaseStringUTFChars(env, sub, s);
    jstring out = (*env)->NewStringUTF(env, j ? j : "");
    free(j);
    return out;
}

char* foxkind(const char* name);
JNIEXPORT jstring JNICALL
Java_com_foxfw_companion_NativeDecode_kindOf(JNIEnv* env, jobject thiz, jstring nm) {
    (void)thiz;
    const char* s = (*env)->GetStringUTFChars(env, nm, 0);
    char* k = foxkind(s ? s : "");
    if(s) (*env)->ReleaseStringUTFChars(env, nm, s);
    jstring out = (*env)->NewStringUTF(env, k ? k : "");
    free(k);
    return out;
}

void fx_set_ext_root(const char* p);
JNIEXPORT void JNICALL
Java_com_foxfw_companion_NativeDecode_setExtRoot(JNIEnv* env, jobject thiz, jstring path) {
    (void)thiz;
    const char* s = (*env)->GetStringUTFChars(env, path, 0);
    fx_set_ext_root(s ? s : "");
    if(s) (*env)->ReleaseStringUTFChars(env, path, s);
}
char* foxbtnlabels(const char* name);
JNIEXPORT jstring JNICALL
Java_com_foxfw_companion_NativeDecode_btnLabels(JNIEnv* env, jobject thiz, jstring nm) {
    (void)thiz;
    const char* s = (*env)->GetStringUTFChars(env, nm, 0);
    char* j = foxbtnlabels(s ? s : "");
    if(s) (*env)->ReleaseStringUTFChars(env, nm, s);
    jstring out = (*env)->NewStringUTF(env, j ? j : "[]");
    free(j);
    return out;
}
