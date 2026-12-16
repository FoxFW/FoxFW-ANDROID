package com.foxfw.companion

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foxfw.companion.ui.Fox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Self-update check for the FoxFW Android app itself (distinct from FwRepo, which updates the
 * Flipper's firmware). Reads this repo's LATEST GitHub release; if its version is newer than the
 * running BuildConfig.VERSION_NAME, surfaces a banner offering the APK download.
 *
 * Nothing release-specific is hardcoded: the ONLY constant is the /releases/latest endpoint. The
 * version (tag_name), the APK link (asset browser_download_url) and the notes link (html_url) are
 * all read from the API response, so a baked-in build can never point at a wrong URL -- GitHub
 * returns the real ones the instant the release is published.
 *
 * Release contract (see D:\CLAUDE\release-process\FOX_RELEASE_PROCESS.md):
 *   - tag = v<versionName>, published as a NORMAL release (not draft, not pre-release)
 *   - exactly one release .apk asset (FoxFW-Android-v<version>.apk)
 */
object AppUpdate {
    private const val API_LATEST = "https://api.github.com/repos/FoxFW/FoxFW-ANDROID/releases/latest"
    private const val PREFS = "foxfw_prefs"
    private const val K_DISMISS = "app_update_dismissed_tag"
    private const val THROTTLE_MS = 30L * 60 * 1000

    data class AppRelease(val tag: String, val version: String, val apkUrl: String, val notesUrl: String)

    var available by mutableStateOf(false); private set
    var release by mutableStateOf<AppRelease?>(null); private set
    @Volatile private var lastChecked = 0L

    /** Background check (call once per launch). Sets [available]/[release] when a newer release
     *  carrying an .apk is found. Silent on 404 (no release yet), rate-limit or network error. */
    suspend fun check(ctx: Context, force: Boolean = false) {
        if (!force && release != null && System.currentTimeMillis() - lastChecked < THROTTLE_MS) return
        val rel = withContext(Dispatchers.IO) { fetch() } ?: return
        lastChecked = System.currentTimeMillis()
        val dismissed = prefs(ctx).getString(K_DISMISS, null)
        release = rel
        available = FwRepo.isNewer(rel.tag, BuildConfig.VERSION_NAME) && rel.tag != dismissed
    }

    private fun fetch(): AppRelease? {
        return try {
            val c = (URL(API_LATEST).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000; readTimeout = 12000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "FoxFW-Companion")
            }
            val code = c.responseCode
            if (code !in 200..299) { c.disconnect(); return null } // 404 until the first release -- silent
            val text = c.inputStream.bufferedReader().use { it.readText() }
            c.disconnect()
            val o = JSONObject(text)
            if (o.optBoolean("draft", false) || o.optBoolean("prerelease", false)) return null
            val tag = o.optString("tag_name", ""); if (tag.isEmpty()) return null
            val assets = o.optJSONArray("assets") ?: return null
            fun pick(filter: (String) -> Boolean): String? {
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    val name = a.optString("name")
                    if (filter(name)) return a.optString("browser_download_url")
                }
                return null
            }
            val url = pick { it.endsWith(".apk", true) && !it.contains("debug", true) }
                ?: pick { it.endsWith(".apk", true) } ?: return null
            AppRelease(tag, tag.trimStart('v', 'V'), url, o.optString("html_url"))
        } catch (e: Exception) {
            null
        }
    }

    fun dismiss(ctx: Context) {
        release?.let { prefs(ctx).edit().putString(K_DISMISS, it.tag).apply() }
        available = false
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/** Slim dark/Fox banner shown app-wide while an app update is available. */
@Composable
fun AppUpdateBanner() {
    val rel = AppUpdate.release
    if (!AppUpdate.available || rel == null) return
    val ctx = LocalContext.current
    val uri = LocalUriHandler.current
    Row(
        Modifier.fillMaxWidth().background(Fox.surface2).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("App update available", color = Fox.amber, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text("FoxFW for Android ${rel.version}", color = Fox.muted, fontSize = 12.sp)
        }
        Text(
            "What's new", color = Fox.violet, fontSize = 12.sp,
            modifier = Modifier.clickable { uri.openUri(rel.notesUrl) }.padding(horizontal = 8.dp),
        )
        Button(
            onClick = { uri.openUri(rel.apkUrl) },
            colors = ButtonDefaults.buttonColors(containerColor = Fox.amber, contentColor = Fox.amberInk),
        ) { Text("Download Now", fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
        Text(
            "\u2715", color = Fox.faint, fontSize = 16.sp,
            modifier = Modifier.clickable { AppUpdate.dismiss(ctx) }.padding(start = 10.dp, end = 2.dp),
        )
    }
}
