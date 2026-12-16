package com.foxfw.companion

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

/**
 * Mirrors the Flipper SD (/ext) asset files the native decoders read — currently the user's Hitag2
 * key list at /ext/subghz/assets/fiat_user_keys — into app-private storage, and points libfoxdecode
 * at that mirror. This is how the user's OWN custom Fiat/Hitag2 keys reach the on-phone decode,
 * matching the desktop (qFlipper-fox) app's approach of pulling the keys off the device.
 *
 * The native side (fx_set_ext_root + the buffered_file_stream shim) resolves EXT_PATH("subghz/
 * assets/...") against this root and degrades gracefully to built-in keys when a file is absent, so
 * a missing file, an empty mirror, or no device connected never breaks decoding.
 */
object FoxExtMirror {
    private val ASSETS = listOf("subghz/assets/fiat_user_keys")
    private val scope = CoroutineScope(Dispatchers.IO)

    fun rootDir(ctx: Context): File = File(ctx.filesDir, "foxext")

    /** Point the native decoder at the persistent mirror. Safe to call on every launch. */
    fun applyRoot(ctx: Context) {
        rootDir(ctx).mkdirs()
        NativeDecode.setExtRootSafe(rootDir(ctx).absolutePath)
    }

    /** Fire-and-forget refresh of the mirror from a connected Flipper. */
    fun onConnected(ctx: Context, link: FlipperLink) {
        scope.launch { runCatching { sync(ctx, link) } }
    }

    /** Download each mirrored asset from the device into the mirror; returns how many landed. */
    suspend fun sync(ctx: Context, link: FlipperLink): Int {
        applyRoot(ctx)
        var n = 0
        for (rel in ASSETS) {
            val bytes = link.storageRead("/ext/$rel") ?: continue
            val dst = File(rootDir(ctx), rel)
            dst.parentFile?.mkdirs()
            if (runCatching { dst.writeBytes(bytes) }.isSuccess) n++
        }
        return n
    }
}
