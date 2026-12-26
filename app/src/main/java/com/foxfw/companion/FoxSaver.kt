package com.foxfw.companion

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.OutputStream

/**
 * App-local "save location" helper (task #223). By default the app saves to its own
 * external-files dir (Android/data/<pkg>/files/...), which most file browsers hide and
 * Android wipes on uninstall. The user can pick any folder on SD/internal storage via SAF
 * (Settings -> App Storage -> Choose folder); we persist that tree URI and, from then on,
 * every routed save is ALSO mirrored into that folder, so the files are browsable and
 * survive uninstall.
 *
 * Mirroring (not moving) is deliberate: the app's own copy is left intact, so every in-app
 * list / re-open flow keeps working unchanged. Unset = exactly today's behaviour -> purely
 * opt-in, no regression. Best-effort throughout: a mirror failure never breaks a save.
 */
object FoxSaver {
    private const val PREFS = "foxfw_prefs"
    private const val KEY = "save_tree_uri"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** True if a custom save folder is set and still writable. */
    fun hasCustom(ctx: Context): Boolean = treeRoot(ctx) != null

    /** Persist the SAF tree URI the user picked. */
    fun setTree(ctx: Context, uri: Uri) {
        prefs(ctx).edit().putString(KEY, uri.toString()).apply()
    }

    /** Forget the custom folder and release its persisted permission; revert to the app folder. */
    fun clear(ctx: Context) {
        val s = prefs(ctx).getString(KEY, null)
        prefs(ctx).edit().remove(KEY).apply()
        if (s != null) runCatching {
            ctx.contentResolver.releasePersistableUriPermission(
                Uri.parse(s),
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
    }

    /** Path-style label for the chosen folder (/INT/... phone storage, /EXT/... SD card), or the default. */
    fun displayLabel(ctx: Context): String {
        val root = treeRoot(ctx) ?: return "App folder (default)"
        val s = prefs(ctx).getString(KEY, null) ?: return root.name ?: "App folder (default)"
        return runCatching {
            val uri = Uri.parse(s)
            if (uri.authority == "com.android.externalstorage.documents") {
                val docId = DocumentsContract.getTreeDocumentId(uri)
                val colon = docId.indexOf(':')
                val vol = if (colon >= 0) docId.substring(0, colon) else docId
                val path = if (colon in 0 until docId.length - 1) docId.substring(colon + 1) else ""
                val prefix = if (vol.equals("primary", true) || vol.equals("home", true)) "/INT/" else "/EXT/"
                if (path.isEmpty()) prefix else "$prefix$path"
            } else root.name ?: "App folder (default)"
        }.getOrNull() ?: (root.name ?: "App folder (default)")
    }

    /** Writable DocumentFile tree root, or null if unset / permission lost (revoked in Android settings). */
    private fun treeRoot(ctx: Context): DocumentFile? {
        val s = prefs(ctx).getString(KEY, null) ?: return null
        return runCatching {
            DocumentFile.fromTreeUri(ctx, Uri.parse(s))?.takeIf { it.canWrite() }
        }.getOrNull()
    }

    /**
     * Copy an already-written file into the chosen folder at <subdir>/<file.name>.
     * No-op when no custom folder is set. Never throws.
     */
    fun mirror(ctx: Context, file: File, subdir: String) {
        runCatching {
            if (!file.exists()) return
            val dir = ensureDir(treeRoot(ctx) ?: return, subdir) ?: return
            writeInto(ctx, dir, file.name) { out -> file.inputStream().use { it.copyTo(out) } }
        }
    }

    /** Write raw bytes into the chosen folder at <subdir>/<name>. No-op when unset. Never throws. */
    fun mirrorBytes(ctx: Context, subdir: String, name: String, bytes: ByteArray) {
        runCatching {
            val dir = ensureDir(treeRoot(ctx) ?: return, subdir) ?: return
            writeInto(ctx, dir, name) { out -> out.write(bytes) }
        }
    }

    /** Recursively copy a directory's files into the chosen folder under <subdir>/. No-op when unset. Never throws. */
    fun mirrorDir(ctx: Context, dir: File, subdir: String) {
        runCatching {
            if (!dir.isDirectory || treeRoot(ctx) == null) return
            dir.walkTopDown().filter { it.isFile }.forEach { f ->
                val rel = f.parentFile?.relativeToOrNull(dir)?.path?.replace('\\', '/')?.takeIf { it.isNotEmpty() }
                mirror(ctx, f, if (rel != null) "$subdir/$rel" else subdir)
            }
        }
    }

    /** Walk/create a (possibly nested) subdirectory under the tree root. */
    private fun ensureDir(root: DocumentFile, subdir: String): DocumentFile? {
        var cur: DocumentFile = root
        for (part in subdir.split('/')) {
            if (part.isBlank()) continue
            cur = cur.findFile(part)?.takeIf { it.isDirectory } ?: cur.createDirectory(part) ?: return null
        }
        return cur
    }

    /** Overwrite <name> in dir (delete-then-create to avoid SAF "name (1)" duplicates). */
    private inline fun writeInto(ctx: Context, dir: DocumentFile, name: String, body: (OutputStream) -> Unit) {
        dir.findFile(name)?.delete()
        val doc = dir.createFile("application/octet-stream", name) ?: return
        ctx.contentResolver.openOutputStream(doc.uri, "wt")?.use { body(it) }
    }
}
