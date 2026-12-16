// JNI bridge to the vendored onyx MIFARE-Classic crypto: mfkey32 (2-nonce) + darkside recovery.
// The solvers are the proven, board-independent onyx sources (crapto1 + darkside + mfkey32_lowmem).
#include <jni.h>
#include <cstdint>
#include <cstring>
#include "signal/mfkey32_lowmem.h"
#include "signal/darkside.h"
#include "signal/fm11rf08s.h"
#include "signal/darkside_fox.h"

extern "C" {

// mfkey32: two reader auths on the same sector key -> 48-bit key, or -1 if none.
JNIEXPORT jlong JNICALL
Java_com_foxfw_companion_ChamCrypto_mfkey32(JNIEnv*, jobject,
        jint uid, jint nt0, jint nr0, jint ar0, jint nt1, jint nr1, jint ar1) {
    uint64_t key = 0;
    bool ok = onyx::mfkey32_recover_lowmem(
        (uint32_t)uid, (uint32_t)nt0, (uint32_t)nr0, (uint32_t)ar0,
        (uint32_t)nt1, (uint32_t)nr1, (uint32_t)ar1, &key, nullptr);
    return ok ? (jlong)key : (jlong)-1;
}

// darkside: nrounds of acquire data -> up to 32 candidate 48-bit keys (caller validates each).
// par/ks are each nrounds*8 bytes (row-major: round r, nt_diff d at index r*8+d).
JNIEXPORT jlongArray JNICALL
Java_com_foxfw_companion_ChamCrypto_darkside(JNIEnv* env, jobject,
        jintArray juid, jintArray jnt, jintArray jnr, jintArray jar,
        jbyteArray jpar, jbyteArray jks, jint nrounds) {
    if (nrounds <= 0 || nrounds > 16) return nullptr;
    jint *uid = env->GetIntArrayElements(juid, nullptr);
    jint *nt  = env->GetIntArrayElements(jnt, nullptr);
    jint *nr  = env->GetIntArrayElements(jnr, nullptr);
    jint *ar  = env->GetIntArrayElements(jar, nullptr);
    jbyte *par = env->GetByteArrayElements(jpar, nullptr);
    jbyte *ks  = env->GetByteArrayElements(jks, nullptr);

    onyx::ChDarksideRound rounds[16];
    for (int r = 0; r < nrounds; ++r) {
        rounds[r].uid = (uint32_t)uid[r];
        rounds[r].nt  = (uint32_t)nt[r];
        rounds[r].nr  = (uint32_t)nr[r];
        rounds[r].ar  = (uint32_t)ar[r];
        for (int d = 0; d < 8; ++d) {
            rounds[r].par[d] = (uint8_t)par[r * 8 + d];
            rounds[r].ks[d]  = (uint8_t)ks[r * 8 + d];
        }
    }
    uint64_t keys[32];
    int n = onyx::darkside_recover(rounds, nrounds, keys, 32);

    env->ReleaseIntArrayElements(juid, uid, JNI_ABORT);
    env->ReleaseIntArrayElements(jnt, nt, JNI_ABORT);
    env->ReleaseIntArrayElements(jnr, nr, JNI_ABORT);
    env->ReleaseIntArrayElements(jar, ar, JNI_ABORT);
    env->ReleaseByteArrayElements(jpar, par, JNI_ABORT);
    env->ReleaseByteArrayElements(jks, ks, JNI_ABORT);

    if (n <= 0) return env->NewLongArray(0);
    jlongArray out = env->NewLongArray(n);
    jlong tmp[32];
    for (int i = 0; i < n && i < 32; ++i) tmp[i] = (jlong)keys[i];
    env->SetLongArrayRegion(out, 0, n, tmp);
    return out;
}


// fm11rf08s: per-sector static-encrypted-nonce captures (nt, nt_enc, par_err) for ONE uid and
// ONE key type -> 48-bit keys reused across >= threshold sectors. nt/ntenc/par are parallel,
// one entry per sector (empty sectors: nt==0 && ntenc==0, skipped).
JNIEXPORT jlongArray JNICALL
Java_com_foxfw_companion_ChamCrypto_fm11rf08s(JNIEnv* env, jobject,
        jint juid, jintArray jnt, jintArray jntenc, jintArray jpar, jint threshold) {
    jsize count = env->GetArrayLength(jnt);
    if (count <= 0 || count > 40) return env->NewLongArray(0);
    if (env->GetArrayLength(jntenc) != count || env->GetArrayLength(jpar) != count)
        return env->NewLongArray(0);
    jint* nt    = env->GetIntArrayElements(jnt, nullptr);
    jint* ntenc = env->GetIntArrayElements(jntenc, nullptr);
    jint* par   = env->GetIntArrayElements(jpar, nullptr);

    onyx::Fm11Nonce nonces[40];
    for (jsize i = 0; i < count; ++i) {
        nonces[i].nt      = (uint32_t)nt[i];
        nonces[i].nt_enc  = (uint32_t)ntenc[i];
        nonces[i].par_err = (uint8_t)par[i];
    }
    uint64_t keys[16];
    int n = onyx::fm11rf08s_recover((uint32_t)juid, nonces, (int)count, (int)threshold, keys, 16);

    env->ReleaseIntArrayElements(jnt, nt, JNI_ABORT);
    env->ReleaseIntArrayElements(jntenc, ntenc, JNI_ABORT);
    env->ReleaseIntArrayElements(jpar, par, JNI_ABORT);

    if (n <= 0) return env->NewLongArray(0);
    jlongArray out = env->NewLongArray(n);
    jlong tmp[16];
    for (int i = 0; i < n && i < 16; ++i) tmp[i] = (jlong)keys[i];
    env->SetLongArrayRegion(out, 0, n, tmp);
    return out;
}

// darksideFox: one Flipper `foxnfc darkside` capture (uid, nt, nr-prefix, 8 packed parity
// bytes, 8 packed keystream nibbles) -> candidate 48-bit keys (validate each on the card).
JNIEXPORT jlongArray JNICALL
Java_com_foxfw_companion_ChamCrypto_darksideFox(JNIEnv* env, jobject,
        jint uid, jint nt, jint nr, jlong parInfo, jlong ksInfo) {
    uint64_t keys[64];
    int n = onyx::darkside_recover_fox((uint32_t)uid, (uint32_t)nt, (uint32_t)nr,
                                       (uint64_t)parInfo, (uint64_t)ksInfo, keys, 64);
    if (n <= 0) return env->NewLongArray(0);
    if (n > 64) n = 64;
    jlongArray out = env->NewLongArray(n);
    jlong tmp[64];
    for (int i = 0; i < n; ++i) tmp[i] = (jlong)keys[i];
    env->SetLongArrayRegion(out, 0, n, tmp);
    return out;
}

JNIEXPORT jboolean JNICALL
Java_com_foxfw_companion_ChamCrypto_fm11rf08sSelftest(JNIEnv*, jobject) {
    return onyx::fm11rf08s_selftest() ? JNI_TRUE : JNI_FALSE;
}

} // extern "C"
