package com.foxfw.companion

/** JNI bridge to the vendored onyx MIFARE-Classic crypto (crapto1 + darkside + mfkey32_lowmem). */
object ChamCrypto {
    @Volatile private var loaded = false
    val available: Boolean
        get() {
            if (!loaded) try { System.loadLibrary("chamcrypto"); loaded = true } catch (_: Throwable) {}
            return loaded
        }

    /** mfkey32: two reader auths on the same key -> 48-bit key, or -1. Blocking (~1-2 min); off-thread. */
    external fun mfkey32(uid: Int, nt0: Int, nr0: Int, ar0: Int, nt1: Int, nr1: Int, ar1: Int): Long

    /**
     * darkside: recover candidate 48-bit keys from acquire rounds. par/ks are nrounds*8 bytes
     * (round r, nt_diff d at r*8+d). Returns candidate keys (validate each against the card).
     */
    external fun darkside(uid: IntArray, nt: IntArray, nr: IntArray, ar: IntArray,
                          par: ByteArray, ks: ByteArray, nrounds: Int): LongArray?

    /**
     * FM11RF08/08S static-encrypted-nonce reused-key recovery. Parallel per-sector arrays
     * (nt[i], ntenc[i], par[i] for sector i; empty sectors have nt==0 && ntenc==0). All for one
     * uid and one key type. threshold = min sectors a key must appear in (3 = validated default).
     * Returns the distinct recovered 48-bit keys. Blocking (~1-2s/sector); call off-thread.
     */
    external fun fm11rf08s(uid: Int, nt: IntArray, ntenc: IntArray, par: IntArray,
                           threshold: Int): LongArray?

    /** Built-in solver self-test (no hardware). Returns true if the known-key synthesis recovers. */
    external fun fm11rf08sSelftest(): Boolean

    /**
     * Darkside (common-prefix) recovery from ONE Flipper `foxnfc darkside` capture: uid, tag nonce
     * nt, reader-nonce prefix nr, and the 8 packed parity bytes + 8 packed keystream nibbles
     * (parInfo/ksInfo, each 8 bytes in a Long). Returns candidate 48-bit keys (validate on the card).
     */
    external fun darksideFox(uid: Int, nt: Int, nr: Int, parInfo: Long, ksInfo: Long): LongArray?
}
