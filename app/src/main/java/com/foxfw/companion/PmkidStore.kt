package com.foxfw.companion

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * On-phone store for captured WPA hc22000 lines. Part of the cross-ecosystem
 * "save where it was caught" model: a capture caught on the phone (via the Esp32
 * relay) is written here as its own `.22000` file, the same way FoxHub / the Flipper
 * terminal save to the Flipper SD `/ext/PMKID/` and FoxDen saves to the PC. These
 * live in the app's own external files dir (`Android/data/<pkg>/files/PMKID`), which
 * the app can list + read directly with no SAF — so the Handshake Crack screen can
 * reopen its own saves. Filename: `<ssid-or-bssid>_<yyyyMMdd-HHmmss>.22000`.
 */
object PmkidStore {
    private fun dir(ctx: Context): File {
        val d = File(ctx.getExternalFilesDir(null), "PMKID")
        if (!d.exists()) d.mkdirs()
        return d
    }

    /** Append one WPA*01/WPA*02 line as its own .22000 file. Returns the file, or null. */
    fun save(ctx: Context, line: String): File? {
        val l = line.trim()
        if (!l.startsWith("WPA*01*") && !l.startsWith("WPA*02*")) return null
        val f = l.split("*")
        if (f.size < 6) return null
        val apHex = f[3]
        val essidHex = f[5]
        var name = decodeEssid(essidHex) ?: apHex
        name = name.map { if (it.isLetterOrDigit() || it == '-' || it == '_' || it == '.') it else '_' }
            .joinToString("")
        if (name.length > 32) name = name.substring(0, 32)
        if (name.isEmpty()) name = "cap"
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        return runCatching {
            val out = File(dir(ctx), "${name}_$stamp.22000")
            out.appendText(l + "\n")
            FoxSaver.mirror(ctx, out, "PMKID")
            out
        }.getOrNull()
    }

    /** Decode a hex-encoded ESSID to a printable-ASCII string, or null if malformed. */
    private fun decodeEssid(hex: String): String? {
        if (hex.length < 2 || hex.length % 2 != 0) return null
        val sb = StringBuilder()
        var i = 0
        while (i + 1 < hex.length) {
            val hi = Character.digit(hex[i], 16)
            val lo = Character.digit(hex[i + 1], 16)
            if (hi < 0 || lo < 0) return null
            val code = (hi shl 4) or lo
            sb.append(if (code in 0x20..0x7e) code.toChar() else '_')
            i += 2
        }
        return if (sb.isEmpty()) null else sb.toString()
    }

    /** Saved .22000 files, newest first. */
    fun list(ctx: Context): List<File> =
        dir(ctx).listFiles { fl -> fl.isFile && fl.name.endsWith(".22000", ignoreCase = true) }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()

    /** First WPA*01/WPA*02 line in a saved file, or null. */
    fun readFirstLine(file: File): String? =
        runCatching {
            file.bufferedReader().useLines { seq ->
                seq.map { it.trim() }.firstOrNull { it.startsWith("WPA*01*") || it.startsWith("WPA*02*") }
            }
        }.getOrNull()
}
