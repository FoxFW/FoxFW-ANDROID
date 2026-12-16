package com.foxfw.companion

/**
 * On-phone Sub-GHz decode via the Flipper's REAL C decoders (libfoxdecode, #264 native parity),
 * replacing the old Python port. decodeRaw() takes a RAW .sub's text and returns a JSON array of
 * fired protocols: [{"name":"Hitag-2","fires":3}, ...]. loaded=false if the .so is unavailable
 * (then callers fall back to the Python path).
 */
object NativeDecode {
    @Volatile var loaded = false; private set
    init { try { System.loadLibrary("foxdecode"); loaded = true } catch (_: Throwable) {} }
    external fun decodeRaw(subText: String): String
    external fun encodeRaw(subText: String): String
    external fun forgeRaw(subText: String, btn: Int, cnt: Long): String
    external fun kindOf(name: String): String
    external fun setExtRoot(path: String)
    external fun btnLabels(make: String): String
    fun setExtRootSafe(path: String) { if (loaded) try { setExtRoot(path) } catch (_: Throwable) {} }
    /** Native recon encode: returns a RAW .sub that self-verifies back to the same protocol,
     *  or null if the .so is unavailable or the recon didn't round-trip (caller replays the raw). */
    fun encodeRawSafe(subText: String): String? {
        if (!loaded) return null
        return try { encodeRaw(subText).ifBlank { null } } catch (_: Throwable) { null }
    }
    /** Native GENUINE fresh-counter forge: cracks the decoded capture, rolls the counter +1,
     *  re-encrypts, and returns a RAW .sub that self-verifies back to the same protocol+serial, or
     *  null if the .so is unavailable, no genuine encoder covers the protocol, or it didn't verify
     *  (caller then falls back to the Python forge or recon/replay). */
    fun forgeRawSafe(subText: String, btn: Int = -1, cnt: Long = -1L): String? {
        if (!loaded) return null
        return try { forgeRaw(subText, btn, cnt).ifBlank { null } } catch (_: Throwable) { null }
    }
    /** Firmware's curated d-pad labels for a decoded make (custom_btn_labels.c), as a JSON array
     *  [{"dir":1,"label":"Lock"},...]; "[]" for single-button / unlisted protocols; null if the .so
     *  is unavailable. Labels auto-update with the firmware table on each native-source sync. */
    fun btnLabelsSafe(make: String): String? {
        if (!loaded) return null
        return try { btnLabels(make).ifBlank { null } } catch (_: Throwable) { null }
    }
}
